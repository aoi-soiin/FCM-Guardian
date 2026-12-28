package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class HealthTest {
    @Test fun missingNotificationDeclarationIsDistinctFromUnreadablePermission(){
        val raw="requested permissions:\n  android.permission.WAKE_LOCK\ninstall permissions:\nUser 0: stopped=false"
        assertTrue(Health.summary(raw,"pkg").contains("通知未声明"))
        assertTrue(Health.summary(raw.replace("WAKE_LOCK","POST_NOTIFICATIONS"),"pkg").contains("通知权限未知"))
        assertTrue(Health.summary(raw.substringBefore("User 0:"),"pkg").contains("通知权限未知"))
    }
    @Test fun manualProbeIgnoresBackgroundInterval(){
        assertTrue(allowVpnProbe(true,1000,1000))
        assertFalse(allowVpnProbe(false,120999,1000))
        assertTrue(allowVpnProbe(false,121000,1000))
    }
    @Test fun selectedPackagesStayDistinct(){
        val raw="package:com.follow.clash uid:10011\npackage:com.follow.clash.flagtest uid:10012\npackage:org.example.other uid:10013"
        assertEquals(listOf(Evidence.CLASH to 10012,Evidence.STANDARD_CLASH to 10011),
            Health.targets(raw,listOf(Evidence.CLASH,Evidence.STANDARD_CLASH,Evidence.CLASH)))
        assertEquals(listOf("org.example.other" to 10013),Health.targets(raw,listOf("org.example.other","org.example.missing")))
        assertTrue(Health.targets(raw,listOf("com.follow","--help","org.example.other\n")).isEmpty())
    }
    @Test fun clashVariants(){
        val standard="package:com.follow.clash uid:10201"
        assertEquals(Evidence.STANDARD_CLASH to 10201,Health.clashPackage(standard))
        assertEquals(Evidence.CLASH to 10202,Health.clashPackage(standard+"\npackage:com.follow.clash.flagtest uid:10202"))
        assertEquals(-1,Health.clashPackage("package:com.follow.clash.other uid:10203").second)
    }
    @Test fun exactPackage() {
        val raw="package:com.google.android.gms.policy uid:10383\npackage:com.google.android.gms uid:10133,99910133"
        assertEquals(10133,Health.uid(raw,Evidence.GMS))
        assertEquals(-1,Health.uid(raw,"com.google.android"))
    }
    @Test fun owner() {
        val report=Health.summary("User 0: stopped=false\nandroid.permission.POST_NOTIFICATIONS: granted=true\nUser 999: stopped=true\nandroid.permission.POST_NOTIFICATIONS: granted=false","com.openai.chatgpt")
        assertTrue(report.contains("通知已授权"))
        assertTrue(report.contains("未停止"))
    }
    @Test fun noPermissionInference(){
        assertTrue(Health.summary("",Evidence.GMS).contains("未知"))
    }
    @Test fun limitReadback(){
        assertNull(Health.limit("permission denied"))
        assertEquals(false,Health.limit("IM mGmsLimitEnabled : false"))
        assertEquals(true,Health.limit("IM mGmsLimitEnabled : true"))
    }
    @Test fun effectiveRule(){
        val raw="UID=10133 state={procState=BFGS} blocked_state={blocked=APP_BACKGROUND,allowed=FOREGROUND,effective=NONE}"
        assertEquals("无阻断",Health.block(raw,10133))
        assertEquals("未知",Health.block(raw,1013))
        assertTrue(Health.block(raw.replace("NONE","DOZE"),10133).contains("DOZE"))
    }
    @Test fun classify(){
        val raw="06-15 01:03:39.550 net=17: Close err:20\n06-15 01:04:49.576 net=17: Failed connection err:3\n06-15 01:05:50.250 net=17: Failed connection err:30"
        assertEquals("关闭 1 次  ·  建连失败 2 次  ·  err:3 共 1 次",Health.counts(raw))
    }
}
