package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class SleepListTest {
    private fun check(text:String)=SleepList.summary("other:\n  10888\nmSleepModeWhitelistUids:"+text,10888,10234)
    @Test fun boundaries(){
        assertEquals("2 项 · GMS 未列入 · FlClash 在列",check("2\n  10234\n  10111\n  10888"))
        assertEquals("1 项 · GMS 在列 · FlClash 未列入",check("1\n  10888\nmThermalForceMode:0"))
    }
    @Test fun noFalseNegatives(){
        assertTrue(check("0\nmThermalForceMode:0").contains("当前为空"))
        assertTrue(check("2\n  10234\nmThermalForceMode:0").contains("未证实"))
        assertEquals("未取得",SleepList.summary("",1,2))
    }

    private val dump="""current ownerMatch configuration: 20488 STANDBY_MATCH BACKGROUND_MATCH SLEEPMODE_MATCH
  sUidOwnerMap:
    99910133 SLEEPMODE_MATCH
    10133 DOZABLE_MATCH BACKGROUND_MATCH
    10186 HAPPY_BOX_MATCH SLEEPMODE_MATCH
  sUidPermissionMap:
    10244 SLEEPMODE_MATCH"""
    @Test fun sleepUidRules(){
        assertEquals("睡眠网络链 开启 · GMS 无标记 · FlClash 有标记",SleepList.chain(dump,10133,10186))
        val day=dump.replace("20488","4104").replace(" SLEEPMODE_MATCH","")
        assertEquals("睡眠网络链 关闭 · GMS 无标记 · FlClash 未见条目",SleepList.chain(day,10133,10244))
    }
    @Test fun malformedRules(){
        assertTrue(SleepList.chain("",10133,10186).contains("链 未知"))
        assertTrue(SleepList.chain(dump.replace("20488","4104"),10133,10186).contains("链 未知"))
        assertTrue(SleepList.chain(dump.substringBefore("sUidPermissionMap:"),10133,10186).contains("GMS 未知"))
    }
}
