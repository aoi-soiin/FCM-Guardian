package io.local.fcmguardian

import androidx.compose.foundation.clickable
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

@Composable private fun tone(g:Grade)=when(g){
    Grade.BAD->MaterialTheme.colorScheme.error
    Grade.CARE->amber
    Grade.OK->accent
    Grade.UNKNOWN->muted
}

@Composable internal fun StatusCheck(snapshot:Inspection?,running:Boolean,enabled:Boolean,action:()->Unit){
    var expanded by rememberSaveable{mutableStateOf(false)}
    Panel("状态检查",Mark.Scan,action={
        Button(onClick=action,enabled=enabled){Text(if(running)"检查中" else "开始检查")}
    }){
        if(running) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(snapshot==null) Hint("只读检查连接、网络限制、冻结记录和系统名单。结果会显示在这里。")
        else {
            val rows=snapshot.items
            val fcm=rows.first{it.name=="FCM 连接"}
            Text("FCM ${fcm.value} · 上次检查 ${snapshot.time}",color=tone(fcm.grade),fontWeight=FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Grade.entries.reversed().forEach { g->Hint("${rows.count{it.grade==g}} ${g.label}",tone(g)) }
            }
            HorizontalDivider()
            val visible=if(expanded)rows else rows.filter{it.grade!=Grade.OK}.take(3)
            visible.forEach { DataRow(it.name,it.value,tone(it.grade)) }
            if(expanded){
                Hint("深度休眠 · ${snapshot.idle}。冻结次数仅覆盖系统保留的事件。未豁免或未使用 VPN 不一定意味着故障。")
            }
            TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()){
                Text(if(expanded)"收起检查项目" else "查看全部 ${rows.size} 项")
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
                value=="已接通"->accent
                status && (value.endsWith("失败") || value.endsWith("超时") || value=="无网络")->amber
                status || value=="—"->muted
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
    Panel("网络检测",Mark.Link,action={ Hint("当前网络  $network") }){
        if(check.isEmpty() && night.isEmpty()){
            Hint("对比应用与 VPN 路径的域名解析和 TCP 握手。")
        } else {
            ComparisonRow("最近结果","应用路径","VPN 路径",heading=true)
            HorizontalDivider()
            ComparisonRow("连接",app.status,vpn.status,status=true)
            ComparisonRow("DNS 解析",app.dns,vpn.dns)
            ComparisonRow("TCP 握手",app.tcp,vpn.tcp)
            ComparisonRow("检测时间",app.time,vpn.time)
            if(vpn.status=="冷却中" || vpn.status=="已跳过") Hint(vpn.detail,amber)
        }
        Button(onClick=action,enabled=enabled && !s.optBoolean("sampling"),modifier=Modifier.fillMaxWidth()){
            Text(if(running || s.optBoolean("sampling"))"正在检测…" else "开始网络检测")
        }
        TextButton(onClick={open=!open},modifier=Modifier.fillMaxWidth()){Text(if(open)"收起详情" else "查看检测详情")}
        if(open){
            DataRow("检测目标","mtalk.google.com")
            DataRow("TCP 端口","5228")
            Regex("""VPN#(\d+)""").find(night)?.let{DataRow("VPN 编号",it.groupValues[1])}
            if("底层 " in night) DataRow("底层网络",night.substringAfter("底层 ").substringBefore(" · "))
            if(app.detail.isNotBlank())Hint("应用路径 · "+app.detail,amber)
            if(vpn.detail.isNotBlank() && vpn.status !in listOf("冷却中","已跳过"))Hint("VPN 路径 · "+vpn.detail,amber)
            HorizontalDivider()
            Hint("应用路径使用 Guardian 当前网络，VPN 路径由 Shizuku 绑定。两列各自保留最近一次结果，可能经过同一条线路。")
            Hint("VPN 解析耗时包含绑定时间。握手成功无法证明 GMS 已登录。")
            Hint("GMS 最近事件")
            Hint(s.optString("attempt"))
            Hint(s.optString("counter"))
        }
    }
}


@Composable internal fun AppsPanel(s:JSONObject,doze:Map<String,String>,running:Boolean,enabled:Boolean,action:()->Unit){
    var selected by rememberSaveable{mutableStateOf("")}
    var showAll by rememberSaveable{mutableStateOf(false)}
    val report=s.optString("report")
    val sections=report.split("\n\n")
    Panel("系统与应用",Mark.Grid,action={
        OutlinedButton(onClick=action,enabled=enabled){Text(if(running)"正在体检…" else "开始应用体检")}
    }){
        if(report.isBlank()) Hint("按应用查看通知权限、冻结、网络限制和 Doze 豁免。只读检查，不修改名单。")
        else (if(showAll)sections else sections.take(2)).forEach { section->
            val name=section.substringBefore("  ·  ")
            if(name !in Health.apps.values){Hint(section);return@forEach}
            val exemption=doze[name] ?: s.optString("policy").lines()
                .firstOrNull{it.startsWith("$name Doze    ")}?.substringAfter("    ") ?: "未检查"
            val core=name=="GMS" || name.startsWith("FlClash")
            val alerts=buildList{
                if("通知未授权" in section)add("若需要通知，请核对通知权限。")
                if("已停止" in section)add("打开应用后重新检查。")
                if("受限" in section)add("检查该应用的后台联网限制。")
                if(Regex("""冻结 [1-9]""").containsMatchIn(section))add("对照断线时间查看冻结记录。")
                if(core && exemption=="未豁免")add("未豁免是常见设置，先观察休眠期间的表现。")
            }
            val status=when{
                alerts.isNotEmpty()->Grade.CARE
                "未知" in section || (core && exemption!="已豁免")->Grade.UNKNOWN
                else->Grade.OK
            }
            val open=selected==name
            Row(Modifier.fillMaxWidth().clickable{selected=if(open)"" else name}.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                Text(name,Modifier.weight(1f),fontWeight=FontWeight.Medium)
                Hint(status.label+if(open)"  −" else "  ＋",tone(status))
            }
            if(open){
                Hint(section.substringAfter("  ·  "))
                DataRow("Doze",exemption)
                if(!core && exemption=="未豁免")Hint("应用遵循系统默认休眠策略。")
                if(name=="GMS"){
                    Hint(s.optString("lists"))
                    Hint("Greezer ${s.optString("freezer")} · ${s.optString("lm")} ${s.optString("lmDetail")}")
                }
                alerts.forEach { Hint(it,amber) }
            }
            HorizontalDivider()
        }
        if(sections.size>2)TextButton(onClick={showAll=!showAll},modifier=Modifier.fillMaxWidth()){
            Text(if(showAll)"收起其他应用" else "查看其他 ${sections.size-2} 个应用")
        }
    }
}

@Composable internal fun AnalysisPanel(s:JSONObject,records:List<Record>,today:LocalDate){
    val data=remember(records,today){stats(records,today)}
    var open by rememberSaveable{mutableStateOf(false)}
    Panel("守护分析",Mark.Moon){
        val timing=s.optString("timing").split(" · ")
        val rows=s.optJSONArray("timeline")
        Hint(connectionCaption(s.optString("state"),s.optString("event"),List(rows?.length()?:0){rows!!.optString(it)},today))
        if(s.optBoolean("monitor")){
            val ticks=s.optInt("ticks")
            DataRow("本次守护累计轮询","$ticks 次",accent)
            Hint(pollCaption(s.optString("pollInfo"),ticks))
        } else Hint("自动重连已关闭")
        if(timing.size>=6){
            Row(Modifier.fillMaxWidth()){
                timing.take(3).forEach { part->
                    Column(Modifier.weight(1f)){
                        Hint(part.substringBeforeLast(" "))
                        Text(part.substringAfterLast(" "),fontSize=21.sp,color=accent,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
        HorizontalDivider()
        Hint("今日 · 按本机保留的守护日志统计")
        DataRow("观察到断开","${data.drops} 次")
        DataRow("自动请求","${data.requests} 次")
        DataRow("观察到恢复","${data.restored} 次")
        DataRow("最长已配对间隔",data.longest?.let{"${it/3600}时 ${it/60%60}分 ${it%60}秒"}?:"暂无完整记录")
        TextButton(onClick={open=!open}){Text(if(open)"收起分析" else "查看统计依据")}
        if(open){
            Hint("每 120 秒检查 TCP，休眠时可能延迟。")
            Hint(s.optString("result"))
            Hint(timing.drop(3).joinToString(" · "))
            Hint("只配对守护采样的断开与连接，按恢复日期计算间隔。采样可能遗漏短断线，未配对的连接不算恢复。自动请求数只统计提交记录，恢复不代表请求生效。")
            Hint(s.optString("counter"))
            Hint("GMS 事件另见记录页。err:3 不能单独确定 DNS 故障。")
        }
    }
}
