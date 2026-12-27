package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class PathReadingTest {
    @Test fun app(){
        val r=readPath("11:25:48 · 应用路径 · 解析 4 ms  ·  TCP 2 ms")
        assertEquals(PathReading("11:25:48","4 ms","2 ms","已接通"),r)
    }
    @Test fun vpn(){
        val r=readPath("11:25:48 · 在线对照 · shell 对照 · VPN#258 · 底层 Wi-Fi#262 已验证 · DNS 1 条 5ms · 首选 IPv4 TCP 5228 已接通 0ms · 实际 0s")
        assertEquals(PathReading("11:25:48","5 ms","0 ms","已接通"),r)
    }
    @Test fun timeouts(){
        val r=readPath("11:26 · 应用路径 · 解析超时")
        assertEquals("11:26",r.time)
        assertEquals("解析超时",r.status)
        assertEquals("—",r.tcp)
        assertEquals("解析失败",readPath("DNS 失败 UnknownHostException · 总计 34ms").status)
    }
    @Test fun partial(){
        val r=readPath("DNS 2 条 12ms · 首选 IPv6 TCP 5228 失败 EACCES · 总计 22ms")
        assertEquals("握手失败",r.status)
        assertEquals("12 ms",r.dns)
        assertEquals("—",r.tcp)
        assertTrue("EACCES" in r.detail)
    }
    @Test fun skipped(){
        assertEquals("已跳过",readPath("无法确认唯一 VPN，跳过").status)
        assertEquals("冷却中",readPath("检测冷却中 · 33 秒后可重试").status)
        assertEquals("未检测",readPath("").status)
        assertEquals("未确认",readPath("格式未知").status)
    }
}
