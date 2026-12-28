package io.local.fcmguardian

import java.io.OutputStream
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.zip.*

internal fun needsInspection(now:Long,last:Long?)=last==null || now<last || now-last>=60_000L

internal enum class Grade(val label:String){ BAD("异常"), CARE("关注"), UNKNOWN("未知"), OK("正常") }
internal data class Finding(val name:String,val value:String,val grade:Grade)
internal fun finding(name:String,value:String):Finding {
    val grade=when {
        value in listOf("已授权","未停止","已接通","已补入并核对","精确定时","运行正常","运行中")->Grade.OK
        value=="未授权" || (name=="运行状态" && value=="已停止") ||
            value=="无网络" || value.endsWith("失败") || value.endsWith("超时") ||
            value.startsWith("定时失败") || "写入失败" in value || "回读不一致" in value -> Grade.BAD
        value.startsWith("普通定时") || value=="部分开启" || "已跳过" in value && "异常" in value ->Grade.CARE
        value in listOf("已连接","已匹配","VPN","无阻断","已豁免","在名单中","限制关闭","运行时已包含 GMS","0 次","已开启")->Grade.OK
        value in listOf("已断开","无活动网络","添加失败") || value.startsWith("受限")->Grade.BAD
        value in listOf("未匹配","未豁免","未列入","限制开启","运行时未列入 GMS","已关闭","Wi-Fi","其他网络","蜂窝") ||
            Regex("""[1-9]\d* 次""").matches(value)->Grade.CARE
        else->Grade.UNKNOWN
    }
    return Finding(name,value.ifBlank{"未检测"},grade)
}

internal fun appFindings(section:String,exemption:String,core:Boolean):List<Finding>{
    val values=section.substringAfter("  ·  ").replace("\n","  ·  ").split("  ·  ")
    val rows=listOf("通知","运行状态","冻结","网络").mapIndexed{index,name->
        finding(name,values.getOrNull(index).orEmpty().removePrefix(name).trim())
    }
    val idle=finding("Doze",exemption)
    return rows+if(!core && exemption=="未豁免")idle.copy(grade=Grade.UNKNOWN) else idle
}

internal fun outcomeGrade(text:String):Grade=when {
    "已断开" in text || "已确认断线" in text || "尚未恢复" in text || "复查失败" in text ||
        "Close err:" in text || "Failed connection err:" in text || "写入失败" in text -> Grade.BAD
    "未匹配" in text || "尚未证实恢复" in text || "证据不足" in text || "等待复查" in text ||
        "不可读" in text || "超时 ·" in text || "读取异常" in text -> Grade.CARE
    "已连接" in text || "观察到新连接" in text || "新的心跳应答" in text ||
        "当前在线" in text || "已确认在线" in text || "GMS 在线且 TCP 已匹配" in text || "TCP 正常" in text -> Grade.OK
    else -> Grade.UNKNOWN
}

internal fun inspectionTitle(items:List<Finding>):String {
    val bad=items.count{it.grade==Grade.BAD}
    val care=items.count{it.grade==Grade.CARE}
    val unknown=items.count{it.grade==Grade.UNKNOWN}
    return when {
        items.isEmpty()->"暂无结果"
        bad>0->"$bad 项异常"
        care>0->"$care 项需关注"
        unknown>0->"$unknown 项待确认"
        else->"全部正常"
    }
}

internal fun inspectionGroups(items:List<Finding>)=Grade.entries.mapNotNull{grade->
    val group=items.filter{it.grade==grade}
    if(group.isEmpty())null else grade to group
}

internal fun gapLabel(seconds:Long?):String=when {
    seconds==null->"—"
    seconds<60->"${seconds}秒"
    seconds<3600->"${seconds/60}分${seconds%60}秒"
    else->"${seconds/3600}时${seconds/60%60}分${seconds%60}秒"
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
