package io.local.fcmguardian

import org.junit.Test
import org.junit.Assert.*

class EngineTest {
    private val online="connected=mtalk.google.com/masked,port=5228\nconnectTime=20:19/00:00\n"
    private val initial="06-15 00:01:29.078 net=17: Connected\n"
    private val close="06-15 01:03:39.550 net=17: Close err:20 time:3730\n"
    private val failure="06-15 06:57:49.342 net=17: Failed connection err:3\n"
    private val attempt="06-15 09:04:03.198 net=17: Connecting using McsConnection\n"
    private val request="06-15 09:04:04.396 net=17: Sent LoginRequest; HB interval sent: 950000\n"
    private val restored="06-15 09:04:04.668 net=17: Connected\n"
    private val sent="06-15 12:56:20.366 net=17: Sent Client HB; interval sent: 0\n"
    private val ack="06-15 12:56:20.609 net=17: Received Client HB Ack, interval received: 0\n"
    @Test fun offline(){
        assertEquals(Link.OFFLINE,Engine.parse(initial+close).link)
        assertEquals(Link.OFFLINE,Engine.parse(initial+close+failure).link)
    }
    @Test fun loginNotConnected(){
        assertEquals(Link.TRYING,Engine.parse(failure+attempt).link)
        assertEquals(Link.TRYING,Engine.parse(failure+attempt+request).link)
    }
    @Test fun restored(){
        val before=Engine.parse(initial+close+failure)
        val after=Engine.parse(online+initial+close+failure+attempt+request+restored)
        assertTrue(before.compare(after).contains("新连接"))
        assertEquals("20:19",after.duration)
    }
    @Test fun unknown(){
        for(text in listOf("","Permission denied",initial,"Broadcast completed: result=0","DISCONNECTED?"))
            assertEquals(Link.UNKNOWN,Engine.parse(text).link)
    }
    @Test fun ackRequiresNewPair(){
        val old=Engine.parse(online+initial)
        val good=Engine.parse(online+initial+sent+ack)
        assertTrue(old.compare(good).contains("新的心跳应答"))
        assertFalse(good.compare(good).contains("新的心跳应答"))
        assertFalse(old.compare(Engine.parse(online+initial+sent)).contains("新的心跳应答"))
        assertFalse(old.compare(Engine.parse(online+initial+ack)).contains("新的心跳应答"))
    }
    @Test fun tcp(){
        val hdr=" sl local_address remote_address st uid\n"
        val row="0: 01:1234 02:146C 01 0:0 0:0 0 10133 0\n"
        assertNull(Engine.socket(hdr+row,10133))
        assertNull(Engine.socket("Permission denied",-1))
        assertEquals(true,Engine.socket(hdr+hdr+row,10133))
        assertEquals(false,Engine.socket(hdr+row+hdr,99910133))
        assertEquals(false,Engine.socket(hdr+hdr+row.replace("146C","01BB"),10133))
        assertEquals(false,Engine.socket(hdr+hdr+row.replace(" 01 "," 06 "),10133))
    }
    @Test fun twoMissesAndBackoff(){
        val b=Backoff()
        assertFalse(b.tick(true,0))
        assertFalse(b.tick(null,120000))
        assertFalse(b.tick(true,240000))
        assertTrue(b.tick(true,360000))
        b.attempted(360000)
        assertFalse(b.tick(true,480000))
        assertTrue(b.tick(true,600000))
        b.attempted(600000)
        assertFalse(b.tick(true,601000))
        assertFalse(b.tick(true,720000))
        assertTrue(b.tick(true,840000))
        assertFalse(b.tick(false,960000))
        assertFalse(b.tick(true,1080000))
    }
}
