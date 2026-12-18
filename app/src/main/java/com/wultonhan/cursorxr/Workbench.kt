package com.wultonhan.cursorxr

import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.SpatialPointerInfo
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import kotlin.math.*

@Composable internal fun Workbench(desk:Desk,eye:Float) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val studio=remember { Studio(desk) }
    val h by rememberUpdatedState(eye)
    DisposableEffect(studio,lifecycle){
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_PAUSE)studio.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); studio.close() }
    }
    LaunchedEffect(studio,lifecycle){
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while(true) withFrameNanos { time -> studio.render(time,h) }
        }
    }
    SpatialView(
        modifier=Modifier.pointerInput(context,studio){
            try {
                detectSpatialPointerEvent(context,targetedToEntity=TargetEntity.any{studio.accept(it)}) {events->
                    events.forEach(studio::touch)
                    true
                }
            } finally {studio.release()}
        },
        initial={content,_->studio.mount(content,h)},
        update={_,_->}
    )
}
private fun mix(a:Pt,b:Pt,t:Float)=Pt(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t,a.z+(b.z-a.z)*t)
private fun Pt.vector()=Vector3(x,y,z)
internal fun Pt.localOffset(yaw:Float,right:Float,up:Float,forward:Float)=
    Pt(x+cos(yaw)*right+sin(yaw)*forward,y+up,z-sin(yaw)*right+cos(yaw)*forward)
private fun smooth(f:Float):Float { val k=f.coerceIn(0f,1f);return k*k*(3-2*k) }

private class Studio(private val desk:Desk) {
    private var root:Entity?=null
    private var view:SpatialViewContent?=null
    private var scan:Entity?=null
    private var displayed:List<SurfaceLine>?=null
    private lateinit var art:Shapes
    private lateinit var wake:Entity
    private val motion=CursorMotion()
    private var followed:Pt?=null
    private var lastFollow=0L
    private lateinit var cursor:CursorArt
    private lateinit var ring:Entity
    private lateinit var dot:Entity
    private val owners=mutableMapOf<Long,Int>()
    private val objects=mutableMapOf<Int,Placed>()
    private var active=false
    private var eye=1.45f
    private var seen=-1
    private var lastSheet:Sheet?=null
    private var now=0L
    private val flight=CursorFlight()
    private var dest=center
    private var observer=stageOrigin
    private var held:PointerId?=null
    private var handStart:Pt?=null
    private var hitItem:Item?=null
    private var arrowDown=false
    private var pressedAt=0L
    private var pressedRevision=-1
    private var gazePress=false
    private var showSelectionUntil=0L
    private var moved=false
    private var fault=false
    private fun elapsed(ts:Long)=(now-ts)/1_000_000f

    fun mount(content:SpatialViewContent,h:Float){
        if(view===content)return
        close()
        fault=false
        try{
            view=content
            val group=Entity()
            content.addEntity(group)
            root=group
            eye=h
            group.tr.setPosition(Vector3(0f,h,0f))
            art=Shapes()
            art.illuminate(group)
            cursor=art.arrow(group)
            wake=art.sensor(cursor.root)
            motion.reset()
            flight.reset()
            ring=art.ring(group,0x28edc3)
            dot=art.dot(group,0x27e7b9,.015f)
            seen=-1
            Log.i("CursorXR","Mixed stage ready")
        }catch(e:Exception){error(e)}
    }
    private fun error(e:Exception){
        fault=true
        desk.message="空间加载异常，请重启应用"
        Log.e("CursorXR","Scene operation failed",e)
    }

    private inner class Placed(val entity:Entity, var item:Item, appear:Boolean){
        private var origin=item.pos
        private var width=if(appear).01f else item.size
        private var angle=item.yaw
        private var since=now
        private var spawning=appear
        private var liftChange=0f
        private var animating=true
        private var last=origin
        private var lastWidth=width
        private var lastAngle=angle
        private var hit=0L
        private val rig=Rig()
        val movie=art.build(item,entity,desk,rig){
            owners[it.id]=item.id
            hit=it.id
        }
        fun change(next:Item){
            if(next==item)return
            origin=last
            width=lastWidth
            angle=lastAngle
            since=now
            liftChange=next.lift-item.lift
            item=next
            spawning=false
            animating=true
        }
        fun frame(){
            rig.frame(now/1_000_000L,item.running,desk.dragging)
            if(!animating)return
            val phase=when {
                desk.dragging->1f
                spawning->(elapsed(since)-125f)/370f
                liftChange>0f->(elapsed(since)-100f)/860f
                liftChange<0f->elapsed(since)/730f
                else->elapsed(since)/280f
            }
            val t=smooth(phase)
            last=mix(origin,item.pos,t)
            if(liftChange>0f && phase in 0f..1f){
                last=last.copy(y=last.y+.028f*sin(t*PI).toFloat()*t)
            }
            lastWidth=width+(item.size-width)*t+if(spawning) .009f*sin(Math.PI*t).toFloat() else 0f
            lastAngle=angle+(item.yaw-angle)*t
            entity.tr.setPosition(last.vector())
            entity.scale(lastWidth)
            entity.tr.setQuaternion(Quat(0f,sin(lastAngle/2),0f,cos(lastAngle/2)))
            animating=t<1f
        }
        fun dispose(){
            movie?.close()
            owners.remove(hit)
            runCatching{entity.destroy(true)}
        }
    }
    private fun sync(){
        val values=desk.scene.items
        val alive=values.mapTo(mutableSetOf()){it.id}
        objects.keys.filterNot{it in alive}.forEach{objects.remove(it)?.dispose()}
        for(item in values){
            val prior=objects[item.id]
            if(prior==null || prior.item.kind!=item.kind || prior.item.color!=item.color ||
                prior.item.clip!=item.clip || prior.item.profile!=item.profile){
                prior?.dispose()
                objects[item.id]=Placed(root!!.child(),item,seen!=-1 && prior==null)
            } else prior.change(item)
            objects[item.id]?.let { placed ->
                val show = desk.services.panel == null
                if (placed.entity.selfEnabled != show) placed.entity.enabled = show
                placed.movie?.state(item.playing,show)
            }
        }
        val target=desk.selected
        val point=target?.pos ?: desk.at
        val size=target?.size ?: .084f
        val isVideo=target?.kind==Kind.VIDEO
        val web=desk.page?.takeIf{desk.indicatePage}
        val highlight=desk.services.panel==null && target!=null && !isVideo && web==null
        showSelectionUntil=if(highlight)now+1_430_000_000L else 0L
        ring.enabled=highlight
        dot.enabled=false
        // The launch pad stays at the rocket's landing height, below the exhaust.
        ring.tr.setPosition(Vector3(point.x,point.y-(target?.lift ?:0f)+.003f,point.z))
        dot.tr.setPosition(Vector3(point.x,point.y+.004f,point.z))
        ring.scale(when(target?.kind){
            Kind.BALL,Kind.VASE,Kind.ROCKET->size*1.09f
            Kind.WINDMILL->size*.92f
            else->size*1.49f
        })
        val panel=desk.workshop
        dest=when {
            web!=null->web.position.localOffset(web.yaw,web.width*.47f,web.width*.33f,.025f)
            target==null->point
            isVideo->point.localOffset(target.yaw,size*.48f,height(target)+.02f,.025f)
            panel!=null && ptDistance(point,panel.point)<.68f->
                point.localOffset(panel.yaw,-panel.side*size*.61f,
                    height(target)*.81f+.03f,.075f)
            else->point.localOffset(target.yaw,size*.52f,height(target)+.042f,.075f)
        }
        art.glass.bind(objects.values.filter{it.item.kind!=Kind.VIDEO}.map{it.entity},android.os.SystemClock.uptimeMillis())
        seen=desk.revision
    }
    fun render(time:Long,h:Float){
        val group=root ?:return
        if(fault)return
        try{
            if(!group.valid)return
            now=time
            if(eye!=h){eye=h;group.tr.setPosition(Vector3(0f,h,0f))}
            if(!active){active=true;seen=-1;motion.reset();flight.reset();observer=stageOrigin}
            if(displayed!==desk.scanLines){
                scan?.destroy(true)
                scan=null
                displayed=desk.scanLines
                displayed?.let { lines->scan=art.scan(group,lines) }
            }
            val sheet=desk.services.panel
            val edit=seen>=0 && (seen!=desk.revision || lastSheet!=sheet)
            lastSheet=sheet
            if(edit || seen!=desk.revision)sync()
            for(item in objects.values)item.frame()
            if(ring.selfEnabled && !desk.dragging && now>showSelectionUntil)ring.enabled=false
            val closeUp=desk.closeUp
            val beat=desk.music.station
            val raw=desk.indicated?.takeIf{desk.listening && !desk.dragging && closeUp==null && !arrowDown && beat==null}
            if(beat!=null && ring.selfEnabled)ring.enabled=false
            if(raw!=null) {
                val obj=desk.scene.items.firstOrNull{it.id==raw.hit}
                followed=if(obj==null)raw.point else obj.pos.localOffset(obj.yaw,0f,height(obj)*.6f,if(obj.kind==Kind.VIDEO).035f else obj.size*.56f)
                lastFollow=now
            } else if(beat!=null || !desk.listening || desk.dragging || closeUp!=null || elapsed(lastFollow)>175f) {
                followed=null
            }
            val settings=sheet!=null
            wake.enabled=!settings
            val ms=android.os.SystemClock.uptimeMillis()
            if(held!=null && pressedRevision!=desk.revision && !moved)release()
            if(arrowDown && !moved && ms-pressedAt>=650L){
                release()
                desk.arrowContact(true)
            }
            val pat=desk.pats.last?.takeIf{!settings && ms-it.at in 0..810}
            val manual=desk.guide!=null || desk.workshop!=null || beat!=null
            val enabled=settings || manual || desk.listening && !desk.muted && !desk.blocked
            motion.update(ms,enabled,!settings && (desk.blocked && !manual || ms<desk.errorUntil),
                desk.processing,edit,desk.voiceLevel,pointing=followed!=null,dragging=desk.dragging)
            desk.senses.look?.let { observer=it.origin }
            val station=if(settings) desk.sheetAt.localOffset(desk.sheetYaw,-.45f,
                when(sheet){Sheet.PERSONAL->.398f;Sheet.PRIVACY->.373f;else->.323f},.06f) else closeUp ?: dest
            val scale=when{settings->.76f;beat!=null->.73f;closeUp!=null->.81f;else->1f}
            val flightPose=flight.step(now/1_000_000L,observer,station,beat ?: followed,desk.dragging,edit,enabled,
                desk.speaking || desk.processing || ms<desk.errorUntil || arrowDown || pat!=null,
                desk.cruising && !settings && closeUp==null && desk.workshop==null && beat==null,
                desk.lapRequest,desk.holdRequest,motion.size*scale,motion.aimShift,desk.senses.look)
            val pose=pat?.bounce(flightPose,observer,ms) ?:flightPose
            if(!settings)desk.pats.locate(pose.center,ms)
            cursor.root.tr.setPosition(pose.center.vector())
            with(pose.attitude){cursor.root.tr.setQuaternion(Quat(x,y,z,w))}
            art.glass.update(ms,observer,pose.center,h)
            cursor.render(motion,scale,pat?.progress(ms) ?:1f)
            if(dot.selfEnabled!=(raw!=null))dot.enabled=raw!=null
            if(raw!=null)dot.tr.setPosition(checkNotNull(followed).vector())
        }catch(e:Exception){error(e)}
    }

    fun accept(entity:Entity?):Boolean = !fault && root!=null && entity!=null &&
        desk.services.panel==null && (entity.id==wake.id || owners.containsKey(entity.id))
    private fun point(event:SpatialPointerInfo):Pt?{
        val v=view?:return null
        val a=event.position3D
        if(!a.x.isFinite() || !a.y.isFinite() || !a.z.isFinite())return null
        val p=v.convertPosition(Vector3(a.x,a.y,a.z), ViewCoordinateSpace.Local,v.localSpatialCoordinateSpace)
        if(!p.x.isFinite() || !p.y.isFinite() || !p.z.isFinite())return null
        return Pt(p.x,p.y-eye,p.z)
    }
    fun touch(event:SpatialPointerInfo){
        if(!active || fault)return
        if(held!=null && event.pointerId!=held)return
        if(!event.pressed){
            val tap=event.isUpEvent() && held==event.pointerId && !moved && pressedRevision==desk.revision
            val arrow=arrowDown
            val id=hitItem?.id
            val duration=android.os.SystemClock.uptimeMillis()-pressedAt
            val gaze=gazePress || event.kind==InteractionKind.GazePinch
            release()
            if(tap && arrow)desk.arrowContact(duration>=650)
            else if(tap && id!=null && duration<650)desk.activate(id,gaze)
            return
        }
        val contact=point(event) ?:return
        if(event.isDownEvent()){
            val hit=event.targetedEntity ?:return
            if(!accept(hit))return
            held=event.pointerId
            gazePress=event.kind==InteractionKind.GazePinch
            handStart=contact
            moved=false
            pressedAt=android.os.SystemClock.uptimeMillis()
            if(hit.id==wake.id){
                pressedRevision=desk.revision
                arrowDown=true
                return
            }
            val id=owners[hit.id]?:return release()
            desk.pick(id)
            pressedRevision=desk.revision
            hitItem=desk.selected
        } else if(held!=null){
            val start=handStart?:return
            if(arrowDown) {
                if(ptDistance(start,contact)>.058f)moved=true
                return
            }
            val item=hitItem?:return
            if(pressedRevision!=desk.revision){release();return}
            val x=contact.x-start.x
            val y=contact.y-start.y
            val z=contact.z-start.z
            if(!moved && x*x+y*y+z*z<.00022f)return
            val p=item.pos
            val next=Pt(p.x+x,p.y+y,p.z+z)
            if(desk.scene.move(item.id,next,!moved)){
                desk.dragging=true
                moved=true
                desk.revision++
                pressedRevision=desk.revision
            }
        }
    }
    fun release(){
        if(moved && hitItem!=null)desk.message="已移动，继续说「把它放大」"
        desk.dragging=false
        handStart=null;hitItem=null;held=null;moved=false;arrowDown=false;pressedRevision=-1
        gazePress=false
    }
    fun pause(){
        active=false
        followed=null
        release()
        objects.values.forEach { it.movie?.state(it.item.playing,false) }
    }
    fun close(){
        pause()
        objects.values.forEach{it.dispose()}
        objects.clear()
        owners.clear()
        root?.let{
            runCatching{it.destroy(true)}
            if(::art.isInitialized)art.close()
        }
        root=null
        scan=null;displayed=null
        view=null
    }
}

