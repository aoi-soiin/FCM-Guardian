package io.local.fcmguardian

internal data class ScreenPower(val awake:Boolean,val sleep:Long,val wake:Long){
    fun offTime(elapsed:Long):Long?=if(!awake && sleep in 1..elapsed && wake<=sleep) elapsed-sleep else null
    fun priorOff():Long?=if(awake && sleep in 1 until wake)wake-sleep else null
    companion object {
        fun parse(raw:String):ScreenPower? {
            val state=Regex("""(?m)^\s*mWakefulness=(Awake|Asleep|Dozing|Dreaming)\b""")
                .find(raw)?.groupValues?.get(1) ?: return null
            fun stamp(key:String)=Regex("""\bmLastGlobal""" + key + """TimeRealtime=(\d+)""").find(raw)
                ?.groupValues?.get(1)?.toLongOrNull() ?: -1L
            return ScreenPower(state=="Awake" || state=="Dreaming",stamp("Sleep"),stamp("Wake"))
        }
    }
}

// A short wake can be over before the next CPU-time poll. Remember the previous
// sleep timestamp because PowerManager replaces it as soon as the screen goes off.
internal class WakeHistory {
    private var previousSleep = -1L
    private var handled = -1L

    fun observe(power:ScreenPower, now:Long, quietMs:Long, wasResting:Boolean):Boolean {
        val wake=power.wake
        val before=power.priorOff() ?: previousSleep.takeIf { it in 1 until wake }?.let { wake-it }
        if(power.sleep in 1..now) previousSleep=power.sleep
        if(wake !in 1..now || wake<=handled) return false
        if(!power.awake && power.sleep !in wake..now) return false
        if(!wasResting && (before==null || before<quietMs)) return false
        if(!power.awake && before==null) return false
        handled=wake
        // Do not wake a phone that has already entered another quiet interval.
        return (power.awake || now-power.sleep<quietMs) && now-wake<quietMs
    }
}
