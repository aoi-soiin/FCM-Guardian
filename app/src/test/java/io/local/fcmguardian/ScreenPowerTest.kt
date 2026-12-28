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

    private val delay=1800000L
    @Test fun firstPollAfterShortUnlock() {
        val history=WakeHistory()
        assertFalse(history.observe(ScreenPower(false,1000,900),1900000,delay,false))
        val relocked=ScreenPower(false,2022000,2000000)
        assertTrue(history.observe(relocked,2104000,delay,true))
        assertFalse(history.observe(relocked,2224000,delay,false))
    }
    @Test fun bothCallbacksAndPollShareOneCheck() {
        val history=WakeHistory()
        val on=ScreenPower(true,1000,2000000)
        assertTrue(history.observe(on,2000350,delay,true))
        assertFalse(history.observe(on,2000450,delay,false))
        assertFalse(history.observe(ScreenPower(false,2022000,2000000),2104000,delay,false))
    }
    @Test fun rejectOldAndUnknownWake() {
        val h=WakeHistory()
        assertFalse(h.observe(ScreenPower(false,1900000,900),3900000,delay,true))
        assertFalse(h.observe(ScreenPower(false,1900000,-1),3900000,delay,true))
        assertFalse(h.observe(ScreenPower(true,1900000,4000000),3900000,delay,true))
        assertFalse(h.observe(ScreenPower(false,4022000,4000000),6100000,delay,true))
    }
    @Test fun shortOffDoesNotTrigger() {
        assertFalse(WakeHistory().observe(ScreenPower(true,1000,2000),2350,delay,false))
    }
    @Test fun delayedPollAndLostCallback() {
        val h=WakeHistory()
        assertFalse(h.observe(ScreenPower(false,1000,500),1600000,delay,false))
        assertTrue(h.observe(ScreenPower(false,2022000,2000000),2420000,delay,false))
    }
}
