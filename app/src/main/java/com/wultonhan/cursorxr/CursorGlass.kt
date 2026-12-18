package com.wultonhan.cursorxr

import android.graphics.Bitmap
import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import kotlin.math.tan

/** Stage-owned lens. Only geometric props are eligible for the small, transparent background pass. */
internal class CursorGlass {
    private val resolution = 160
    private val fov = 42f
    private val focal = .5f / tan(fov * Math.PI.toFloat() / 360f)
    private val off = Vector4(1f,0f,0f,0f)
    private var bundle:AssetBundle? = null
    private var material:ShaderGraphMaterial? = null
    private var image:TextureResource? = null
    private var camera:Entity? = null
    private var capture:SceneCaptureComponent? = null
    private val refresh=LensRefresh()

    fun create(parent:Entity):Material? {
        return try {
            val pack=AssetBundle.load("asset://cursor-glass.bundle").also { bundle=it }
            val shader=ShaderGraphMaterial.loadFromAssetBundle(pack,"Scenes/Cursor/Root/Crystal")
            material=shader
            check(shader.valid)
            shader.toGlobal()
            shader.setParameter("axisX",off)
            shader.setParameter("axisY",Vector4(0f,1f,0f,1f/resolution))
            try {
                val format=TexturePixelFormat.RGBA8_UNORM
                check(TextureResource.isRenderTexturePixelFormatSupported(format))
                val target=TextureResource.createRenderTexture(
                    RenderTextureDescriptor(width=resolution,height=resolution,pixelFormat=format),"Cursor props")
                image=target
                target.toGlobal()
                val rig=parent.child().also { camera=it }
                rig.components.set(SceneCaptureComponent().apply {
                    captureMode=SceneCaptureMode.MANUAL
                    filterMode=SceneCaptureFilterMode.INCLUDE_RENDER_LIST_ONLY
                    backgroundColor=Color4(0f,0f,0f,0f)
                    shadowingEnabled=false
                    useGlobalIBL=true
                })
                val lens=checkNotNull(rig.components[SceneCaptureComponent::class.java])
                check(lens.setColorRenderTarget(target))
                lens.setPerspectiveCameraParameters(fov,1f,.01f,100f)
                capture=lens
            } catch(e:Exception) {
                disablePass(e)
                // A valid sampler is required even on the reflection-only path.
                if(image==null)image=TextureResource.create(Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)).apply{toGlobal()}
            }
            shader.setParameter("backdrop",checkNotNull(image))
            Log.i("CursorXR","Crystal ready, props pass="+(capture!=null))
            shader
        } catch(e:Exception) {
            Log.w("CursorXR","Glass unavailable, using translucent shell",e)
            close()
            null
        }
    }

    private fun disablePass(e:Exception) {
        Log.w("CursorXR","Props pass unavailable, keeping reflections",e)
        capture=null
        refresh.clear()
        material?.setParameter("axisX",off)
    }

    fun bind(props:List<Entity>, ms:Long) {
        val lens=capture ?: return
        try {
            lens.clearRenderList()
            for(prop in props)lens.addEntityToRenderList(prop,true)
            if(props.isEmpty()){
                refresh.clear()
                material?.setParameter("axisX",off)
            } else refresh.changed(ms)
        } catch(e:Exception) { disablePass(e) }
    }

    fun update(ms:Long,eye:Pt,center:Pt,height:Float) {
        if(!refresh.due(ms,eye,center,height))return
        val rig=camera ?: return
        try {
            val frame=FlightFrame(Pt(eye.x-center.x,eye.y-center.y,eye.z-center.z))
            rig.tr.setPosition(Vector3(eye.x,eye.y,eye.z))
            with(frame.facing){ rig.tr.setQuaternion(Quat(x,y,z,w)) }
            rig.captureSceneOnce()
            material?.setParameter("origin",Vector4(eye.x,eye.y+height,eye.z,0f))
            with(frame.right){ material?.setParameter("axisX",Vector4(x,y,z,focal)) }
            with(frame.up){ material?.setParameter("axisY",Vector4(x,y,z,1f/resolution)) }
        } catch(e:Exception) { disablePass(e) }
    }

    fun close() {
        refresh.clear()
        capture=null
        runCatching { camera?.takeIf{it.valid}?.destroy(true) }
        camera=null
        runCatching { material?.close() }
        material=null
        runCatching { image?.close() }
        image=null
        runCatching { bundle?.close() }
        bundle=null
    }
}

/** The offscreen pass is capped independently of the per-eye specular animation. */
internal class LensRefresh {
    private var visible = false
    private var refreshUntil = 0L
    private var nextFrame = 0L
    private var lastEye:Pt? = null
    private var lastCenter:Pt? = null

    private var lastHeight = 0f

    fun clear() {
        visible=false
        lastEye=null
    }

    fun changed(ms:Long) {
        visible=true
        refreshUntil=ms+500
    }

    fun due(ms:Long,eye:Pt,center:Pt,height:Float):Boolean {
        if(!visible || ms<nextFrame)return false
        // Always include a settled frame after the 450 ms object creation animation, even after a stall.
        if(refreshUntil==0L && eye.near(lastEye,.005f) && center.near(lastCenter,.065f) &&
            kotlin.math.abs(height-lastHeight)<.005f)return false
        if(ms>=refreshUntil)refreshUntil=0
        lastEye=eye
        lastCenter=center
        lastHeight=height
        nextFrame=ms+34
        return true
    }

    private fun Pt.near(p:Pt?,d:Float):Boolean = p!=null &&
        (x-p.x)*(x-p.x)+(y-p.y)*(y-p.y)+(z-p.z)*(z-p.z)<d*d
}
