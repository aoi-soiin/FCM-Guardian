package io.local.fcmguardian

import org.junit.Test
import org.junit.Assert.assertEquals
import java.time.LocalDate

class CaptionTest {
    @Test fun protectionStatusTracksOnlyMaintenance(){
        assertEquals("运行中",protectionCaption(true,false,"watch"))
        assertEquals("已停止",protectionCaption(false,false,"pulse"))
        assertEquals("同步中",protectionCaption(true,true,""))
        assertEquals("正在开启",protectionCaption(false,false,"enableProtection"))
        assertEquals("正在停止",protectionCaption(true,false,"pauseProtection"))
    }
    @Test fun feedbackDistinguishesSubmissionFromSuccess(){
        assertEquals("已提交心跳请求，等待复查",pulseFeedback("06-16 12:00:01  手动 MCS #3 · 请求已提交 · 等待复查"))
        assertEquals("提交状态未知，请查看守护记录",pulseFeedback("手动 MCS #4 · 提交状态未知"))
    }
    @Test fun skippedFeedback(){
        assertEquals("两分钟冷却中，本次未发送",pulseFeedback("已跳过 · 两分钟冷却中"))
        assertEquals("当前连接中，本次未发送",pulseFeedback("已跳过 · 连接中"))
    }
    @Test fun statusNeedsEvidence(){
        assertEquals("运行正常",guardCaption(true,true,"ONLINE","已匹配",2))
        assertEquals("等待首次检查",guardCaption(true,true,"ONLINE","已匹配",0))
        assertEquals("运行中 · 待核验",guardCaption(true,true,"ONLINE","未匹配",1))
        assertEquals("连接已断开",guardCaption(true,true,"OFFLINE","已匹配",3))
    }
    @Test fun guardSwitches(){
        assertEquals("部分开启",guardCaption(false,true,"ONLINE","已匹配",2))
        assertEquals("部分开启",guardCaption(true,false,"ONLINE","已匹配",2))
        assertEquals("已停止",guardCaption(false,false,"ONLINE","已匹配",2))
    }
    @Test fun pollWithoutCounter(){
        assertEquals("上次检查 11:59:13 · TCP 正常",pollCaption("11:59:13  ·  第 29 次  ·  TCP 已匹配",29))
    }
    @Test fun ambiguousSocketIsNotOffline(){
        for(status in listOf("未匹配","不可读")){
            assertEquals("上次检查 08:30:05 · TCP $status",pollCaption("08:30:05  ·  第 1 次  ·  TCP $status",1))
        }
    }
    @Test fun stalePollAfterRestart(){
        assertEquals("等待首次检查",pollCaption("11:59:13  ·  第 29 次  ·  TCP 已匹配",0))
    }
    private val today=LocalDate.of(2026,6,16)
    private val close="06-16 00:43:05.777  Close err:6"
    private val online="06-15 20:42:02.238  连接建立"
    @Test fun sameDay(){
        assertEquals("连接于 20:42:02",connectionCaption("ONLINE","20:42:02  Connected",listOf(online),today.minusDays(1)))
    }
    @Test fun earlierDate(){
        assertEquals("连接于 06-15 20:42:02",connectionCaption("ONLINE","20:42:02  Connected",listOf(online),today))
    }
    @Test fun failedRetryDoesNotChangeStart(){
        assertEquals("断开于 00:43:05",connectionCaption("OFFLINE","01:43:02  Failed connection err:3",listOf(close,online),today))
    }
    @Test fun noStaleClose(){
        assertEquals("最近尝试 01:43:02",connectionCaption("OFFLINE","01:43:02  Failed connection err:3",listOf(online,close),today))
    }
    @Test fun missingTime(){
        assertEquals("连接时间未记录",connectionCaption("ONLINE","缺少连接事件",emptyList(),today))
    }
}
