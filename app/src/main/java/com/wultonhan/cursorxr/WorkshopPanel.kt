package com.wultonhan.cursorxr

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

private val ice=Color(0xffa5f4e2)
private val cloud=Color(0xfff4f8ff)
private val cool=Color(0xffc1cfdf)
private val ink=Color(0xff0b3134)
private val tile=Color(0x16d3ecff)
private val fine=Color(0x2acbe5ff)
private val dust=Color(0xff96abd3)
private val violet=Color(0xffd1baff)
private val hot=Color(0xffffad89)

@Composable private fun Title(text:String,size:Int=22,tint:Color=cloud,bold:Boolean=false) {
    BasicText(text,style=TextStyle(color=tint,fontSize=size.sp,
        fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Medium,lineHeight=(size*1.28f).sp),
        maxLines=1,overflow=TextOverflow.Ellipsis)
}

@Composable private fun Tool(name:String,modifier:Modifier,base:Color=tile,radius:Int=19,enabled:Boolean=true,
                             active:Boolean=false,tap:()->Unit,face:@Composable ()->Unit) {
    val input=remember{MutableInteractionSource()}
    val over by input.collectIsHoveredAsState()
    val held by input.collectIsPressedAsState()
    val focused by input.collectIsFocusedAsState()
    // The runtime may omit the exit when gaze jumps from this panel to a world object.
    var hoverCue by remember{mutableStateOf(false)}
    LaunchedEffect(over,held){
        hoverCue=over && !held
        if(hoverCue){kotlinx.coroutines.delay(1000L);hoverCue=false}
    }
    val clip=RoundedCornerShape(radius.dp)
    val edge=when{focused || hoverCue->cloud.copy(.85f);active->ice;else->Color.Transparent}
    Box(modifier.clip(clip).background(base)
        .border(1.8.dp,edge,clip)
        .background(when{held->Color.White.copy(.26f);hoverCue->Color.White.copy(.11f);else->Color.Transparent})
        .semantics {contentDescription=name}.hoverable(input,enabled)
        .clickable(input,null,enabled,role=Role.Button,onClick=tap),contentAlignment=Alignment.Center) { face() }
}

@Composable private fun Symbol(key:String,tint:Color=cloud,dp:Int=31) {
    Canvas(Modifier.size(dp.dp)) {
        val u=size.minDimension/32f
        fun p(x:Int,y:Int)=Offset(x*u,y*u)
        val stroke=Stroke(2.4f*u,cap=StrokeCap.Round,join=StrokeJoin.Round)
        fun line(x:Int,y:Int,a:Int,b:Int)=drawLine(tint,p(x,y),p(a,b),stroke.width,StrokeCap.Round)
        fun round(x:Int,y:Int,r:Int)=drawCircle(tint,r*u,p(x,y),style=stroke)
        when(key){
            "notes"->{
                line(11,24,11,8);line(11,8,27,4);line(27,4,27,21)
                line(11,13,27,9)
                drawOval(tint,p(2,20),Size(10*u,8*u));drawOval(tint,p(18,17),Size(10*u,8*u))
            }
            "close"->{line(7,7,25,25);line(7,25,25,7)}
            "settings"->{
                line(4,9,11,9);line(18,9,28,9);round(15,9,4)
                line(4,23,16,23);line(24,23,28,23);round(20,23,4)
            }
            "undo"->{
                val path=Path().apply{moveTo(5*u,12*u);lineTo(18*u,12*u);cubicTo(26*u,12*u,29*u,20*u,24*u,26*u)}
                drawPath(path,tint,style=stroke)
                line(5,12,12,5);line(5,12,12,19)
            }
            "volume","mute"->{
                line(4,13,9,13);line(4,13,4,20);line(4,20,9,20)
                line(9,13,16,6);line(16,6,16,26);line(16,26,9,20)
                if(key=="volume"){
                    for(r in intArrayOf(7,12))drawArc(tint,-47f,94f,false,p(16-r,16-r),Size(2*r*u,2*r*u),style=stroke)
                }else{line(21,12,28,20);line(21,20,28,12)}
            }
            "minus"->line(6,16,26,16)
            "plus"->{line(6,16,26,16);line(16,6,16,26)}
            "check"->{line(5,16,13,24);line(13,24,28,8)}
            "pause"->{line(11,7,11,25);line(21,7,21,25)}
            "play"->drawPath(Path().apply{
                moveTo(9*u,5*u);lineTo(26*u,16*u);lineTo(9*u,27*u);close()
            },tint)
            "layers"->{
                line(3,10,16,3);line(16,3,29,10);line(29,10,16,17);line(16,17,3,10)
                line(3,16,16,23);line(16,23,29,16);line(3,22,16,29);line(16,29,29,22)
            }
        }
    }
}

@Composable private fun KeyButton(key:String,name:String,enabled:Boolean=true,tap:()->Unit)=
    Tool(name,Modifier.size(54.dp),radius=27,enabled=enabled,tap=tap) {
        Symbol(key,if(enabled)cloud else dust.copy(.58f),29)
    }

private fun profilePath(curve:Meridian,cx:Float,y:Float,w:Float,h:Float):Path = Path().apply {
    moveTo(cx-curve.radius(1f)*w,y)
    for(i in 0..48){
        val t=i/48f
        lineTo(cx+curve.radius(1f-t)*w,y+h*t)
    }
    for(i in 48 downTo 0){
        val t=i/48f
        lineTo(cx-curve.radius(1f-t)*w,y+h*t)
    }
    close()
}

/** Small silhouettes use the same profile controls as the scene. No external icons. */
@Composable private fun Sketch(kind:Kind,tint:Color,dp:Int=61,profile:Profile=Profile.CLASSIC) {
    val curve=remember(profile){Meridian(profile)}
    Canvas(Modifier.size(dp.dp)){
        val u=size.minDimension/64f
        fun at(x:Float,y:Float)=Offset(x*u,y*u)
        fun line(x:Float,y:Float,a:Float,b:Float,c:Color,w:Float)=drawLine(c,at(x,y),at(a,b),u*w,StrokeCap.Round)
        val pale=Color(0xfff4fbff)
        val deep=Color(0xff28415b)
        val gold=Color(0xffffc973)
        when(kind){
            Kind.VASE->{
                val shell=profilePath(curve,32*u,5*u,46*u,53*u)
                drawPath(shell,Brush.horizontalGradient(listOf(tint.copy(.55f),tint,pale,tint,tint.copy(.65f)),8*u,57*u))
                val r=curve.radius(1f)*46f
                drawOval(deep,at(32-r,3f),Size(2*r*u,4*u))
                drawOval(gold,at(32-r,3f),Size(2*r*u,4*u),style=Stroke(1.8f*u))
                val f=curve.radius(0f)*46f
                line(32-f,58f,32+f,58f,gold,2f)
            }
            Kind.ROCKET->rotate(30f) {
                val wing=Path().apply{
                    moveTo(25*u,31*u);lineTo(13*u,46*u);lineTo(13*u,55*u);lineTo(32*u,47*u)
                    lineTo(51*u,55*u);lineTo(51*u,46*u);lineTo(39*u,31*u);close()
                }
                drawPath(wing,tint)
                drawOval(gold,at(28f,47f),Size(8*u,15*u))
                val body=Path().apply {
                    moveTo(32*u,1*u);cubicTo(46*u,13*u,46*u,35*u,39*u,48*u)
                    lineTo(25*u,48*u);cubicTo(18*u,35*u,18*u,13*u,32*u,1*u);close()
                }
                drawPath(body,Brush.horizontalGradient(listOf(cool,pale,cool),20*u,45*u))
                clipPath(body){drawRect(tint,size=Size(64*u,16*u))}
                drawCircle(deep,7*u,at(32f,27f));drawCircle(ice,4.3f*u,at(32f,27f))
                line(25f,47f,39f,47f,tint,3f)
            }
            else->{
                val tower=Path().apply{
                    moveTo(24*u,24*u);lineTo(40*u,24*u);lineTo(46*u,58*u);lineTo(18*u,58*u);close()
                }
                drawPath(tower,Brush.horizontalGradient(listOf(cool,pale,cool),18*u,46*u))
                drawRoundRect(deep,at(28f,46f),Size(8*u,12*u),CornerRadius(2*u))
                line(13f,59f,51f,59f,ice,4f)
                repeat(4){i->rotate(32f+i*90f,at(32f,26f)){
                    line(32f,26f,32f,1f,hot,2.6f)
                    drawRoundRect(tint,at(33f,1f),Size(7*u,18*u),CornerRadius(u))
                }}
                drawCircle(gold,5.8f*u,at(32f,26f))
            }
        }
    }
}

@Composable private fun Shelf(d:Desk,revision:Int) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
        for(kind in listOf(Kind.VASE,Kind.ROCKET,Kind.WINDMILL)){
            val hue=when(kind){Kind.VASE->ice;Kind.ROCKET->hot;else->violet}
            val exists=remember(d.guide,revision){d.practiceModel(kind)!=null}
            val next=when(d.guide){Lesson.POT->Kind.VASE;Lesson.ROCKET->Kind.ROCKET;Lesson.MILL->Kind.WINDMILL;else->null}
            Tool((if(exists)"选中" else "创建")+kind.label,Modifier.weight(1f).height(119.dp),
                hue.copy(.095f),22,active=kind==next,tap={d.createFromPanel(kind)}){
                Box(Modifier.fillMaxSize().padding(10.dp)){
                    Box(Modifier.align(Alignment.TopEnd)){Symbol(if(exists)"check" else "plus",hue,21)}
                    Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally){
                        Sketch(kind,hue)
                        Spacer(Modifier.height(6.dp))
                        Title(kind.label,22,cloud,true)
                    }
                }
            }
        }
    }
}

/** Drag on the right edge. A stroke may span several heights and is a single undo entry. */
@Composable private fun ProfileEditor(d:Desk,item:Item) {
    val committed by rememberUpdatedState(item.profile)
    var draft by remember(item.id){mutableStateOf<Profile?>(null)}
    var selected by remember(item.id){mutableIntStateOf(-1)}
    val profile=draft ?: item.profile
    val curve=remember(profile){Meridian(profile)}
    val panel=RoundedCornerShape(21.dp)
    Row(Modifier.fillMaxWidth().height(239.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Canvas(Modifier.weight(1f).fillMaxHeight().clip(panel).background(Color(0x730a1627))
            .border(1.dp,ice.copy(.24f),panel).semantics{contentDescription="拖动轮廓上的六个点，改变花瓶外形"}
            .pointerInput(item.id,d) {
                awaitEachGesture {
                    val down=awaitFirstDown(requireUnconsumed=false)
                    val w=size.width.toFloat();val h=size.height.toFloat()
                    if(!d.beginStroke(item.id))return@awaitEachGesture
                    val side=if(down.position.x<w*.5f) -1f else 1f
                    down.consume()
                    var current=committed
                    var previous:ProfilePoint?=null
                    var moved=false
                    val first=down.position
                    fun draw(point:Offset,final:Boolean=false){
                        val row=((.9f-point.y/h)*6.25f).roundToInt().coerceIn(0,5)
                        val width=((point.x/w-.5f)*250f*side).roundToInt().coerceIn(Profile.MIN,Profile.MAX)
                        val value=ProfilePoint(row,width)
                        current=profileStroke(current,previous,value)
                        selected=row;previous=value;draft=current
                        d.shape(item.id,current,final)
                    }
                    try {
                        while(true){
                            val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id} ?:break
                            if(!change.pressed){
                                draw(if(moved)change.position else first,true)
                                change.consume()
                                break
                            }
                            if(!moved && (change.position-first).getDistance()<4.dp.toPx())continue
                            if(!moved) draw(first)
                            moved=true
                            draw(change.position)
                            change.consume()
                        }
                    } finally {
                        d.endStroke()
                        draft=null
                        selected=-1
                    }
                }
            }) {
            val w=size.width;val h=size.height
            val cx=.5f*w
            val u=w/260
            val path=profilePath(curve,cx,h*.1f,w*.8f,h*.8f)
            clipRect(left=cx) {
                drawPath(path,Brush.horizontalGradient(listOf(ice.copy(.16f),ice.copy(.48f)),cx,w))
            }
            clipRect(right=cx) { drawPath(path,ice.copy(.12f)) }
            drawLine(ice.copy(.35f),Offset(cx,h*.05f),Offset(cx,h*.95f),u*1.4f)
            for(i in 0..5){
                val y=(.9f-.16f*i)*h
                drawLine(if(i==selected)ice.copy(.55f) else fine,Offset(.07f*w,y),Offset(.94f*w,y),1.5f*u)
            }
            clipRect(left=cx) { drawPath(path,ice,style=Stroke(3.3f*u,join=StrokeJoin.Round)) }
            for((i,value) in profile.values().withIndex()) {
                val p=Offset(cx+value*w/250f,(.9f-.16f*i)*h)
                if(i==selected)drawCircle(ice.copy(.3f),21*u,p)
                drawCircle(ink,11*u,p)
                drawCircle(ice,8*u,p)
                drawCircle(cloud,4*u,p)
            }
        }
        Column(Modifier.width(185.dp).fillMaxHeight(),verticalArrangement=Arrangement.SpaceBetween) {
            Title(if(selected<0)"拖动轮廓塑形" else
                listOf("瓶底","下腹","瓶身","瓶肩","瓶颈","瓶口")[selected]+"  "+profile.values()[selected]+"%",21,ice,true)
            for((name,p) in listOf("经典" to Profile.CLASSIC,"长颈" to Profile.FLASK,"敞口" to Profile.TRUMPET)){
                Tool(name+"花瓶",Modifier.fillMaxWidth().height(60.dp),active=p==profile,tap={d.useProfile(item.id,p)}) {
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Sketch(Kind.VASE,ice,39,p)
                        Spacer(Modifier.width(16.dp))
                        Title(name,22)
                    }
                }
            }
        }
    }
}

@Composable private fun TransformGrid(d:Desk,item:Item){
    val action=when(item.kind){
        Kind.ROCKET->if(item.running)"点一下火箭，让它降落" else "点一下火箭，让它升空"
        Kind.WINDMILL->if(item.running)"点一下风车，让它停下" else "点一下风车，让叶片转动"
        Kind.VIDEO->"点视频可暂停或继续播放"
        else->"捏住物体拖到新的位置"
    }
    Column(Modifier.fillMaxWidth().height(239.dp),verticalArrangement=Arrangement.SpaceBetween){
        Title(action,22,ice)
        for(pair in listOf(listOf("左转 45°" to "向左旋转45度","右转 45°" to "向右旋转45度"),
            listOf("上移 10 cm" to "向上移动10厘米","下移 10 cm" to "向下移动10厘米"),
            listOf("左移 10 cm" to "向左移动10厘米","右移 10 cm" to "向右移动10厘米"))){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                for((label,command) in pair){
                    Tool(label,Modifier.weight(1f).height(60.dp),tap={d.editFromPanel(item.id,command)}){
                        Title(label)
                    }
                }
            }
        }
    }
}

private val pigments=listOf("红" to 0xffff5359,"金" to 0xffefb64d,"绿" to 0xff3ade9f,
    "青" to 0xff40e5ee,"蓝" to 0xff4185ff,"紫" to 0xffa683ff,"白" to 0xfff4f6ff)

@Composable private fun Palette(d:Desk,item:Item){
    Row(Modifier.fillMaxWidth().height(64.dp),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
        if(item.kind==Kind.VIDEO)Title("播放中的内容保留原色",21,cool)
        else for((key,value) in pigments){
            val active=item.color==(value.toInt() and 0xffffff)
            Tool("涂成${key}色",Modifier.size(61.dp),base=Color.Transparent,radius=31,active=active,
                tap={d.editFromPanel(item.id,"改成${key}色")}) {
                Box(Modifier.size(44.dp).background(Color(value),CircleShape),contentAlignment=Alignment.Center){
                    if(active)Symbol("check",if(key=="蓝")cloud else ink,25)
                }
            }
        }
    }
}

@Composable private fun Footer(d:Desk,item:Item) {
    Row(Modifier.fillMaxWidth().height(70.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        KeyButton("minus","缩小"){d.editFromPanel(item.id,"缩小")}
        KeyButton("plus","放大"){d.editFromPanel(item.id,"放大")}
        if(item.kind!=Kind.VIDEO){
            Tool("复制",Modifier.width(92.dp).height(60.dp),radius=26,tap={d.editFromPanel(item.id,"复制它")}){Title("复制")}
        }
        Tool(item.actionLabel,Modifier.weight(1f).height(66.dp),base=ice,radius=31,tap={
            if(item.kind.interactive || item.kind==Kind.VIDEO)d.activate(item.id)
            else d.editFromPanel(item.id,"向右旋转45度")
        }){
            Row(verticalAlignment=Alignment.CenterVertically) {
                Symbol(if(item.running || item.kind==Kind.VIDEO && item.playing)"pause" else "play",ink,24)
                Spacer(Modifier.width(11.dp))
                Title(item.actionLabel,23,ink,true)
            }
        }
    }
}

@Composable internal fun WorkshopPanel(d:Desk,eye:Float) {
    val panel=d.workshop ?:return
    if(d.services.panel!=null)return
    val shape=RoundedCornerShape(36.dp)
    SurfaceAt("workshop",eye,panel.point,.538f,522,736,panel.yaw){
        // Observe edits here. The other attachments and the spatial root stay in place.
        val revision=d.revision
        val item=remember(revision){d.selected}
        Column(Modifier.fillMaxSize().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xf526394c),Color(0xf3102034),Color(0xf321273f))))
            .border(1.5.dp,Brush.linearGradient(listOf(ice.copy(.5f),fine,violet.copy(.41f))),shape)
            .padding(24.dp)) {
            Row(Modifier.fillMaxWidth().height(54.dp),verticalAlignment=Alignment.CenterVertically){
                Symbol("layers",ice,38)
                Spacer(Modifier.width(13.dp))
                Title("建模工作台",30,cloud,true)
                Spacer(Modifier.weight(1f))
                KeyButton("notes","打开音乐盒"){d.openMusic()}
                Spacer(Modifier.width(10.dp))
                KeyButton(if(d.chimes.enabled)"volume" else "mute",if(d.chimes.enabled)"关闭音效" else "打开音效"){
                    d.chimes.allow(!d.chimes.enabled)
                }
                Spacer(Modifier.width(10.dp))
                KeyButton("settings","模型设置"){d.services.show()}
                Spacer(Modifier.width(10.dp))
                KeyButton("close","收起工作台",tap=d::closeWorkshop)
            }
            Spacer(Modifier.height(16.dp))
            Shelf(d,revision)
            Spacer(Modifier.height(16.dp))
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(fine))
            Spacer(Modifier.height(12.dp))
            if(item!=null){
                Row(Modifier.fillMaxWidth().height(55.dp),verticalAlignment=Alignment.CenterVertically){
                    Title(item.shortName(),26,cloud,true)
                    Spacer(Modifier.width(12.dp))
                    Title("宽 "+(item.size*100).roundToInt()+" cm",21,cool)
                    Spacer(Modifier.weight(1f))
                    KeyButton("undo","撤销",d.scene.canUndo){d.editFromPanel(null,"撤销")}
                }
                Spacer(Modifier.height(9.dp))
                if(item.kind==Kind.VASE)ProfileEditor(d,item) else TransformGrid(d,item)
                Spacer(Modifier.height(16.dp))
                Palette(d,item)
                Spacer(Modifier.weight(1f))
                Footer(d,item)
            } else {
                Column(Modifier.fillMaxWidth().weight(1f),verticalArrangement=Arrangement.Center,
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Sketch(Kind.VASE,ice,172,Profile.TRUMPET)
                    Spacer(Modifier.height(27.dp))
                    Title(if(d.scene.items.isEmpty())"先捏一个花瓶吧" else "点选一个物体",28,cloud,true)
                    Spacer(Modifier.height(12.dp))
                    Title(if(d.scene.items.isEmpty())"拖动轮廓，试试不同的瓶口和弧度" else "用声音或工作台继续编辑",21,cool)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                    if(d.scene.canUndo)KeyButton("undo","撤销"){d.editFromPanel(null,"撤销")}
                    if(d.guide==null)Tool("带我体验",Modifier.weight(1f).height(66.dp),tile,32,tap=d::startGuide){
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Symbol("play",ice,26)
                            Spacer(Modifier.width(6.dp))
                            Title("带我体验",23,cloud,true)
                        }
                    }
                    Tool("新建花瓶",Modifier.weight(1f).height(66.dp),ice,32,tap={d.createFromPanel(Kind.VASE)}){
                        Title("创建花瓶",24,ink,true)
                    }
                }
            }
        }
    }
}

private val keyNames=listOf("休止","Do","Re","Mi","Sol","La")
private val noteColors=listOf(fine,ice,Color(0xff8ad9ff),Color(0xffb1baff),Color(0xffe0bbfc),hot)

@Composable internal fun MusicPanel(d:Desk,eye:Float) {
    val m=d.music
    val panel=m.anchor ?:return
    if(d.services.panel!=null)return
    val shape=RoundedCornerShape(37.dp)
    SurfaceAt("music",eye,panel.point,.90f,900,516,panel.yaw){
        val bar=m.song
        val step=m.step
        Column(Modifier.fillMaxSize().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xf6203348),Color(0xf4142137),Color(0xf6322a4d))))
            .border(1.6.dp,Brush.linearGradient(listOf(ice.copy(.5f),fine,violet.copy(.52f))),shape)
            .padding(horizontal=28.dp,vertical=23.dp)) {
            Row(Modifier.fillMaxWidth().height(54.dp),verticalAlignment=Alignment.CenterVertically){
                Symbol("notes",ice,36)
                Spacer(Modifier.width(14.dp))
                Title("音乐盒",31,cloud,true)
                Spacer(Modifier.width(24.dp))
                Title("点格子写音符，再点一次留空",21,cool)
                Spacer(Modifier.weight(1f))
                KeyButton("layers","返回工作台",tap=d::openWorkshop)
                Spacer(Modifier.width(12.dp))
                KeyButton("close","收起音乐盒",tap=d::closeMusic)
            }
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                for(pitch in 5 downTo 1){
                    val tint=noteColors[pitch]
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.width(47.dp)){Title(keyNames[pitch],22,tint,true)}
                        for((column,n) in bar.notes.withIndex()){
                            val filled=n==pitch
                            val active=step==column
                            val base=when{
                                active && filled->cloud
                                filled->tint
                                active->tint.copy(.27f)
                                column%2==0->Color(0x1dddedff)
                                else->Color(0x11ddedff)
                            }
                            Tool("第${column+1}格 ${keyNames[pitch]}"+if(filled)" 已选" else "",
                                Modifier.width(88.dp).height(54.dp),base,16,active=filled && active,
                                tap={m.note(column,pitch)}){
                                Canvas(Modifier.size(32.dp)){
                                    val r=size.minDimension
                                    if(filled){
                                        drawCircle(ink,r*if(active).31f else .225f)
                                        if(active)drawCircle(tint,r*.14f)
                                    }else drawCircle(if(active)tint else tint.copy(.42f),.075f*r)
                                }
                            }
                            if(column!=7)Spacer(Modifier.width(10.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(67.dp),verticalAlignment=Alignment.CenterVertically){
                val transport=if(m.playing)"暂停" else "播放"
                Tool(transport,Modifier.width(148.dp).fillMaxHeight(),if(bar.empty)tile else ice,34,
                    enabled=!bar.empty,tap={if(m.playing)m.pause() else m.play()}){
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        val tint=if(bar.empty)dust else ink
                        Symbol(if(m.playing)"pause" else "play",tint)
                        Spacer(Modifier.width(9.dp))
                        Title(transport,25,tint,true)
                    }
                }
                Spacer(Modifier.width(17.dp))
                for((name,example) in listOf("星光" to Melody.stars,"涟漪" to Melody.waves)){
                    Tool("切换到"+name,Modifier.width(99.dp).height(58.dp),tile,29,
                        active=bar.notes==example.notes,tap={m.select(example)}){Title(name)}
                    Spacer(Modifier.width(12.dp))
                }
                Tool("清空音符",Modifier.width(97.dp).height(58.dp),tile,29,tap=m::clear){Title("清空")}
                Spacer(Modifier.weight(1f))
                KeyButton("minus","减慢速度",bar.bpm>60){m.tempo(-10)}
                Box(Modifier.width(139.dp),contentAlignment=Alignment.Center){Title("${bar.bpm} BPM",23,cloud,true)}
                KeyButton("plus","加快速度",bar.bpm<180){m.tempo(10)}
            }
        }
    }
}

/** Only shown after an explicit request. Never pin the instruction to a moving head. */
@Composable internal fun GuidePanel(d:Desk,eye:Float){
    val lesson=d.guide ?:return
    if(d.services.panel!=null)return
    val studio=d.workshop
    val music=d.music.anchor
    val anchor=when {
        studio!=null->Aim(studio.caption,viewer=studio.start.viewer)
        music!=null->music.copy(point=music.point.copy(y=music.point.y-.348f))
        else->d.guideAnchor
    }
    val total=Lesson.entries.size
    val index=lesson.ordinal+1
    SurfaceAt("lesson",eye,anchor.point,.83f,846,86,anchor.yaw) {
        val revision=d.revision
        val current=remember(revision){d.selected}
        val shape=RoundedCornerShape(42.dp)
        Row(Modifier.fillMaxSize().clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xf3173342),Color(0xf418243d))))
            .border(1.6.dp,ice.copy(.34f),shape)
            .padding(start=28.dp,end=17.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.width(85.dp),horizontalAlignment=Alignment.CenterHorizontally){
                Title("$index / $total",20,ice,true)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(fine)){
                    Box(Modifier.fillMaxWidth(index.toFloat()/total).fillMaxHeight().background(ice))
                }
            }
            Spacer(Modifier.width(25.dp))
            Box(Modifier.weight(1f)){
                val error=d.caption.takeIf{it.startsWith("未") || it.startsWith("请先") || it.startsWith("再点一次可")}
                Title(error ?:lesson.hint(current,d.music.song.empty),25,cloud,true)
            }
            KeyButton("close","退出演示，保留内容",tap=d::endGuide)
        }
    }
}
