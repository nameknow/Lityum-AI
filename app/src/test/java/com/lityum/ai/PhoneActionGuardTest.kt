package com.lityum.ai

import com.lityum.ai.tools.phone.PhoneActionGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneActionGuardTest {

    @Test
    fun blocksSensitiveActionsOnSensitivePackages() {
        val sensitivePackages = listOf(
            "com.google.android.apps.authenticator2",
            "com.authy.authy",
            "com.onepassword",
            "com.x8bit.bitwarden",
            "com.android.packageinstaller",
            "com.garanti.cepsubesi",
            "com.papara.app",
            "com.example.mybankapp"
        )
        val sensitiveActions = listOf("read_screen", "screenshot", "tap", "tap_xy", "type")

        for (pkg in sensitivePackages) {
            for (action in sensitiveActions) {
                val decision = PhoneActionGuard.check(action, pkg)
                assertFalse("Expected $action blocked on $pkg", decision.allowed)
                assertNotNull(decision.reason)
            }
        }
    }

    @Test
    fun allowsNormalPackagesAndNavigationActions() {
        assertTrue(PhoneActionGuard.check("read_screen", "com.spotify.music").allowed)
        assertTrue(PhoneActionGuard.check("tap", "com.android.chrome").allowed)
        assertTrue(PhoneActionGuard.check("home", "com.garanti.cepsubesi").allowed)
        assertTrue(PhoneActionGuard.check("back", "com.x8bit.bitwarden").allowed)
    }

    @Test
    fun respectsExtraUserBlockedPackages() {
        val extra = setOf("com.custom.privateapp")
        assertFalse(PhoneActionGuard.check("read_screen", "com.custom.privateapp", extra).allowed)
    }
}
