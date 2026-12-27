package io.local.fcmguardian

import org.junit.Test
import org.junit.Assert.*

class EvidenceTest {
    @Test fun reconnectReplay(){
        val close="06-15 14:09:53.102 net=17: Close err:20 time:3033\n"
        val events=close+"""06-15 14:09:53.453 net=17: Connecting using McsConnection{private}
06-15 14:09:54.098 net=17: Sent LoginRequest; HB interval sent: 950000
06-15 14:09:54.333 net=17: Connected"""
        val list=Evidence.timeline(events)
        assertEquals(4,list.size)
        assertTrue(list.last().endsWith("连接建立"))
        assertFalse(list.any{"闹钟" in it || "private" in it})
        val before=Engine.parse(close)
        assertEquals(Link.OFFLINE,before.link)
        assertTrue(before.compare(Engine.parse("connected=mtalk.google.com,port=5228\n"+events)).contains("新连接"))
    }
    @Test fun alarmReplay(){
        val rows=Evidence.timeline("""06-15 14:10:00.976 net=17: Active network switched to GcmNetwork
06-15 14:10:01.378 net=17: Close err:20 time:7
06-15 14:10:12.383 net=17: Reconnect alarm delay: 6 ms
06-15 14:10:12.386 net=17: Connecting using McsConnection
06-15 14:10:13.231 net=17: Sent LoginRequest
06-15 14:10:13.453 net=17: Connected""")
        assertEquals(6,rows.size)
        assertTrue(rows[2].contains("闹钟"))
        assertTrue(rows.first().endsWith("网络切换"))
    }
    @Test fun exactUid(){
        val raw="MilletEnable=true\nFZ uid = 10133 pid\nFZ uid = 101330 pid\nTHAW uid = 10133"
        assertEquals("1 次",Evidence.freezes(raw,10133))
        assertEquals("未知",Evidence.freezes("",10133))
    }
    @Test fun noOverwrite(){
        for(raw in listOf("","null","Permission denied","invalid",Evidence.GMS,"com.test, "+Evidence.GMS)) {
            assertNull(Evidence.append(raw,','))
        }
    }
    @Test fun preserveOthers(){
        val prefix="com.a, com.b"
        assertEquals(prefix+","+Evidence.GMS,Evidence.append(prefix,','))
        assertEquals("com.a_com.b_"+Evidence.GMS,Evidence.append("com.a_com.b_",'_'))
        assertTrue(Evidence.member(Evidence.GMS,'_')==true)
    }
    @Test fun boundHistory(){
        val sample="06-15 14:10:01.378 net=17: Close err:20 time:7\n"
        assertEquals(40,Evidence.timeline(sample.repeat(50)).size)
    }
}
