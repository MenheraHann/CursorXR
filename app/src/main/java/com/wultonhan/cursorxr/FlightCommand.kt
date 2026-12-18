package com.wultonhan.cursorxr

/** Persistent cruise preference plus independent one-shot requests for the render loop. */
internal class FlightCommands {
    var cruising = true
        private set
    var lapRequest = 0
        private set
    var holdRequest = 0
        private set

    fun handle(text: String): Boolean {
        val command = withoutAddress(text).replace(punctuation, "")
            .replaceFirst(prefix, "").trimEnd('吧', '啊', '呀', '啦')
        // Match the entire request. Object rotations, searches and media controls go to Desk.
        when {
            // The Mandarin decoder sometimes hears the standalone “飞一圈” as “黑一圈”.
            // Keep all explicit colour requests in the regular scene parser.
            lap.matches(command) || command=="黑一圈" -> lapRequest++
            cruise.matches(command) -> cruising = true
            hold.matches(command) -> {
                cruising = false
                holdRequest++ // Can also interrupt a lap started while hovering.
            }
            else -> return false
        }
        return true
    }

    private companion object {
        val punctuation = Regex("[，。！、,!:：\\s]")
        val prefix = Regex("^(?:小?光标|cursor)?(?:麻烦|请)?你?(?:帮我|给我)?先?", RegexOption.IGNORE_CASE)
        val lap = Regex("再?(?:(?:去|来)?[飞非转绕兜](?:[一1]个?|个)|来[一1])[圈拳]儿?")
        const val CRUISE = "(?:自动)?[巡寻][航杭](?:模式)?"
        val cruise = Regex("(?:开始|开启|打开|启动|继续|恢复|重新开始)?$CRUISE|(?:开始|继续|恢复)飞行")
        val hold = Regex(
            "(?:停止|暂停|关闭|关掉|取消)(?:$CRUISE|飞行)|(?:原地)?[悬旋]停(?:一下)?|停在原地|" +
                "(?:别|不要)再?(?:飞|$CRUISE)了?"
        )
    }
}
