package com.wultonhan.cursorxr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.webkit.WebView
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal class Desk(val app:CursorApp,private val scope:CoroutineScope, exchange:Exchange=Https, edition:Edition=Edition.read(app)) {
    val scene=Scene()
    var at=center
    var revision by mutableIntStateOf(0)
    val pats=PatSensor()
    val chimes=Chimes(app)
    val music=MusicBox(scope,chimes,::abortRequest,::advance)
    var guide by mutableStateOf<Lesson?>(null)
        private set
    var guideAnchor=Aim(center)
        private set
    private var priorIds=emptySet<Int>()
    private var guideFocus=GuideFocus()
    var workshop by mutableStateOf<Workshop?>(null)
        private set
    var closeUp:Pt?=null
        private set
    private var firstTouch=true
    private var stroke:Scene.UndoGroup?=null
    private var strokeAt=0L
    private val flight = FlightCommands()
    val cruising get() = flight.cruising
    val lapRequest get() = flight.lapRequest
    val holdRequest get() = flight.holdRequest
    var listening=false
    var thinking=false
    var dragging=false
    var speaking=false
    var active by mutableStateOf(false)
    val room=RoomSense()
    var roomEnabled by mutableStateOf(true)
    val senses=Perception(room)
    private val camera by lazy { CameraSense(app) }
    private var sampling:Job?=null
    var scanLines:List<SurfaceLine>?=null
        private set
    private var scanJob:Job?=null
    private var fixedLook:Aim?=null
    private var turnView:ViewAxes?=null
    var captionAt by mutableStateOf(center)
    var captionYaw by mutableFloatStateOf(0f)
    var muted=false
    var blocked by mutableStateOf(false)
    var pointing:Aim?=null
    private var preview:Aim?=null
    private var planningAt:Aim?=null
    val indicated get()=preview ?: planningAt ?: pointing
    private val replies=ReplyVoice(app) { if(active && services.panel==null) report(it) }
    private var discardEcho=false
    val pages=mutableStateListOf<Page>()
    private var activeKey=0
    val page get()=pages.firstOrNull{it.key==activeKey} ?: pages.lastOrNull()
    val webViews=mutableMapOf<Int,WebView>()
    var caption by mutableStateOf("")
    private var timer:Job?=null
    private var subtitles=false
    private var pageId=0
    var indicatePage=false
    var errorUntil=0L
    var message=""
        set(value){field=value;if(value.startsWith("未")||value.contains("出错")||value.contains("异常")) errorUntil=clock()+650}
    val selected get() = scene.items.find{it.id==scene.selected}
    private var request:Job?=null
    private val refs=References()
    private val speech=Utterance()
    private val memory = Memory()
    private var turnAccount: Account? = null
    private var startedTurn = false
    var sheetAt by mutableStateOf(center)
    var sheetYaw by mutableFloatStateOf(0f)
    private var currentFilm: Film? = null
    private var reportedPlayback = "未播放"
    val filmState get() = scene.items.firstOrNull { it.kind == Kind.VIDEO }?.let { movie ->
        if (currentFilm?.matches(movie) == true) reportedPlayback else "准备中"
    } ?: "未播放"
    private val pageStates = mutableMapOf<Int,String>()
    val services = Connections(app, scope, ::hideInput, ::resume, ::resetSession, ::report, exchange, edition)
    private fun resetSession() {
        abortRequest()
        replies.stop()
        memory.clear()
        turnAccount = null
        startedTurn = false
    }
    private fun hideInput() {
        guide=null
        music.close()
        workshop=null;closeUp=null;pats.reset();endStroke()
        abortRequest()
        replies.stop()
        listening=false; speaking=false
        voice.cancel()
        refs.clear(); pointing=null
        hideScan(); stopCamera()
        caption=""; timer?.cancel()
        positionPanel()
        revision++
    }
    fun positionPanel() {
        sheetAt = ahead(senses.look,1.22f,-.04f)
        sheetYaw = Aim(sheetAt,viewer=senses.viewer).yaw
    }
    fun recenter() {
        guide=null
        abortRequest()
        replies.stop()
        resetPerception()
        workshop=null
        music.close()
        positionPanel()
        revision++
    }
    fun mediaStatus(sender: Film, state: String) {
        if (scene.items.none(sender::matches)) return
        if (state == "准备中") currentFilm = sender
        if (currentFilm === sender) reportedPlayback = state
    }
    fun pageStatus(key: Int, state: String) {
        if (pages.any { it.key == key }) pageStates[key] = state
    }
    private val voice=Voice(app,{hear(it,false)},{hear(it,true)},{
        listening=false;blocked=true;message=it
        Log.w("CursorXR","Offline input unavailable: "+it)
    })
    val voiceLevel get() = voice.level
    val processing get() = thinking || (speaking && voice.settling) || sampling?.isActive == true ||
        (scanJob?.isActive == true && scanLines == null)
    private fun clock()=SystemClock.uptimeMillis()
    private fun micGranted()=app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    fun resume(){
        active=true
        if (blocked && micGranted()) blocked=false
        services.resume()
        if (services.panel != null || muted || listening) return
        if (app.host?.get()?.ask(listOf(Manifest.permission.RECORD_AUDIO, HAND_PERMISSION)) == true) return
        if(!micGranted()){
            blocked=true
            report("麦克风未开启 · 点箭头打开设置，长按可建模")
            return
        }
        blocked=false
        listening=true
        speech.reset();refs.clear();discardEcho=false
        startedTurn=false
        revision++
        voice.startContinuous()
    }
    fun suspendInput(){
        active=false
        guide=null
        music.close()
        chimes.pause()
        endStroke()
        replies.stop()
        services.pause()
        listening=false
        speaking=false
        voice.cancel()
        abortRequest()
        resetPerception()
        timer?.cancel();caption=""
    }
    fun retry(){
        if(!active || services.panel != null)return
        if(replies.playing) { replies.stop();return }
        if(muted) { muted=false; resume() } else services.show()
    }

    fun arrowContact(hold:Boolean) {
        if(!active || services.panel!=null)return
        if(hold) {
            if(workshop!=null)closeWorkshop() else openWorkshop()
        } else if(replies.playing || guide==null && workshop==null && !music.visible && (muted || blocked || !listening))retry()
        else pats.click(clock(),senses.viewer)?.let(::greet)
    }
    private fun greet(pat:Pat) {
        val cue=when(pat.pitch){ 1->Cue.TAP_MID;2->Cue.TAP_HIGH;else->Cue.TAP_LOW }
        chimes.play(cue,pat.direction.x)
        advance(Lesson.HELLO)
        if(firstTouch && !thinking && !speaking && workshop==null && !music.visible && guide==null){
            firstTouch=false
            caption("长按箭头打开工作台",2100L,true)
        }
    }
    private fun approach(){
        workshop=null
        music.close()
        endStroke()
        closeUp=ahead(senses.look,.56f,-.005f)
        revision++
        chimes.play(Cue.START)
    }
    fun startGuide(){
        if(!active || services.panel!=null || dragging)return
        if(scene.items.size>17){
            report("演示需要三个空位，请先删除几个物体")
            return
        }
        abortRequest()
        replies.stop()
        caption=""
        timer?.cancel()
        guideAnchor=Aim(ahead(senses.look,1.12f,-.338f),viewer=senses.viewer)
        priorIds=scene.items.mapTo(mutableSetOf()){it.id}
        guideFocus=GuideFocus()
        guide=Lesson.HELLO
        firstTouch=false
        approach()
    }
    fun endGuide(){
        if(guide==null)return
        guide=null
        if(closeUp!=null){closeUp=null;revision++}
    }
    /** During practice each checked tile reselects its own model. A stale gaze press
     * as the ray crosses between a panel and a 3D object must not duplicate it. */
    fun practiceModel(kind:Kind):Item?=if(guide==null)null else
        scene.items.firstOrNull{it.kind==kind && it.id !in priorIds}

    private fun advanceFromScene(){
        val lesson=guide ?:return
        val kind=when {
            lesson.requires(Kind.VASE)->Kind.VASE
            lesson.requires(Kind.ROCKET)->Kind.ROCKET
            lesson.requires(Kind.WINDMILL)->Kind.WINDMILL
            else->return
        }
        val item=practiceModel(kind)
        val need=when(kind){
            Kind.VASE->Lesson.POT
            Kind.ROCKET->Lesson.ROCKET
            else->Lesson.MILL
        }
        if(item==null){
            guide=need
        }else if(lesson==need){
            advance(lesson)
        }else if(item.running && lesson in setOf(Lesson.SPIN,Lesson.LAUNCH,Lesson.WIND)){
            advance(lesson)
        }
    }
    private fun advance(event:Lesson){
        val current=guide ?: return
        when{
            current==Lesson.LISTEN && event==Lesson.LISTEN ->{
                guide=null
                report("完成了！现在可以自由改音、调速或继续建模")
            }
            event==Lesson.MUSIC && current<Lesson.MUSIC ->guide=Lesson.COMPOSE
            event==Lesson.HOLD && current<Lesson.HOLD ->guide=Lesson.POT
            event==Lesson.HOLD && current>Lesson.MUSIC ->guide=null
            else->guide=current.after(event)
        }
    }
    fun openWorkshop(){
        if(!active || services.panel!=null)return
        abortRequest()
        music.close()
        closeUp=null
        endStroke()
        workshop=Workshop.place(senses.look,selected)
        advance(Lesson.HOLD)
        chimes.play(Cue.START)
        revision++
    }
    private fun showMusic(score:Melody?=null){
        workshop=null
        endStroke()
        closeUp=null
        music.show(senses.look,score)
        advance(Lesson.MUSIC)
        chimes.play(Cue.START)
        revision++
    }
    fun openMusic(){
        if(!active || services.panel!=null)return
        abortRequest()
        showMusic()
    }
    fun closeMusic(){
        if(!music.visible)return
        endGuide()
        music.close()
        chimes.play(Cue.RELEASE)
        revision++
    }
    private fun musical(action:MusicCommand) {
        when(action){
            MusicCommand.OPEN->openMusic()
            MusicCommand.CLOSE->closeMusic()
            MusicCommand.PLAY->{
                if(!music.visible)showMusic()
                if(music.song.empty)report("先点几个格子写音符") else music.play()
            }
            MusicCommand.PAUSE->music.pause()
            MusicCommand.FASTER->music.tempo(10)
            MusicCommand.SLOWER->music.tempo(-10)
            MusicCommand.STARS->music.select(Melody.stars)
            MusicCommand.WAVES->music.select(Melody.waves)
        }
    }
    fun closeWorkshop() {
        endGuide()
        endStroke()
        workshop=null
        chimes.play(Cue.RELEASE)
        revision++
    }
    fun createFromPanel(kind:Kind) {
        val location=workshop ?:return
        if(!kind.interactive || !active || services.panel!=null || dragging)return
        abortRequest()
        endStroke()
        practiceModel(kind)?.let{
            pick(it.id)
            advanceFromScene()
            return
        }
        runCommand("创建"+kind.label,location.creation(scene.items,kind))
    }
    fun editFromPanel(id:Int?,command:String) {
        if(workshop==null || !active || services.panel!=null || dragging)return
        if(id!=null && selected?.id!=id)return
        abortRequest()
        endStroke()
        val target=selected
        val aim=if(command=="复制它" && target!=null)
            workshop?.creation(scene.items,target.kind,target.size) else null
        runCommand(command,aim ?:Aim(at,viewer=senses.viewer,view=ViewAxes.capture(senses.look)))
    }
    fun activate(id:Int,gaze:Boolean=false) {
        if(!active || services.panel!=null || dragging)return
        val item=selected?.takeIf{it.id==id}?:return
        val from=guide
        if(guideFocus.refocus(item,from,gaze,clock())){
            caption("再点一次可"+item.actionLabel+"，或继续操作工作台",1150L,true)
            return
        }
        val action=when{
            item.kind.interactive -> if(item.running)"停掉它" else "启动它"
            item.kind==Kind.VIDEO -> if(item.playing)"暂停播放" else "继续播放"
            else -> return
        }
        abortRequest()
        if(runCommand(action,Aim(at)) && gaze && from!=null && !item.running){
            selected?.let { guideFocus.started(it,from,guide,clock()) }
        }
    }
    fun beginStroke(id:Int):Boolean {
        if(!active || workshop==null || services.panel!=null || dragging ||
            selected?.let{it.id==id && it.kind==Kind.VASE}!=true)return false
        abortRequest()
        stroke=Scene.UndoGroup()
        strokeAt=0L
        return true
    }
    fun shape(id:Int,profile:Profile,finish:Boolean=false) {
        val group=stroke ?:return
        val ms=clock()
        if(!finish && ms-strokeAt<72L)return
        if(scene.sculpt(id,profile,group)) {
            if(practiceModel(Kind.VASE)?.id==id)advance(Lesson.SHAPE)
            if(strokeAt==0L)chimes.play(Cue.PAINT)
            strokeAt=ms
            message="已更新花瓶轮廓"
            indicatePage=false
            revision++
        }
        if(finish)endStroke()
    }
    fun endStroke(){stroke=null}
    fun useProfile(id:Int,profile:Profile){
        if(beginStroke(id))shape(id,profile,true)
    }
    fun retryMic() {
        muted=false
        app.host?.get()?.retryMic()
    }
    private fun abortRequest(){
        request?.cancel();request=null;thinking=false;planningAt=null;preview=null
    }
    private fun stopCamera(){
        sampling?.cancel()
        if(sampling!=null)camera.stop()
        sampling=null
    }
    private fun hideScan(){
        scanJob?.cancel()
        scanJob=null
        scanLines=null
    }
    private fun showScan(){
        hideScan()
        val viewer=senses.viewer
        scanJob=scope.launch {
            val result=withContext(Dispatchers.Default){room.outline(viewer)}
            ensureActive()
            if(result.isEmpty()){report("没有可显示的表面 · "+room.status());return@launch}
            scanLines=result
            report(room.status()+" · 轮廓显示 8 秒")
            delay(8000)
            scanLines=null
        }
    }
    fun resetPerception(){
        closeUp=null
        pats.reset()
        hideScan()
        stopCamera()
        refs.clear();fixedLook=null;pointing=null;senses.clear()
        room.clear()
    }
    fun onLook(pose:LookPose?){
        senses.look=if(active)pose else null
    }
    fun point(ray:FingerRay?,hands:List<HandSample>){
        senses.hands=if(active)hands else emptyList()
        val allow=active && !dragging && !music.visible && stroke==null && services.panel==null &&
            (closeUp!=null || pats.center?.let{ptDistance(it,senses.viewer)<.98f}==true)
        pats.sample(clock(),hands,allow)?.let(::greet)
        pointing=if(active && !dragging && !music.visible && ray!=null && stroke==null)senses.ray(ray,scene.items,pages) else null
        pointing?.let{refs.sample(it,clock())}
    }
    private fun report(text:String)=caption(text,3600L,true)
    private fun caption(text:String,hold:Long=2200L,requested:Boolean=false){
        if(!subtitles && !requested)return
        captionAt=ahead(senses.look,1.18f,-.32f)
        captionYaw=Aim(captionAt,viewer=senses.viewer).yaw
        timer?.cancel()
        caption=text.take(120)
        timer=scope.launch {delay(hold);caption=""}
    }
    private fun hear(text:String,final:Boolean){
        if(!listening || !active)return
        if(text.isBlank()){
            if(!final){
                speech.reset();refs.begin();fixedLook=null;speaking=false;startedTurn=false;turnAccount=null
                discardEcho=false;preview=null
            }
            return
        }
        if(discardEcho || replies.suppressInput){
            // Keep the whole contaminated utterance out of the model, including the
            // trailing segment that the recognizer may finalize after playback ends.
            discardEcho=true
            if(final)when(text.trimEnd('。','！')){
                "停","停下","打住","不要说了","停止播报" -> replies.stop()
                "关闭语音回复","关闭播报" -> { replies.close();report("语音回复已关闭") }
                "静音","闭麦","停止聆听" -> { replies.stop();execute("静音",Aim(at),true) }
            }
            return
        }
        if (!startedTurn) {
            startedTurn = true
            turnView=ViewAxes.capture(senses.look)
            turnAccount = services.planner
        }
        if (!final && text in setOf("停","停下","取消","停止","算了") && thinking) abortRequest()
        speaking=!final
        val now=clock()
        val gaze=senses.gaze(scene.items,pages)
        if(fixedLook==null)fixedLook=gaze
        val fallback=gaze?:Aim(at)
        val command=spokenIntent(text,page!=null)
        refs.observe(command,fallback,now)
        preview=if(!final && previewIntent(command)) refs.preview(command,fallback,now) else null
        caption(text)
        for(clause in speech.feed(command,final,modelFirst=turnAccount!=null)){
            if(!listening)return
            execute(clause,refs.take(clause,fallback,now),final)
        }
    }
    private fun senseCommand(s:String):Boolean {
        val query=s.removePrefix("请").removePrefix("帮我")
        when(query){
            "感知状态","检查感知","查看感知","检查权限","权限状态"->{
                val eye=when(senses.look?.eyes){true->"眼动";false->"头向";null->"无视线"}
                val cam=if(app.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)"相机已授权" else "相机未授权"
                report("$eye · ${senses.hands.size}只手 · ${room.status()} · $cam")
            }
            "显示空间网格","显示网格","显示房间轮廓","显示房间","显示扫描结果","显示房间网格"->showScan()
            "关闭网格","隐藏网格","关闭空间网格","隐藏房间轮廓"->hideScan()
            "空间状态","房间状态","扫描结果","扫描进度","空间信息","房间信息"->report(room.status())
            "我指的是什么","我指着什么","我指的是哪里","我指哪里","我指的哪里"->report(senses.describe(refs.live(clock()),scene.items))
            "我在看哪里","我在看什么","我看的是哪里","我看的是什么","我在看哪儿"->report(senses.describe(fixedLook?:senses.gaze(scene.items,pages),scene.items))
            "我的手在哪里","手的位置","双手位置","手部状态"->report(senses.handReport())
            "相机状态","摄像头状态"->report(camera.status())
            "检测环境亮度","检测画面亮度","测一下亮度","检查环境亮度","采样相机"->{
                if (app.host?.get()?.ask(listOf(Manifest.permission.CAMERA)) == true) {
                    report("允许相机后再说「检测环境亮度」")
                    return true
                }
                if(sampling?.isActive==true){report("正在检测画面亮度");return true}
                report("正在检测画面亮度")
                sampling=scope.launch {
                    val result=camera.sample()
                    ensureActive()
                    if(active && listening)report(result)
                }
            }
            "关闭相机","停止检测亮度","关闭摄像头"->{stopCamera();report("已停止相机采样")}
            "扫描房间","开始扫描房间","扫描空间","打开空间感知","开启空间感知","重建房间"->{
                roomEnabled=true
                if(app.checkSelfPermission(ROOM_PERMISSION)!=PackageManager.PERMISSION_GRANTED)
                    if (app.host?.get()?.ask(listOf(ROOM_PERMISSION)) != true)
                        report("空间未授权，可说「重新申请权限」") else report("授权后请环顾四周")
                else report("请缓慢环顾四周 · "+room.status())
            }
            "关闭空间感知","停止扫描","停止扫描房间"->{
                hideScan()
                roomEnabled=false
                room.clear("未开启")
                refs.clear();fixedLook=null;pointing=null
                report("已停止扫描并释放房间数据")
            }
            "重新申请权限","重新申请感知权限"->{app.host?.get()?.retrySensors()}
            "停止共享空间","关闭空间共享"->{report("未共享额外的房间或关节数据")}
            "关闭所有网页","关闭全部网页"->{
                pages.clear();pageStates.clear();indicatePage=false;revision++
            }
            else->return false
        }
        return true
    }
    private fun execute(text:String,original:Aim,final:Boolean){
        // A flight request can coexist with an in-flight scene plan.
        if(final && flight.handle(text)){
            if(closeUp!=null){closeUp=null;revision++}
            return
        }
        var s=withoutAddress(text).replace(Regex("[，。！、,\\s]"),"").trimEnd('吧','啊')
        if(s.isEmpty())return
        when (serviceAction(s)) {
            ServiceAction.STATUS -> {
                if (final) {
                    report(services.status)
                    services.refresh()
                }
                return
            }
            ServiceAction.SETTINGS -> { if(final)services.show(); return }
            ServiceAction.OFFICIAL -> { if(final)services.show(
                if (services.edition.account == null) Sheet.HELP else Sheet.OFFICIAL); return }
            ServiceAction.PERSONAL -> { if(final)services.show(Sheet.PERSONAL); return }
            ServiceAction.LOCAL -> {
                if (final) { abortRequest(); services.select(Mode.LOCAL) }
                return
            }
            null -> Unit
        }
        abortRequest()
        if(s in setOf("打开语音回复","开启语音回复","打开语音播报","开启播报","打开播报")){
            if(final)replies.enable()
            return
        }
        if(s in setOf("关闭语音回复","关闭语音播报","关闭播报","停止播报")){
            if(final){replies.close();report("语音回复已关闭")}
            return
        }
        if(s in listOf("闭麦","静音","关闭麦克风","关掉麦克风","停止聆听","停止监听","别听了","停止收音")){
            replies.stop();muted=true;listening=false;speaking=false;voice.cancel();stopCamera();caption="";return
        }
        if(refusal.containsMatchIn(s)) { message="已取消";return }
        if(s in listOf("打开字幕","开启字幕","显示字幕","显示识别结果","打开语音字幕")){
            subtitles=true;caption("已开启语音字幕");return
        }
        if(s in listOf("关闭字幕","隐藏字幕","关掉字幕","关字幕")){
            subtitles=false;caption="";return
        }
        if(final && senseCommand(s))return
        if(final && guide!=null && s in setOf("退出演","接束演示","结束演视","退出演视")){
            endGuide()
            return
        }
        if(final)musicCommand(s,music.visible)?.let { musical(it);return }
        if(final && turnAccount==null && compositionRequest(s)){
            val calm=Regex("慢|柔|静|舒缓|平和").containsMatchIn(s)
            showMusic(if(calm) Melody.waves else Melody.stars)
            report("已载入本地示例「"+(if(calm)"涟漪" else "星光")+"」，点播放试听")
            return
        }
        if(final)studioCommand(s)?.let { action->
            when(action){
                StudioCommand.OPEN->openWorkshop()
                StudioCommand.CLOSE->if(workshop!=null)closeWorkshop()
                StudioCommand.GREET->{
                    if(guide!=Lesson.HELLO && guide!=Lesson.HOLD)endGuide()
                    approach()
                }
                StudioCommand.RETURN->{endGuide();pick(null,ahead(senses.look))}
                StudioCommand.TOUR->startGuide()
                StudioCommand.EXIT_TOUR->endGuide()
                StudioCommand.MUTE_EFFECTS-> {chimes.allow(false);report("互动音效已关闭")}
                StudioCommand.ENABLE_EFFECTS-> {chimes.allow(true);report("互动音效已打开")}
            }
            return
        }
        if(dragging || stroke!=null) { if(final)report("请先松手，再说一次");return }
        val requestPlace=placement(s)
        s=requestPlace.text
        var aim=if(requestPlace.useLook) fixedLook?:senses.gaze(scene.items,pages)?:run {
            report("没有可用的视线或头部方向");return
        } else original
        if(requestPlace.surface!=null){
            if (app.checkSelfPermission(ROOM_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                app.host?.get()?.ask(listOf(ROOM_PERMISSION))
                report("空间授权后请环顾四周，再说一次")
                return
            }
            aim=namedTarget(room,requestPlace.surface,aim,fixedLook)?:run{
                report("未找到"+requestPlace.surface+" · "+room.status())
                return
            }
        }
        if(s in listOf("来这里","到这里","去那里")){pick(null,aim.point);return}
        if(s.contains("星空场景")) {message="未听清";return}
        val target=systemCommand(s)
        if(target!=null){
            if(!final)return
            val intent=when(target){
                SystemTarget.HOME -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                SystemTarget.SETTINGS -> Intent(android.provider.Settings.ACTION_SETTINGS)
                SystemTarget.WIFI -> Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching{ checkNotNull(app.host?.get()).startActivity(intent) }
                .onSuccess{ Log.i("CursorXR","Launched "+target) }
                .onFailure{ message="未能打开系统页面";Log.w("CursorXR","No handler for "+target) }
            return
        }
        val pagePhrase=if(aim.pageKey!=null && Regex("这个|那个|它|我指的").containsMatchIn(s) && !s.contains("网页") && !s.contains("页面"))
            s.replace(Regex("这个|那个|它|我指的"),"网页") else s
        val webCmd=webCommand(pagePhrase)
        val token=turnAccount
        // Device controls and explicit external navigation remain local. A model can only
        // open an in-app page. Destructive operations never come from a model response.
        if(webCmd!=null && (token==null || webCmd.action!=PageAction.OPEN)){
            if(final)browse(webCmd,webAim(webCmd,aim,requestPlace.specific))
            return
        }
        clarifyTarget(s,scene.items)?.let { report(it);return }
        if(token!=null && final && !localSceneControl(s) && mechanism(s)==null && sculpture(s)==null){
            val pointed=aim.hit!=null && Regex("这个|那个|我指的|指着的").containsMatchIn(s)
            val targetAim=(if(pointed)aim else sceneAim(aim,requestPlace.specific)).copy(view=turnView)
            val pageAim=webAim(WebCommand(PageAction.OPEN),aim,requestPlace.specific)
            // Use the normalized placement only when a real named surface was resolved here.
            val phrase=if(requestPlace.surface!=null || requestPlace.useLook)s else text
            if (token !== services.planner) {
                report("服务状态已变化，请再说一次")
                return
            }
            askModel(Task(phrase,targetAim,pageAim),token)
            return
        }
        if(s.contains("浏览器") || s.contains("网页") || s.contains("页面") || s.contains("搜索")){
            message="未支持这条网页指令";return
        }
        val hitId=aim.hit
        if(hitId!=null && directed(s)) {
            if(!scene.select(hitId)){message="未找到目标";return}
            revision++
        }
        val command=s.replace("我指着的","这个").replace("我指的","这个").replace("指着的","这个")
        runCommand(command,sceneAim(aim,requestPlace.specific).copy(view=turnView))
    }

    private fun sceneAim(aim:Aim,specific:Boolean):Aim {
        if(specific || aim.input=="hand")return aim
        val front=ahead(senses.look)
        if(senses.look!=null && ptDistance(front,at)>.65f)
            return Aim(front,input=if(senses.look?.eyes==true)"eye" else "head",viewer=senses.viewer)
        return Aim(at,viewer=senses.viewer)
    }

    private fun webAim(op:WebCommand,aim:Aim,specific:Boolean):Aim {
        if(op.action!=PageAction.OPEN || specific || aim.input=="hand")return aim
        val front=ahead(senses.look,1.32f,if(scene.items.isEmpty())0f else .36f)
        val angle=Aim(front,viewer=senses.viewer).yaw
        val dx=when(pages.size){1->-.93f;2->.93f;else->0f}
        return Aim(front.copy(x=front.x+dx*kotlin.math.cos(angle),z=front.z-dx*kotlin.math.sin(angle)),viewer=senses.viewer)
    }

    private fun askModel(task: Task, account: Account) {
        var seen = revision
        fun current() = active && revision == seen && services.planner === account
        thinking = true
        planningAt = task.aim.takeIf { it.input=="hand" || previewIntent(task.text) }
        request = scope.launch {
            try {
                if (!services.available(account) || !current()) {
                    if (active && services.panel == null) report("本次没有执行 · " + services.status)
                    return@launch
                }
                val history = memory.recent(clock())
                val group = Scene.UndoGroup()
                var outcome = Receipt(false, "没有执行")
                val affected = linkedSetOf<Int>()
                while (task.canContinue && current()) {
                    val snapshot = spatialSnapshot(task.aim, scene, pages.size, filmState,
                        pageStates[activeKey] ?: "未知",music.song.takeIf{music.visible})
                    val input = task.next(snapshot, history)
                    val ids = scene.items.mapTo(mutableSetOf()) { it.id }
                    val proposal = withContext(Dispatchers.IO) { services.api.plan(account, task.text, input, ids) }
                    ensureActive()
                    if (!current()) return@launch
                    services.success()
                    val batch = if (affected.isEmpty()) bindDirectHit(task.text,task.aim,proposal,scene.items) else proposal
                    if (batch == null) {
                        outcome = Receipt(false,"指向和模型选择不一致，请指向目标再说一次")
                        break
                    }
                    if (!task.accept(batch)) {
                        outcome = Receipt(false,"已拦截重复操作或超长任务", affected.toList())
                        break
                    }
                    if (batch.reply.isNotEmpty()) {
                        outcome = Receipt(true,batch.reply,affected.toList())
                        caption(batch.reply,5800L,true)
                        if (!speaking && listening) replies.speak(batch.reply)
                        break
                    }
                    if(batch.melody!=null){
                        showMusic(batch.melody)
                        seen=revision
                        outcome=Receipt(true,"已写入音乐盒，点播放试听")
                        task.record(batch,outcome)
                        report(outcome.detail)
                        break
                    }
                    if (batch.count == 0) {
                        if (affected.isEmpty()) outcome = Receipt(false,"没有执行操作，请再具体说一点")
                        break
                    }
                    if (batch.web != null && pages.size >= 3) {
                        outcome = Receipt(false,"已打开三个网页，请先关闭一个")
                        break
                    }
                    val before = scene.items
                    val result = if (batch.actions.isNotEmpty()) {
                        changedScene(scene.executeSteps(batch.actions,task.aim,group),task.aim)
                    } else ""
                    seen = revision
                    if (result.startsWith("未")) {
                        outcome = Receipt(false,result,retryable=true)
                        task.record(batch,outcome)
                        if (task.canContinue) continue
                        break
                    }
                    val edited = scene.items.filter { it !in before }.map { it.id }
                    affected.addAll(edited)
                    if (edited.isEmpty()) scene.selected?.let { affected.add(it) }
                    val web = batch.web
                    if (web != null) browse(web,task.pageAim)
                    seen = revision
                    val video = scene.items.firstOrNull { it.id in edited && it.kind == Kind.VIDEO }
                    val desired = if(video?.playing == true) "播放中" else "已暂停"
                    val pageKey = activeKey
                    if (web != null || video != null) {
                        withTimeoutOrNull(6500L) {
                            while (current() && ((web != null && pageStates[pageKey] == "正在加载") ||
                                (video != null && filmState !in setOf(desired,"播放出错")))) delay(50)
                        }
                        ensureActive()
                        if (!current()) return@launch
                    }
                    val pageOk = web == null || pageStates[pageKey] == "已加载"
                    val movieOk = video == null || filmState == desired
                    val detail = when {
                        !movieOk -> "已放置视频屏，尚未确认播放状态"
                        !pageOk -> "已放置网页，尚未确认加载成功"
                        web != null -> if (web.url?.contains("search") == true || web.url?.contains("?") == true)
                            "已打开搜索结果" else "已打开网页"
                        else -> result
                    }
                    outcome = Receipt(pageOk && movieOk,detail,affected.toList())
                    task.record(batch,outcome)
                    if (!outcome.ok || !batch.more) break
                    if (!task.canContinue) outcome = Receipt(false,"已到单次任务上限，请继续下达指令",affected.toList())
                }
                ensureActive()
                if (current()) {
                    memory.remember(clock(), task.text, outcome)
                    if (!outcome.ok) report(outcome.detail)
                }
            } catch(e:CancellationException){throw e}
            catch(e:Exception){
                ensureActive()
                if(!current())return@launch
                val reason=e.issue()
                Log.w("CursorXR","Model unavailable: "+reason.name)
                services.fail(reason)
            } finally { if(isActive) { thinking=false;planningAt=null } }
        }
    }

    private fun runCommand(text:String,aim:Aim):Boolean {
        val answer = changedScene(scene.execute(text,aim), aim)
        if (answer.startsWith("未") || answer=="已撤销") report(answer)
        return !answer.startsWith("未")
    }
    private fun changedScene(answer:String,aim:Aim):String {
        message=answer
        if(!answer.startsWith("未")){
            closeUp=null
            if(guide!=null) {
                when {
                    "轮廓" in answer && selected?.id==practiceModel(Kind.VASE)?.id->advance(Lesson.SHAPE)
                    "已清空" in answer -> endGuide()
                    else->advanceFromScene()
                }
            }
            when {
                "火箭升空" in answer->chimes.play(Cue.LAUNCH)
                "风车已启动" in answer || "正在旋转展示" in answer->chimes.play(Cue.START)
                "升空" !in answer && ("着陆" in answer || "停下" in answer ||
                    "停止展示" in answer || "撤销" in answer || "已删除" in answer)->chimes.play(Cue.RELEASE)
                "已创建" in answer || "已变成" in answer->chimes.play(Cue.BUILD)
                "改色" in answer || "轮廓" in answer || "旋转" in answer->chimes.play(Cue.PAINT)
            }
            // A replacement can use the very same clip. Wait for its own player callback.
            currentFilm?.let { if (scene.items.none(it::matches)) currentFilm = null }
            if(scene.items.isEmpty()) at=center
            else if(aim.input=="hand") at=aim.point
            indicatePage=false
            revision++
        }
        Log.i("CursorXR","Scene edit "+revision+", count="+scene.items.size+", selected="+selected?.kind)
        return answer
    }
    private fun browse(op:WebCommand,aim:Aim){
        val p=pages.find{it.key==aim.pageKey}?:page
        val web=webViews[p?.key]
        if(p==null && op.action!=PageAction.OPEN && op.action!=PageAction.EXTERNAL){
            message="未打开网页";report(message);return
        }
        if(p!=null)activeKey=p.key
        fun pin(w:Float)=aim.place(w,w*560/960,true,true)
        fun open(){
            if(pages.size>=3){report("已打开三个网页，请先关闭一个");return}
            val next=Page(op.url,pin(.86f),key=++pageId,yaw=aim.yaw)
            pages.add(next); pageStates[next.key]="正在加载"
            activeKey=next.key
        }
        fun update(next:Page){pages[pages.indexOfFirst{it.key==next.key}]=next}
        when(op.action){
            PageAction.OPEN-> open()
            PageAction.EXTERNAL->{
                val host=app.host?.get() ?: return
                runCatching{
                    val intent=Intent(Intent.ACTION_VIEW,Uri.parse(checkNotNull(op.url)))
                    intent.setPackage("com.picoxr.browser")
                    try{host.startActivity(intent)}
                    catch(e:android.content.ActivityNotFoundException){host.startActivity(intent.setPackage(null))}
                }.onFailure{open()}
            }
            PageAction.CLOSE->{
                pageStates.remove(p!!.key);pages.remove(p);activeKey=page?.key ?: 0
            }
            PageAction.RESULT -> {
                if(web==null || pageStates[p!!.key]!="已加载"){
                    report("请等搜索结果加载完成后再试");return
                }
                if(p.url==null){
                    if(op.result>2){report("当前影集只有两页");return}
                    web.scrollTo(0,web.height*(op.result-1))
                    report(if(op.result==1)"环与星光" else "海上日落")
                } else {
                    val origin=web.url.orEmpty()
                    if(!videoSearch(origin)){report("请在 B 站搜索结果页选择视频");return}
                    val epoch=revision+1
                    web.evaluateJavascript(videoResultScript(op.result)){raw ->
                        if(!active || services.panel!=null || revision!=epoch || webViews[p.key]!==web || web.url!=origin)
                            return@evaluateJavascript
                        val video=videoResultUrl(raw)
                        if(video==null) report("没有找到这个视频，请在页面上点选")
                        else {
                            pageStates[p.key]="正在加载"
                            web.loadUrl(video)
                            report("正在打开第${op.result}个视频，点按网页中的播放键")
                        }
                    }
                }
            }
            PageAction.MOVE->update(p!!.copy(position=pin(p.width),yaw=aim.yaw))
            PageAction.GROW->update(p!!.copy(width=(p.width*1.2f).coerceAtMost(1.32f)))
            PageAction.SHRINK->update(p!!.copy(width=(p.width/1.2f).coerceAtLeast(.45f)))
            PageAction.SCROLL_UP->web?.let{it.scrollBy(0,-it.height)}
            PageAction.SCROLL_DOWN->web?.let{it.scrollBy(0,it.height)}
            PageAction.HOME->web?.pageUp(true)
            PageAction.BACK->web?.let{if(it.canGoBack())it.goBack() else it.pageUp(true)}
        }
        indicatePage=page!=null
        revision++
        Log.i("CursorXR","Page "+op.action)
    }
    fun pick(id:Int?,point:Pt?=null){
        abortRequest()
        closeUp=null
        endStroke()
        replies.stop()
        if(!scene.select(id))return
        if(point!=null)at=point
        indicatePage=false
        revision++
    }
    fun close(){suspendInput();replies.close();voice.close();chimes.close()}
}
