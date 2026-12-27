package io.local.fcmguardian

internal enum class LogView(val label:String) {
    ALL("全部"), RECOVERY("断线与恢复"), POLL("轮询"), POLICY("名单");
    fun accepts(line:String)=when(this){
        ALL->true
        RECOVERY->listOf("自动恢复","智能休息","亮屏检查","晨间","断线","连接状态","MCS","复查 +","未匹配","TCP 不可读","轮询异常","shell 对照").any { it in line }
        POLL->"轮询" in line
        POLICY->listOf("名单","Greezer","Millet","GMS 限制","豁免").any { it in line }
    }
}
