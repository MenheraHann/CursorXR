package com.wultonhan.cursorxr

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal enum class Sheet { CHOOSE, OFFICIAL, PERSONAL, HELP, PRIVACY }

/** Main-thread service state. Losing connectivity never changes the saved billing choice. */
internal class Connections(
    context: Context, private val scope: CoroutineScope,
    private val hideInput: () -> Unit, private val reopen: () -> Unit,
    private val changed: () -> Unit, private val announce: (String) -> Unit,
    exchange: Exchange = Https, val edition: Edition = Edition.read(context)
) {
    private val vault = Vault(context)
    val api = DirectApi(exchange, edition.account?.let { LocalBudget(context, it) })
    private val initialMode = vault.mode?.takeUnless { it == Mode.OFFICIAL && edition.account == null }
    var mode by mutableStateOf(initialMode ?: Mode.LOCAL)
        private set
    var panel by mutableStateOf<Sheet?>(if (initialMode == null) Sheet.CHOOSE else null)
        private set
    var hasPersonal by mutableStateOf(vault.hasPersonal)
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
        private set
    var issue by mutableStateOf<ServiceIssue?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var active: Account? = null
        private set
    var received = false
        private set
    var online = false
        private set
    private var resumed = false
    private var configJob: Job? = null
    private var probe: Job? = null
    private var recovery: Job? = null
    private var generation = 0L
    private var tested: Account? = null
    var testing by mutableStateOf(false)
        private set
    private var privacyFrom = Sheet.CHOOSE
    private var lastProbe = 0L
    val status get() = when {
        mode == Mode.LOCAL -> "本地模式 · 未连接模型"
        issue != null -> mode.title + " · " + issue!!.label + " · 本地指令可用"
        checking || active == null -> mode.title + " · 正在检查服务"
        received -> mode.title + " · 上次请求成功"
        else -> mode.title + " · 等待首次请求"
    }
    val planner get() = active?.takeIf { panel == null && resumed && (online || checking && issue == null) }

    fun resume() {
        resumed = true
        if (panel != null || mode == Mode.LOCAL) return
        if (active == null) {
            if (configJob?.isActive == true) return
            if (mode == Mode.OFFICIAL) {
                active = edition.account
                if (active == null) { fail(ServiceIssue.NOT_CONFIGURED); return }
                refresh()
            } else {
                val epoch = generation
                configJob = scope.launch {
                    try {
                        val loaded = withContext(Dispatchers.IO) { vault.load() }
                        if (generation == epoch && resumed && panel == null) { active = loaded; refresh() }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { if (generation == epoch) fail(ServiceIssue.VAULT) }
                }
            }
        } else if (!online || android.os.SystemClock.elapsedRealtime() - lastProbe > 60_000L) refresh()
    }
    fun pause() {
        resumed = false
        probe?.cancel(); checking = false
        recovery?.cancel()
    }
    fun show(target: Sheet = Sheet.CHOOSE) {
        if (busy) return
        if (panel == null) {
            hideInput()
            probe?.cancel(); recovery?.cancel(); checking = false
            generation++
            configJob?.cancel()
        }
        if (target == Sheet.PRIVACY) privacyFrom = panel ?: Sheet.CHOOSE
        panel = target
        notice = ""
        tested = null
    }
    fun back() = show(if (panel == Sheet.PRIVACY) privacyFrom else Sheet.CHOOSE)
    suspend fun savedDetails(): Pair<String,String>? = withContext(Dispatchers.IO) {
        if (!vault.hasPersonal) return@withContext null
        runCatching { vault.load().let { it.base to it.model } }.getOrNull()
    }
    fun close() {
        if (busy) return
        if (vault.mode == null || (vault.mode == Mode.OFFICIAL && edition.account == null)) { select(Mode.LOCAL); return }
        panel = null; notice = ""; tested = null
        if (resumed) reopen()
    }
    fun select(choice: Mode, personal: Account? = null) {
        if (busy) return
        if (choice == Mode.OFFICIAL && edition.account == null) {
            notice = ServiceIssue.NOT_CONFIGURED.label
            return
        }
        configure {
            val next = withContext(Dispatchers.IO) {
                when (choice) {
                    Mode.PERSONAL -> if (personal != null) {
                        vault.save(personal); personal
                    } else vault.load().also { vault.choose(choice) }
                    Mode.OFFICIAL -> edition.account.also { vault.choose(choice) }
                    Mode.LOCAL -> null.also { vault.choose(choice) }
                }
            }
            probe?.cancel(); recovery?.cancel()
            changed()
            hasPersonal = vault.hasPersonal
            mode = choice; active = next
            issue = null; received = false; checking = false; online = false
            tested = null; panel = null
            if (resumed) reopen()
            if (panel == null && resumed)
                announce(if (choice == Mode.LOCAL) "本地模式 · 说「开始演示」或长按箭头建模"
                    else "试试说「开始演示」或长按箭头打开工作台")
        }
    }

    private fun configure(block: suspend () -> Unit) {
        if (busy) return
        notice = ""; busy = true
        val epoch = ++generation
        configJob = scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (generation == epoch) notice = "无法保存或读取密钥，请重新输入" }
            finally { if (isActive) { busy = false; testing = false } }
        }
    }
    fun forget() = configure {
        withContext(Dispatchers.IO) { vault.forget() }
        hasPersonal = false; tested = null
        if (mode == Mode.PERSONAL) {
            mode = Mode.LOCAL; active = null; issue = null; online = false; received = false
            changed()
        }
        notice = "已清除个人密钥"
    }
    fun edit() { notice = ""; tested = null }
    val verified get() = tested != null
    fun cancelTest() {
        if (!testing) return
        generation++
        configJob?.cancel()
        busy = false; testing = false; tested = null
        notice = "已取消等待，已发出的测试仍可能计费"
    }
    fun test(base: String, model: String, key: String) {
        if (busy) return
        val account = try { Account.personal(base, model, key) }
        catch (e: IllegalArgumentException) { notice = e.message.orEmpty(); return }
        configure {
            testing = true
            try {
                withContext(Dispatchers.IO) { api.awaitRoute(account); api.test(account) }
                tested = account; notice = "连接成功，可保存并使用"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                tested = null
                notice = e.issue().label
            }
        }
    }
    fun saveTested() { tested?.let { select(Mode.PERSONAL, it) } }
    fun refresh() {
        val account = active ?: return
        if (!resumed || panel != null || checking) return
        val epoch = generation
        recovery?.cancel()
        checking = true
        probe = scope.launch {
            try {
                withContext(Dispatchers.IO) { api.awaitRoute(account); api.check(account) }
                if (epoch != generation || !resumed || panel != null) return@launch
                val recovered = issue != null
                issue = null; online = true
                if (recovered) announce(mode.title + " 已恢复，请继续说")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (epoch == generation && resumed) fail(e.issue()) }
            finally {
                if (epoch == generation && isActive) {
                    checking = false
                    lastProbe = android.os.SystemClock.elapsedRealtime()
                }
            }
        }
    }
    suspend fun available(account: Account): Boolean {
        probe?.join()
        return resumed && panel == null && account === active && online
    }
    fun success() {
        received = true; issue = null; online = true
    }
    fun fail(reason: ServiceIssue) {
        if (reason == ServiceIssue.FORMAT) { announce(reason.label + "，请换个说法"); return }
        val different = issue != reason
        issue = reason; online = false; received = false
        if (different && resumed && panel == null) {
            if (reason == ServiceIssue.BUDGET || reason == ServiceIssue.NOT_CONFIGURED) show(Sheet.HELP)
            else announce(reason.label + " · 本地指令可用，可说「打开设置」")
        }
        if (reason.retry && resumed && panel == null) {
            recovery?.cancel()
            recovery = scope.launch {
                delay(when (reason) {
                    ServiceIssue.LIMIT -> 30_000L
                    ServiceIssue.BUDGET, ServiceIssue.PERSONAL_FUNDS -> 60_000L
                    else -> 12_000L
                })
                refresh()
            }
        }
    }
}
