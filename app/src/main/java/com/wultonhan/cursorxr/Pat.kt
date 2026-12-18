package com.wultonhan.cursorxr

import kotlin.math.*

private fun Pt.valid() = x.isFinite() && y.isFinite() && z.isFinite()
private operator fun Pt.minus(p:Pt)=Pt(x-p.x,y-p.y,z-p.z)
private fun Pt.dot(p:Pt)=x*p.x+y*p.y+z*p.z
private fun Pt.unit():Pt { val n=sqrt(dot(this)).coerceAtLeast(.00001f);return Pt(x/n,y/n,z/n) }
internal data class Pat(val at:Long,val direction:Pt,val strength:Float,val pitch:Int,val physical:Boolean)

/** Track contact with the actual rendered arrow, independently of speech or target selection.
 * Samples are transient. A hit needs directed hand motion into the contact volume. Swept
 * tests between samples catch a fast pass even if neither endpoint is inside the volume. */
internal class PatSensor {
    private var previous:List<HandSample> = emptyList()
    private var before=0L
    private var lastCenter:Pt?=null
    private var centerAt=0L
    private var outside=true
    private var sequence=0
    var center:Pt?=null
        private set
    var last:Pat?=null
        private set
    var total=0
        private set
    fun reset() {
        previous=emptyList();lastCenter=null;center=null;outside=true;last=null
    }
    fun locate(pt:Pt,ms:Long) {
        if(!pt.valid()) {reset();return}
        center=pt
        centerAt=ms
    }
    private fun hit(ms:Long,dir:Pt,power:Float,physical:Boolean):Pat? {
        val age=last?.let {ms-it.at} ?: 5000L
        if(age<if(physical)430L else 230L)return null
        sequence=if(age<1700L)(sequence+1)%3 else 0
        val event=Pat(ms,dir,power.coerceIn(.4f,1.1f),sequence,physical)
        last=event
        total++
        outside=false
        return event
    }
    fun click(ms:Long,viewer:Pt):Pat? {
        val c=center ?: return null
        if(!viewer.valid() || ms-centerAt !in 0..220)return null
        // Do not fire twice if the runtime also synthesizes a pointer tap from a near touch.
        if(last?.let{it.physical && ms-it.at<700}==true)return null
        val f=FlightFrame(viewer-c)
        val sign=if(total%2==0)1f else -1f
        return hit(ms,f.offset(.66f*sign,.29f,-.69f),.83f,false)
    }
    fun sample(ms:Long,hands:List<HandSample>,allow:Boolean):Pat? {
        val c=center
        val prev=previous
        val then=lastCenter
        val dt=ms-before
        previous=hands;before=ms;lastCenter=c
        if(!allow || c==null || ms-centerAt !in 0..115 || hands.isEmpty()){
            previous=emptyList()
            outside=true
            return null
        }
        fun away(p:Pt?)=p==null || ptDistance(c,p)>.141f
        val lifted=hands.all { away(it.tip) && away(it.palm) && away(it.middle) }
        if(outside && dt in 9L..105L && then!=null && ptDistance(then,c)<.037f) {
            fun sweep(a:Pt?,b:Pt?,radius:Float):Pat? {
                if(a==null || b==null || !a.valid() || !b.valid())return null
                val step=b-a
                val span=step.dot(step)
                val speed=sqrt(span)*1000f/dt
                if(speed !in .16f..4.6f || span>.19f*.19f)return null
                val toward=c-a
                if(toward.dot(step)<=0 || ptDistance(then,a)<radius)return null
                val t=(toward.dot(step)/span).coerceIn(0f,1f)
                val close=Pt(a.x+t*step.x,a.y+t*step.y,a.z+t*step.z)
                if(ptDistance(c,close)>radius)return null
                return hit(ms,step.unit(),.32f+speed*.47f,true)
            }
            for(h in hands){
                val old=prev.firstOrNull { it.side==h.side } ?: continue
                val event=sweep(old.palm,h.palm,.082f) ?: sweep(old.tip,h.tip,.058f)
                    ?:sweep(old.middle,h.middle,.062f)
                if(event!=null)return event
            }
        }
        if(lifted)outside=true
        return null
    }
}

internal fun Pat.progress(ms:Long)=((ms-at)/810f).coerceIn(0f,1f)

/** A bounded, damped deflection in metres. Always return to the original 3D flight path. */
internal fun Pat.bounce(pose:FlightPose,viewer:Pt,ms:Long):FlightPose {
    val t=progress(ms)
    if(t<=0f || t>=1f)return pose
    val frame=FlightFrame(viewer-pose.center)
    val depth=direction.dot(frame.front)
    val side=direction.dot(frame.right).coerceIn(-1f,1f)
    val sign=if(side<-.05f || abs(side)<.05f && pitch==1)-1 else 1
    val damping=exp(-t*3.9f)*(1f-t*t)
    val impact=sin(t*10.7f)*damping*strength
    val pop=(1f-exp(-t*22f))*damping*strength
    val amount=(ptDistance(pose.center,viewer)/.94f).coerceIn(.57f,1f)
    val offset=frame.offset((.175f*side+.044f*sign)*impact*amount,
        (.158f*direction.dot(frame.up)*impact+.145f*pop)*amount,
        (.135f*depth.coerceIn(-1f,.1f)*impact-.075f*pop)*amount)
    val angle=-sign*(impact*.87f+.17f*pop)
    val half=angle/2
    val bank=Attitude(0f,0f,sin(half),cos(half))
    val dip=Attitude(sin(pop*.31f),0f,0f,cos(pop*.31f))
    val c=pose.center
    return FlightPose(Pt(c.x+offset.x,c.y+offset.y,c.z+offset.z),pose.attitude*bank*dip)
}
