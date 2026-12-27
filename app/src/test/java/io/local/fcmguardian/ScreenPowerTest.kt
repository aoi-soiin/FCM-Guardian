package io.local.fcmguardian
import org.junit.Test
import org.junit.Assert.*

class ScreenPowerTest {
    private val raw="mWakefulness=Awake\nmLastSleepTime=345082472\nmLastGlobalWakeTimeRealtime=582945996 (in 227324232 ms)\nmLastGlobalSleepTimeRealtime=582800095\nmWakefulness=1"
    @Test fun interactive(){
        val p=ScreenPower.parse(raw)!!
        assertEquals(145901L,p.priorOff())
        assertNull(p.offTime(585000000))
    }
    @Test fun doze(){
        val p=ScreenPower.parse(raw.replace("Awake","Dozing").replace("582945996","581000000"))!!
        assertEquals(2199905L,p.offTime(585000000))
        assertNull(p.offTime(23))
        assertNull(p.priorOff())
    }
    @Test fun unknown(){
        assertNull(ScreenPower.parse(""))
        assertNull(ScreenPower.parse("mWakefulness=Asleep")!!.offTime(123456789))
    }
}
