package io.local.fcmguardian

import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun protectionCaption(enabled:Boolean,pending:Boolean,operation:String)=when {
    pending -> "同步中"
    operation=="enableProtection" -> "正在开启"
    operation=="pauseProtection" -> "正在停止"
    enabled -> "运行中"
    else -> "已停止"
}

// Skipped calls leave the previous result intact. Use the newest event returned by pulse().
internal fun pulseFeedback(event:String):String = when {
    "已跳过 · 两分钟冷却中" in event -> "两分钟冷却中，本次未发送"
    "已跳过 · " in event -> "当前${event.substringAfter("已跳过 · ")}，本次未发送"
    "手动 MCS #" in event && "请求已提交" in event -> "已提交心跳请求，等待复查"
    else -> "提交状态未知，请查看守护记录"
}

internal fun guardCaption(monitor:Boolean,protect:Boolean,state:String,probe:String,ticks:Int):String = when {
    !monitor && !protect -> "已停止"
    !monitor || !protect -> "部分开启"
    ticks==0 -> "等待首次检查"
    state=="OFFLINE" -> "连接已断开"
    state=="ONLINE" && probe=="已匹配" -> "运行正常"
    else -> "运行中 · 待核验"
}

// Keep the timestamp and TCP verdict from the same scheduled check.
internal fun pollCaption(info:String,ticks:Int):String {
    if(ticks<=0)return "等待首次检查"
    val fields=info.split('·').map{it.trim()}
    if(fields.size!=3 || fields[1]!="第 $ticks 次")return "等待更新检查结果"
    val status=when(fields[2]){
        "TCP 已匹配" -> "TCP 正常"
        "TCP 未匹配" -> "TCP 未匹配"
        "TCP 不可读" -> "TCP 不可读"
        else -> "TCP 未知"
    }
    return "上次检查 ${fields[0]} · $status"
}

// GMS timeline is newest first. A failed retry is not the start of an outage.
internal fun connectionCaption(state:String,last:String,lines:List<String>,today:LocalDate):String {
    val direct=last.substringBefore("  ").takeIf{it.matches(Regex("""\d\d:\d\d:\d\d"""))}
    val todayLabel=today.format(DateTimeFormatter.ofPattern("MM-dd"))
    fun stamp(line:String)=if(line.startsWith(todayLabel))line.substring(6,14) else line.take(14)
    val transition=lines.firstOrNull{it.length>=20 && (it.endsWith("  连接建立") || "  Close err:" in it)}
    return when(state){
        "ONLINE" -> when {
            !last.endsWith("  Connected") -> "连接时间未记录"
            transition!=null && transition.endsWith("  连接建立") && transition.substring(6,14)==direct -> "连接于 "+stamp(transition)
            direct!=null -> "连接于 $direct"
            else -> "连接时间未记录"
        }
        "OFFLINE" -> when {
            direct!=null && "  Disconnected" in last -> "断开于 $direct"
            transition!=null && "  Close err:" in transition -> "断开于 "+stamp(transition)
            direct!=null && "  Close err:" in last -> "断开于 $direct"
            direct!=null && "  Failed connection" in last -> "最近尝试 $direct"
            else -> "断开时间未记录"
        }
        "TRYING" -> if(direct==null)"正在建立连接" else "最近尝试 $direct"
        else -> "暂无有效连接记录"
    }
}
