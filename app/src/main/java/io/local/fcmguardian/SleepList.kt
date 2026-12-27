package io.local.fcmguardian

internal object SleepList {
    private val header=Regex("""(?m)^[ \t]*mSleepModeWhitelistUids:[ \t]*(\d+)[ \t]*\r?$""")
    fun summary(raw:String,gms:Int,clash:Int):String {
        val match=header.find(raw) ?: return "未取得"
        val count=match.groupValues[1].toIntOrNull() ?: return "数量未知"
        if(count==0)return "当前为空 · 未证实限制状态"
        val ids=raw.substring(match.range.last+1).trimStart('\n','\r').lineSequence()
            .take(count).mapNotNull{it.trim().toIntOrNull()}.toSet()
        if(ids.size!=count)return "$count 项 · 成员未证实"
        fun member(id:Int)=when {id<=0->"未知";id in ids->"在列";else->"未列入"}
        return "$count 项 · GMS "+member(gms)+" · FlClash "+member(clash)
    }
}
