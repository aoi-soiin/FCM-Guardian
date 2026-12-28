package io.local.fcmguardian

object Health {
    val defaults=listOf(Evidence.GMS,Evidence.CLASH,Evidence.STANDARD_CLASH,
        "com.openai.chatgpt","com.google.android.gm","org.telegram.messenger","com.facebook.orca",
        "com.instagram.android","com.instagram.barcelona","com.twitter.android","com.google.android.youtube")
    fun targets(installed:String,chosen:List<String>):List<Pair<String,Int>> {
        val ids=Regex("""(?m)^package:([A-Za-z0-9_.]+) uid:(\d+)""").findAll(installed)
            .associate{it.groupValues[1] to it.groupValues[2].toIntOrNull()}
        return chosen.distinct().mapNotNull{pkg->ids[pkg]?.takeIf{it>0}?.let{pkg to it}}
    }
    fun clashPackage(installed:String):Pair<String,Int>{
        val test=uid(installed,Evidence.CLASH)
        return if(test>0)Evidence.CLASH to test else Evidence.STANDARD_CLASH to uid(installed,Evidence.STANDARD_CLASH)
    }
    fun uid(packages:String,pkg:String):Int =
        Regex("""(?m)^package:${Regex.escape(pkg)} uid:(\d+)\b""")
            .find(packages)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    fun limit(dump:String):Boolean? = Regex("""(?m)^\s*IM mGmsLimitEnabled\s*:\s*(true|false)\b""")
        .find(dump)?.groupValues?.get(1)?.toBooleanStrictOrNull()
    fun block(policy:String,uid:Int):String {
        if(uid<=0) return "未知"
        val row=policy.lineSequence().firstOrNull { it.trimStart().startsWith("UID=$uid state=") } ?:return "未知"
        return when(val value=Regex("""effective=([A-Z_|]+)""").find(row)?.groupValues?.get(1)){
            null->"未知"
            "NONE"->"无阻断"
            else->"受限 $value"
        }
    }
    fun counts(raw:String):String {
        val all=raw.lineSequence().filter{Regex("""^\s*\d\d-\d\d [0-9:.]+ net=-?\d+: """).containsMatchIn(it)}.toList()
        if(all.isEmpty()) return "无可用事件"
        val closes=all.count {": Close err:" in it}
        val fail=all.count {": Failed connection" in it}
        val dns=all.count {": Failed connection err:3" in it && Regex("""err:3\b""").containsMatchIn(it)}
        return "关闭 $closes 次  ·  建连失败 $fail 次  ·  err:3 共 $dns 次"
    }
    fun summary(raw:String,pkg:String):String {
        val user=raw.substringAfter("User 0:","").substringBefore("User 999:")
        val stop=when{
            "stopped=true" in user->"已停止"
            "stopped=false" in user->"未停止"
            else->"停止状态未知"
        }
        val requested=raw.substringAfter("requested permissions:","").substringBefore("install permissions:").substringBefore("User 0:")
        val hasList="requested permissions:" in raw && "User 0:" in raw &&
            requested.lines().any{it.trim().matches(Regex("""[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)+"""))}
        val permission=when {
            "android.permission.POST_NOTIFICATIONS: granted=false" in user->"通知未授权"
            "android.permission.POST_NOTIFICATIONS: granted=true" in user->"通知已授权"
            hasList && "android.permission.POST_NOTIFICATIONS" !in requested->"通知未声明"
            else->"通知权限未知"
        }
        return pkg+"  ·  "+permission+"  ·  "+stop
    }
}
