package com.wultonhan.cursorxr

import java.net.URI
import java.util.Locale
import java.security.MessageDigest

internal enum class Mode(val title: String) {
    LOCAL("本地模式"), OFFICIAL("官方 API"), PERSONAL("个人 API")
}

/** No credentials in UI labels, activity extras, logs or generated data-class methods. */
internal class Account private constructor(
    val mode: Mode, val base: String, val model: String, val key: String
) {
    val deepSeek get() = base == DEEPSEEK || base == "$DEEPSEEK/v1"
    fun fingerprint() = MessageDigest.getInstance("SHA-256")
        .digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    companion object {
        const val DEEPSEEK = "https://api.deepseek.com"
        const val FLASH = "deepseek-flash"
        fun official(key: String) = Account(Mode.OFFICIAL, DEEPSEEK, FLASH, checkedKey(key))
        fun personal(address: String, model: String, key: String): Account {
            val base = endpoint(address)
            require(model.trim().matches(Regex("[A-Za-z0-9_./:@-]{1,96}"))) { "请检查模型名称" }
            return Account(Mode.PERSONAL, base, model.trim(), checkedKey(key))
        }
        private fun checkedKey(raw: String): String {
            val value = raw.trim()
            require(value.length in 8..512 && value.all { it.code in 33..126 }) { "请输入有效的 API Key" }
            return value
        }
        fun endpoint(raw: String): String {
            val trimmed = raw.trim().trimEnd('/').removeSuffix("/chat/completions")
            val uri = runCatching { URI(trimmed) }.getOrNull()
            require(uri != null && trimmed.length in 10..220 && uri.scheme == "https" &&
                !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null &&
                uri.rawFragment == null && (uri.port == -1 || uri.port in 1..65535) &&
                uri.rawPath.matches(Regex("(/[A-Za-z0-9._~-]+)*")) &&
                uri.rawPath.split('/').none { it == ".." || it == "." }) { "请填写 HTTPS 接口地址，不带密钥或参数" }
            return "https://" + uri.host.lowercase(Locale.ROOT) +
                (if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}") + uri.rawPath
        }
    }
}

internal enum class ServiceIssue(val label: String, val retry: Boolean = false) {
    NOT_CONFIGURED("此安装包未配置体验额度"),
    KEY("密钥无效或没有模型权限"),
    BUDGET("免费体验额度暂时不足", true),
    PERSONAL_FUNDS("个人 API 余额不足", true),
    LIMIT("请求较密，请稍后再试", true),
    NETWORK("暂时无法联网", true),
    TIMEOUT("模型响应超时", true),
    BUSY("模型服务繁忙", true),
    FORMAT("无法理解模型返回的操作"),
    ENDPOINT("请检查接口地址和模型名称"),
    VAULT("无法读取个人密钥，请重新设置")
}

internal class ModelError(val issue: ServiceIssue) : java.io.IOException(issue.name)

internal fun httpIssue(code: Int, mode: Mode) = when (code) {
    401, 403 -> ServiceIssue.KEY
    402 -> if (mode == Mode.OFFICIAL) ServiceIssue.BUDGET else ServiceIssue.PERSONAL_FUNDS
    408, 504 -> ServiceIssue.TIMEOUT
    429 -> ServiceIssue.LIMIT
    in 500..599 -> ServiceIssue.BUSY
    else -> ServiceIssue.ENDPOINT
}

internal data class Funds(val available: Boolean, val microYuan: Long?)
internal const val ONE_YUAN = 1_000_000L
internal const val MAX_MICRO = 50L * ONE_YUAN

/**
 * A per-install guard for the embedded review account. The upstream wallet must
 * be dedicated to the event. This cannot cap other devices or extracted keys.
 * A receipt with unknown cost keeps its reservation. Use integer micro-yuan.
 */
internal data class Spend(
    val limit: Long = MAX_MICRO, val used: Long = 0,
    val balance: Long? = null, val threshold: Int = 0,
    val confirmedEmpty: Boolean = false, val pending: Long = 0
) {
    val left get() = minOf(limit - used, balance ?: limit).coerceAtLeast(0)
    fun observe(funds: Funds): Spend {
        val wallet = if (funds.available) funds.microYuan else 0L
        // A warm-cache discount or a pending reservation is not a top-up. A new
        // allocation requires an actual provider outage for lack of funds, then credit.
        val fresh = confirmedEmpty && pending == 0L && funds.available && wallet != null && wallet > 0
        val next = if (fresh) Spend(limit = limit, balance = wallet)
            else copy(balance = wallet?.let { (it - pending).coerceAtLeast(0) },
                confirmedEmpty = !funds.available || (confirmedEmpty && pending != 0L))
        return next.copy(threshold = next.level())
    }
    fun reserve(amount: Long): Spend {
        if (amount <= 0L || amount > left) throw ModelError(ServiceIssue.BUDGET)
        return copy(used = used + amount, balance = balance?.minus(amount), pending = pending + amount)
    }
    fun settle(reserved: Long, actual: Long?): Spend {
        require(reserved in 1..pending && reserved <= used)
        if (actual == null) return copy(threshold = level(), pending = pending - reserved)
        require(actual in 0..MAX_MICRO)
        val result = copy(used = (used - reserved + actual).coerceAtMost(limit), pending = pending - reserved,
            balance = if (confirmedEmpty) 0L else balance?.let { (it + reserved - actual).coerceAtLeast(0) })
        return result.copy(threshold = result.level())
    }
    private fun level() = when {
        left <= 5 * ONE_YUAN -> 5
        left <= 10 * ONE_YUAN -> 10
        else -> 0
    }
    companion object {
        // Worst (peak, uncached) Flash prices. The serialized UTF-8 body bounds
        // text token count conservatively. Allow extra tokens for chat framing.
        fun estimate(bytes: Int, maxTokens: Int) = 2L * (bytes + 512) + 8L * maxTokens
        fun cost(input: Int, output: Int): Long? =
            if (input in 0..1_000_000 && output in 0..16_384) 2L * input + 8L * output else null
    }
}
