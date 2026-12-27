package io.local.fcmguardian

object Evidence {
    const val GMS="com.google.android.gms"
    const val STANDARD_CLASH="com.follow.clash"
    const val CLASH="com.follow.clash.flagtest"
    private val event=Regex("""(?m)^\s*(\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}) net=-?\d+: (Reconnect alarm delay|Connecting using|Sent LoginRequest|Connected\b|Close err:\d+|Failed connection err:\d+|Active network switched|Sent Client HB|Received Client HB Ack)""")
    fun timeline(raw:String):List<String> = event.findAll(raw).map {
        val label=when(val name=it.groupValues[2]){
            "Reconnect alarm delay" -> "GMS 重试闹钟"
            "Connecting using" -> "开始建连"
            "Sent LoginRequest" -> "发送登录请求"
            "Connected" -> "连接建立"
            "Active network switched" -> "底层网络切换"
            "Sent Client HB" -> "客户端心跳"
            "Received Client HB Ack" -> "心跳应答"
            "Failed connection err:3" -> "连接失败 err:3 · 排查解析"
            else -> name
        }
        it.groupValues[1]+"  "+label
    }.toList().takeLast(40)

    fun freezes(raw:String,uid:Int):String {
        if(uid<=0 || !raw.contains("MilletEnable=")) return "未知"
        val f=Regex("""\bFZ uid\s*=\s*$uid\b""")
        return raw.lineSequence().count { f.containsMatchIn(it) }.toString()+" 次"
    }
    fun member(value:String,sep:Char):Boolean? {
        if(value.isBlank() || value=="null" || value.length>8192 ||
            !value.matches(Regex("""[a-zA-Z0-9_. ,]+"""))) return null
        val items=value.trimEnd(sep).split(sep).map { it.trim() }
        if(items.any { '.' !in it || ' ' in it || ',' in it }) return null
        return GMS in items
    }
    fun append(value:String,sep:Char):String? {
        if(member(value,sep)!=false) return null
        return value+ (if(value.endsWith(sep)) "" else sep.toString()) +GMS
    }
}
