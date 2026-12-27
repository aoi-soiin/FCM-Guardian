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
}
