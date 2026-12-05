package com.cerniera.officina

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What Android 14+ asks of the manifest, checked here because the emulator test runs Android 13 and
 * can't see it (5 Dec 2026: Tagliando's Wi-Fi condition without ACCESS_NETWORK_STATE closed Officina
 * on the Fold every time it opened).
 */
class ManifestTest {
    private val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }.readText()

    @Test fun jobsWithANetworkConditionMayBeBooked() =
        assertTrue(manifest.contains("android.permission.ACCESS_NETWORK_STATE"))

    @Test fun quietUpdatesAreDeclared() =
        assertTrue(manifest.contains("android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION"))

    @Test fun persistedJobsMayBeBooked() =
        assertTrue(manifest.contains("android.permission.RECEIVE_BOOT_COMPLETED"))
}
