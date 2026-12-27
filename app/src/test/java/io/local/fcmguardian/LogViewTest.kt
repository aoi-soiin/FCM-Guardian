package io.local.fcmguardian
import org.junit.Assert.*
import org.junit.Test

class LogViewTest {
    @Test fun recovery(){
        assertTrue(LogView.RECOVERY.accepts("#4 复查 +5s · 观察到新连接"))
        assertTrue(LogView.RECOVERY.accepts("轮询 #8 · 未匹配"))
        assertFalse(LogView.RECOVERY.accepts("轮询 #9 · 已匹配"))
    }
    @Test fun policy(){
        assertTrue(LogView.POLICY.accepts("Greezer 普通名单 · 系统配置已包含 GMS"))
        assertTrue(LogView.POLICY.accepts("FlClash 豁免变化"))
        assertFalse(LogView.POLICY.accepts("自动 MCS #1"))
    }
    @Test fun poll(){
        assertTrue(LogView.POLL.accepts("轮询 #11 · 已匹配 · 实际 120s"))
        assertTrue(LogView.ALL.accepts("未分类"))
    }
}
