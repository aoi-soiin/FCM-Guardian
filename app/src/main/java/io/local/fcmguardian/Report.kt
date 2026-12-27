package io.local.fcmguardian

import java.io.OutputStream
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.zip.*

internal enum class Grade(val label:String){ BAD("异常"), CARE("关注"), UNKNOWN("未知"), OK("正常") }
internal data class Finding(val name:String,val value:String,val grade:Grade)
internal fun finding(name:String,value:String):Finding {
    val grade=when {
        value in listOf("已连接","已匹配","VPN","无阻断","已豁免","在名单中","限制关闭","运行时已包含 GMS","0 次","已开启")->Grade.OK
        value in listOf("已断开","无活动网络","添加失败") || value.startsWith("受限")->Grade.BAD
        value in listOf("未匹配","未豁免","未列入","限制开启","运行时未列入 GMS","已关闭","Wi-Fi","其他网络","蜂窝") ||
            Regex("""[1-9]\d* 次""").matches(value)->Grade.CARE
        else->Grade.UNKNOWN
    }
    return Finding(name,value.ifBlank{"未检测"},grade)
}

internal data class Window(val label:String,val start:LocalDateTime?=null,val end:LocalDateTime?=null){
    fun includes(t:LocalDateTime?)=if(start==null && end==null) true else t!=null &&
        (start==null || !t.isBefore(start)) && (end==null || t.isBefore(end))
    companion object {
        val format:DateTimeFormatter=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)
        fun custom(from:String,to:String):Window?=runCatching {
            val a=LocalDateTime.parse(from.trim(),format)
            val b=LocalDateTime.parse(to.trim(),format)
            require(b>=a)
            Window("${format.format(a)} 至 ${format.format(b)}",a,b.plusMinutes(1))
        }.getOrNull()
    }
}

internal data class Record(val line:String,val at:LocalDateTime?)
internal fun records(lines:List<String>,today:LocalDate):List<Record> =lines.map { line->
    val at=runCatching {
        val month=line.substring(0,2).toInt()
        val day=line.substring(3,5).toInt()
        val year=if(month>today.monthValue || month==today.monthValue && day>today.dayOfMonth) today.year-1 else today.year
        LocalDateTime.of(year,month,day,line.substring(6,8).toInt(),line.substring(9,11).toInt(),line.substring(12,14).toInt())
    }.getOrNull()
    Record(line,at)
}

internal data class Stats(val drops:Int,val restored:Int,val requests:Int,val longest:Long?)
internal fun stats(newestFirst:List<Record>,today:LocalDate):Stats {
    var start:LocalDateTime?=null
    var longest:Long?=null
    var drops=0
    var restored=0
    var requests=0
    for((line,at) in newestFirst.asReversed()){
        if(at==null) continue
        val current=at.toLocalDate()==today
        when{
            "守护开启" in line || "守护已关闭" in line -> start=null
            "连接状态 · 已断开" in line && start==null -> { start=at; if(current)drops++ }
            "连接状态 · 已连接" in line && start!=null -> {
                if(current && at>=start){
                    restored++
                    val duration=Duration.between(start,at).seconds
                    longest=maxOf(longest?:0,duration)
                }
                start=null
            }
            current && "自动 MCS" in line && "请求已提交" in line -> requests++
        }
    }
    return Stats(drops,restored,requests,longest)
}

internal object ExportData {
    private val ip=Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b|(?i)(?<![\w:])(?:[\da-f]{0,4}:){3,}[\da-f:]*(?!\w)""")
    private val secrets=Regex("""(?i)\b(token|password|authorization|ssid|bssid|deviceid)\s*[:=]\s*[^\r\n]+""")
    fun safe(text:String)=text.replace(ip,"[地址]").replace(secrets,"[已隐藏]")
    fun zip(out:OutputStream,summary:String,events:String,gms:String){
        ZipOutputStream(out).use { z->
            for((name,body) in listOf("summary.txt" to summary,"guardian.txt" to events,"gms.txt" to gms)){
                z.putNextEntry(ZipEntry(name))
                z.write(safe(body).toByteArray())
                z.closeEntry()
            }
        }
    }
}
