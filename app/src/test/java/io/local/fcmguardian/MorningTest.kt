package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class MorningTest {
    private val plan=Morning()
    private fun at(t:String)=LocalDateTime.parse("2026-06-17T$t")
    @Test fun trace(){
        val limit=Backoff()
        repeat(10){limit.attempted(0)}
        assertFalse(limit.tick(true,710000))
        assertFalse(limit.tick(true,711000))
        assertEquals(-1,plan.due(at("07:14"),null))
        assertEquals(0,plan.due(at("07:15"),null))
        assertEquals(2,plan.due(at("07:51"),null))
        assertEquals(-1,plan.due(at("08:11"),null))
    }
    @Test fun quiet(){
        assertFalse(plan.quiet(at("00:29"),3600000))
        assertTrue(plan.quiet(at("00:30"),1800000))
        assertTrue(plan.quiet(at("07:14"),1800000))
        assertFalse(plan.quiet(at("07:15"),1800000))
        assertFalse(plan.copy(enabled=false).quiet(at("01:00"),3600000))
    }
    @Test fun activeAndUnknownNeverPause(){
        assertFalse(plan.quiet(at("01:00"),null))
        assertFalse(plan.quiet(at("01:59"),1799999))
        assertTrue(plan.quiet(at("02:00"),1800000))
        assertFalse(plan.quiet(at("02:01"),0))
        val p=plan.copy(start=1380,delay=10)
        assertTrue(p.valid)
        assertTrue(p.quiet(at("23:01"),600000))
        assertTrue(p.quiet(at("00:01"),600000))
        assertFalse(p.quiet(at("22:59"),600000))
        assertFalse(p.copy(start=450).valid)
    }
    @Test fun dedupe(){
        val key=plan.key(at("07:16"),0)
        assertEquals(-1,plan.due(at("07:17"),key))
        assertEquals(1,plan.due(at("07:30"),key))
        assertEquals(0,plan.due(at("07:15").plusDays(1),key))
        assertEquals(-1,plan.copy(enabled=false).due(at("07:15"),null))
    }
    @Test fun choices(){
        assertEquals("07:15 · 07:30 · 07:45",plan.label)
        assertFalse(Morning(true,listOf(400,409,440)).valid)
        assertFalse(Morning(true,listOf(400,460,445)).valid)
        assertTrue(Morning(true,listOf(380,400,420)).valid)
    }
    @Test fun evidence(){
        assertEquals(Recovery.READY,recovery(true,Link.ONLINE))
        assertEquals(Recovery.SEND,recovery(false,Link.OFFLINE))
        assertEquals(Recovery.WAIT,recovery(null,Link.OFFLINE))
        assertEquals(Recovery.WAIT,recovery(false,Link.ONLINE))
        assertEquals(Recovery.WAIT,recovery(true,Link.OFFLINE))
    }
}
