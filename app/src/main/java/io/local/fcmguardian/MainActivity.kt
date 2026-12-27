package io.local.fcmguardian

import android.content.*
import android.content.pm.PackageManager
import android.net.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONObject
import java.time.LocalDate
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

class MainActivity:ComponentActivity(){
    private var guard:IGuard?=null
    private val startedAt=SystemClock.elapsedRealtime()
    private var startup by mutableStateOf(Startup.CONNECTING)
    private var state by mutableStateOf(HomePreview.read(startedAt)?.let { JSONObject(it) } ?: JSONObject())
    private fun mark(step:String){
        android.util.Log.i("GuardianStart",step+" +"+(SystemClock.elapsedRealtime()-startedAt)+"ms")
    }
    private var message by mutableStateOf("正在检查 Shizuku")
    private var archive by mutableStateOf(emptyList<String>())
    private val logFile by lazy {java.io.File(noBackupFilesDir,"events.txt")}
    private val config by lazy { getSharedPreferences("switches",MODE_PRIVATE) }
    private var check by mutableStateOf("")
    private var inspection by mutableStateOf<Inspection?>(null)
    private var doze by mutableStateOf<Map<String,String>>(emptyMap())
    private var loading by mutableStateOf("")
    private var refreshing=false
    private var fileSize=-1L
    private var diskLines=listOf<String>()
    private var busy by mutableStateOf(false)
    private var network by mutableStateOf("未知")
    private val worker=Executors.newSingleThreadExecutor()
    private var binding=false
    private val args by lazy { guardArgs() }
    private val connection=object:ServiceConnection {
        override fun onServiceConnected(name:ComponentName,binder:IBinder){
            if(isDestroyed || !binding) return
            mark("bound")
            guard=IGuard.Stub.asInterface(binder)
            message="正在同步守护状态"
            query { svc->
                restore(svc)
                svc.refresh()
            }
        }
        override fun onServiceDisconnected(name:ComponentName){ offline() }
    }
    private fun offline(){
        startup=Startup.UNAVAILABLE
        HomePreview.clear()
        busy=false;refreshing=false;loading="";inspection=null;doze=emptyMap()
        guard=null; binding=false; state=JSONObject()
        message="服务已断开，请检查 Shizuku"
    }
    private val ready=Shizuku.OnBinderReceivedListener { runOnUiThread { connect(false) } }
    private val dead=Shizuku.OnBinderDeadListener { runOnUiThread { offline() } }
    private val permission=Shizuku.OnRequestPermissionResultListener { _,result ->
        runOnUiThread { if(result==PackageManager.PERMISSION_GRANTED) connect(false) else { startup=Startup.PERMISSION; message="未获授权，请在 Shizuku 中允许访问" } }
    }
    private fun connect(ask:Boolean){
        if(isDestroyed || guard!=null || binding) return
        runCatching {
            when {
                !Shizuku.pingBinder() -> {
                    if(ask) { startup=Startup.UNAVAILABLE; message="请先启动 Shizuku，再返回此处" }
                    else window.decorView.postDelayed({
                        if(!isDestroyed && !binding && guard==null && !Shizuku.pingBinder()){
                            startup=Startup.UNAVAILABLE
                            message="请先启动 Shizuku，再返回此处"
                        }
                    },900)
                }
                Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED -> {
                    startup=Startup.PERMISSION
                    HomePreview.clear()
                    message="请在 Shizuku 中允许 Guardian 接入"
                    if(ask) Shizuku.requestPermission(31)
                }
                else -> {
                    mark("permission granted")
                    startup=Startup.CONNECTING
                    binding=true
                    message="正在连接诊断服务"
                    Shizuku.bindUserService(args,connection)
                    window.decorView.postDelayed({
                        if(binding && guard==null && !isDestroyed){
                            binding=false; startup=Startup.UNAVAILABLE; message="连接超时，请重试"
                        }
                    },10000)
                }
            }
        }.onFailure { offline() }
    }
    private fun query(mode:String="action",block:(IGuard)->String){
        val service=guard?:return
        if(busy || isDestroyed) return
        val silent=mode=="refresh"
        if(silent && refreshing)return
        if(silent)refreshing=true else {busy=true;loading=mode}
        val cm=getSystemService(ConnectivityManager::class.java)
        val caps=cm.getNetworkCapabilities(cm.activeNetwork)
        network=when {
            caps==null -> "无活动网络"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "蜂窝"
            else -> "其他网络"
        }
        worker.execute {
            val result=runCatching { JSONObject(block(service)) }
            val exemptions=if(mode=="apps") Health.apps.entries.associate { (pkg,name)->
                name to runCatching {
                    @Suppress("DEPRECATION")
                    packageManager.getApplicationInfo(pkg,0)
                    if(getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg))"已豁免" else "未豁免"
                }.getOrDefault("未知")
            } else null
            runOnUiThread {
                if(!isDestroyed && guard===service){
                    if(silent)refreshing=false else {busy=false;loading=""}
                    result.onSuccess {
                        if(mode=="pulse"){
                            val latest=it.optJSONArray("history")?.optString(0).orEmpty()
                            android.widget.Toast.makeText(this,pulseFeedback(latest),android.widget.Toast.LENGTH_SHORT).show()
                        }
                        if(mode=="inspect")inspection=inspectResult(it,network)
                        if(exemptions!=null)doze=exemptions
                        if(!silent || state.toString()!=it.toString())state=it
                        if(startup!=Startup.READY)mark("dashboard ready")
                        startup=Startup.READY
                        HomePreview.save(it.toString(),SystemClock.elapsedRealtime())
                    }.onFailure { offline() }
                }
            }
            val cache=getSharedPreferences("guardian-summary",MODE_PRIVATE)
            val old=cache.getString("lines","").orEmpty().lines().filter{it.isNotBlank()}
            val entries=result.getOrNull()?.optJSONArray("history")
            val length=logFile.length()
            if(length!=fileSize) runCatching {
                diskLines=logFile.readLines().filter{it.isNotBlank()}.asReversed()
                fileSize=length
            }
            val recent=(0 until (entries?.length()?:0)).map {entries!!.getString(it)}
            val combined=(recent+diskLines.take(250)+old).distinct().take(250)
            val retained=if(result.getOrNull()?.optBoolean("durable")==true && diskLines.isNotEmpty())diskLines else (recent+diskLines+old).distinct()
            if(old!=combined) cache.edit().putString("lines",combined.joinToString("\n")).apply()
            runOnUiThread {
                if(!isDestroyed && guard===service) archive=retained
            }
        }
    }
    private fun toggle(mode:String,enable:Boolean){
        val operation=if(mode=="watch")"watch" else if(enable)"enableProtection" else "pauseProtection"
        query(operation) { svc-> synchronized(settingsLock){
            val reply=when(mode){
                "watch"->svc.monitor(enable)
                "protect"->svc.protect(enable)
                else->svc.standalone(enable)
            }
            val obj=JSONObject(reply)
            config.edit().putBoolean("watch",obj.getBoolean("monitor")).putBoolean("protect",obj.getBoolean("protect")).apply()
            runOnUiThread { scheduleRecovery(true); alarmMode=scheduleMorning() }
            reply
        }}
    }
    private var planState by mutableStateOf(Morning())
    private var alarmMode by mutableStateOf("")
    private fun saveMorning(m:Morning){
        query("plan"){svc-> synchronized(settingsLock){
            svc.plan(m)
            config.edit().putBoolean("morning",m.enabled).putString("times",m.times.joinToString(","))
                .putInt("nightStart",m.start).putInt("offMinutes",m.delay).putBoolean("checkWake",m.checkWake)
                .remove("done").apply()
            runOnUiThread{planState=m;alarmMode=scheduleMorning()}
            svc.status()
        }}
    }
    private fun testNetwork(){
        val active=getSystemService(ConnectivityManager::class.java).activeNetwork
        query("network") { svc->
            svc.baseline()
            val reply=java.time.LocalTime.now().withNano(0).toString()+" · 应用路径 · "+runCatching{ NetworkCheck.test(active) }.getOrDefault("检测失败")
            runOnUiThread { check=reply }
            svc.status()
        }
    }
    private val pollUi=object:Runnable {
        override fun run(){
            query("refresh") { it.refresh() }
            window.decorView.postDelayed(this,4000)
        }
    }
    override fun onStart(){
        super.onStart()
        planState=config.morning()
        alarmMode=scheduleMorning()
        connect(false)
        query("refresh") { it.refresh() }
        window.decorView.postDelayed(pollUi,4000)
    }
    override fun onStop(){
        window.decorView.removeCallbacks(pollUi)
        super.onStop()
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Shizuku.addBinderReceivedListenerSticky(ready)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        setContent {
            GuardianTheme { Dashboard() }
        }
    }
    override fun onDestroy(){
        Shizuku.removeBinderReceivedListener(ready)
        Shizuku.removeBinderDeadListener(dead)
        Shizuku.removeRequestPermissionResultListener(permission)
        if(binding) runCatching{Shizuku.unbindUserService(args,connection,false)}
        worker.shutdownNow()
        super.onDestroy()
    }

    @Composable private fun Dashboard(){
        val s=state
        val linked=startup.showDashboard(s.has("state"))
        val pending=startup==Startup.CONNECTING
        val interactive=!busy && startup==Startup.READY
        val enabled=s.optBoolean("monitor")
        val maintenance=s.optBoolean("protect")
        var confirm by remember { mutableStateOf("") }
        val history=s.optJSONArray("timeline")
        val lines=(0 until (history?.length()?:0)).map {history!!.getString(it)}
        var tab by rememberSaveable {mutableIntStateOf(0)}
        var filter by rememberSaveable {mutableStateOf(LogView.ALL)}
        val today=LocalDate.now()
        var gms by rememberSaveable{mutableStateOf(false)}
        var range by remember{mutableStateOf(Window("全部日期"))}
        var export by remember{mutableStateOf(false)}
        val events=remember(archive,today){records(archive,today)}
        val timeline=remember(lines,today){records(lines,today)}
        val entries=remember(events,timeline,gms,filter,range){
            (if(gms)timeline else events).filter{range.includes(it.at) && (gms || filter.accepts(it.line))}.map{it.line}
        }
        val summary=listOf("FCM Guardian $VERSION", "导出时段 "+range.label,"GMS 采样 "+s.optString("stamp"),s.optString("label"),network,check,
            s.optString("counter"),s.optString("internet"),s.optString("report"),s.optString("pollInfo"),s.optString("timing"),
            s.optString("attempt"),s.optString("night"),s.optString("freezer"),"普通名单 "+s.optString("lm"),s.optString("lmDetail"),
            s.optString("policy"),s.optString("lists"),s.optString("freeze"),s.optString("result"),
            doze.entries.joinToString("\n"){(name,value)->"$name Doze $value"}).joinToString("\n")
        ExportMenu(export,{export=false},range,summary,events,timeline,entries)
        val scroll=listOf(rememberLazyListState(),rememberLazyListState(),rememberLazyListState(),rememberLazyListState())
        val ink=accent
        val pages=listOf("守护" to Mark.Shield,"诊断" to Mark.Pulse,"记录" to Mark.Log,"关于" to Mark.Info)
        val activeTab=if(linked || tab==3)tab else 0
        androidx.activity.compose.BackHandler(enabled=activeTab!=0 && !export && confirm.isEmpty()){tab=0}
        Surface(color=MaterialTheme.colorScheme.background,modifier=Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().widthIn(max=680.dp)){
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(listOf("FCM Guardian","连接诊断","守护记录","关于")[activeTab],fontSize=23.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                    if(tab==2 && linked){
                        TextButton(onClick={export=true}){Glyph(Mark.Copy,side=17.dp);Spacer(Modifier.width(6.dp));Text("导出日志")}
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll[activeTab],
                    contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=22.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)){
                    if(activeTab==0) item {
                        val label=if(linked)s.optString("label") else when(startup){
                            Startup.PERMISSION->"需要授权"
                            Startup.UNAVAILABLE->"服务未连接"
                            else->"正在连接"
                        }
                        StatusCard(s,network,linked,pending,label,message)
                    }
                    if(activeTab==3){
                        item { AboutContent() }
                    } else if(!linked){
                        item {
                            if(pending) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                            else Panel("Shizuku",Mark.Shield){
                                Hint(if(startup.needsPermission)"请授权 Guardian 接入 Shizuku。连接守护与系统防冻结需单独开启。" else "请启动 Shizuku 后再连接。")
                                Button(onClick={connect(startup.needsPermission)},enabled=!busy){
                                    Text(if(startup.needsPermission)"授权并连接" else "重新连接")
                                }
                            }
                        }
                    } else if(tab==0){
                        val active=enabled && maintenance
                        item {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                val size=Modifier.weight(1f).heightIn(min=48.dp).fillMaxHeight()
                                val shape=RoundedCornerShape(16.dp)
                                val padding=PaddingValues(horizontal=8.dp,vertical=10.dp)
                                Button(onClick={query("pulse"){it.pulse()}},enabled=interactive,modifier=size,shape=shape,contentPadding=padding){
                                    Glyph(Mark.Pulse,LocalContentColor.current,19.dp)
                                    Spacer(Modifier.width(7.dp))
                                    Text(if(loading=="pulse")"请求中…" else "手动重连")
                                }
                                OutlinedButton(onClick={confirm=if(active)"stopAll" else "all"},enabled=interactive,
                                    modifier=size,shape=shape,contentPadding=padding,
                                    colors=ButtonDefaults.outlinedButtonColors(containerColor=MaterialTheme.colorScheme.surface,
                                        contentColor=if(active)MaterialTheme.colorScheme.onSurface else ink),
                                    border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
                                    Glyph(if(active)Mark.Stop else Mark.Shield,LocalContentColor.current,19.dp)
                                    Spacer(Modifier.width(7.dp))
                                    Text(if(active)"停止守护" else if(enabled || maintenance)"全部开启" else "开启守护")
                                }
                            }
                        }
                        item {
                            val status=guardCaption(enabled,maintenance,s.optString("state"),s.optString("probe"),s.optInt("ticks"))
                            Panel("守护服务",Mark.Shield,action={
                                Text(status,color=if(status=="运行正常")ink else amber,fontSize=13.sp,fontWeight=FontWeight.SemiBold)
                            }){
                                HorizontalDivider()
                                Setting("自动重连","检测到断线时尝试恢复连接",enabled,interactive){confirm=if(it)"watch" else "stopWatch"}
                                val result=s.optString("result")
                                if(result.isNotBlank() && result!="尚未请求心跳") Hint("上次心跳 · "+result.substringBefore(" · "),muted)
                                Setting("系统防冻结","GMS 防冻结与名单维护",maintenance,interactive){confirm=if(it)"protect" else "stopProtect"}
                                HorizontalDivider()
                                Hint("Shizuku 就绪后自动恢复已开启的守护。后台进程被回收时可能延迟。")
                                Hint(if(s.optBoolean("durable"))"日志已保存到本机" else "日志仅暂存于内存",if(s.optBoolean("durable"))muted else amber)
                            }
                        }
                        item {
                            MorningPanel(planState,interactive,alarmMode,s.optString("morning"),
                                config.getString("alarmEvent","").orEmpty(),::saveMorning)
                        }
                        item {
                            Panel("GMS 保护状态",Mark.Layers,action={
                                val caption=protectionCaption(maintenance,pending,loading)
                                Text(caption,color=if(caption=="运行中")ink else muted,
                                    fontSize=13.sp,fontWeight=FontWeight.SemiBold)
                            }){
                                if(!maintenance && !pending) Hint("已停止自动维护，现有名单条目会保留。")
                                s.optString("lists").lines().forEach { row->
                                    val parts=row.split("    ",limit=2)
                                    if(parts.size==2) DataRow(parts[0],parts[1]) else Hint(row)
                                }
                                DataRow("Greezer",s.optString("freezer"))
                                HorizontalDivider()
                                val tone=when(s.optString("lmLevel")){
                                    "verified" -> ink
                                    "error" -> MaterialTheme.colorScheme.error
                                    "warning" -> amber
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                DataRow("普通名单",s.optString("lm"),tone)
                                Hint(s.optString("lmDetail"))
                                Hint("夜间名单与睡眠网络名单分开。后者只读，采样结果见日志。")
                            }
                        }
                    } else if(tab==1){
                        item { StatusCheck(inspection,loading=="inspect",interactive){query("inspect"){it.inspect()}} }
                        item { AnalysisPanel(s,events,today) }
                        item { NetworkPanel(s,network,check,interactive,loading=="network"){testNetwork()} }
                        item { AppsPanel(s,doze,loading=="apps",interactive){query("apps"){it.checkApps()}} }
                    } else {
                        item {
                            RangeControls(gms,{gms=it},range,{range=it},filter,{filter=it},today)
                            Hint("显示 "+entries.size+" 条 · "+if(gms)"GMS 最近保留事件，最多 40 条" else "本机保留 "+archive.size+" 条守护日志")
                        }
                        if(entries.isEmpty()) item {Hint("当前没有符合条件的记录")}
                        items(entries.size){index->
                            val row=entries[index]
                            val parts=row.split("  ",limit=2)
                            val color=when {
                                "未匹配" in row || "尚未恢复" in row || "已断开" in row -> amber
                                "新连接" in row || "已连接" in row -> ink
                                else -> muted
                            }
                            Surface(shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                    if(parts.size==2) Hint(parts[0],color)
                                    Text(parts.last(),fontSize=14.sp,lineHeight=22.sp)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                NavigationBar(windowInsets=WindowInsets(0,0,0,0),containerColor=MaterialTheme.colorScheme.surface){
                    pages.forEachIndexed { i,page->
                        NavigationBarItem(selected=activeTab==i,enabled=linked || i==0 || i==3,
                            onClick={tab=i},icon={Glyph(page.second,LocalContentColor.current,23.dp)},label={Text(page.first)})
                    }
                }
            }
        }
        if(confirm.startsWith("stop")){
            val mode=when(confirm){"stopWatch"->"watch";"stopProtect"->"protect";else->"all"}
            AlertDialog(onDismissRequest={confirm=""},title={Text(when(mode){"watch"->"停止自动重连？";"protect"->"停止 系统防冻结？";else->"停止守护服务？"})},
                text={Text(when(mode){"watch"->"将停止 TCP 轮询和自动心跳，保留现有日志。";"protect"->"将停止名单维护，保留现有名单条目。";else->"将停止 TCP 轮询、自动心跳和名单维护，保留现有日志与名单条目。"})},
                confirmButton={TextButton(enabled=interactive,onClick={confirm="";toggle(mode,false)}){Text("停止")}},
                dismissButton={TextButton(onClick={confirm=""}){Text("取消")}})
        } else if(confirm!=""){
            val maintain=confirm=="protect" || confirm=="all"
            AlertDialog(onDismissRequest={confirm=""},title={Text(if(maintain)"启用系统防冻结？" else "开启自动重连？")},
                text={Text(if(maintain)(if(confirm=="all")"同时启用 120 秒轮询与自动心跳。\n" else "")+"立即并每 10 分钟检查 Millet、夜间名单和 Greezer，必要时补入 GMS 和关闭 GMS 限制。停止后保留已做的系统修改。接入 Shizuku 后自动恢复上次开启的守护。" else "退出界面后仍可运行。为区分效果，建议避免与其他自动重连功能同时使用。")},
                confirmButton={TextButton(enabled=interactive,onClick={val mode=confirm;confirm="";toggle(mode,true)}){Text("确认")}},
                dismissButton={TextButton(onClick={confirm=""}){Text("取消")}})
        }
    }
}
