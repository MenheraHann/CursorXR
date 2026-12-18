package com.wultonhan.cursorxr

import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.ui.platform.LocalSpatialContainerRecenterManager
import com.pico.spatial.ui.platform.SpatialContainerRecenterListener
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.UUID

internal const val ROOM_PERMISSION = "com.picovr.permission.SPATIAL_DATA"

private fun SemanticLabelType.cn(other:String)=when(this) {
    SemanticLabelType.WALL -> "墙面"
    SemanticLabelType.TABLE -> "桌面"
    SemanticLabelType.FLOOR -> "地面"
    SemanticLabelType.CEILING -> "天花板"
    SemanticLabelType.CHAIR -> "椅子"
    SemanticLabelType.SOFA -> "沙发"
    SemanticLabelType.CABINET -> "柜子"
    SemanticLabelType.BED -> "床"
    SemanticLabelType.WINDOW -> "窗户"
    SemanticLabelType.DOOR -> "门"
    SemanticLabelType.SCREEN -> "屏幕"
    SemanticLabelType.HUMAN,SemanticLabelType.OPENING,SemanticLabelType.VIRTUAL_WALL -> ""
    else -> other
}

// SDK anchor-local vertices → Stage metres → the same origin as hand rays.
private fun vertices(source:List<Vector3>,pose:Transform,eye:Float):FloatArray {
    val p=pose.position
    val q=pose.quaternion
    val s=pose.scale
    val out=FloatArray(source.size*3)
    source.forEachIndexed{i,v->
        val r=q.rotateVector(v*s)
        out[3*i]=p.x+r.x
        out[3*i+1]=p.y+r.y-eye
        out[3*i+2]=p.z+r.z
    }
    return out
}

private fun PlaneAnchor.patch(eye:Float):RoomPatch? {
    val tag=semantics.cn("平面")
    if(tag.isEmpty() || vertices.size !in 3..65536 || indices.size !in 3..393216)return null
    return RoomPatch.create(vertices(vertices,transform,eye),indices.toIntArray(),plane=tag,
        width=boundingBoxSize.x,height=boundingBoxSize.y)
}
private fun MeshAnchor.patch(eye:Float):RoomPatch? {
    if(vertices.size !in 3..65536 || indices.size !in 3..393216)return null
    // A malformed semantic stream must never reclassify a tracked person as a surface.
    if(semantics.isNotEmpty() && semantics.size!=vertices.size)return null
    val tags=if(semantics.size==vertices.size) Array(vertices.size){semantics[it].cn("网格")} else null
    return RoomPatch.create(vertices(vertices,transform,eye),indices.toIntArray(),semantics=tags)
}

private data class Key(val plane:Boolean,val id:UUID)
private data class Change(val key:Key,val build:(()->RoomPatch?)?)

/** Callbacks may arrive in bursts. Keep only the newest pending geometry for each id.
 * Subscriptions are established before start, stale load results cannot resurrect removals. */
private class RoomFeed(private val room:RoomSense,private val eye:Float){
    private val pending=linkedMapOf<Key,Change>()
    private val changed=mutableSetOf<Key>()
    private val wake=Channel<Unit>(Channel.CONFLATED)
    private var loading=true
    private var active=true
    @Synchronized private fun enqueue(c:Change,initial:Boolean){
        if(!active)return
        if(initial && c.key in changed)return
        if(loading && !initial)changed.add(c.key)
        pending[c.key]=c
        if(pending.size>384){
            val key=pending.keys.first()
            pending.remove(key)
            room.update(key.id,key.plane,null)
        }
        wake.trySend(Unit)
    }
    @Synchronized private fun pop():Change? = pending.keys.firstOrNull()?.let{pending.remove(it)}
    @Synchronized fun ready(){loading=false;changed.clear()}
    @Synchronized fun stop(){active=false;pending.clear();changed.clear();wake.close()}
    fun plane(a:PlaneAnchor,event:AnchorUpdate.Event?=null){
        enqueue(Change(Key(true,a.anchorUUID),if(event==AnchorUpdate.Event.REMOVED)null else ({a.patch(eye)})),event==null)
    }
    fun mesh(a:MeshAnchor,event:AnchorUpdate.Event?=null){
        enqueue(Change(Key(false,a.anchorUUID),if(event==AnchorUpdate.Event.REMOVED)null else ({a.patch(eye)})),event==null)
    }
    suspend fun process(){
        for(signal in wake)while(currentCoroutineContext().isActive){
            val c=pop()?:break
            val geometry=try{ c.build?.invoke() }catch(_:Exception){ null }
            synchronized(this){if(active && c.key !in pending)room.update(c.key.id,c.key.plane,geometry)}
        }
    }
}

@Composable internal fun RoomTracking(eye:Float,room:RoomSense,enabled:Boolean) {
    val app=LocalContext.current.applicationContext
    val life=LocalLifecycleOwner.current.lifecycle
    // Recentering changes the Stage origin even when eye height stays the same.
    val manager=LocalSpatialContainerRecenterManager.current
    val epoch=remember{mutableIntStateOf(0)}
    DisposableEffect(manager) {
        val listener=object:SpatialContainerRecenterListener {
            override fun onRecenter(){epoch.intValue++}
        }
        manager.register(listener)
        onDispose{manager.unregister(listener)}
    }
    LaunchedEffect(eye,room,enabled,life,epoch.intValue){
        if(!enabled){room.clear("未开启");return@LaunchedEffect}
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            fun allowed()=app.checkSelfPermission(ROOM_PERMISSION)==PackageManager.PERMISSION_GRANTED
            while(isActive){
                room.clear("未授权")
                while(!allowed())delay(500)
                room.clear("扫描中")
                val feed=RoomFeed(room,eye)
                var plane:Cancellable?=null
                var mesh:Cancellable?=null
                val worker=launch(Dispatchers.Default){feed.process()}
                try {
                    runCatching {
                        plane=PlaneTrackingManager.subscribeAnchorUpdate { feed.plane(it.anchor,it.event) }
                        PlaneTrackingManager.start()
                    }.onFailure{
                        runCatching{plane?.cancel()}
                        if(plane!=null)runCatching{PlaneTrackingManager.stop()}
                        plane=null
                        Log.w("CursorXR","Plane provider unavailable")
                    }
                    runCatching {
                        mesh=MeshTrackingManager.subscribeAnchorUpdate { feed.mesh(it.anchor,it.event) }
                        MeshTrackingManager.start()
                    }.onFailure{
                        runCatching{mesh?.cancel()}
                        if(mesh!=null)runCatching{MeshTrackingManager.stop()}
                        mesh=null
                        Log.w("CursorXR","Mesh provider unavailable")
                    }
                    if(plane==null && mesh==null)room.clear("设备未提供空间数据")
                    val seed=launch {
                        try {
                            supervisorScope {
                                if(plane!=null)launch {
                                    try { withTimeoutOrNull(3000) { PlaneTrackingManager.loadAllAnchors().forEach{feed.plane(it)} } }
                                    catch(e:CancellationException){throw e}
                                    catch(_:Exception){Log.w("CursorXR","Plane snapshot unavailable")}
                                }
                                if(mesh!=null)launch {
                                    try { withTimeoutOrNull(3000) { MeshTrackingManager.loadAllAnchors().forEach{feed.mesh(it)} } }
                                    catch(e:CancellationException){throw e}
                                    catch(_:Exception){Log.w("CursorXR","Mesh snapshot unavailable")}
                                }
                            }
                        }finally{feed.ready()}
                    }
                    while(allowed())delay(400)
                    seed.cancel()
                } finally {
                    feed.stop()
                    worker.cancel()
                    room.clear()
                    runCatching{plane?.cancel()}
                    runCatching{mesh?.cancel()}
                    if(plane!=null)runCatching{PlaneTrackingManager.stop()}
                    if(mesh!=null)runCatching{MeshTrackingManager.stop()}
                }
            }
        }
    }
}
