package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every app is read from the repo that holds it: the studio's, or a private owner's (4 Dec 2026). */
class OwnersTest {
    @Test fun studioAppsStayInTheStudio() {
        assertEquals("cerniera-studio/nastro", GitHub.slug("nastro"))
        assertFalse(GitHub.isPrivate("Cielo"))
    }

    @Test fun indagineIsReadFromFergusonConsultancy() {
        assertEquals("fergusonconsultancy/indagine", GitHub.slug("indagine"))
        assertEquals("fergusonconsultancy", GitHub.owner("Indagine"))
        assertTrue(GitHub.isPrivate("indagine"))
    }
}
