package com.wultonhan.cursorxr

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.InetAddress
import java.net.UnknownHostException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Transport has no endpoint override from intents, model output or web pages. */
internal fun interface Exchange {
    fun send(account: Account, path: String, body: ByteArray?): String
}

internal object Https : Exchange {
    override fun send(account: Account, path: String, body: ByteArray?): String {
        val url = if (path == "/user/balance") {
            require(account.deepSeek)
            URL(Account.DEEPSEEK + path)
        } else URL(account.base + path)
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = if (body == null) 4_000 else 6_000
            conn.readTimeout = if (body == null) 5_000 else 16_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Authorization", "Bearer " + account.key)
            if (body != null) {
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            if (code != 200) throw ModelError(httpIssue(code, account.mode))
            return conn.inputStream.use { stream ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    require(bytes.size() + n <= 65536)
                    bytes.write(buffer, 0, n)
                }
                bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
            }
        } finally { conn.disconnect() }
    }
}

internal fun Throwable.issue(): ServiceIssue = when(this) {
    is CancellationException -> throw this
    is ModelError -> issue
    is SocketTimeoutException -> ServiceIssue.TIMEOUT
    is com.google.gson.stream.MalformedJsonException, is java.io.EOFException -> ServiceIssue.FORMAT
    is IOException -> ServiceIssue.NETWORK
    else -> ServiceIssue.FORMAT
}

internal interface Meter {
    fun observe(funds: Funds)
    fun reserve(amount: Long)
    fun settle(reserved: Long, cost: Long?)
}

internal class DirectApi(private val exchange: Exchange, private val review: Meter?) {
    // A fresh PICO process can have no usable resolver for its first few frames.
    // Wait only on DNS, before any credentials or paid HTTP requests are sent.
    suspend fun awaitRoute(account: Account) {
        if (exchange !== Https) return
        val host=URL(account.base).host
        warmRoute { InetAddress.getAllByName(host) }
    }
    /** No chat request or personal data in a health check. */
    fun check(account: Account) {
        if (!account.deepSeek) {
            // A custom server need not offer /models. Only explicit connection
            // tests use the actual JSON chat API. A missing listing is benign.
            try { exchange.send(account, "/models", null) }
            catch (e: ModelError) { if (e.issue != ServiceIssue.ENDPOINT) throw e }
            return
        }
        val funds = Wire.funds(exchange.send(account,"/user/balance",null))
        if (account.mode == Mode.OFFICIAL) requireNotNull(review).observe(funds)
        if (!funds.available) throw ModelError(httpIssue(402, account.mode))
    }

    fun test(account: Account) {
        require(account.mode == Mode.PERSONAL)
        val text = "创建红色方块"
        val sample = Wire.parse("""{"text":"创建红色方块","scene":{"aim":[0,0,-1],"items":[],"hit":null,"selected":null}}""")
        val batch = plan(account, text, sample, emptySet())
        val sandbox = Scene()
        if (batch.actions.size != 1 || batch.more || batch.web != null ||
            sandbox.executeSteps(batch.actions,Aim(Pt(0f,0f,-1f))).startsWith("未") ||
            sandbox.items.singleOrNull()?.shortName() != "红色方块")
            throw ModelError(ServiceIssue.FORMAT)
    }

    fun plan(account: Account, text: String, input: JsonObject, ids: Set<Int>): Batch {
        val payload = request(account, input)
        require(payload.size <= 32768)
        val meter = if (account.mode == Mode.OFFICIAL) requireNotNull(review) else null
        val reserved = Spend.estimate(payload.size, MAX_OUT)
        meter?.reserve(reserved)
        var actual: Long? = null
        try {
            val response = Wire.parse(exchange.send(account, "/chat/completions", payload))
            if (meter != null && response.has("usage")) {
                val usage = response["usage"].asJsonObject
                actual = requireNotNull(Spend.cost(usage.integer("prompt_tokens"), usage.integer("completion_tokens")))
            }
            val choice = response["choices"].asJsonArray.single().asJsonObject
            require(choice.string("finish_reason") == "stop")
            val content = choice["message"].asJsonObject.string("content")
            return Plan.decode(text, content, ids)
        } catch (e: ModelError) {
            if (e.issue in setOf(ServiceIssue.KEY, ServiceIssue.ENDPOINT, ServiceIssue.LIMIT, ServiceIssue.BUDGET))
                actual = 0L
            throw e
        } finally { meter?.settle(reserved, actual) }
    }
    companion object {
        internal suspend fun warmRoute(wait: Long = 3_200, resolve: () -> Unit) {
            try { resolve() }
            catch (_: UnknownHostException) { delay(wait) }
            currentCoroutineContext().ensureActive()
        }
        const val MAX_OUT = 512
        fun request(account: Account, input: JsonObject): ByteArray {
            fun turn(role: String, text: String) = JsonObject().apply {
                addProperty("role", role)
                addProperty("content", text)
            }
            val payload = JsonObject().apply {
                addProperty("model", account.model)
                add("messages", JsonArray().apply {
                    add(turn("system", Plan.INSTRUCTION))
                    add(turn("user", input.toString()))
                })
                addProperty("max_tokens", MAX_OUT)
                add("response_format", JsonObject().apply { addProperty("type","json_object") })
                if (account.deepSeek) add("thinking", JsonObject().apply { addProperty("type","disabled") })
            }
            return payload.toString().encodeToByteArray()
        }
    }
}
