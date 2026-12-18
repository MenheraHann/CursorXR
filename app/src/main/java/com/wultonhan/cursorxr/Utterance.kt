package com.wultonhan.cursorxr

/**
 * One recognition window. Each input is the *whole* current hypothesis, not a delta.
 * A recognizer can revise earlier characters, so align submitted clauses by meaning
 * rather than character offsets. Repeated identical commands at different positions
 * are intentional. reset() starts a new recording.
 */
internal class Utterance {
    private val submitted = mutableListOf<String>()
    private var finished = false

    fun reset() {
        submitted.clear()
        finished = false
    }

    fun feed(text: String, final: Boolean, modelFirst: Boolean = false): List<String> {
        if (finished) return emptyList()
        finished = final
        val line = withoutAddress(text)
        if (line.isBlank() || line.length > 200) return emptyList()
        // The model needs the whole utterance, including a correction at its end.
        // Never apply a local prefix and then ask the planner to repeat it.
        if (modelFirst) return if (final) listOf(line) else emptyList()
        val result = mutableListOf<String>()
        var first = 0
        var index = 0
        val hold = negatives.containsMatchIn(line)
        for (marker in next.findAll(line)) {
            val clause = trimClause(line.substring(first, marker.range.first))
            if (clause.isEmpty()) {
                // Adjacent transitions, for example “然后再帮我…”.
                if (first != 0) first = marker.range.last + 1
                continue
            }
            val key = signature(clause)
            // “在它上面再放个球” keeps its whole location phrase. In contrast,
            // “把它移到左边再放个球” has already completed a move.
            if (marker.value == "再" && siteOnly.matches(key)) continue
            if (index < submitted.size) {
                // An incompatible revision may have removed a transition. Replaying
                // a prefix or guessing which object the suffix refers to is unsafe.
                if (submitted[index] != key) return result
            } else {
                if (hold || index >= 5 || !early.matches(key)) break
                submitted.add(key)
                result.add(clause)
            }
            first = marker.range.last + 1
            index++
        }
        if (final && index == submitted.size) {
            // Keep unclassified text intact for the caller's media, system and web handlers.
            val rest = if (first == 0) line else trimClause(line.substring(first))
            if (rest.isNotBlank() && !emptyTail.matches(rest)) result.add(rest)
        }
        return result
    }

    private fun trimClause(text: String): String = withoutAddress(
        text.trim { it.isWhitespace() || it in "，,。！!；;、" }
    )

    private fun signature(text: String): String = canonicalCommand(text)
        .replace(createVerb, "建")
        .replace(fillers, "")
        .trimEnd('吧', '啊', '呀')

    companion object {
        private val next = Regex("然后|接着|$SPOKEN_AGAIN")
        private val emptyTail = Regex("(?:小?光标|然后|接着|再|帮我|请|给我|在这|在那|在这里|在那儿)[，,。！!；;、]*")
        private val fillers = Regex("麻烦你|请|先|帮我|再|一?[个座颗只]|一块|色|的|一下")
        private val createVerb = Regex("(?:创建|放置|放上|放(?!大|小|到|在)|新建|建|做|加上|加|来|画|造|弄|摆|给我)+")

        // Only full, unambiguous local operations may execute before the final hypothesis.
        // In particular, mentions of a shape in a search query are not commands.
        private const val COLOR = "[红蓝绿黄橙紫白青粉黑金灰]"
        private const val THING = "(?:$COLOR)?(?:小)?(?:方块|球|圆柱|房子|三角形|光标|花瓶|火箭|风车)"
        private const val REF = "(?:它|这|那|$THING)"
        private const val DIR = "[左右前后上下]"
        private const val SITE = "(?:在?(?:这里|(?:$REF)?$DIR(?:边|面|方|侧)))"
        private val siteOnly = Regex(SITE)
        private const val NUM = "[零一二三四五六七八九十百半两0-9]{1,5}"
        private const val LENGTH = "$NUM(?:厘米|公分|米)"
        private val early = Regex(
            "(?:$SITE)?建$THING(?:$LENGTH)?(?:在这里)?|" +
                "(?:把)?(?:$REF)?(?:" +
                "(?:改成|变成|换成|改为|变为|涂成)$COLOR|" +
                "(?:放大|缩小)(?:一点|一半|${NUM}倍)?|" +
                "(?:往|向)?[左右]?旋转(?:${NUM}度)?|" +
                "(?:往|向)?$DIR(?:移|移动|挪)(?:一点|$LENGTH)?|" +
                "(?:移到|移动到)(?:这里|$DIR(?:边|面))|" +
                "(?:往|向)$DIR(?:一点|$LENGTH))"
        )
    }
}
