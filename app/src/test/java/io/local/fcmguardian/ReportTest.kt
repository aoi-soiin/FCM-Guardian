package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.util.zip.ZipInputStream
import java.time.LocalDate

class ReportTest {
    @Test fun appDetailsRespectNegation(){
        val sample="pkg  ·  通知未授权  ·  已停止\n冻结 2 次  ·  网络 受限 DOZE"
        assertEquals(listOf(Grade.BAD,Grade.BAD,Grade.CARE,Grade.BAD,Grade.CARE),
            appFindings(sample,"未豁免",true).map{it.grade})
        val normal="pkg  ·  通知已授权  ·  未停止\n冻结 0 次  ·  网络 无阻断"
        assertTrue(appFindings(normal,"已豁免",true).all{it.grade==Grade.OK})
        val other=appFindings(normal.replace("已授权","未声明"),"未豁免",false)
        assertEquals(Grade.UNKNOWN,other.first().grade)
        assertEquals(Grade.UNKNOWN,other.last().grade)
    }
    @Test fun distinguishRequestsFromConfirmedRecovery(){
        assertEquals(Grade.CARE,outcomeGrade("请求已提交 · 等待复查"))
        assertEquals(Grade.BAD,outcomeGrade("尚未恢复 · 已断开"))
        assertEquals(Grade.OK,outcomeGrade("观察到新的心跳应答"))
        assertEquals(Grade.UNKNOWN,finding("夜间名单","配置在列").grade)
        assertEquals(Grade.BAD,finding("网络","握手失败").grade)
        assertEquals(Grade.UNKNOWN,finding("守护","已停止").grade)
    }
    @Test fun inspectionCacheExpiresOnEntry(){
        assertTrue(needsInspection(0L,null))
        assertFalse(needsInspection(60_999L,1_000L))
        assertTrue(needsInspection(61_000L,1_000L))
        assertTrue(needsInspection(900L,1_000L))
    }
    @Test fun summaryKeepsUnknownSeparateFromHealthy(){
        val ok=finding("FCM","已连接")
        val unreadable=finding("名单","未知")
        val attention=finding("Doze","未豁免")
        val error=finding("网络","无活动网络")
        assertEquals("暂无结果",inspectionTitle(emptyList()))
        assertEquals("全部正常",inspectionTitle(listOf(ok)))
        assertEquals("1 项待确认",inspectionTitle(listOf(ok,unreadable)))
        assertEquals("1 项需关注",inspectionTitle(listOf(unreadable,attention)))
        assertEquals("1 项异常",inspectionTitle(listOf(ok,attention,error)))
    }
    @Test fun groupBySeverityAndKeepBothUnverifiedLists(){
        val items=listOf(finding("普通名单","配置在列"),finding("FCM","已连接"),finding("夜间名单","配置在列"),finding("Doze","未豁免"))
        val groups=inspectionGroups(items)
        assertEquals(listOf(Grade.CARE,Grade.UNKNOWN,Grade.OK),groups.map{it.first})
        assertEquals(listOf("普通名单","夜间名单"),groups[1].second.map{it.name})
    }
    @Test fun pairedGapUsesOnlyRelevantUnits(){
        assertEquals("—",gapLabel(null))
        assertEquals("0秒",gapLabel(0))
        assertEquals("59秒",gapLabel(59))
        assertEquals("1分0秒",gapLabel(60))
        assertEquals("2时1分1秒",gapLabel(7261))
    }
    private val today=LocalDate.of(2026,6,16)
    private fun sample(vararg strings:String)=stats(records(strings.toList().reversed(),today),today)
    @Test fun pairOnce(){
        val data=sample("06-16 00:52:32  连接状态 · 已断开","06-16 01:53:08  自动 MCS · 请求已提交",
            "06-16 02:53:08  自动 MCS #2 · 提交状态未知","06-16 07:49:11  连接状态 · 已连接",
            "06-16 07:49:11  复查 +5s · 观察到新连接","06-16 07:52:05  复查 +30s · 观察到新连接")
        assertEquals(Stats(1,1,1,24999L),data)
    }
    @Test fun noFalseRecovery(){
        assertEquals(Stats(1,0,0,null),sample("06-16 00:00:00  连接状态 · 已断开","06-16 00:10:00  守护开启","06-16 00:10:01  连接状态 · 已连接"))
    }
    @Test fun midnight(){
        assertEquals(Stats(0,1,0,60L),sample("06-15 23:59:30  连接状态 · 已断开","06-16 00:00:30  连接状态 · 已连接"))
    }
    @Test fun year(){
        assertEquals(2025,records(listOf("12-31 12:33:55.123  event"),LocalDate.of(2026,1,1)).first().at!!.year)
    }
    @Test fun customWindow(){
        val win=Window.custom("2026-06-16 00:00","2026-06-16 08:00")!!
        assertTrue(win.includes(today.atTime(8,0,59)))
        assertFalse(win.includes(today.atTime(8,1)))
        assertFalse(win.includes(null))
        assertNull(Window.custom("2026-02-30 00:00","2026-06-16 00:00"))
        assertNull(Window.custom("2026-06-16 12:00","2026-06-16 10:00"))
    }
    @Test fun noInflatedSuccess(){
        assertEquals(Grade.UNKNOWN,finding("GMS","系统配置已包含 GMS").grade)
        assertEquals(Grade.BAD,finding("应用","受限 DOZE").grade)
        assertEquals(Grade.CARE,finding("应用","未豁免").grade)
        assertEquals(Grade.OK,finding("网络","无阻断").grade)
    }
    @Test fun sanitize(){
        val s=ExportData.safe("06-16 00:43:05.782  192.0.2.18 token=test\n2001:db8::15")
        assertTrue("00:43:05.782" in s)
        assertFalse("192.0" in s || "test" in s || "db8" in s)
    }
    @Test fun archive(){
        val bytes=ByteArrayOutputStream()
        ExportData.zip(bytes,"诊断","token=secret","事件")
        ZipInputStream(bytes.toByteArray().inputStream()).use { z->
            assertEquals("summary.txt",z.nextEntry.name)
            assertEquals("诊断",z.readBytes().decodeToString())
            assertEquals("guardian.txt",z.nextEntry.name)
            assertFalse(z.readBytes().decodeToString().contains("secret"))
            assertEquals("gms.txt",z.nextEntry.name)
            assertEquals("事件",z.readBytes().decodeToString())
        }
    }
}
