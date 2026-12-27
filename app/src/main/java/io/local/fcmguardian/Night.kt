package io.local.fcmguardian

data class Moment(val elapsed:Long,val awake:Long) {
    fun since(start:Moment):String {
        val wall=(elapsed-start.elapsed).coerceAtLeast(0)
        val up=(awake-start.awake).coerceIn(0,wall)
        return "实际 ${wall/1000}s · 清醒 ${up/1000}s · 深睡约 ${(wall-up)/1000}s"
    }
}

object Night {
    data class Route(val id:String,val handle:Long,val description:String)
    private val agent=Regex("""^NetworkAgentInfo\{network\{(\d+)\}\s+handle\{(\d+)\}\s+ni\{(\w+)[^}]*?\sCONNECTED\b""")
    fun vpn(dump:String):Route? {
        val rows=dump.lineSequence().mapNotNull { line ->
            agent.find(line.trimStart())?.let { it.groupValues to line }
        }.toList()
        val (vpn,line)=rows.singleOrNull { it.first[3]=="VPN" } ?: return null
        val handle=vpn[2].toLongOrNull()?.takeIf { it>0 } ?: return null
        val ids=Regex("""UnderlyingNetworks: \[([0-9, ]+)\]""").find(line)?.groupValues?.get(1)
        val base=ids?.split(',')?.joinToString("+") { id ->
            val row=rows.firstOrNull{it.first[1]==id.trim()}
            val type=when(row?.first?.get(3)){"WIFI"->"Wi-Fi";"MOBILE"->"蜂窝";else->"未知"}
            val validated=if(row==null) "未知" else if("IS_VALIDATED" in row.second) "已验证" else "未见验证"
            "$type#${id.trim()} $validated"
        } ?: "未知"
        return Route(vpn[1],handle,"VPN#${vpn[1]} · 底层 $base")
    }

    private val events=Regex("""(?m)^[ \t]*\d\d-\d\d (\d\d:\d\d:\d\d\.\d{3}) net=-?\d+: (Connecting using|Sent LoginRequest|Failed connection err:\d+|Connected\b|Close err:\d+)(.*)$""")
    private fun ms(t:String)=t.substring(0,2).toInt()*3600000+t.substring(3,5).toInt()*60000+
        t.substring(6,8).toInt()*1000+t.substring(9).toInt()
    fun attempt(raw:String):String {
        var start=""
        var route=""
        var login=false
        var last=""
        for(match in events.findAll(raw)){
            val (time,event,tail)=match.destructured
            when(event){
                "Connecting using" -> {
                    start=time
                    login=false
                    route=Regex("""GcmNetwork\{(\d+) VPN""").find(tail)?.let{"VPN#"+it.groupValues[1]} ?: "VPN 未确认"
                    last="$start $route 建连中"
                }
                "Sent LoginRequest" -> login=true
                else -> {
                    val cost=if(start.isEmpty()) "" else {
                        val duration=(ms(time)-ms(start)+86400000)%86400000
                        val stage=if(login)"已发登录" else "未见登录"
                        " · $route · ${duration}ms · $stage"
                    }
                    last="$time $event$cost"
                    start=""
                }
            }
        }
        return last.ifEmpty{"无建连事件"}
    }
}
