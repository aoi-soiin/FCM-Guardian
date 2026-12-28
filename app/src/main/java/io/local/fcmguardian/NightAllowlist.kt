package io.local.fcmguardian

// One instance per Shizuku service. GuardService serializes diagnostics and repairs.
internal class NightAllowlist(
    private val read:()->String?,
    private val write:(String)->Boolean,
    private val log:(String)->Unit
) {
    companion object {
        const val KEY="com.miui.game.allowlist"
        private val packages=Regex("""[a-zA-Z0-9_.]+""")
    }
    private var reloadPending=true
    private var awaiting:String?=null

    // settings get prints one line, including a newline for an empty string.
    // Null from the command runner, silent output and error text are NOT empty lists.
    private fun snapshot():String? {
        val output=read() ?: return null
        if(!output.endsWith('\n'))return null
        val raw=output.dropLast(1).removeSuffix("\r")
        if(raw.isEmpty() || raw=="null")return raw
        if(raw.length>8192 || !packages.matches(raw) || '.' !in raw)return null
        return raw
    }

    fun inspect(repair:Boolean):String {
        fun fail(reason:String):String {
            if(repair)log(reason)
            return reason
        }
        val raw=snapshot() ?: return fail("读取异常 · 已跳过")
        val listed=Evidence.GMS in raw.split('_')
        if(!repair)return if(listed)"配置在列" else "未列入"
        if(raw==awaiting) {
            awaiting=null
            reloadPending=false
            log("延后回读一致 · 配置在列，缓存未核验")
        }
        if(listed && !reloadPending)return "配置在列"
        val empty=raw.isEmpty() || raw=="null"
        val action=when {
            listed -> "请求重载"
            empty -> "空名单补入"
            else -> "缺失补入"
        }
        // The OEM reader uses Java split("_"), discarding trailing empty fields.
        val next=when {
            // Pair 0/1, 2/3, ... trailing delimiters so repeat reloads are reversible.
            listed -> if(raw.takeLastWhile { it=='_' }.length%2==1)raw.dropLast(1) else raw+"_"
            empty -> Evidence.GMS
            else -> raw+(if(raw.endsWith('_'))"" else "_")+Evidence.GMS
        }
        if(next.length>8192)return fail("长度异常 · 已跳过")
        val latest=snapshot() ?: return fail("复读异常 · 已跳过")
        if(latest!=raw)return fail("名单有变化 · 已暂缓")
        if(!write(next))return fail(action+" · 写入失败")
        awaiting=next
        val after=snapshot() ?: return fail(action+" · 已写入，回读异常")
        awaiting=null
        if(after!=next)return fail(action+" · 回读不一致")
        reloadPending=false
        log(action+" · 已写入，回读一致 · 缓存未核验")
        return "配置在列"
    }
}
