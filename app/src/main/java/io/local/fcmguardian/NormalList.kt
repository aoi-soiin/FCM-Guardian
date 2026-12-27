package io.local.fcmguardian

// These observations must never trigger a repair.
object NormalList {
    enum class Request { NONE, RETURNED, FAILED, UNKNOWN }
    data class Result(val title:String, val detail:String, val level:String)

    private val field=Regex("""(?m)^[ \t]*mAllowList[ \t]*:[ \t]*([^\r\n]*)""")
    fun runtime(dump:String):Boolean? {
        val row=field.find(dump)?.groupValues?.get(1)?.trim() ?: return null
        if(row.isEmpty()) return false
        // HyperOS prints a comma after each package. Ignore incomplete dumps.
        if(!row.endsWith(',')) return null
        return Evidence.member(row,',')
    }

    fun configured(value:String):Boolean? {
        val parts=value.trim().split('_')
        if(parts.size<4 || parts[0]!="enable" || parts[1].toIntOrNull()==null ||
            parts[2]!="allowlist") return null
        val end=parts.indexOf("wakeuplist")
        if(end<3) return null
        return Evidence.GMS in parts.subList(3,end)
    }

    fun request(output:String)=when {
        "SecurityException" in output || "Permission Denial" in output ||
            "Exception occurred" in output -> Request.FAILED
        "MilletEnable=" in output -> Request.RETURNED
        else -> Request.UNKNOWN
    }

    fun assess(runtime:Boolean?, config:Boolean?, last:Request):Result {
        val request=when(last){
            Request.FAILED -> "上次添加失败"
            Request.UNKNOWN -> "上次添加结果未知"
            Request.RETURNED -> "上次添加请求已返回"
            Request.NONE -> ""
        }
        if(runtime==true) return Result("运行时已包含 GMS","已从 Greezer 普通名单回读","verified")
        if(runtime==false) return Result("运行时未列入 GMS",
            if(config==true) "系统配置已包含，运行时未列入" else request,"warning")
        val detail=if(config==false) "系统配置未列入，运行时未核验" else "运行时未核验"
        return when {
            config==true -> Result("系统配置已包含 GMS",
                if(last==Request.FAILED) "上次添加失败，运行时未核验" else detail,"configured")
            last==Request.FAILED -> Result("添加失败",detail,"error")
            last==Request.RETURNED -> Result("已请求添加",detail,"warning")
            last==Request.UNKNOWN -> Result("添加结果未知",detail,"warning")
            else -> Result("成员未确认",detail,"unknown")
        }
    }
}
