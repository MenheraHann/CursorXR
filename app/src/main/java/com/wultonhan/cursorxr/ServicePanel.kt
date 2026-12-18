package com.wultonhan.cursorxr

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val snow = Color(0xfff7faff)
private val frost = Color(0xffc6d5eb)
private val ice = Color(0xffa9f0eb)
private val lilac = Color(0xffd0c5ff)
private val ink = Color(0xff0f2b36)
private val thin = Color(0x30e0f4ff)

@Composable private fun Label(
    value: String, size: Int = 21, color: Color = snow, bold: Boolean = false,
    lines: Int = 1, modifier: Modifier = Modifier
) {
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,lineHeight=(size*1.38f).sp,
        fontWeight=if(bold) FontWeight.SemiBold else FontWeight.Normal),
        maxLines=lines,overflow=TextOverflow.Ellipsis)
}

@Composable private fun Modifier.action(label: String, enabled: Boolean = true, onTap: () -> Unit): Modifier {
    val events = remember { MutableInteractionSource() }
    val hovered by events.collectIsHoveredAsState()
    val down by events.collectIsPressedAsState()
    return semantics { contentDescription=label }
        .background(when {
            !enabled -> Color(0x44192636)
            down -> Color(0x42ffffff)
            hovered -> Color(0x22ffffff)
            else -> Color.Transparent
        }).hoverable(events, enabled)
        .clickable(events,null,enabled,role=Role.Button,onClick=onTap)
}

@Composable private fun Button(
    label: String, main: Boolean=false, enabled: Boolean=true, quiet: Boolean=false, action: () -> Unit
) {
    val base = when {
        !enabled || quiet -> Color.Transparent
        main -> ice
        else -> Color(0x1bdeefff)
    }
    Box(Modifier.height(62.dp).clip(RoundedCornerShape(31.dp)).background(base)
        .action(label,enabled,action).padding(horizontal=if(quiet) 17.dp else 27.dp),
        contentAlignment=Alignment.Center) {
        Label(label,21,when { !enabled -> frost.copy(.6f);main -> ink; quiet -> frost;else -> snow },main)
    }
}

@Composable private fun Glyph(type:String, tint:Color, modifier:Modifier) {
    Canvas(modifier) {
        val u=size.minDimension/48f
        fun line(a:Float,b:Float,c:Float,d:Float,wide:Float=3f) =
            drawLine(tint, Offset(a*u,b*u),Offset(c*u,d*u),wide*u,StrokeCap.Round)
        when(type){
            "next" -> { line(17f,10f,31f,24f,4.3f);line(17f,38f,31f,24f,4.3f) }
            "close" -> { line(12f,12f,36f,36f,3.8f);line(36f,12f,12f,36f,3.8f) }
            "key" -> {
                drawCircle(tint,10.5f*u,Offset(30f*u,16f*u),style=Stroke(3.4f*u))
                line(22.5f,23.5f,6f,40f,3.4f);line(10f,36f,15.5f,41.5f,3.4f)
                line(15f,31f,19.5f,35.5f,3.4f)
            }
            else -> {
                val path=Path().apply {
                    moveTo(4*u,9*u)
                    cubicTo(3*u,6*u,6*u,4*u,9*u,5*u)
                    lineTo(40*u,16*u)
                    cubicTo(44*u,17*u,44*u,20*u,40*u,22*u)
                    lineTo(26*u,27*u);lineTo(20*u,41*u)
                    cubicTo(19*u,44*u,15*u,44*u,14*u,40*u)
                    close()
                }
                drawPath(path,tint)
                drawLine(Color.White.copy(.7f), Offset(7*u,8*u),Offset(25*u,26*u),1.8f*u,StrokeCap.Round)
            }
        }
    }
}

@Composable private fun Option(official:Boolean, title:String, sub:String, badge:String, action:()->Unit) {
    val tint=if(official)ice else lilac
    val rounded=RoundedCornerShape(26.dp)
    Row(Modifier.fillMaxWidth().height(118.dp).clip(rounded)
        .background(Brush.horizontalGradient(if(official)listOf(Color(0x345deee1),Color(0x125deee1))
            else listOf(Color(0x1dd2c6ff),Color(0x0cddd7ff))))
        .border(1.2.dp, if(official) ice.copy(.42f) else thin,rounded)
        .action(title,onTap=action).padding(horizontal=24.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(70.dp).background(tint.copy(.12f),RoundedCornerShape(21.dp)),
            contentAlignment=Alignment.Center){
            Glyph(if(official)"cursor" else "key",tint,Modifier.size(43.dp))
        }
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Label(title,27,bold=true)
                if(badge.isNotBlank()){
                    Spacer(Modifier.width(14.dp))
                    Label(badge,17,tint,true,modifier=Modifier.background(tint.copy(.13f),RoundedCornerShape(20.dp))
                        .padding(horizontal=12.dp,vertical=3.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Label(sub,20,frost)
        }
        Glyph("next",tint,Modifier.size(29.dp))
    }
}

@Composable internal fun ServicePanel(d: Desk, eye: Float) {
    val s=d.services
    val sheet=s.panel ?:return
    val height=when(sheet) { Sheet.PERSONAL->664; Sheet.PRIVACY->626;else->548 }
    // Recreate only this attachment on height changes, without touching the scene.
    key(height) {
        SurfaceAt("modelSettings", eye,d.sheetAt,1.08f,792,height,d.sheetYaw){
            val outline=RoundedCornerShape(42.dp)
            Column(Modifier.fillMaxSize().clip(outline).background(Brush.linearGradient(
                listOf(Color(0xf127394b),Color(0xee132132),Color(0xf11e233c))))
                .border(1.6.dp, Brush.linearGradient(listOf(Color(0x8fdffbff),thin,Color(0x37b3c5ff))),outline)
                .padding(horizontal=44.dp,vertical=28.dp)){
                Row(Modifier.fillMaxWidth().height(55.dp),verticalAlignment=Alignment.CenterVertically){
                    // Reserve the left edge for the actual flying glass model.
                    Spacer(Modifier.width(82.dp))
                    Label("CursorXR",24,ice,true)
                    Spacer(Modifier.weight(1f))
                    if(s.mode!=Mode.LOCAL && sheet==Sheet.CHOOSE) Label(s.mode.title+" 已选择",18,frost)
                    Spacer(Modifier.width(16.dp))
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(27.dp)).background(Color(0x1ceaf2ff))
                        .action("关闭设置",!s.busy) { s.close() },contentAlignment=Alignment.Center) {
                        Glyph("close",snow,Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(5.dp))
                Label(when(sheet) {
                    Sheet.CHOOSE -> "选择 AI 服务"
                    Sheet.OFFICIAL -> "比赛期间免费体验"
                    Sheet.PERSONAL -> "使用自己的 API"
                    Sheet.HELP -> if(s.issue==ServiceIssue.BUDGET)"免费体验额度暂时不足" else "官方服务暂不可用"
                    Sheet.PRIVACY -> "隐私与权限"
                },38,bold=true)
                Spacer(Modifier.height(24.dp))
                when(sheet) {
                    Sheet.CHOOSE -> {
                        if (s.edition.account != null)
                            Option(true,"使用官方 API","比赛期间免费体验，无需填写密钥","推荐"){ s.show(Sheet.OFFICIAL) }
                        else Option(true,"先离线体验","无需密钥，说「开始演示」或长按箭头","推荐"){ s.select(Mode.LOCAL) }
                        Spacer(Modifier.height(16.dp))
                        Option(false,"使用自己的 API","连接个人账户，费用由自己承担",if(s.hasPersonal)"已保存" else ""){
                            s.show(Sheet.PERSONAL)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Button("隐私与权限",quiet=true){s.show(Sheet.PRIVACY)}
                            Spacer(Modifier.weight(1f))
                            if(d.blocked) Button("授权麦克风"){ d.retryMic() }
                            else if(s.edition.account!=null) Button(if(s.mode==Mode.LOCAL)"先离线体验" else "切换到本地",quiet=true){ s.select(Mode.LOCAL) }
                        }
                    }
                    Sheet.OFFICIAL -> {
                        Label("比赛期间，CursorXR 开发者提供有限的共享 AI 额度。无需注册或付费，额度用完后仍可离线体验。",24,lines=3)
                        Spacer(Modifier.height(22.dp))
                        Label("头显本地转写。DeepSeek 会收到文字、近期对话、落点、物体摘要和打开的乐谱。录音与相机画面留在本地。",21,frost,lines=3)
                        Spacer(Modifier.weight(1f))
                        if(s.notice.isNotEmpty()) Label(s.notice,20,ice)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Button("返回",enabled=!s.busy){s.back()}
                            Button("隐私与权限",quiet=true){s.show(Sheet.PRIVACY)}
                            Spacer(Modifier.weight(1f))
                            Button("开始免费体验",true,!s.busy) {
                                if(s.edition.account == null) s.show(Sheet.HELP) else s.select(Mode.OFFICIAL)
                            }
                        }
                    }
                    Sheet.PERSONAL -> PersonalForm(s)
                    Sheet.HELP -> {
                        Label(if (s.issue==ServiceIssue.BUDGET) "你仍然可以用语音搭建物体、调整位置和播放本地影片。额度恢复后可继续免费体验。"
                            else "当前安装包没有配置比赛体验密钥。你仍可使用个人 API，或离线搭建物体、播放随包影片。",24,lines=3)
                        Spacer(Modifier.height(28.dp))
                        var contact by remember {mutableStateOf(false)}
                        if(s.edition.contact.isNotBlank()) {
                            if(contact) Label("开发者微信  "+s.edition.contact,24,ice,true)
                            else Button("联系开发者"){ contact=true }
                        }else Label("如需协助，请通过作品提交信息联系开发者。",21,frost,lines=2)
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Button("返回",quiet=true){s.back()}
                            Spacer(Modifier.weight(1f))
                            Button("使用个人 API"){s.show(Sheet.PERSONAL)}
                            Spacer(Modifier.width(14.dp))
                            Button("继续本地体验",true,!s.busy){s.select(Mode.LOCAL)}
                        }
                    }
                    Sheet.PRIVACY -> {
                        Label("麦克风在前台持续听取，可能识别旁人的话。说「停止聆听」可静音，点按光标恢复。打开设置时暂停收音。",22,lines=3)
                        Spacer(Modifier.height(18.dp))
                        Label("模型收到文字、近期对话、落点、物体位置与状态、瓶形和打开的乐谱。个人密钥只发给指定接口。切换服务清空对话。",22,frost,lines=3)
                        Spacer(Modifier.height(18.dp))
                        Label("手势、眼动、房间网格在本地处理。明确要求检测亮度时才申请相机。网页搜索会向对应网站发送搜索词。",22,frost,lines=3)
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth()){
                            Button("返回"){s.back()}
                            Spacer(Modifier.weight(1f))
                            Button("授权麦克风"){d.retryMic()}
                            Spacer(Modifier.width(12.dp))
                            Button("授权手眼与空间"){d.app.host?.get()?.retrySensors()}
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun InputRow(label:String, hint:String, value:String, secret:Boolean, enabled:Boolean,
                                 onEdit:(String)->Unit) {
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val radius=RoundedCornerShape(17.dp)
    Row(Modifier.fillMaxWidth().height(75.dp).background(Color(0x4a061120),radius)
        .border(1.5.dp,if(focused)ice else thin,radius).padding(horizontal=22.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Label(label,20,if(focused)ice else frost,modifier=Modifier.width(112.dp))
        BasicTextField(value=value,onValueChange={
            if(it.length <= if(secret)512 else 220)onEdit(it.trimEnd('\n','\r'))
        },modifier=Modifier.weight(1f).fillMaxHeight().onFocusChanged { focused=it.hasFocus },
            enabled=enabled,singleLine=true,
            textStyle=TextStyle(color=snow,fontSize=22.sp),cursorBrush=SolidColor(ice),
            visualTransformation=if(secret)PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions=KeyboardOptions(keyboardType=if(secret)KeyboardType.Password else KeyboardType.Ascii,
                imeAction=ImeAction.Done),
            keyboardActions=KeyboardActions(onDone={keyboard?.hide();focus.clearFocus()}),
            decorationBox={ inner ->
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterStart){
                    if(value.isEmpty()) Label(hint,20,frost.copy(.75f))
                    inner()
                }
            })
    }
    LaunchedEffect(focused,keyboard) { if(focused){withFrameNanos{}; keyboard?.show()} }
}

@Composable private fun ColumnScope.PersonalForm(s:Connections) {
    var base by remember { mutableStateOf(Account.DEEPSEEK) }
    var model by remember { mutableStateOf(Account.FLASH) }
    var key by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<Pair<String,String>?>(null) }
    var loading by remember { mutableStateOf(s.hasPersonal) }
    LaunchedEffect(s.hasPersonal) {
        saved=if (s.hasPersonal) s.savedDetails() else null
        saved?.let { (url,name) -> base=url;model=name }
        loading=false
    }
    val editable = !s.busy && !loading
    val matchesSaved = saved == (base to model) && s.hasPersonal && key.isEmpty()
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    fun blur(){keyboard?.hide();focus.clearFocus()}
    Label(if(matchesSaved) "已保存此接口和模型。填写新密钥可以替换原配置。"
        else "密钥在头显加密保存。更改接口地址后需重新输入密钥。",21,frost)
    Spacer(Modifier.height(18.dp))
    InputRow("API Key",if(matchesSaved)"已加密保存" else "请输入个人密钥",key,true,editable){
        remove=false;key=it; s.edit()
    }
    Spacer(Modifier.height(12.dp))
    InputRow("接口地址","HTTPS 兼容接口",base,false,editable){
        if(base!=it) key=""
        remove=false;base=it; s.edit()
    }
    Spacer(Modifier.height(12.dp))
    InputRow("模型名称","模型 ID",model,false,editable){remove=false;model=it; s.edit()}
    Spacer(Modifier.height(15.dp))
    Label(when {
        s.testing -> "正在测试连接，取消后不会保存本次输入。"
        s.busy || loading -> "正在处理，请稍候…"
        s.notice.isNotEmpty() -> s.notice
        s.hasPersonal && saved == null -> "无法读取已保存的配置，请重新填写并测试。"
        else -> "测试会发送虚构指令，可能计费。使用时发送文字、近期对话、场景摘要和打开的乐谱。请确认接口可信。"
    },19,if(s.notice.isNotEmpty())ice else frost,lines=2)
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Button("返回",enabled=!s.busy,quiet=true){blur();s.back()}
        if (s.hasPersonal) {
            Button(if(remove)"确认清除" else "清除密钥",enabled=!s.busy,quiet=true){
                if(!remove) remove=true else {blur(); key="";s.forget();remove=false}
            }
        }
        Spacer(Modifier.weight(1f))
        if (s.testing) {
            Button("取消测试",true){blur();s.cancelTest()}
        } else if(matchesSaved) {
            Button("使用已保存的配置",true,editable){blur();s.select(Mode.PERSONAL)}
        } else {
            Button("测试连接",main=!s.verified,enabled=editable && key.isNotBlank()) {
                blur();s.test(base,model,key)
            }
            Spacer(Modifier.width(12.dp))
            Button("保存并使用",main=s.verified,enabled=editable && s.verified){blur();s.saveTested()}
        }
    }
}
