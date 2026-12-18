package com.wultonhan.cursorxr

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

internal val stageOrigin=Pt(0f,0f,0f)
internal fun ptDistance(a:Pt,b:Pt):Float {
    val x=b.x-a.x;val y=b.y-a.y;val z=b.z-a.z
    return sqrt(x*x+y*y+z*z)
}
internal fun ahead(look:LookPose?,distance:Float=1.25f,dy:Float=-.11f):Pt {
    val o=look?.origin ?: stageOrigin
    val d=look?.direction ?: Pt(0f,0f,-1f)
    return Pt(o.x+d.x*distance,o.y+d.y*distance+dy,o.z+d.z*distance)
}

internal class Perception(val room:RoomSense) {
    var look:LookPose?=null
    var hands:List<HandSample> = emptyList()
    val viewer get()=look?.origin ?: stageOrigin
    fun clear(){look=null;hands=emptyList()}
    fun ray(ray:FingerRay,items:List<Item>,pages:List<Page>) =
        resolveAim(ray.origin,ray.direction,items,pages,room,viewer,"hand")
    fun gaze(items:List<Item>,pages:List<Page>):Aim? {
        val g=look?:return null
        return resolveAim(g.origin,g.direction,items,pages,room,g.origin,if(g.eyes)"eye" else "head")
    }

    fun handReport():String {
        if(hands.isEmpty())return "未追踪到手，请让手进入视野"
        return hands.joinToString("  "){
            val name=if(it.side=="left")"左" else "右"
            val contact=it.tip ?:it.palm ?:it.middle ?:return@joinToString name+"手未定位"
            name+"手"+(ptDistance(contact,viewer)*100).roundToInt()+"厘米"+if(it.pointing)" · 指向" else ""
        }
    }
    fun describe(aim:Aim?,items:List<Item>):String {
        if(aim==null)return "没有有效指向"
        val source=when(aim.input){"eye"->"眼动";"head"->"头向";"hand"->"手指";else->"空间"}
        val label=items.firstOrNull{it.id==aim.hit}?.shortName() ?: aim.target
        if(label=="空中")return "$source · 未命中表面"
        return "$source · $label · 距离约 "+(ptDistance(aim.point,aim.viewer)*100).roundToInt()+" 厘米"
    }
    fun summary(aim:Aim):JSONObject{
        fun vector(p:Pt)=JSONArray(listOf(p.x,p.y,p.z).map{(it*100).roundToInt()/100.0})
        val sample=look?.let{g->JSONObject().put("source",if(g.eyes)"eye" else "head")
            .put("origin",vector(g.origin)).put("direction",vector(g.direction))}
        val fingers=JSONArray()
        hands.take(2).forEach{ h->h.tip?.let{ tip->fingers.put(JSONObject().put("side",h.side)
            .put("tip",vector(tip)).put("pointing",h.pointing))} }
        return JSONObject().put("surfaces",room.summary()).put("input",aim.input)
            .put("target",aim.target).put("hands",fingers).put("look",sample?:JSONObject.NULL)
    }
}
