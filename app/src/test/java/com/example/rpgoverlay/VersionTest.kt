package com.example.rpgoverlay

import com.example.rpgoverlay.domain.isNewer
import org.junit.Assert.*
import org.junit.Test

class VersionTest {
    @Test fun comparesComponentsNumerically() {
        assertTrue(isNewer("v1.10.0", "1.9.0"))
        assertTrue(isNewer("v2.0.0", "1.99.99"))
        assertTrue(isNewer("v1.0.2", "1.0.1"))
    }
    @Test fun ignoresInvalidAndOldReleases() {
        for (tag in listOf("v1.0.0", "v0.10.0", "v2.0", "v2.0.0-beta", "v99999999999.0.0"))
            assertFalse(isNewer(tag, "1.0.0"))
    }
}
