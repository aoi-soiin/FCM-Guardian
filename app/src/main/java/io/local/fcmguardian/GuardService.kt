package io.local.fcmguardian

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.system.exitProcess

// Shizuku creates this Binder in a separate shell process. Never accept shell text from IPC.
class GuardService @JvmOverloads constructor(private val context:android.content.Context?=null): IGuard.Stub() {
    private val clock=Executors.newSingleThreadScheduledExecutor()
    private val io=Executors.newCachedThreadPool()
    private val journal=ArrayDeque<String>()
    private var task:ScheduledFuture<*>?=null
    private var limit=Backoff()
    private var plan=Morning(false)
    private var lastSlot:String?=null
    private var recovered:java.time.LocalDate?=null
    private var morningResult=""
    private fun localNow()=java.time.LocalDateTime.now()
    @Synchronized override fun configureMorning(enabled:Boolean,times:IntArray,startMinute:Int,delayMinutes:Int,checkWake:Boolean) {
        val next=Morning(enabled,times.toList(),startMinute,delayMinutes,checkWake)
        require(next.valid)
        if(plan!=next){
            plan=next
            resting=false
            wakes=WakeHistory()
            updateDisplay()
            recovered=null
            limit=Backoff()
            note(if(enabled)"晨间计划 · "+plan.label+" · 智能休息 "+plan.nightLabel+" · 息屏 "+plan.delay+" 分钟 · 亮屏检查 "+plan.checkWake else "晨间计划已关闭")
        }
    }
    private var resting=false
    private var wakes=WakeHistory()
    override fun screenOn() = screenSignal("亮屏广播")
    private fun screenSignal(source:String) {
        clock.schedule({ synchronized(this@GuardService) {
            if(task==null || !plan.enabled || !plan.checkWake)return@synchronized
            val now=localNow()
            android.util.Log.i("GuardianWake",source)
            if(plan.night(now))runCatching { rest(now,source) }
                .onFailure { note("亮屏检查失败 · "+source+" · 等待轮询补查") }
        } },350,TimeUnit.MILLISECONDS)
    }
    private var listening=false
    private val display by lazy {context?.getSystemService(android.hardware.display.DisplayManager::class.java)}
    private val listener=object:android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id:Int){}
        override fun onDisplayRemoved(id:Int){}
        private var on=false
        override fun onDisplayChanged(id:Int){
            if(id!=android.view.Display.DEFAULT_DISPLAY)return
            val active=runCatching{display?.getDisplay(id)?.state==android.view.Display.STATE_ON}.getOrDefault(false)
            val rising=active && !on
            on=active
            if(rising)screenSignal("显示回调")
        }
    }
    private fun updateDisplay(){
        val want=task!=null && plan.enabled && plan.checkWake
        if(want==listening)return
        runCatching{
            val dm=requireNotNull(display)
            if(want)dm.registerDisplayListener(listener,android.os.Handler(android.os.Looper.getMainLooper()))
            else dm.unregisterDisplayListener(listener)
            listening=want
            note(if(want)"夜间亮屏监听已注册" else "夜间亮屏监听已关闭")
        }.onFailure{note("亮屏监听不可用 · 轮询补查")}
    }
    private fun rest(local:java.time.LocalDateTime,source:String="轮询补查"):Boolean{
        if(!plan.night(local)){
            if(resting)note("智能休息结束 · 恢复守护")
            resting=false
            return false
        }
        val power=ScreenPower.parse(runFixed("/system/bin/dumpsys","power"))
        if(power==null) {
            if(source!="轮询补查")note("亮屏检查 · 电源状态不可读 · "+source)
            return resting
        }
        val elapsed=SystemClock.elapsedRealtime()
        val off=power.offTime(elapsed)
        val pause=plan.quiet(local,off)
        val was=resting
        resting=pause
        if(pause && !was)note("智能休息 · 连续息屏 "+(off!!/60000)+" 分钟 · 暂停自动心跳")
        if(!pause && was)note("智能休息结束 · 恢复守护")
        if(plan.checkWake && wakes.observe(power,elapsed,plan.delay*60000L,was)){
            limit=Backoff()
            val socket=readSocket()
            val current=readGms()
            note("夜间亮屏检查 · "+source+" · "+(if(power.awake)"亮屏中" else "已再次息屏")+
                " · 距亮屏 "+(elapsed-power.wake)/1000+" 秒 · "+current.link.label+" · TCP "+probe)
            if(recovery(socket,current.link)==Recovery.SEND){
                limit.attempted(elapsed)
                request(current,true)
            }
            runCatching { sleepSnapshot() }
        }
        return pause
    }
    private fun morningLog(line:String){
        morningResult=time()+" · "+line
        note("晨间恢复 · "+line)
    }
    @Synchronized override fun wakeMorning():Boolean {
        if(task==null || !plan.enabled)return false
        return morning(localNow(),"定时唤醒")
    }
    private fun morning(now:java.time.LocalDateTime,source:String):Boolean {
        if(recovered==now.toLocalDate())return true
        val i=plan.due(now,lastSlot)
        if(i<0){
            if(source=="定时唤醒")note("晨间恢复 · 已检查或超出计划窗口 · 跳过")
            return false
        }
        lastSlot=plan.key(now,i)
        limit=Backoff()
        morningLog("$source · 计划 "+plan.time(i)+" · 延迟 "+(now.toLocalTime().toSecondOfDay()-plan.times[i]*60)+" 秒")
        val socket=readSocket()
        val current=readGms()
        io.execute { synchronized(this){if(task!=null)sleepSnapshot()} }
        when(recovery(socket,current.link)){
            Recovery.READY -> {
                recovered=now.toLocalDate()
                morningLog("GMS 在线且 TCP 已匹配 · 跳过心跳")
                return true
            }
            Recovery.WAIT -> morningLog("证据不足 · "+current.link.label+" · TCP "+probe)
            Recovery.SEND -> {
                val elapsed=SystemClock.elapsedRealtime()
                if(elapsed-lastPulse<120000)morningLog("冷却中 · 跳过心跳")
                else {
                    morningLog("已确认断线 · 复查 #"+(generation+1))
                    limit.attempted(elapsed)
                    request(current,true,now.toLocalDate())
                }
            }
        }
        return false
    }
    private var uid=-1
    private var lastPulse=-120000L
    private var snapshot=Engine.parse("")
    private var stamp="尚未读取"
    private var result="尚未请求心跳"
    private var policy="等待诊断"
    private var probe="尚未检查"
    private var generation=0
    private var report=""
    private var counter=""
    private var internet=""
    private var freezer="未检查"
    private var normalList=NormalList.Result("未检查","","unknown")
    private var lastAdd=NormalList.Request.NONE
    private var ticks=0
    private fun moment()=Moment(SystemClock.elapsedRealtime(),SystemClock.uptimeMillis())
    private var previousTick:Moment?=null
    private var lastEnd:Moment?=null
    private var timing=""
    private var attempt=""
    private var night=""
    private val vpnProbe=VpnProbe()
    private var sampling=false
    private var lastTest=-120000L
    private var pollInfo="等待检查"
    private var log:android.os.ParcelFileDescriptor.AutoCloseOutputStream?=null
    @Synchronized override fun attach(fd:android.os.ParcelFileDescriptor) {
        runCatching{log?.close()}
        log=android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd)
    }
    private fun persist(line:String) {
        val out=log?:return
        runCatching {
            val file=out.channel
            if(file.size()>524288) file.truncate(0)
            file.position(file.size())
            out.write((line+"\n").toByteArray())
            out.flush()
        }.onFailure {runCatching {out.close()};log=null}
    }
    private var timeline=listOf<String>()
    private var freeze="等待诊断"
    private var lists="等待诊断"
    private var protection:ScheduledFuture<*>?=null
    private var lastCheck=0L
    private var previousClash:String?=null
    private fun time()=SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(Date())
    private fun note(text:String) {
        journal.addFirst(SimpleDateFormat("MM-dd HH:mm:ss",Locale.ROOT).format(Date())+"  "+text)
        persist(journal.first())
        if(journal.size>250) journal.removeLast()
    }
    private fun runFixed(vararg args:String):String = commandOutput(*args).orEmpty()
    private fun commandOutput(vararg args:String):String? = runCatching {
        val p=ProcessBuilder(*args).redirectErrorStream(true).start()
        val read=io.submit<String> { p.inputStream.bufferedReader().use { it.readText() } }
        try {
            if(!p.waitFor(6,TimeUnit.SECONDS) || p.exitValue()!=0) null else read.get(1,TimeUnit.SECONDS)
        } finally {
            if(p.isAlive) p.destroyForcibly()
            read.cancel(true)
        }
    }.getOrNull()

    private fun readGms():Sample {
        val raw=runFixed("/system/bin/dumpsys","activity","service","com.google.android.gms/.gcm.GcmService")
        counter=Health.counts(raw)
        attempt=Night.attempt(raw)
        timeline=Evidence.timeline(raw)
        lastCheck=SystemClock.elapsedRealtime()
        val current=Engine.parse(raw)
        if(snapshot.link!=current.link) note("连接状态 · "+current.link.label)
        snapshot=current
        stamp=time()
        return current
    }

    private fun readSocket():Boolean? {
        if(uid<0) uid=Regex("""(?m)^package:com\.google\.android\.gms uid:(\d+)""")
            .find(runFixed("/system/bin/cmd","package","list","packages","--user","0","-U","com.google.android.gms"))
            ?.groupValues?.get(1)?.toIntOrNull() ?: -1
        val found=runCatching {
            Engine.socket(File("/proc/net/tcp").readText()+"\n"+File("/proc/net/tcp6").readText(),uid)
        }.getOrNull()
        probe=when(found){true->"已匹配"; false->"未匹配"; null->"不可读"}
        return found
    }

    @Synchronized override fun inspect():String {
        uid=-1
        readSocket()
        readGms()
        val list=runFixed("/system/bin/dumpsys","deviceidle","whitelist")

        val gms=Evidence.GMS
        val clashInfo=clashPackage()
        val clash=clashInfo.first
        fun allowed(pkg:String)=when{
            !list.contains("system,") -> "未知"
            list.contains(","+pkg+",") -> "已豁免"
            else -> "未豁免"
        }
        val now=if(clashInfo.second>0)allowed(clash) else "未知"
        if(now!="未知"){
            if(previousClash!=null && previousClash!=now) note("FlClash 豁免变化 · "+now)
            previousClash=now
        }
        policy="GMS Doze    "+allowed(gms)+"\nFlClash Doze    "+now
        val cid=clashInfo.second
        val gz=runFixed("/system/bin/dumpsys","greezer")
        freeze="GMS    "+Evidence.freezes(gz,uid)+"      FlClash    "+Evidence.freezes(gz,cid)
        showLimit(gz)
        verifyNormalList(gz)
        internet=networkState()
        audit(false)
        note("状态检查 · "+snapshot.link.label+" · TCP "+probe)
        return status()
    }

    private fun clashPackage():Pair<String,Int>{
        val installed=runFixed("/system/bin/cmd","package","list","packages","--user","0","-U",Evidence.STANDARD_CLASH)
        return Health.clashPackage(installed)
    }
    private var lastSleepSample=-1200000L
    private var sleepSampleWasConnected=false
    private fun sleepSnapshot(){
        lastSleepSample=SystemClock.elapsedRealtime()
        val policy=runFixed("/system/bin/dumpsys","netpolicy")
        val clash=clashPackage().second
        val rules=runFixed("/system/bin/dumpsys","connectivity","trafficcontroller")
        sleepSampleWasConnected=probe=="已匹配"
        val chain=SleepList.chain(rules,uid,clash)
        note("睡眠网络名单 · "+SleepList.summary(policy,uid,clash)+" · TCP "+probe+" · "+chain)
        android.util.Log.i("GuardianWake",chain)
    }
    private fun networkState():String {
        val policies=runFixed("/system/bin/dumpsys","netpolicy")
        val cid=clashPackage().second
        val idle=runFixed("/system/bin/dumpsys","deviceidle","get","deep").trim()
            .takeIf { it.matches(Regex("[A-Z_]{2,30}")) } ?: "未知"
        return "深度休眠状态    "+idle+"\nGMS    "+Health.block(policies,uid)+"\nFlClash    "+Health.block(policies,cid)
    }
    override fun checkApps(chosen:Array<out String>):String {
        val packages=runFixed("/system/bin/cmd","package","list","packages","--user","0","-U")
        val gz=runFixed("/system/bin/dumpsys","greezer")
        val policies=runFixed("/system/bin/dumpsys","netpolicy")
        val checked=Health.targets(packages,chosen.toList()).map { (pkg,id)->
            val dump=runFixed("/system/bin/dumpsys","package",pkg)
            Health.summary(dump,pkg)+"\n冻结 "+Evidence.freezes(gz,id)+"  ·  网络 "+Health.block(policies,id)
        }.joinToString("\n\n").ifEmpty{"未获取到已安装的关注应用"}
        return synchronized(this){
            report=checked
            note("完成应用体检")
            status()
        }
    }
    private fun showLimit(raw:String){
        freezer=when(Health.limit(raw)){true->"限制开启";false->"限制关闭";null->"不可判定"}
    }
    private fun verifyNormalList(raw:String, requested:Boolean=false) {
        val runtime=NormalList.runtime(raw)
        val config=if(runtime==true) null else NormalList.configured(
            runFixed("/system/bin/settings","--user","0","get","secure","immobulus_mode_switch_restrict"))
        val next=NormalList.assess(runtime,config,lastAdd)
        if(requested || next!=normalList) note("Greezer 普通名单 · "+next.title+" · "+next.detail)
        normalList=next
    }
    private fun freezerGuard(first:Boolean) {
        var raw=runFixed("/system/bin/dumpsys","greezer")
        val state=Health.limit(raw)
        if(state==true){
            runFixed("/system/bin/dumpsys","greezer","IM","GMS","disable")
            raw=runFixed("/system/bin/dumpsys","greezer")
            note("GMS 限制复查 · "+if(Health.limit(raw)==false)"已关闭" else "未确认")
        }
        showLimit(raw)
        val requested=Health.limit(raw)!=null && (first || state==true)
        if(requested){
            val response=runFixed("/system/bin/dumpsys","greezer","LM","add",Evidence.GMS)
            lastAdd=NormalList.request(response)
            note("Greezer LM add · "+lastAdd.name)
            // LM prints the list before processing add. Only a later dump can verify it.
            raw=if("mAllowList" in raw || "mAllowList" in response)
                runFixed("/system/bin/dumpsys","greezer") else ""
        }
        verifyNormalList(raw,requested)
    }
    @Synchronized override fun standalone(enabled:Boolean):String {
        monitor(enabled)
        protect(enabled)
        note(if(enabled)"独立守护已启动" else "独立守护已停止")
        return status()
    }
    private val nightList=NightAllowlist(
        read={ commandOutput("/system/bin/settings","--user","0","get","system",NightAllowlist.KEY) },
        write={ value ->
            commandOutput("/system/bin/settings","--user","0","put","system",NightAllowlist.KEY,value)?.isBlank()==true
        },
        log={ result ->
            note("夜间名单 · "+result)
            android.util.Log.i("GuardianNight",result)
        }
    )
    private fun audit(repair:Boolean){
        fun check(key:String,sep:Char,title:String):String {
            fun read()=runFixed("/system/bin/settings","--user","0","get","system",key).trimEnd('\n','\r')
            val old=read()
            val addition=Evidence.append(old,sep)
            if(repair && addition!=null){
                if(read()!=old) return "有并发变化，跳过"
                runFixed("/system/bin/settings","--user","0","put","system",key,addition)
                val checked=read()
                val verdict=if(checked==addition) "已补入并核对" else "回读不一致"
                note(title+" · "+verdict)
                return verdict
            }
            return when(Evidence.member(old,sep)){true->"在名单中"; false->"未列入"; null->"未知"}
        }
        val millet=check("MILLET_NO_RESTRICT_APP",',',"Millet")
        val game=nightList.inspect(repair)
        lists="GMS Millet    "+millet+"\nGMS 夜间名单    "+game
    }
    @Synchronized override fun protect(enabled:Boolean):String {
        if(enabled && protection==null){
            var first=true
            protection=clock.scheduleWithFixedDelay({
                synchronized(this){ if(protection!=null) runCatching{ audit(true);freezerGuard(first);first=false }.onFailure{note("名单检查异常")} }
            },0,600,TimeUnit.SECONDS)
            note("GMS 名单维护开启")
        } else if(!enabled && protection!=null){
            protection?.cancel(false)
            protection=null
            note("名单维护已停止 · 保留现有条目")
        }
        return status()
    }
    @Synchronized override fun refresh():String {
        if(SystemClock.elapsedRealtime()-lastCheck>25000){
            readSocket()
            readGms()
        }
        return status()
    }

    @Synchronized override fun baseline():String {
        sampleVpn(null)
        return status()
    }
    private fun sampleVpn(id:Int?) {
        val now=SystemClock.elapsedRealtime()
        if(sampling) return
        if(!allowVpnProbe(id==null,now,lastTest)){
            night="检测冷却中 · "+(120-(now-lastTest)/1000)+" 秒后可重试"
            return
        }
        sampling=true
        if(id!=null)lastTest=now
        val tag=if(id==null)"在线对照" else "断线 #$id"
        night="$tag · 检测中"
        val start=moment()
        io.execute {
            val summary=runCatching {
                val route=Night.vpn(runFixed("/system/bin/dumpsys","connectivity"))
                val valid=synchronized(this){ id==null || (task!=null && generation==id && snapshot.link==Link.OFFLINE) }
                when {
                    !valid -> "状态已变，跳过"
                    route==null -> "无法确认唯一 VPN，跳过"
                    else -> route.description+" · "+vpnProbe.run(route)
                }
            }.getOrDefault("检测异常")
            val cost=moment().since(start)
            synchronized(this){
                sampling=false
                night=time()+" · $tag · shell 对照 · $summary · $cost"
                note(night)
            }
        }
    }

    private fun request(before:Sample,automatic:Boolean,morningDay:java.time.LocalDate?=null) {
        val now=SystemClock.elapsedRealtime()
        if(now-lastPulse<120000) { note("已跳过 · 两分钟冷却中"); return }
        if(before.link!=Link.ONLINE && before.link!=Link.OFFLINE) {
            note("已跳过 · "+before.link.label);return
        }
        lastPulse=now
        val id=++generation
        val sent=moment()
        val baseline=timeline.lastOrNull()
        val reply=runFixed("/system/bin/am","broadcast","--user","0","-a",
            "com.google.android.intent.action.MCS_HEARTBEAT","-p","com.google.android.gms")
        val source=if(automatic) "自动" else "手动"
        result=if("Broadcast completed" in reply) "请求已提交 · 等待复查" else "提交状态未知 · 等待复查"
        note(source+" MCS #"+id+" · "+result+" · 提交耗时 "+(moment().elapsed-sent.elapsed)+"ms")
        val delays=if(before.link==Link.ONLINE) listOf(5L,30L) else listOf(5L,30L,120L)
        delays.forEach { delay ->
            clock.schedule({ synchronized(this) {
                if(id==generation && (!automatic || task!=null)) {
                    val started=moment()
                    val socket=readSocket()
                    val current=readGms()
                    if(morningDay!=null && plan.enabled && recovered!=morningDay){
                        if(recovery(socket,current.link)==Recovery.READY){
                            recovered=morningDay
                            morningLog("#$id 已确认在线 · TCP 已匹配 · "+before.compare(current))
                        } else morningLog("#$id 尚未证实恢复 · "+current.link.label+" · TCP "+probe)
                    }
                    val recent=if(baseline!=null && baseline in timeline) timeline.drop(timeline.indexOfLast {it==baseline}+1) else emptyList()
                    val flags=mutableListOf<String>()
                    if(recent.any {it.endsWith("GMS 重试闹钟")}) flags.add("有重试闹钟")
                    if(recent.any {it.endsWith("底层网络切换")}) flags.add("有切网")
                    if(recent.count {it.endsWith("连接建立")}>1) flags.add("多次重连")
                    result=before.compare(current)+flags.joinToString(""){" · "+it}
                    note("#$id 复查 +${delay}s · "+started.since(sent)+" · "+result+" · "+attempt)
                    if(automatic && delay==5L && current.link==Link.OFFLINE) sampleVpn(id)
                }
            } },delay,TimeUnit.SECONDS)
        }
    }

    @Synchronized override fun pulse():String {
        request(readGms(),false)
        return status()
    }
    @Synchronized private fun tick(dispatched:Moment) {
        if(task==null) return
        val started=moment()
        val prev=previousTick
        val end=lastEnd
        previousTick=started
        val lockWait=started.awake-dispatched.awake
        if(prev!=null && end!=null){
            val over=(dispatched.awake-end.awake-120000).coerceAtLeast(0)
            timing=started.since(prev)+" · 上轮执行 ${end.elapsed-prev.elapsed}ms · 清醒超时 ${over}ms · 等锁 ${lockWait}ms"
        }
        runCatching {
            val found=readSocket()
            val now=SystemClock.elapsedRealtime()
            ticks++
            pollInfo=time()+"  ·  第 "+ticks+" 次  ·  TCP "+probe
            note("轮询 #$ticks · $probe · "+timing.ifEmpty{"首次"})
            if(found==null && ticks%5==0) {
                val fallback=readGms()
                if(fallback.link==Link.OFFLINE) note("TCP 不可读 · GMS 断开，等待可验证样本")
            }
            val local=localNow()
            if(ticks==1 && !plan.night(local))sleepSnapshot()
            val entering = !resting
            if(rest(local)){
                if(entering || (found!=true && (sleepSampleWasConnected || now-lastSleepSample>=1200000L)))sleepSnapshot()
                limit=Backoff()
            } else if(recovered!=local.toLocalDate() && plan.due(local,lastSlot)>=0){
                morning(local,"轮询补查")
            } else if(!(plan.enabled && recovered!=local.toLocalDate() && local.hour*60+local.minute in plan.times.first()..plan.times.last())
                && limit.tick(found?.not(),now)) {
                val sample=readGms()
                if(sample.link==Link.OFFLINE){
                    limit.attempted(now)
                    val checkStart=moment()
                    internet=networkState()
                    note("断线 #${generation+1} · "+attempt+" · "+internet.replace("\n"," / ")+" · 策略读取 "+(moment().elapsed-checkStart.elapsed)+"ms")
                    request(sample,true)
                } else limit.tick(null,now)
            }
        }.onFailure { note("轮询异常 · 跳过本次") }
        lastEnd=moment()
    }
    @Synchronized override fun monitor(enabled:Boolean):String {
        if(enabled && task==null){
            ticks=0;previousTick=null;lastEnd=null;timing=""
            limit=Backoff()
            task=clock.scheduleWithFixedDelay({tick(moment())},0,120,TimeUnit.SECONDS)
            note("守护开启 · 120 秒")
        } else if(!enabled && task!=null) {
            task?.cancel(false)
            task=null
            note("守护已关闭")
        }
        if(!enabled){resting=false;wakes=WakeHistory()}
        updateDisplay()
        return status()
    }
    @Synchronized override fun status():String=JSONObject()
        .put("report",report).put("counter",counter).put("internet",internet)
        .put("freezer",freezer).put("lm",normalList.title).put("lmDetail",normalList.detail)
        .put("lmLevel",normalList.level).put("durable",log!=null)
        .put("morning",morningResult).put("pollInfo",pollInfo).put("ticks",ticks)
        .put("timing",timing).put("night",night).put("attempt",attempt).put("sampling",sampling)
        .put("state",snapshot.link.name).put("label",snapshot.link.label)
        .put("stamp",stamp).put("event",snapshot.last).put("duration",snapshot.duration)
        .put("policy",policy).put("probe",probe).put("result",result)
        .put("timeline",JSONArray(timeline.reversed())).put("freeze",freeze).put("lists",lists)
        .put("protect",protection!=null).put("monitor",task!=null).put("history",JSONArray(journal)).toString()
    @Synchronized override fun restored(){
        note("自动恢复 · Shizuku 已接入 · 连接守护 "+(if(task!=null)"开启" else "关闭")+" · 防冻结 "+(if(protection!=null)"开启" else "关闭"))
    }
    override fun destroy(){exitProcess(0)}
}
