package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class NightTest {
    private val wifi="NetworkAgentInfo{network{262}  handle{1128687128589}  ni{WIFI CONNECTED extra: private} IS_VALIDATED"
    private val vpn="  NetworkAgentInfo{network{258}  handle{1111507259405}  ni{VPN CONNECTED extra: private} UnderlyingNetworks: [262]]}"
    private val start="    06-16 00:43:05.778 net=17: Connecting using McsConnection{GcmNetwork{258 VPN(17) [WiFi(1)]}, type=1, isVpnConnected=true}"
    @Test fun longSleep(){
        assertEquals("实际 2143s · 清醒 120s · 深睡约 2023s",Moment(2144000,121000).since(Moment(1000,1000)))
    }
    @Test fun lateWhileAwake(){
        assertEquals("实际 145s · 清醒 145s · 深睡约 0s",Moment(145000,145000).since(Moment(0,0)))
    }
    @Test fun vpnPath(){
        val r=Night.vpn("Active default network: 262\n$vpn\n$wifi")!!
        assertEquals(1111507259405L,r.handle)
        assertEquals("VPN#258 · 底层 Wi-Fi#262 已验证",r.description)
    }
    @Test fun skipAmbiguity(){
        assertNull(Night.vpn(wifi))
        assertNull(Night.vpn(vpn+"\n"+vpn))
        assertNull(Night.vpn(vpn.replace("CONNECTED","DISCONNECTED")))
        assertNull(Night.vpn("Permission Denial"))
    }
    @Test fun mobile(){
        val r=Night.vpn(vpn+"\n"+wifi.replace("WIFI","MOBILE[NR]").replace("IS_VALIDATED","EVER_VALIDATED"))!!
        assertTrue("蜂窝#262 未见验证" in r.description)
    }
    @Test fun instantFailure(){
        assertEquals("00:43:05.782 Failed connection err:3 · VPN#258 · 4ms · 未见登录",
            Night.attempt(start+"\n    06-16 00:43:05.782 net=17: Failed connection err:3"))
    }
    @Test fun loginAcrossMidnight(){
        val raw=start.replace("00:43:05.778","23:59:59.778")+
            "\n06-17 00:00:00.000 net=17: Sent LoginRequest; HB interval sent: 1010000"+
            "\n06-17 00:00:00.100 net=17: Connected"
        assertTrue("322ms · 已发登录" in Night.attempt(raw))
    }
    @Test fun missingStart(){
        assertEquals("00:43:05.782 Failed connection err:3",Night.attempt("06-16 00:43:05.782 net=17: Failed connection err:3"))
    }
}
