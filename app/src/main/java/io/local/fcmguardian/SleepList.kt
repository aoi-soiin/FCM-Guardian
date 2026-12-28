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

    // HyperOS 4.0.8 on Xiaomi 17 maps SLEEPMODE_MATCH to 0x4000. Do not
    // interpret other ROMs' numeric bits without the corresponding label.
    fun chain(raw:String,gms:Int,clash:Int):String {
        val prefix="current ownerMatch configuration:"
        val header=raw.lineSequence().map { it.trim() }.firstOrNull { it.startsWith(prefix) }
            ?.removePrefix(prefix)?.trim()?.split(Regex("""\s+""")).orEmpty()
        val mask=header.firstOrNull()?.toLongOrNull()?.takeIf { it>=0L }
        val tag="SLEEPMODE_MATCH"
        val state=when {
            mask==null -> "未知"
            mask and 16384L != 0L && tag in header -> "开启"
            mask and 16384L == 0L && tag !in header -> "关闭"
            else -> "未知"
        }
        val table=raw.substringAfter("sUidOwnerMap:","").substringBefore("sUidPermissionMap:","")
        fun flag(id:Int):String {
            if(id<=0 || table.isBlank())return "未知"
            val row=table.lineSequence().map { it.trim().split(Regex("""\s+""")) }
                .firstOrNull { it.firstOrNull()?.toIntOrNull()==id } ?: return "未见条目"
            return when {
                tag in row -> "有标记"
                row.size<2 || row.any { it.contains("UNKNOWN",true) } -> "未知"
                else -> "无标记"
            }
        }
        return "睡眠网络链 $state · GMS "+flag(gms)+" · FlClash "+flag(clash)
    }
}
