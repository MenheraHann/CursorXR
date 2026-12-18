package com.wultonhan.cursorxr

import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import kotlin.math.roundToInt

internal data class Receipt(val ok: Boolean, val detail: String, val ids: List<Int> = emptyList(),
                            val retryable: Boolean = false) {
    fun json() = JsonObject().apply {
        addProperty("ok",ok)
        if (retryable) addProperty("retryable", true)
        addProperty("detail",detail.take(140))
        add("ids",JsonArray().apply { ids.take(20).forEach { add(it) } })
    }
}

/** A rolling, in-memory conversation. Keep object identities rather than replaying their old poses. */
internal class Memory {
    private class Turn(val time: Long, val text: String, val outcome: Receipt)
    private val turns = ArrayDeque<Turn>()
    fun clear() = turns.clear()
    fun remember(now: Long, text: String, result: Receipt) {
        if (turns.size == 6) turns.removeFirst()
        turns.addLast(Turn(now, text.take(160), result))
    }
    fun recent(now: Long): JsonArray {
        while (turns.isNotEmpty() && now - turns.first().time !in 0..1_800_000) turns.removeFirst()
        return JsonArray().apply {
            turns.forEach { turn ->
                add(turn.outcome.json().apply { addProperty("text", turn.text) })
            }
        }
    }
}

internal class Task(val text: String, val aim: Aim, val pageAim: Aim) {
    private var calls = 0
    private var steps = 0
    private val done = JsonArray()
    private val acted = mutableSetOf<Batch>()
    val canContinue get() = calls < 3 && steps < 6
    fun next(scene: JsonObject, history: JsonArray): JsonObject {
        require(text.isNotBlank() && text.length <= 200 && canContinue)
        calls++
        return JsonObject().apply {
            addProperty("text", text)
            add("scene", scene)
            add("history", history)
            add("done", done.deepCopy())
            addProperty("remaining", 6 - steps)
        }
    }
    /** A repeated reply after a continuation must not spawn a second object. */
    fun accept(batch: Batch): Boolean {
        val signature = batch.copy(more = false)
        if (steps + batch.count > 6 || !acted.add(signature)) return false
        steps += batch.count
        return true
    }
    fun record(batch: Batch, result: Receipt) {
        done.add(result.json().apply {
            addProperty("action", if(batch.melody!=null)"写入音乐盒" else batch.actions.joinToString("，") { step ->
                (step.id?.let { "#$it " } ?: "") + (if(step.profile!=null && step.command=="选择它") "调整花瓶轮廓" else step.command)
            }.take(160))
        })
    }
}

internal fun spatialSnapshot(aim: Aim, scene: Scene, pageCount: Int,
                             filmState: String, pageState: String, melody:Melody?=null): JsonObject {
    fun coord(n: Float) = (n * 1000).roundToInt() / 1000.0
    fun vector(point: Pt) = JsonArray().apply {
        val p=aim.view?.local(point) ?: point
        add(coord(p.x)); add(coord(p.y)); add(coord(p.z))
    }
    return JsonObject().apply {
        add("aim", vector(aim.point))
        addProperty("hit", aim.hit?.takeIf { id -> scene.items.any { it.id == id } } as Number?)
        addProperty("selected", scene.selected as Number?)
        addProperty("pages", pageCount)
        if(melody!=null)add("melody",JsonObject().apply{
            add("notes",JsonArray().apply{melody.notes.forEach{add(it)}})
            addProperty("bpm",melody.bpm)
        })
        if (pageCount != 0) addProperty("pageState",pageState)
        add("items",JsonArray().apply {
            scene.items.forEach { item ->
                add(JsonObject().apply {
                    addProperty("id",item.id)
                    addProperty("name", item.shortName())
                    add("p",vector(item.pos))
                    addProperty("s",coord(item.size))
                    addProperty("yaw",coord(item.yaw-(aim.view?.yaw ?: 0f)))
                    if(item.kind.interactive)addProperty("running",item.running)
                    if(item.kind==Kind.VASE)add("profile",JsonArray().apply{ item.profile.values().forEach{add(it)} })
                    if (item.kind == Kind.VIDEO) {
                        addProperty("state",filmState)
                        addProperty("clip",if (item.clip == "space") "星空" else "海边")
                    }
                })
            }
        })
    }
}
