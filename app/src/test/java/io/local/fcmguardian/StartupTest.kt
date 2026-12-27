package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class StartupTest {
    @Test fun authorizationIsExplicit(){
        assertFalse(Startup.CONNECTING.needsPermission)
        assertFalse(Startup.UNAVAILABLE.needsPermission)
        assertFalse(Startup.READY.needsPermission)
        assertTrue(Startup.PERMISSION.needsPermission)
    }
    @Test fun previewRequiresRecentSample(){
        HomePreview.save("sample",500)
        assertNull(HomePreview.read(499))
        assertEquals("sample",HomePreview.read(25500))
        assertNull(HomePreview.read(25501))
        HomePreview.clear()
        assertNull(HomePreview.read(501))
    }
    @Test fun disconnectedCannotMasqueradeAsLive(){
        assertFalse(Startup.UNAVAILABLE.showDashboard(true))
        assertFalse(Startup.PERMISSION.showDashboard(true))
        assertFalse(Startup.CONNECTING.showDashboard(false))
        assertTrue(Startup.CONNECTING.showDashboard(true))
        assertTrue(Startup.READY.showDashboard(true))
    }
}
