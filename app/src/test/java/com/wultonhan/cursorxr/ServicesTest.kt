package com.wultonhan.cursorxr

import com.google.gson.JsonObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.*

class ServicesTest {
    private val trial = Account.official("fictional-key-value")
    private val own = Account.personal(Account.DEEPSEEK, Account.FLASH,"fictional-personal")
    private val other = Account.personal("https://models.example.com/api/v1","vendor/model-x:free","fictional-token")
    private val balance = """{"is_available":true,"balance_infos":[{"currency":"CNY","total_balance":"15.102500"}]}"""
    private val success = """{"choices":[{"finish_reason":"stop","message":{"content":"{\"steps\":[{\"op\":\"add\",\"color\":\"红\",\"shape\":\"方块\"}]}"}}],"usage":{"prompt_tokens":2000,"completion_tokens":50}}"""
    private fun failAs(issue: ServiceIssue, block: () -> Unit) {
        val thrown = runCatching(block).exceptionOrNull()
        assertNotNull(thrown)
        assertEquals(issue,thrown!!.issue())
    }

    @Test fun cancellingColdStartStopsBeforeSendingAnything() = runBlocking {
        var resolveCount=0
        var sendCount=0
        val check=launch(start=CoroutineStart.UNDISPATCHED) {
            DirectApi.warmRoute { resolveCount++;throw java.net.UnknownHostException() }
            sendCount++
        }
        check.cancelAndJoin()
        assertEquals(1,resolveCount)
        assertEquals(0,sendCount)
        DirectApi.warmRoute(1) { resolveCount++;throw java.net.UnknownHostException() }
        assertEquals(2,resolveCount)
        DirectApi.warmRoute { resolveCount++ }
        assertEquals(3,resolveCount)
    }
    @Test fun keyIsBoundToHttpsHost() {
        for (value in listOf("https://api.deepseek.com/","https://API.DeepSeek.com:443/chat/completions","https://api.deepseek.com"))
            assertEquals(Account.DEEPSEEK,Account.endpoint(value))
        assertEquals("https://models.example.com/api/v1",other.base)
        assertFalse(other.deepSeek)
        assertFalse(trial.toString().contains(trial.key))
        assertFalse(trial.fingerprint().contains(trial.key))
        for (bad in listOf("", "https://","file:///tmp/key","http://insecure","https://host/../api",
            "https://api.deepseek.com@elsewhere.net","https://u:p@host","https://host?token=123","https://host/path#hash",
            "https://host:65536","https://host:0","https://a//b","https://a/\\bad","https://x\nx")) {
            assertTrue(bad,runCatching{ Account.endpoint(bad) }.isFailure)
        }
    }
    @Test fun keyAndModelAreValidated() {
        for(bad in listOf("", "short", "a bcd efgh", "abc12345\nsecret","x".repeat(513),"密钥ABCDEFGH"))
            assertTrue(runCatching{ Account.official(bad) }.isFailure)
        for(bad in listOf("", "a b", "x".repeat(97), "A\nB"))
            assertTrue(runCatching{ Account.personal(own.base,bad,own.key) }.isFailure)
    }
    @Test fun personalDoesNotUseReviewMeterOrSendKeyInBody() {
        val calls = mutableListOf<String>()
        val api=DirectApi(Exchange { a,p,body ->
            assertSame(own,a)
            calls.add(p)
            if(p=="/user/balance"){
                assertNull(body)
                balance
            } else {
                assertNotNull(body)
                val json = body!!.decodeToString()
                assertFalse(json.contains(a.key))
                val req = Wire.parse(json)
                assertEquals("disabled",req["thinking"].asJsonObject.string("type"))
                assertEquals("json_object",req["response_format"].asJsonObject.string("type"))
                assertEquals("创建红色方块",Wire.parse(req["messages"].asJsonArray.last().asJsonObject.string("content")).string("text"))
                success
            }
        },null)
        api.check(own)
        api.test(own)
        assertEquals(listOf("/user/balance","/chat/completions"),calls)
    }
    @Test fun personalCompatibleProvidersGetNoDeepseekExtensions() {
        val calls=mutableListOf<String>()
        val api=DirectApi(Exchange { account,p,body ->
            calls.add(p)
            assertSame(other,account)
            if(p=="/models") throw ModelError(ServiceIssue.ENDPOINT)
            assertFalse(Wire.parse(body!!.decodeToString()).has("thinking"))
            success
        },null)
        api.check(other)
        api.test(other)
        assertEquals(listOf("/models","/chat/completions"),calls)
    }
    @Test fun accountBalanceIsNotProjectBalance() {
        assertEquals(Funds(true,15_102_500L),Wire.funds(balance))
        assertEquals(Funds(false,0L),Wire.funds(balance.replace("true","false").replace("15.102500","0.00")))
        assertEquals(Funds(true,null), Wire.funds(balance.replace("CNY","USD")))
        assertTrue(runCatching{ Wire.funds("""{"is_available":"true"}""") }.isFailure)
        assertTrue(runCatching{ Wire.funds("""{"is_available":true,"is_available":false}""") }.isFailure)
        assertEquals(MAX_MICRO,Spend().observe(Funds(true,80*ONE_YUAN)).left)
    }
    @Test fun noBillableProbeAndNoProviderReplay() {
        val ledger=FakeMeter()
        val routes=mutableListOf<String>()
        val api=DirectApi(Exchange{ _,p,b ->
            routes.add(p)
            if(b == null) balance else success
        },ledger)
        api.check(trial)
        assertEquals(0L,ledger.spend.used)
        assertEquals(15_102_500L,ledger.spend.left)
        api.plan(trial,"红方块", JsonObject(),emptySet())
        assertEquals(4400L,ledger.spend.used)
        assertEquals(listOf("/user/balance","/chat/completions"),routes)
    }
    @Test fun errorsDoNotSwitchAccounts() {
        assertEquals(ServiceIssue.KEY,httpIssue(401, Mode.PERSONAL))
        assertEquals(ServiceIssue.BUDGET,httpIssue(402,mode=Mode.OFFICIAL))
        assertEquals(ServiceIssue.PERSONAL_FUNDS,httpIssue(402,Mode.PERSONAL))
        assertEquals(ServiceIssue.LIMIT,httpIssue(429,Mode.OFFICIAL))
        assertEquals(ServiceIssue.BUSY,httpIssue(503,Mode.OFFICIAL))
        assertEquals(ServiceIssue.TIMEOUT,httpIssue(504,Mode.PERSONAL))
        assertEquals(ServiceIssue.NETWORK,java.net.UnknownHostException().issue())
        assertEquals(ServiceIssue.TIMEOUT,java.net.SocketTimeoutException().issue())
        assertFalse(ServiceIssue.KEY.retry)
        assertTrue(ServiceIssue.NETWORK.retry)
        assertFalse(ModelError(ServiceIssue.KEY).toString().contains(own.key))
    }
    @Test fun timeoutsKeepReservationWhileRejectedCallsReleaseIt() {
        val ledger=FakeMeter()
        val type=ArrayDeque(listOf(ServiceIssue.LIMIT,ServiceIssue.BUDGET,ServiceIssue.KEY,ServiceIssue.TIMEOUT))
        val api=DirectApi(Exchange { a,_,_ -> assertSame(a,trial);throw ModelError(type.removeFirst()) },ledger)
        repeat(3){
            failAs(type.first()){api.plan(trial,"创建红方块",JsonObject(),emptySet())}
            assertEquals(0L,ledger.spend.used)
        }
        failAs(ServiceIssue.TIMEOUT){api.plan(trial,"创建方块",JsonObject(),emptySet())}
        assertTrue(ledger.spend.used>0L)
        assertTrue(type.isEmpty())
    }
    @Test fun malformedOrTruncatedResponseCannotExecute() {
        for(bad in listOf("{}",success.replace("stop","length"),success+"{}",success.replace("2000","3.1"),
            """{"choices":[{"message":{"content":"{}"}}]}""")){
            val ledger=FakeMeter()
            val api=DirectApi(Exchange {_,_,_->bad},ledger)
            assertTrue(bad,runCatching { api.plan(trial,"创建方块",JsonObject(),emptySet()) }.isFailure)
        }
    }
    @Test fun quotaThresholdsAndTopUp() {
        var s=Spend().observe(Funds(true,11*ONE_YUAN))
        assertEquals(0,s.threshold)
        s=s.reserve(ONE_YUAN).settle(ONE_YUAN,ONE_YUAN)
        assertEquals(10,s.threshold)
        s=s.observe(Funds(true,5*ONE_YUAN))
        assertEquals(5,s.threshold)
        s=s.observe(Funds(false,null))
        failAs(ServiceIssue.BUDGET){s.reserve(500)}
        assertEquals(20*ONE_YUAN,s.observe(Funds(true,20*ONE_YUAN)).left)
        assertNull(Spend.cost(10,-1))
        assertEquals(10_000L,Spend.cost(3000,500))
    }
    @Test fun providerDiscountNeverMintsANewBudget() {
        var s=Spend().observe(Funds(true,80*ONE_YUAN)).reserve(MAX_MICRO)
        s=s.observe(Funds(true,80*ONE_YUAN))
        assertEquals(0L,s.left)
        s=s.settle(MAX_MICRO,MAX_MICRO)
        s=s.observe(Funds(true,65*ONE_YUAN))
        assertEquals(0L,s.left)
        failAs(ServiceIssue.BUDGET){s.reserve(1)}
        s=s.observe(Funds(false,0))
        assertTrue(s.confirmedEmpty)
        s=s.observe(Funds(true,9*ONE_YUAN))
        assertEquals(9*ONE_YUAN,s.left)
        assertFalse(s.confirmedEmpty)
    }
    @Test fun providerZeroDuringBillingCannotReleaseTheReservation() {
        var s=Spend().observe(Funds(true,2*ONE_YUAN)).reserve(10000L)
        s=s.observe(Funds(false,0)).settle(10000,0)
        assertEquals(0L,s.left)
        assertEquals(0L,s.pending)
        s=s.observe(Funds(true,21*ONE_YUAN)).reserve(1024L).settle(1024,null)
        assertEquals(1024L,s.used)
        assertEquals(0L,s.pending)
        assertTrue(runCatching { s.settle(1024, 0) }.isFailure)
    }
    @Test fun finalConcurrentReservationChargesAtMostOnce() {
        val ledger=FakeMeter()
        val price=Spend.estimate(DirectApi.request(trial,JsonObject()).size,DirectApi.MAX_OUT)
        ledger.spend=Spend(used=MAX_MICRO-price)
        val calls=AtomicInteger()
        val start=CountDownLatch(1)
        val denied=AtomicInteger()
        val api=DirectApi(Exchange { _,_,_->calls.incrementAndGet();success },ledger)
        val all=List(12) {
            thread {
                start.await()
                try { api.plan(trial,"创建红方块",JsonObject(),emptySet()) }
                catch (_: ModelError) { denied.incrementAndGet() }
            }
        }
        start.countDown()
        all.forEach { it.join() }
        assertEquals(1,calls.get())
        assertEquals(11,denied.get())
        assertTrue(ledger.spend.used in 1..MAX_MICRO)
    }
    @Test fun localServiceControlsUseNoModel() {
        assertEquals(ServiceAction.OFFICIAL,serviceAction("切换到官方 API"))
        assertEquals(ServiceAction.SETTINGS,serviceAction("打开模型设置"))
        assertEquals(ServiceAction.PERSONAL,serviceAction("使用我自己的 API"))
        assertEquals(ServiceAction.STATUS,serviceAction("查看服务状态"))
        assertEquals(ServiceAction.LOCAL,serviceAction("断开模型"))
        assertNull(serviceAction("搜索如何打开模型设置"))
    }
    private class FakeMeter : Meter {
        var spend=Spend()
        @Synchronized override fun observe(funds: Funds) { spend=spend.observe(funds) }
        @Synchronized override fun reserve(amount: Long) { spend=spend.reserve(amount) }
        @Synchronized override fun settle(reserved: Long,cost: Long?) { spend=spend.settle(reserved,cost) }
    }
}
