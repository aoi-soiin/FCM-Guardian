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
