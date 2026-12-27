package io.local.fcmguardian

enum class Link(val label:String) {
    ONLINE("已连接"), OFFLINE("已断开"), TRYING("连接中"), UNKNOWN("无法判定")
}

data class Sample(
    val link: Link, val last: String, val sent: String?, val ack: String?,
    val login: String?, val duration: String
) {
    fun compare(new: Sample): String = when {
        new.link == Link.UNKNOWN -> "复查失败 · 无法判定"
        new.link != Link.ONLINE -> "尚未恢复 · " + new.last
        new.login != null && new.login != login -> "观察到新连接 · 需排除自然重试"
        new.sent != null && new.sent != sent && new.ack != null && new.ack != ack &&
            new.ack >= new.sent -> "观察到新的心跳应答"
        else -> "当前在线 · 未见新连接或新应答"
    }
}

object Engine {
    private val event = Regex("""(\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}) net=-?\d+: (Connected\b|Disconnected\b|Close err:\d+|Failed connection err:\d+|Connecting using|Sent LoginRequest|Sent Client HB|Received Client HB Ack)""")
    fun parse(raw:String): Sample {
        val rows=event.findAll(raw).map { it.groupValues }.toList()
        fun time(prefix:String)=rows.lastOrNull { it[2].startsWith(prefix) }?.get(1)
        val last=rows.lastOrNull { !it[2].contains("HB") }
        val state=last?.get(2).orEmpty()
        val online=Regex("""(?m)^\s*connected=mtalk[^,\s]*,port=\d+""").containsMatchIn(raw)
        val link=when {
            online -> Link.ONLINE
            state.startsWith("Close") || state.startsWith("Failed") || state=="Disconnected" -> Link.OFFLINE
            state=="Connecting using" || state=="Sent LoginRequest" -> Link.TRYING
            else -> Link.UNKNOWN
        }
        return Sample(link, last?.let { it[1].substring(6,14)+"  "+state } ?: "缺少连接事件",
            time("Sent Client HB"),time("Received Client HB Ack"),time("Connected"),
            Regex("""connectTime=([\d:]+)""").find(raw)?.groupValues?.get(1) ?: "—")
    }
    fun socket(raw:String,uid:Int):Boolean? {
        if(uid<=0 || raw.lineSequence().count { "local_address" in it && "uid" in it }!=2) return null
        return raw.lineSequence().any { line ->
            val f=line.trim().split(Regex("""\s+"""))
            f.size>=8 && f[7].toIntOrNull()==uid && f[3]=="01" &&
                f[2].substringAfterLast(':').toIntOrNull(16) in 5228..5230
        }
    }
}
class Backoff {
    private var misses=0
    private var wait=120_000L
    private var next=0L
    fun tick(missing:Boolean?,now:Long):Boolean {
        if(missing!=true) {
            misses=0
            if(missing==false) { wait=120_000; next=0 }
            return false
        }
        return ++misses>=2 && now>=next
    }
    fun attempted(now:Long) {
        next=now+wait
        wait=(wait*2).coerceAtMost(1_800_000)
        misses=0
    }
}
