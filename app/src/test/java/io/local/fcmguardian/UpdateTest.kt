package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun stablePatchSupersedesPreviousStableAndLocalPreview() {
        val stable = requireNotNull(stableVersion("v0.9.1",false,false))
        assertTrue(stable > requireNotNull(GuardianVersion.parse("0.9.0")))
        assertTrue(stable > requireNotNull(GuardianVersion.parse("0.9.1-beta.7")))
        val key=setOf("same signer")
        assertTrue(matchesUpdate("guardian","guardian",34,33,key,key))
    }
    @Test fun publicChannel() {
        assertNull(stableVersion("v0.9.0-beta.4",false,false))
        assertNull(stableVersion("v0.9.0",true,false))
        assertNull(stableVersion("v0.9.0",false,true))
        val stable = requireNotNull(stableVersion("v0.9.0",false,false))
        assertTrue(stable > requireNotNull(GuardianVersion.parse("0.9.0-beta.3")))
        assertTrue(stable < requireNotNull(GuardianVersion.parse("0.9.1-beta.1")))
    }
    @Test fun ordering() {
        val sequence = listOf("v0.9.0-beta.1","0.9.0-beta.2","0.9.0-beta.10","0.9.0","0.9.1-beta.1","0.10.0","1.0.0")
        val versions = sequence.map { requireNotNull(GuardianVersion.parse(it)) }
        assertTrue(versions.zipWithNext().all { (a,b) -> a < b })
        assertEquals(versions.first(),GuardianVersion.parse("0.9.0-beta.1"))
    }
    @Test fun rejectMalformed() {
        listOf("v0.9","0.9.1-beta.x","0.9.1/evil","99999999999.0.0").forEach { assertNull(GuardianVersion.parse(it)) }
    }
    @Test fun identityAndRollback() {
        val key = setOf("signed")
        assertTrue(matchesUpdate("a","a",20,19,key,key))
        assertFalse(matchesUpdate("a","b",20,19,key,key))
        assertFalse(matchesUpdate("a","a",20,19,key,setOf("other")))
        assertFalse(matchesUpdate("a","a",20,19,emptySet(),emptySet()))
        assertFalse(matchesUpdate("a","a",19,19,key,key))
        assertFalse(matchesUpdate("a","a",18,19,key,key))
    }
}
