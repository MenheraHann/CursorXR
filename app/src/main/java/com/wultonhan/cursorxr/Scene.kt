package com.wultonhan.cursorxr

import kotlin.math.PI
import kotlin.math.abs

/** Right handed stage coordinates in metres. Item positions are bottom centres. */
data class Pt(val x: Float, val y: Float, val z: Float)
enum class Kind { BOX, TRIANGLE, BALL, CYLINDER, HOUSE, CURSOR, VIDEO, VASE, ROCKET, WINDMILL }
data class Item(
    val id: Int, val kind: Kind, val pos: Pt, val size: Float, val color: Int,
    val yaw: Float = 0f, val playing: Boolean = true, val clip: String = "sea",
    val profile:Profile=Profile.CLASSIC, val running:Boolean=false, val lift:Float=0f
)

fun height(item: Item): Float = item.size * when (item.kind) {
    Kind.TRIANGLE -> .65f
    Kind.HOUSE -> 1.45f
    Kind.VASE -> VASE_HEIGHT
    Kind.ROCKET -> 1.74f
    Kind.WINDMILL -> 1.25f
    Kind.VIDEO -> 9f / 16f
    else -> 1f
}

private val names = Kind.entries.associateWith { it.label }
private val colors = mapOf(
    '红' to 0xFF5359, '蓝' to 0x4185FF, '绿' to 0x3ADE9F, '黄' to 0xFFD151,
    '橙' to 0xFF8F46, '紫' to 0xA683FF, '白' to 0xF4F6FF, '青' to 0x40E5EE,
    '粉' to 0xFF86B2, '黑' to 0x252A36, '金' to 0xEFB64D, '灰' to 0xA8B4C4
)
fun Item.shortName() = (colors.entries.firstOrNull { it.value == color }?.let { it.key + "色" } ?: "") + names[kind]
private val aliases = mapOf(
    "太空火箭|运载火箭|rocket" to "火箭","windmill" to "风车",
    "陶瓷瓶|陶瓶|陶罐|vase" to "花瓶",
    "正方体|长方体|立方体|正方形|立方块|方快|方框|方盒子?|盒子|箱子|积木|方块儿|木块|cube|box" to "方块",
    "三角形状|三角型|三角行|三角体|三棱柱|屋顶|房顶|triangle|三角(?!形)" to "三角形",
    "圆球|圆形|球体|小球|皮球|sphere|ball" to "球", "圆柱体|柱子|cylinder" to "圆柱",
    "小房子|小屋子?|屋子|房屋|house" to "房子", "影片|电影|短片|片子|video" to "视频",
    "海滩|沙滩|海浪|海洋|海景|大海|海滨|sea" to "海边", "星空下|宇宙|银河|星星|太空|space" to "星空",
    "他|她|牠" to "它", "这儿|这边|那里|那儿|光标处" to "这里",
    "(?<=[在到放移摆挪])(?:这|那)(?!个|里|块|座|些|只|颗)" to "这里",
    "车销|撤消|撤回" to "撤销", "建造|生成|添加|创健|穿建|create" to "创建",
    "鼠标指针|小箭头|鼠标|指针|箭头|cursor" to "光标", "屏幕" to "视频", "移动一下" to "移动", "移开一点" to "向后移一点"
).mapKeys { it.key.toRegex() }

// A vocative is not a command to spawn a cursor. Keep named references such as 光标右边 intact.
private val address = Regex(
    "^(?:(?:小?光标|(?i:cursor))[，,。！!、：:\\s]*)+(?=$|请|先|再|帮|给|麻烦|我|你|在|到|做|创建|生成|建|加|播放|放|来|画|造|打开|关闭|搜索|停止|暂停|继续|撤销|清空|静音|取消|别|不要|飞|过来|击掌|靠近|回去|启动|发射|写|编|开始|退出|带我)"
)
private val punctuatedAddress = Regex("^(?:小?光标[，,。！!、：:]+\\s*)+")
internal fun withoutAddress(text: String): String = text.trim()
    .replaceFirst(punctuatedAddress, "").replaceFirst(address, "")

internal fun canonicalCommand(text: String): String {
    var line = withoutAddress(text).lowercase().replace(Regex("[\\s？?~～]"), "").trim('，', ',', '。', '！', '!')
    for ((pattern, replacement) in aliases) line = pattern.replace(line, replacement)
    return line.removePrefix("请帮我").removePrefix("帮我").removePrefix("请")
}
private val colorToken = "[${colors.keys.joinToString("")}]"
private val kindToken = names.values.joinToString("|")
private val relation = Regex(
    "((?:${colorToken}色?的?)?(?:$kindToken|它|这个|那个|选中的物体))的?" +
        "(?:正)?(左|右|上|下|前|后)(?:边|面|侧|方|头)?|(?:在|到)?(旁边|顶上)"
)
private val shapes = Regex(kindToken)
private val direction = Regex("左|右|上|下|前|后")
private val make = Regex("造|加|画|做|捏|设计|放(?!大|小|到|在)|来|摆|建|搭(?=一?[个座]?小?(?:房子|风车|火箭))|给我|弄|复制")
private val change = Regex("变成|换成|改成|变为|改为|换为|变个")
internal const val SPOKEN_AGAIN =
    "再(?=帮|给|创|来|在|放|加|把|画|做|造|建|弄|摆|添|往|向|变|改|旋|播|移|缩|打|关|复|选|搜|删|清|撤)"
private val separate = Regex("[，,。！!；;、]+|并且|还有|然后|接着|(?<![边侧方面头上顶里这那儿])$SPOKEN_AGAIN")
internal val negatives = Regex("取消|别|无需|先不|请勿|算了|不(?:要|能|许|用|想|需要|准|播放|对|做|放|加|删|清空|再|创|建|给|移|改)")
private val removeVerb = Regex("删除|删掉|移除|去掉|拿掉|删了")
private val removable = Regex("(?:把|请|给我|帮我|掉|了|它|一个|这个|那个|选中|当前|物体|对象|最后|刚刚|刚才|的|色|$colorToken|$kindToken)*")
private val relativeHere = Regex("^(?:在|到)?(?:正)?(左|右|上|下|前|后)(边|面|侧|方|头)")
private val ordinal = Regex("第([一二三四五六七八九十两0-9]+)(?:个|座|只)")
private fun number(text: String): Float? {
    if (text == "半") return .5f
    text.toFloatOrNull()?.let { return it.takeIf { n -> n.isFinite() } }
    val chinese = text.replace('两', '二')
    if (!chinese.matches(Regex("(?:[一二三四五六七八九]百)?零?(?:[一二三四五六七八九]?十)?[一二三四五六七八九]?"))) return null
    var value = 0
    var digit = 0
    for (c in chinese) when (c) {
        '百', '十' -> {
            value += digit.coerceAtLeast(1) * if (c == '百') 100 else 10
            digit = 0
        }
        else -> digit = "零一二三四五六七八九".indexOf(c)
    }
    return (value + digit).toFloat()
}
private val amount = Regex("([零一二三四五六七八九十百半两0-9.]+)(厘米|公分|米|倍|度)")
private fun Pt.safe(): Pt? =
    if (x.isFinite() && y.isFinite() && z.isFinite())
        Pt(x.coerceIn(-12f, 12f), y.coerceIn(-3f, 6f), z.coerceIn(-12f, 12f)) else null

/** Main-thread model. Items are immutable so a render pass can diff against the previous list. */
class Scene {
    internal class UndoGroup
    private var lastGroup: UndoGroup? = null
    private data class Frame(val items: List<Item> = emptyList(), val selected: Int? = null)
    private var current = Frame()
    private val history = ArrayDeque<Frame>()
    private var nextId = 1
    val items get() = current.items
    val selected get() = current.selected
    val canUndo get() = history.isNotEmpty()

    /** Keep initial content and selection, but make this point the first undo boundary. */
    fun sealInitial() { history.clear(); lastGroup = null }

    fun select(id: Int?): Boolean {
        if (id != null && items.none { it.id == id }) return false
        current = current.copy(selected = id)
        return true
    }

    private fun save(frame: Frame, group: UndoGroup? = null) {
        if (group != null && group === lastGroup) return
        lastGroup = group
        if (history.size >= 48) history.removeFirst()
        history.addLast(frame)
    }

    /** Remember the first displacement in a drag, then pass false until release. */
    fun move(id: Int, pt: Pt, remember: Boolean = true): Boolean {
        val old = items.find { it.id == id } ?: return false
        val point = pt.safe() ?: return false
        if (remember && old.pos != point) save(current)
        replace(old.copy(pos = point))
        return true
    }

    private fun replace(item: Item) {
        current = Frame(items.map { if (it.id == item.id) item else it }, item.id)
    }

    /** All samples of a single stroke share one undo boundary. Ignore stale pointer events. */
    internal fun sculpt(id:Int, profile:Profile, group:UndoGroup):Boolean {
        val old=items.find { it.id==id && it.id==selected && it.kind==Kind.VASE } ?:return false
        if(old.profile==profile)return false
        save(current,group)
        replace(old.copy(profile=profile))
        return true
    }

    private fun remove(item: Item): String {
        val rest = items - item
        current = Frame(rest, if (selected == item.id) rest.lastOrNull()?.id else selected)
        return if (item.kind == Kind.VIDEO) "已关闭视频" else "已删除${names[item.kind]}"
    }

    /** A compound utterance is a single edit. Roll the whole edit back on a failed clause. */
    fun execute(text:String,at:Pt) = execute(text,Aim(at))

    internal fun execute(text: String, aim:Aim): String {
        val at=aim.point
        if (text.isBlank() || text.length > 200 || at.safe() == null) return "未收到有效指令"
        var line = canonicalCommand(text)
        if (line.isBlank() || line == "光标") return "未收到指令"
        if (negatives.containsMatchIn(line)) return "未执行，保留原状"
        line = line.removePrefix("停，").removePrefix("停,")
        if (line == "接着播放") line = "继续播放"
        if (line.matches(Regex("(?:撤销|回退|退回|返回|撤掉|还原|回到)(?:刚才|刚刚|最后|上|那|这|的|一|步|操作|个|次|吧)*|上一步(?:操作)?|undo"))) {
            current = history.removeLastOrNull() ?: return "未找到可撤销的操作"
            lastGroup = null
            return "已撤销"
        }
        val clauses = line.split(separate).filter { it.isNotBlank() }
        return executeSteps(clauses.map { Step(it) }, aim)
    }

    /** Keep ID selection and every edit under one rollback and undo boundary. */
    internal fun executeSteps(steps:List<Step>, aim:Aim, group:UndoGroup?=null):String {
        if (steps.size !in 1..6 || aim.point.safe() == null) return "未识别，请分几次说"
        val before = current
        val replies = mutableListOf<String>()
        for ((clause, id, profile) in steps) {
            var reply = if (id != null && !select(id)) "未找到指定物体"
                else applyCommand(clause, aim)
            if (profile != null && !reply.startsWith("未")) {
                val item=items.firstOrNull { it.id==selected && it.kind==Kind.VASE }
                if(item==null)reply="未选中花瓶"
                else {
                    replace(item.copy(profile=profile))
                    reply=if(clause=="选择它") "已更新花瓶轮廓" else reply
                }
            }
            if (reply.startsWith("未")) {
                current = before
                return reply
            }
            replies.add(reply)
        }
        if (items != before.items) save(before,group)
        return replies.joinToString("，")
    }

    // Prefer an explicit noun over the current selection. Never silently edit a different item.
    private fun target(ref: String): Item? {
        val kind = kindOf(ref)
        val color = colorOf(ref)
        val order = ordinal.find(ref)
        if (kind == null && color == null && order == null) return items.find { it.id == selected }
        val candidates = items.filter { item ->
            (kind == null || item.kind == kind) && (color == null || item.color == color)
        }
        if (order != null) return candidates.getOrNull((number(order.groupValues[1])?.toInt() ?: 0) - 1)
        if ("最后" in ref || "刚才" in ref) return candidates.lastOrNull()
        return candidates.find { it.id == selected } ?: candidates.lastOrNull()
    }

    private fun kindOf(text: String) = names.entries.firstOrNull { text.contains(it.value) }?.key
    private fun colorOf(text: String) = text.reversed().firstNotNullOfOrNull { colors[it] }

    private fun applyCommand(raw:String, aim:Aim):String {
        val at=aim.point
        val s = withoutAddress(raw.removePrefix("再")).trimEnd('吧', '啊', '呀', '。')
        if (s.isBlank() || s == "光标") return "未收到指令"
        if (s.matches(Regex("(?:把)?(?:场景|所有|全部|物体|东西|画面|都|的)*(?:清空|全部删除|全部删掉|重置场景|清除所有)(?:场景|所有|全部|物体|东西|画面|的)*|clear"))) {
            if (items.isEmpty()) return "未找到可清空的物体"
            current = Frame()
            return "已清空，可撤销"
        }
        if (s.contains("放大衣") || s.contains("缩小衣")) return "未听清倍率，请说放大或缩小"
        mechanism(s)?.let { command ->
            val matching=items.filter{it.kind==command.kind}
            val picked=items.firstOrNull { it.id==selected }
            if(command.kind!=null && directed(s) && picked?.kind!=command.kind)
                return "未指向${command.kind.label}，请对准目标"
            val item=when {
                command.kind==null || picked?.kind==command.kind -> picked
                matching.size==1 -> matching.single()
                matching.size>1 -> return "未确定目标，请先点选一个${command.kind.label}"
                else -> null
            } ?:return "未找到${command.kind?.label?:"可互动的物体"}"
            val next=item.switched(command.on) ?:return "未支持这个动作"
            replace(next)
            return when(item.kind) {
                Kind.ROCKET->if(next.running) "火箭升空" else "火箭着陆"
                Kind.WINDMILL->if(next.running) "风车已启动" else "风车已停下"
                else->if(next.running) "正在旋转展示" else "已停止展示"
            }
        }
        sculpture(s)?.let { edit ->
            val item=items.firstOrNull {it.id==selected && it.kind==Kind.VASE}
                ?:items.singleOrNull {it.kind==Kind.VASE && !directed(s)} ?:return "未选中花瓶"
            val profile=item.profile.edit(edit.index,item.profile.values()[edit.index]+edit.amount)
            if(profile==item.profile)return "未改变，轮廓已到边界"
            replace(item.copy(profile=profile))
            return "已调整花瓶轮廓"
        }
        val video = items.find { it.kind == Kind.VIDEO }
        if (s.matches(Regex("(?:把)?(?:这个|那个|当前|正在|的|视频|海边|星空|播放|屏幕)*(?:关闭|关掉|关了|关上|收起)(?:视频|海边|星空|播放|屏幕)*"))) {
            return video?.let(::remove) ?: "未找到视频"
        }
        if (s.contains("暂停") || s == "停" || s.contains("停止") || s == "停下" || s == "停一下") {
            if (video == null) return if (s in setOf("停","停下","停一下","停止")) "已停下" else "未找到视频"
            replace(video.copy(playing = false))
            return "已暂停"
        }
        if (s.matches(Regex("(?:继续|恢复|接着)(?:播放|视频|放|播|看)*|播放|播放视频|开始播放")) && (video != null || !s.startsWith("播放"))) {
            if (video == null) return "未找到视频"
            replace(video.copy(playing = true))
            return "继续播放"
        }

        val rel = relation.find(s)
        val implicit = if (rel == null && selected != null && make.containsMatchIn(s)) relativeHere.find(s) else null
        val anchor = rel?.let {
            target(it.groupValues[1]) ?: return "未找到参照物，请先选中"
        } ?: implicit?.let { target("") }
        val dir = rel?.let { it.groupValues[2].ifEmpty { if (it.groupValues[3] == "旁边") "右" else "上" } }
            ?: implicit?.groupValues?.get(1)
        val words = (rel ?: implicit)?.let { s.removeRange(it.range) } ?: s
        val nouns = shapes.findAll(words).toList()
        val transform = change.find(words)
        val subject = when {
            transform != null -> words.substring(0, transform.range.first)
            words.contains("改") -> words.substringBefore("改")
            words.contains("变") -> words.substringBefore("变")
            words.contains("换") -> words.substringBefore("换")
            else -> words
        }
        val obj = target(if (shapes.containsMatchIn(subject) || ordinal.containsMatchIn(subject)) subject else "")
        val tint = colorOf(if (transform != null) words.substring(transform.range.last + 1) else words)
        val kind = nouns.lastOrNull()?.let { kindOf(it.value) }
        val distance = amount.find(words)
        val value = distance?.let { number(it.groupValues[1]) ?: return "未听清数值" }
        val units = distance?.groupValues?.get(2)

        if (s.startsWith("选") || s.startsWith("切换到")) {
            val chosen = target(words) ?: return "未找到指定物体"
            select(chosen.id)
            return "已选中${names[chosen.kind]}"
        }
        if (removeVerb.containsMatchIn(words)) {
            if (s.contains("全部") || s.contains("所有")) return "未执行，要移除全部请说清空"
            val ref = words.replace(removeVerb, "")
            if (rel != null || nouns.size > 1 || !removable.matches(ref.replace(ordinal, ""))) {
                return "未听清要删除哪个物体"
            }
            return target(ref)?.let(::remove) ?: "未找到要删除的物体"
        }

        val clip = when {
            "星空" in words -> "space"
            "海边" in words -> "sea"
            else -> null
        }
        val play = clip != null || words == "播放" || (kind == Kind.VIDEO &&
            (words == "视频" || Regex("播放|找|打开|放(?!大|小|到|在)").containsMatchIn(words)))
        if (play) {
            if (clip == null && !words.matches(Regex("(?:帮我|给我|找|来|个|段|一|一下|下|打开|开始|播放|看|视频|放|出|在|把|这里|这个|的)*"))) {
                return "未找到，试试海边或星空"
            }
            val film = clip ?: video?.clip ?: "sea"
            val width = video?.size ?: .78f
            val point = when {
                anchor != null -> beside(anchor, dir!!, width, Kind.VIDEO,aim.view)
                aim.wall!=null || aim.input!="default" -> aim.place(width,width*9/16,true).safe()!!
                video != null && "这里" !in words -> video.pos
                aim.view!=null -> aim.view.offset(at,0f,-.18f).copy(y=at.y+.385f).safe()!!
                else -> Pt(at.x.coerceIn(-.5f, .5f), at.y + .385f, at.z - .18f).safe()!!
            }
            val turn=when{
                anchor!=null && aim.view!=null -> Aim(point,viewer=aim.view.origin).yaw
                aim.input!="default" || aim.wall!=null->aim.yaw
                video!=null->video.yaw
                aim.view!=null -> Aim(point,viewer=aim.view.origin).yaw
                else->0f
            }
            val screen = Item(video?.id ?: nextId++, Kind.VIDEO, point, width, 0xFFFFFF, yaw=turn, clip=film)
            if (!put(screen)) return "未添加，场景已满"
            return if (film == "space") "正在播放星空" else "正在播放海边"
        }

        if (transform != null && shapes.containsMatchIn(words.substring(transform.range.last + 1))) {
            if (obj == null) return "未找到要变换的物体"
            if (obj.kind == Kind.VIDEO || kind == Kind.VIDEO || kind == null) return "未支持这种变换"
            // A roof resting exactly on a cube can be turned into one movable house.
            val base = if (kind == Kind.HOUSE && obj.kind == Kind.TRIANGLE)
                items.find { it.kind == Kind.BOX && onTop(obj, it) } else null
            val body = base ?: obj
            if (base != null) current = Frame(items - obj, base.id)
            replace(if(body.kind==kind) body.copy(color=tint?:body.color) else body.copy(
                kind=kind,color=tint?:body.color,profile=Profile.CLASSIC,running=false,lift=0f))
            return "已变成${names[kind]}"
        }

        val resize = Regex("放大|缩小|变大|变小|加大|减小|大一点|小一点|大一圈|小一圈|扩大|放小").containsMatchIn(words)
        val rotate = Regex("旋转|转动|转一|转个|转向|转[零一二三四五六七八九十百0-9]|左转|右转").containsMatchIn(words)
        val recolor = tint != null && (Regex("改|变|换|涂|染|刷|设为").containsMatchIn(words) || (kind == null && words.length <= 3))
        val relocate = Regex("移|挪|推|拉|搬|往|向|靠|放到|摆到|把.*放在|把.*放这里").containsMatchIn(words)
        val copy = "复制" in words || words == "来一个" || words == "来个"
        val create = kind != null && !resize && !rotate && !recolor && !relocate &&
            (make.containsMatchIn(words) || words.matches(Regex("(?:这里|在|上|下|左|右|边|侧|面|小|大|一|只|个|座|枚|架|艘|的|色|$colorToken|$kindToken)+")))

        if (create || copy) {
            val type = if (copy) obj?.kind ?: return "未选中要复制的物体" else kind!!
            if (type == Kind.VIDEO) return "未添加，请说播放海边或星空"
            if (nouns.size > 1) return "未执行，请分开描述物体"
            val width = when {
                copy -> obj!!.size
                units in listOf("米", "厘米", "公分") -> ((value ?: .18f) / if (units == "米") 1f else 100f).coerceIn(.07f, .42f)
                type == Kind.TRIANGLE && anchor?.kind == Kind.BOX && dir == "上" -> anchor.size * 1.12f
                type == Kind.HOUSE -> .24f
                type == Kind.VASE -> .29f
                type == Kind.WINDMILL -> .32f
                type == Kind.ROCKET -> .235f
                else -> .18f
            }
            val point = when {
                anchor != null -> beside(anchor, dir!!, width, type,aim.view)
                copy && aim.input=="studio" -> freePoint(aim.point,width,aim.view) ?:return "未找到空位"
                copy -> beside(obj!!, "右", width, type,aim.view)
                else -> freePoint(aim.place(width,height(Item(0,type,at,width,0))), width,aim.view) ?: return "未找到空位，请挪开其他物体"
            }
            val color = tint ?: if (copy) obj!!.color else when (type) {
                Kind.BOX -> 0xFF705A
                Kind.TRIANGLE -> 0x4185FF
                Kind.BALL -> 0xFFD151
                Kind.CYLINDER -> 0x3ADE9F
                Kind.CURSOR -> 0xF4F6FF
                Kind.VASE -> 0x40E5EE
                Kind.ROCKET -> 0xFF5359
                Kind.WINDMILL -> 0x4185FF
                else -> 0xFFCB8F
            }
            val orientation = when {
                anchor!=null && (dir=="上" || dir=="下") -> anchor.yaw
                copy -> obj!!.yaw
                aim.wall!=null || aim.input!="default" -> aim.yaw
                else -> aim.view?.yaw ?: 0f
            }
            val profile=if(copy)obj!!.profile else when {
                type!=Kind.VASE -> Profile.CLASSIC
                "细口" in words || "长颈" in words -> Profile.FLASK
                "大口" in words || "喇叭" in words || "敞口" in words -> Profile.TRUMPET
                "直筒" in words || "圆罐" in words -> Profile.JAR
                else -> Profile.CLASSIC
            }
            if (!put(Item(nextId++,type,point,width,color,orientation,profile=profile))) return "未添加，场景已满"
            return "已创建${names[type]}"
        }
        if (obj == null) return "未选中物体"
        if (resize) {
            val shrinking = "小" in words
            val factor = when {
                "一半" in words || "半倍" in words -> if (shrinking) .5f else 1.5f
                units == "倍" && value != null && value > 0 -> when {
                    shrinking -> if (value <= 1f) .5f else 1f / value
                    value == 1f -> 2f
                    else -> value
                }
                else -> if (shrinking) .8f else 1.25f
            }
            val width = if (obj.kind == Kind.VIDEO) (obj.size * factor).coerceIn(.25f, 1.35f)
                else (obj.size * factor).coerceIn(.07f, .48f)
            if (width == obj.size) return "未改变，已达尺寸限制"
            replace(obj.copy(size = width))
            return if (width > obj.size) "已放大" else "已缩小"
        }
        if (rotate) {
            val degrees = if (units == "度") (value ?: 45f) else 45f
            if (degrees !in 0f..360f) return "未执行，请说 0 至 360 度"
            val sign = if (words.contains("右") || ("顺时针" in words && "逆" !in words)) -1 else 1
            replace(obj.copy(yaw = obj.yaw + sign * degrees * PI.toFloat() / 180f))
            return "已旋转"
        }
        if (recolor) {
            if (obj.kind == Kind.VIDEO) return "未支持视频改色"
            replace(obj.copy(color = tint))
            return "已改色"
        }
        if (relocate || anchor != null || words.matches(Regex("[左右上下前后](?:移|边|面|一点|一小点|一些)?"))) {
            val dest = when {
                anchor != null && anchor.id != obj.id -> beside(anchor, dir!!, obj.size, obj.kind,aim.view)
                "这里" in words -> aim.place(obj.size,height(obj),obj.kind==Kind.VIDEO && (aim.input!="default" || aim.wall!=null))
                else -> {
                    val side = dir ?: direction.find(words)?.value ?: when {
                        "近" in words -> "前"
                        "远" in words -> "后"
                        else -> return "未听清方向"
                    }
                    val step = when (units) {
                        "厘米", "公分" -> value!! / 100f
                        "米" -> value!!
                        else -> if ("一点" in words) .06f else .14f
                    }
                    shift(obj.pos, side, step,aim.view)
                }
            }
            if (obj.pos == dest.safe()) return "未移动，已在目标位置"
            if (!move(obj.id, dest, false)) return "未找到落点"
            if("这里" in words && (aim.wall!=null || obj.kind==Kind.VIDEO && aim.input!="default"))
                replace(obj.copy(pos=dest.safe()!!,yaw=aim.yaw))
            return "已移动${names[obj.kind]}"
        }
        return "未识别，请换个说法"
    }

    private fun put(item: Item): Boolean {
        if (items.any { it.id == item.id }) replace(item)
        else if (items.size >= 20) return false
        else current = Frame(items + item, item.id)
        return true
    }

    private fun onTop(roof: Item, base: Item) =
        abs(roof.pos.x - base.pos.x) < .01f && abs(roof.pos.z - base.pos.z) < .01f &&
            abs(roof.pos.y - base.pos.y - height(base)) < .01f

    private fun freePoint(at: Pt, width: Float, view:ViewAxes?): Pt? {
        val p = at.safe()!!
        fun available(q: Pt) = items.none {
            abs(it.pos.x - q.x) < (it.size + width) * .49f &&
                abs(it.pos.y - q.y) < .05f && abs(it.pos.z - q.z) < (it.size + width) * .45f
        }
        if (available(p)) return p
        // Search the first row before moving back. A raised/lowered pointer is free in
        // space. Keep its depth and height when there is room on either side.
        val step = width + .025f
        val xLimit=12f
        val minZ=-12f
        val maxZ=12f
        for (row in listOf(0, -1, 1, -2, 2, -3, 3)) {
            for (column in listOf(0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6)) {
                val offset=view?.offset(p,column*step,row*step) ?: p.copy(x=p.x+column*step,z=p.z+row*step)
                val q = offset.copy(
                    x = offset.x.coerceIn(-xLimit, xLimit),
                    z = offset.z.coerceIn(minZ, maxZ)
                )
                if (available(q)) return q
            }
        }
        return null
    }

    private fun beside(ref: Item, dir: String, width: Float, kind: Kind, view:ViewAxes?): Pt {
        val d = when (dir) {
            "上" -> height(ref)
            "下" -> height(Item(0, kind, ref.pos, width, 0))
            else -> (ref.size + width) / 2 + .06f
        }
        return shift(ref.pos, dir, d,view).safe()!!
    }

    private fun shift(p: Pt, dir: String, amount: Float,view:ViewAxes?) = when (dir) {
        "左" -> view?.offset(p,-amount,0f) ?: p.copy(x = p.x - amount)
        "右" -> view?.offset(p,amount,0f) ?: p.copy(x = p.x + amount)
        "上" -> p.copy(y = p.y + amount)
        "下" -> p.copy(y = p.y - amount)
        "前" -> view?.offset(p,0f,amount) ?: p.copy(z = p.z + amount)
        else -> view?.offset(p,0f,-amount) ?: p.copy(z = p.z - amount)
    }
}
