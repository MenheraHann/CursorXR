package com.wultonhan.cursorxr

import android.view.View
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Quat
import kotlin.math.cos
import kotlin.math.sin
import com.pico.spatial.ui.foundation.content.AttachmentPanelStyle
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.Material
import com.pico.spatial.ui.platform.MaterialHighlight

/** Only requested content and optional transcription. No always-on panels. */
@Composable internal fun Content(d:Desk,eye:Float) {
    ServicePanel(d,eye)
    WorkshopPanel(d,eye)
    MusicPanel(d,eye)
    GuidePanel(d,eye)
    d.pages.forEach{page->
        key(page.key){
            SurfaceAt("web"+page.key,eye,page.position,page.width,960,560,page.yaw,visible=d.services.panel==null){
                WebContent(d,page)
            }
        }
    }
    if(d.caption.isNotBlank() && d.guide==null){
        val workshop=d.workshop
        val music=d.music.anchor
        val tip=music?.point?.copy(y=music.point.y-.348f)
        SurfaceAt("caption",eye,workshop?.caption ?: tip ?: d.captionAt,.82f,860,if(d.caption.length>29)120 else 76,
            workshop?.let{it.start.view?.yaw ?:0f} ?:music?.yaw ?:d.captionYaw){
            Box(Modifier.fillMaxSize().background(Color(0xde142126)),contentAlignment=Alignment.Center){
                BasicText(d.caption,style=TextStyle(color=Color.White,fontSize=25.sp),
                    modifier=Modifier.padding(horizontal=28.dp),maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable internal fun SurfaceAt(id:String,eye:Float,point:Pt,width:Float,w:Int,h:Int,yaw:Float,
                                   visible:Boolean=true,body:@Composable ()->Unit){
    val factor=width/LocalPhysicalLengthConverter.current.dpToLength(w.dp,LengthUnit.Meters)
    val style=remember { AttachmentPanelStyle(backgroundMaterial=Material.None,
        cornerRadius=24.dp,highlight=MaterialHighlight.Hidden) }
    fun place(e:Entity){
        if(e.selfEnabled != visible)e.enabled=visible
        e.components[TransformComponent::class.java]?.apply{
            setPosition(Vector3(point.x,eye+point.y,point.z))
            setQuaternion(Quat(0f,sin(yaw/2),0f,cos(yaw/2)))
            setScaleVector(Vector3(factor,factor,factor))
        }
    }
    SpatialView(attachments={AttachmentPanel(id=id,style=style) {
        Box(Modifier.requiredSize(w.dp,h.dp)){body()}
    }},initial={content,panels->panels.entity(id)?.let{content.addEntity(it);place(it)}},
        update={_,panels->panels.entity(id)?.let{place(it)}})
}

@Composable private fun WebContent(d:Desk,page:Page){
    val life=LocalLifecycleOwner.current.lifecycle
    var instance by remember{mutableStateOf<WebView?>(null)}
    AndroidView(factory={ctx->
        WebView(ctx).apply{
            instance=this
            d.webViews[page.key]=this
            // On PICO Emulator 6.3.1 a hardware-backed WebView loads the DOM but draws a blank panel.
            setLayerType(View.LAYER_TYPE_SOFTWARE,null)
            settings.apply {
                javaScriptEnabled=page.url!=null
                allowFileAccess=false
                allowContentAccess=false
                javaScriptCanOpenWindowsAutomatically=false
                setSupportMultipleWindows(false)
                mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture=true
                domStorageEnabled=page.url!=null
                setGeolocationEnabled(false)
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
            webViewClient=object:WebViewClient(){
                private var failed=false
                override fun onPageStarted(v:WebView,url:String,icon:android.graphics.Bitmap?) {
                    failed=false
                    d.pageStatus(page.key,"正在加载")
                }
                override fun onPageFinished(v:WebView,url:String) {
                    if(!failed && v.url == url) d.pageStatus(page.key,"已加载")
                }
                override fun onReceivedHttpError(v:WebView,r:WebResourceRequest,response:WebResourceResponse) {
                    if(r.isForMainFrame && response.statusCode>=400){
                        failed=true;d.pageStatus(page.key,"加载出错")
                    }
                }
                override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean =
                    r.url.scheme!="https" || page.url==null
                override fun onReceivedError(v:WebView,r:WebResourceRequest,e:WebResourceError){
                    if(r.isForMainFrame) {
                        failed=true;d.pageStatus(page.key,"加载出错");d.message="网页加载出错"
                    }
                }
            }
            if(page.url==null)loadUrl("file:///android_asset/atlas.html") else loadUrl(page.url)
        }
    },modifier=Modifier.fillMaxSize())
    // Capture the exact view keyed by this composition before factory() updates state.
    val browser=instance
    DisposableEffect(browser,life){
        val observer=LifecycleEventObserver{_,e->
            when(e){
                Lifecycle.Event.ON_PAUSE->browser?.onPause()
                Lifecycle.Event.ON_RESUME->browser?.onResume()
                else->Unit
            }
        }
        life.addObserver(observer)
        onDispose{
            life.removeObserver(observer)
            if(d.webViews[page.key]===browser)d.webViews.remove(page.key)
            browser?.stopLoading()
            browser?.destroy()
        }
    }
}
