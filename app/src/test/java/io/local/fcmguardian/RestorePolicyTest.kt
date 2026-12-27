package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class RestorePolicyTest {
    private val both=RestorePolicy(true,true)
    @Test fun stoppedStaysStopped(){
        assertFalse(RestorePolicy(false,false).canBind(true,false))
        assertFalse(both.canBind(false,false))
        assertFalse(both.canBind(true,true))
        assertTrue(both.canBind(true,false))
    }
    @Test fun independentSwitches(){
        for (w in listOf(true,false))for(p in listOf(true,false)){
            val target=RestorePolicy(w,p)
            assertEquals(target,target.missing(false,false))
            assertFalse(target.missing(w,p).active)
            assertFalse(target.missing(true,true).active)
        }
    }
    @Test fun partialRestart(){
        assertEquals(RestorePolicy(false,true),both.missing(true,false))
        assertEquals(RestorePolicy(true,false),both.missing(false,true))
    }
}
