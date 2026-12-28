package io.local.fcmguardian

internal fun allowVpnProbe(manual:Boolean,now:Long,lastAutomatic:Long)=manual || now-lastAutomatic>=120_000L

internal data class PathReading(val time:String,val dns:String,val tcp:String,val status:String,val detail:String=""){
    val connected get()=status=="已接通"
}

private val stampPattern=Regex("""^\d{2}:\d{2}(?::\d{2})?\b""")
private val dnsPattern=Regex("""(?:解析|DNS \d+ 条)\s+(\d+)\s*ms""")
private val tcpPattern=Regex("""TCP(?: 5228 已接通)?\s+(\d+)\s*ms""")

// Presentation only. Preserve "not attempted" when a prerequisite failed.
internal fun readPath(raw:String):PathReading {
    val time=stampPattern.find(raw)?.value ?: "—"
    fun value(regex:Regex)=regex.find(raw)?.groupValues?.get(1)?.let{ "$it ms" }
    val dns=value(dnsPattern)
    val tcp=value(tcpPattern)
    val outcome=when {
        raw.isBlank()->"未检测"
        "冷却" in raw->"冷却中"
        "跳过" in raw->"已跳过"
        "检测中" in raw->"检测中"
        "无活动网络" in raw->"无网络"
        "VPN 绑定 失败" in raw->"绑定失败"
        "解析超时" in raw || "DNS 失败 TimeoutException" in raw->"解析超时"
        "无法完成解析" in raw || "解析未返回地址" in raw || "DNS 失败" in raw->"解析失败"
        "TCP" in raw && "失败" in raw->"握手失败"
        dns!=null && tcp!=null->"已接通"
        else->"未确认"
    }
    val detail=when(outcome){
        "已接通","未检测","检测中"->""
        "冷却中"->"后台检测间隔 2 分钟"
        "已跳过"->if("唯一 VPN" in raw)"未找到唯一可用 VPN" else "网络状态已变化"
        else->raw.substringAfter("shell 对照 · ").substringAfter("应用路径 · ")
            .substringAfterLast("已验证 · ").substringBefore(" · 实际 ").substringBefore(" · 总计 ")
    }
    return PathReading(time,dns?:"—",tcp?:"—",outcome,detail)
}
