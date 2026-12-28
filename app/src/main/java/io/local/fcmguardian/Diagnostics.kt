package io.local.fcmguardian

import androidx.compose.foundation.clickable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONObject
import java.time.LocalDate

internal data class Inspection(val time:String,val items:List<Finding>,val idle:String)
internal fun inspectResult(s:JSONObject,network:String):Inspection{
    val items=mutableListOf<Finding>()
    fun add(label:String,value:String){items.add(finding(label,value))}
    fun parse(key:String,prefix:String=""){
        s.optString(key).lines().forEach {
            val parts=it.split("    ",limit=2)
            if(parts.size==2)add(prefix+parts[0],parts[1]) else add(prefix.ifBlank{key},"未知")
        }
    }
    add("FCM 连接",s.optString("label"))
    add("TCP 连接",s.optString("probe"))
    add("当前网络",network)
    val internet=s.optString("internet").lines()
    for(name in listOf("GMS","FlClash")){
        add("$name 网络",internet.firstOrNull{it.startsWith("$name    ")}?.substringAfter("    ")?:"未知")
        add("$name 冻结",s.optString("freeze").substringAfter("$name    ","").substringBefore("      "))
    }
    parse("policy","")
    parse("lists","")
    add("Greezer",s.optString("freezer"))
    add("普通名单",s.optString("lm")+s.optString("lmDetail").takeIf{s.optString("lmLevel")=="configured"}.orEmpty().let{if(it.isBlank())"" else " · $it"})
    return Inspection(s.optString("stamp"),items.sortedBy{it.grade.ordinal},internet.firstOrNull().orEmpty().substringAfter("    "))
}

@Composable private fun Details(title:String,close:()->Unit,body:@Composable ColumnScope.()->Unit){
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val progress=remember{Animatable(0f)}
        LaunchedEffect(Unit){progress.animateTo(1f,tween(170))}
        Surface(color=MaterialTheme.colorScheme.background,modifier=Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().widthIn(max=680.dp).graphicsLayer{
                alpha=progress.value
                translationX=(1-progress.value)*24.dp.toPx()
            }){
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=close,modifier=Modifier.semantics{contentDescription="返回"}){Glyph(Mark.Back)}
                    Text(title,Modifier.weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold)
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState(),overscrollEffect=null)
                    .padding(start=16.dp,end=16.dp,bottom=24.dp)){
                    Surface(shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp),content=body)
                    }
                }
            }
        }
    }
}

@Composable private fun Refresh(label:String,enabled:Boolean,running:Boolean,action:()->Unit){
    IconButton(onClick=action,enabled=enabled && !running,modifier=Modifier.semantics{contentDescription=label}){
        if(running)CircularProgressIndicator(Modifier.size(19.dp),strokeWidth=2.dp)
        else Glyph(Mark.Refresh,if(enabled)accent else muted.copy(alpha=.4f))
    }
}

@Composable private fun SectionLabel(text:String){
    Text(text,color=accent,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
}

@Composable internal fun StatusCheck(snapshot:Inspection?,running:Boolean,enabled:Boolean,action:()->Unit){
    var expanded by rememberSaveable{mutableStateOf(false)}
    Panel("状态检查",Mark.Scan,action={
        Refresh("刷新状态检查",enabled,running,action)
    },open=if(snapshot!=null)({expanded=true}) else null){
        if(snapshot!=null){
            val rows=snapshot.items
            val fcm=rows.first{it.name=="FCM 连接"}
            Text("FCM "+fcm.value,color=tone(fcm.grade),fontSize=20.sp,fontWeight=FontWeight.Bold)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                listOf(Grade.BAD,Grade.OK,Grade.CARE,Grade.UNKNOWN).forEach{grade->
                    val count=rows.count{it.grade==grade}
                    if(count>0)Text("$count "+if(grade==Grade.UNKNOWN)"待确认" else grade.label,color=tone(grade),fontSize=14.sp)
                }
                Spacer(Modifier.weight(1f))
                Glyph(Mark.Next,muted,16.dp)
            }
            if(expanded)Details("检查结果",{expanded=false}){
                DataRow("检查时间",snapshot.time)
                inspectionGroups(rows).forEach{(grade,group)->
                        HorizontalDivider()
                        Text((if(grade==Grade.UNKNOWN)"待确认" else grade.label)+" · "+group.size,
                            color=tone(grade),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                        group.forEach{DataRow(it.name,it.value,tone(grade))}
                }
                DataRow("深度休眠",snapshot.idle)
            }
        }
    }
}

@Composable private fun ComparisonRow(name:String,app:String,vpn:String,heading:Boolean=false,status:Boolean=false){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.weight(1f),fontSize=13.sp,color=muted)
        listOf(app,vpn).forEach { value->
            val tone=when {
                heading->MaterialTheme.colorScheme.onSurface
                status->tone(finding("网络",value).grade)
                value=="—"->muted
                else->MaterialTheme.colorScheme.onSurface
            }
            Text(value,Modifier.weight(1.13f),fontSize=14.sp,color=tone,
                fontWeight=if(heading || status)FontWeight.SemiBold else FontWeight.Normal,
                textAlign=androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable internal fun NetworkPanel(s:JSONObject,network:String,check:String,enabled:Boolean,running:Boolean,action:()->Unit){
    var open by rememberSaveable{mutableStateOf(false)}
    val night=s.optString("night")
    val app=remember(check){readPath(check)}
    val vpn=remember(night){readPath(night)}
    val testing=running || s.optBoolean("sampling")
    val hasData=check.isNotEmpty() || night.isNotEmpty()
    Panel("网络检测",Mark.Link,action={
        Refresh("刷新网络检测",enabled,testing,action)
    },open=if(hasData)({open=true}) else null){
        if(hasData){
            listOf("应用路径" to app,"VPN 路径" to vpn).forEach{(title,path)->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(title,Modifier.weight(1f),color=muted,fontSize=15.sp)
                    Text(path.status,color=tone(finding("网络",path.status).grade),fontSize=15.sp)
                    Glyph(Mark.Next,muted,16.dp)
                }
            }
        } else Text(if(testing)"检测中…" else "尚未检测",color=muted)
        if(open && hasData)Details("网络检测",{open=false}){
            ComparisonRow("最近结果","应用路径","VPN 路径",heading=true)
            HorizontalDivider()
            ComparisonRow("连接",app.status,vpn.status,status=true)
            ComparisonRow("DNS 解析",app.dns,vpn.dns)
            ComparisonRow("TCP 握手",app.tcp,vpn.tcp)
            ComparisonRow("检测时间",app.time,vpn.time)
            HorizontalDivider()
            DataRow("当前网络",network)
            DataRow("检测目标","mtalk.google.com")
            DataRow("TCP 端口","5228")
            Regex("""VPN#(\d+)""").find(night)?.let{DataRow("VPN 编号",it.groupValues[1])}
            if("底层 " in night) DataRow("底层网络",night.substringAfter("底层 ").substringBefore(" · "))
            if(app.detail.isNotBlank())Hint("应用路径 · "+app.detail,amber)
            if(vpn.detail.isNotBlank())Hint("VPN 路径 · "+vpn.detail,amber)
            SectionLabel("GMS 最近事件")
            Text(s.optString("attempt"),fontSize=15.sp)
            Text(s.optString("counter"),fontSize=15.sp)
        }
    }
}

@Composable internal fun AppsPanel(s:JSONObject,doze:Map<String,String>,names:Map<String,String>,watched:Set<String>?,running:Boolean,enabled:Boolean,action:()->Unit,save:(Set<String>)->Unit){
    var selected by rememberSaveable{mutableStateOf("")}
    var showAll by rememberSaveable{mutableStateOf(false)}
    var choosing by rememberSaveable{mutableStateOf(false)}
    if(choosing)AppPicker(watched,enabled,{choosing=false}){choosing=false;save(it)}
    val report=s.optString("report")
    val sections=report.split("\n\n")
    @Composable fun AppRows(all:Boolean){
        (if(all)sections else sections.take(3)).forEach { section->
            if("  ·  " !in section){Hint(section);return@forEach}
            val pkg=section.substringBefore("  ·  ")
            val name=names[pkg] ?: pkg
            val exemption=doze[pkg] ?: "未检查"
            val core=pkg==Evidence.GMS || pkg==Evidence.CLASH || pkg==Evidence.STANDARD_CLASH
            val findings=appFindings(section,exemption,core)
            // Default Doze policy on ordinary apps is informational.
            val status=findings.filterNot{!core && it.name=="Doze" && it.value=="未豁免"}.minBy{it.grade.ordinal}.grade
            val badge=when {
                status==Grade.BAD && "通知未授权" in section->"通知未授权"
                status==Grade.BAD && "已停止" in section->"已停止"
                status==Grade.BAD && "受限" in section->"网络受限"
                status==Grade.UNKNOWN && "通知未声明" in section && "未知" !in section->"通知未声明"
                status!=Grade.UNKNOWN->status.label
                "通知权限未知" in section->"通知未知"
                "网络 未知" in section->"网络未知"
                "冻结 未知" in section->"冻结未知"
                "停止状态未知" in section->"状态未知"
                else->"Doze 未知"
            }
            val open=selected==pkg && all==showAll
            Row(Modifier.fillMaxWidth().clickable{selected=if(open)"" else pkg}.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                AppIcon(pkg)
                Text(name,Modifier.weight(1f).padding(start=10.dp),fontWeight=FontWeight.Medium)
                Surface(shape=RoundedCornerShape(10.dp),color=tone(status).copy(alpha=.09f)){
                    Box(Modifier.padding(horizontal=10.dp,vertical=4.dp)){Hint(badge,tone(status))}
                }
                Spacer(Modifier.width(10.dp))
                Glyph(Mark.Next,muted,16.dp)
            }
            if(open){
                val info:@Composable ColumnScope.()->Unit={
                    androidx.compose.foundation.text.selection.SelectionContainer{DataRow("包名",pkg)}
                    findings.forEach{StatusRow(it.name,it.value,it.grade)}
                    if(pkg==Evidence.GMS){
                        HorizontalDivider()
                        SectionLabel("系统保护")
                        s.optString("lists").lines().forEach{line->
                            val parts=line.split("    ",limit=2)
                            if(parts.size==2)StatusRow(parts[0],parts[1])
                        }
                        StatusRow("Greezer",s.optString("freezer"))
                        NormalListRow(s)
                    }
                    AppSettingsLinks(pkg)
                }
                Details(name,{selected=""},info)
            }
            HorizontalDivider()
        }
    }
    Panel("应用体检",Mark.Grid,action={
        IconButton(onClick={choosing=true},enabled=enabled,modifier=Modifier.semantics{contentDescription="选择体检应用"}){
            Glyph(Mark.Settings,if(enabled)accent else muted)
        }
        Refresh("刷新应用体检",enabled,running,action)
    }){
        if(report.isNotBlank()) AppRows(false)
        else Text(if(running)"体检中…" else "尚未体检",color=muted)
        if(sections.size>3)TextButton(onClick={selected="";showAll=true},modifier=Modifier.fillMaxWidth()){
            Text("查看全部应用 · "+sections.size)
            Glyph(Mark.Next,accent,15.dp)
        }
    }
    if(showAll)Details("应用体检",{selected="";showAll=false}){AppRows(true)}
}

@Composable internal fun AnalysisPanel(s:JSONObject,records:List<Record>,today:LocalDate,alarmEvent:String){
    val data=remember(records,today){stats(records,today)}
    var open by rememberSaveable{mutableStateOf(false)}
    Panel("守护分析",Mark.Pulse,action={
        Glyph(Mark.Next,muted,16.dp)
    },open={open=true}){
        val timing=s.optString("timing").split(" · ")
        val rows=s.optJSONArray("timeline")
        val metrics=listOf("断开" to data.drops,"自动请求" to data.requests,"恢复" to data.restored)
        Surface(shape=RoundedCornerShape(16.dp),color=accent.copy(alpha=.065f)){
            Row(Modifier.fillMaxWidth().padding(vertical=15.dp),verticalAlignment=Alignment.CenterVertically){
                metrics.forEachIndexed { i,(title,value)->
                    if(i>0) VerticalDivider(Modifier.height(32.dp),color=accent.copy(alpha=.16f))
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                        Text(value.toString(),color=accent,fontSize=25.sp,fontWeight=FontWeight.Bold)
                        Hint(title)
                    }
                }
            }
        }
        DataRow("最长断线间隔",gapLabel(data.longest))
        if(open)Details("守护分析",{open=false}){
            SectionLabel("连接与恢复")
            Text(connectionCaption(s.optString("state"),s.optString("event"),List(rows?.length()?:0){rows!!.optString(it)},today),color=tone(finding("FCM",s.optString("label")).grade))
            StatusRow("上次心跳",s.optString("result"),outcomeGrade(s.optString("result")))
            if(alarmEvent.isNotBlank())StatusRow("上次定时",alarmEvent,outcomeGrade(alarmEvent))
            if(s.optString("morning").isNotBlank())StatusRow("晨间检查",s.optString("morning"),outcomeGrade(s.optString("morning")))
            HorizontalDivider()
            SectionLabel("本次守护")
            if(s.optBoolean("monitor")){
                DataRow("累计轮询",s.optInt("ticks").toString()+" 次")
                val poll=pollCaption(s.optString("pollInfo"),s.optInt("ticks"))
                Text(poll,fontSize=15.sp,color=tone(outcomeGrade(poll)))
                if(timing.size>=6)timing.forEach { part->
                    DataRow(part.substringBeforeLast(" "),part.substringAfterLast(" "))
                }
            } else Text("自动重连已关闭")
            if(s.optString("counter").isNotBlank()){
                HorizontalDivider()
                SectionLabel("GMS 事件")
                Text(s.optString("counter"),fontSize=15.sp)
            }
        }
    }
}
