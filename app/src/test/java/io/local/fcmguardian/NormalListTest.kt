package io.local.fcmguardian

import org.junit.Test
import org.junit.Assert.*

class NormalListTest {
    private val g=Evidence.GMS
    private val prefix="enable_24_allowlist_"
    private val returned=NormalList.Request.RETURNED

    @Test fun exactSection(){
        assertEquals(true,NormalList.configured(prefix+"a.b_"+g+"_wakeuplist_c.d\n"))
        assertEquals(false,NormalList.configured(prefix+g+".test_wakeuplist_"+g))
    }
    @Test fun unknownConfig(){
        for(s in listOf("null","","Permission Denial",prefix+g,"disable_24_allowlist_"+g+"_wakeuplist"))
            assertNull(NormalList.configured(s))
    }
    @Test fun printedList(){
        assertEquals(true,NormalList.runtime("  mAllowList :  a.b, $g,\nother"))
        assertEquals(false,NormalList.runtime("mAllowList : $g.test,\nmCloudAllowList : $g,"))
        assertEquals(false,NormalList.runtime("mAllowList : \n$g,"))
    }
    @Test fun hiddenOrTruncated(){
        assertNull(NormalList.runtime("mCloudAllowList : $g,\nMilletEnable=true"))
        assertNull(NormalList.runtime("mAllowList : $g"))
    }
    @Test fun directEvidenceWins(){
        assertEquals("verified",NormalList.assess(true,false,returned).level)
        assertEquals("运行时未列入 GMS",NormalList.assess(false,true,returned).title)
    }
    @Test fun indirectEvidence(){
        assertEquals("configured",NormalList.assess(null,true,returned).level)
        assertEquals("已请求添加",NormalList.assess(null,false,returned).title)
        assertEquals("unknown",NormalList.assess(null,null,NormalList.Request.NONE).level)
    }
    @Test fun errors(){
        assertEquals(returned,NormalList.request("MilletEnable=true"))
        assertEquals(NormalList.Request.UNKNOWN,NormalList.request(""))
        val denied=NormalList.request("MilletEnable=true\nPermission Denial")
        assertEquals("error",NormalList.assess(null,null,denied).level)
    }
}
