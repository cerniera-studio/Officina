package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tagliando's rules: which build goes on overnight, and what the morning line says. */
class TagliandoTest {
    private val apk = Asset("App.apk", "https://example.invalid/App.apk", 1)
    private fun rel(n: Long, branch: String? = null) =
        Release(n, "build-$n", "App build $n" + (branch?.let { " ($it)" } ?: ""), branch != null, branch, n, "", apk, emptyList(), "")

    @Test fun newestGreenMainBuild() =
        assertEquals(42L, Tagliando.pick(listOf(rel(43, "shapes"), rel(42), rel(41)), setOf(41, 42), 40)?.number)

    @Test fun neverABranchBuild() = assertNull(Tagliando.pick(listOf(rel(43, "shapes")), setOf(43), 40))

    @Test fun redBuildWaitsForGreen() =
        assertEquals(41L, Tagliando.pick(listOf(rel(42), rel(41)), setOf(41), 40)?.number)

    @Test fun neverOlderOrTheSame() {
        assertNull(Tagliando.pick(listOf(rel(42), rel(41)), setOf(41, 42), 42))
        assertNull(Tagliando.pick(listOf(rel(41)), setOf(41), 45))
    }

    @Test fun notOnThePhoneIsLeftAlone() = assertNull(Tagliando.pick(listOf(rel(42)), setOf(42), null))

    @Test fun morningLineNamesTheUpdates() {
        val p = Tagliando.Pass(1_000L, listOf(Tagliando.Item("Nodo", 112, null), Tagliando.Item("Cielo", 58, null)),
            listOf(Tagliando.Item("Sveglia", 30, Tagliando.ALARM_SOON), Tagliando.Item("Nastro", 90, Tagliando.NEEDS_TAP)))
        val line = Tagliando.line(p, now = 2_000L)!!
        assertTrue(line, line.startsWith("Tagliando, "))
        assertTrue(line, line.endsWith(": updated Nodo 112, Cielo 58. Nastro needs a tap to update"))
    }

    @Test fun quietNightsSayNothing() {
        assertNull(Tagliando.line(Tagliando.Pass(1_000L, emptyList(), listOf(Tagliando.Item("Sveglia", 30, Tagliando.ALARM_SOON))), now = 2_000L))
        assertNull(Tagliando.line(Tagliando.Pass(0L, listOf(Tagliando.Item("Nodo", 112, null)), emptyList()), now = Tagliando.LINE_KEEP + 1))
    }

    @Test fun theMorningLineNamesHeldApps() {
        val p = Tagliando.Pass(1_000L, listOf(Tagliando.Item("Nodo", 112, null)), listOf(Tagliando.Item("Collaudo", 53, Tagliando.NOT_GREEN)))
        assertTrue(Tagliando.line(p, now = 2_000L)!!.endsWith(": updated Nodo 112. Held back, main rosso: Collaudo"))
        // Nothing updated is still worth saying when an app was held
        assertTrue(Tagliando.line(p.copy(updated = emptyList()), now = 2_000L)!!.endsWith(": nothing updated. Held back, main rosso: Collaudo"))
        // Green again since: the line lets it go
        assertTrue(Tagliando.line(p, now = 2_000L, stillHeld = { false })!!.endsWith(": updated Nodo 112"))
        assertNull(Tagliando.line(p.copy(updated = emptyList()), now = 2_000L, stillHeld = { false }))
    }
}
