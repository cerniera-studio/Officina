package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Telaio's rules: what an app's Kit is missing, how it is said, and when a bring-up may reach main. */
class TelaioTest {
    // Kit main as on 11 Dec 2026, from Solco's pin (78e2b33) up: PR #18 merged, a branch commit inside
    // it, then a commit straight on main
    private val c18tip = Telaio.Commit("74c366d", listOf("78e2b33"), "Toggle and Segmented: 48 dp tap targets, drawn exactly as before")
    private val m18 = Telaio.Commit("8e01d26", listOf("78e2b33", "74c366d"),
        "Merge pull request #18 from cerniera-studio/tap-targets\n\n48 dp tap targets; Sheet fits the window it is in")
    private val audit = Telaio.Commit("bda7cbf", listOf("8e01d26", "aaaaaaa"),
        "Merge audit: the widget audit (Banco bench, audit and audit-publish workflows)\n\nCo-Authored-By: Claude")
    private val inAudit = Telaio.Commit("aaaaaaa", listOf("8e01d26"), "Banco bench")
    private val approdo = Telaio.Commit("f442862", listOf("bda7cbf"), "Approdo: Partenza shares the next event's place for Cielo\n\nAs soon as…")

    @Test fun mainlineOnlyNewestFirst() = assertEquals(
        listOf("Approdo: Partenza shares the next event's place for Cielo",
            "The widget audit (Banco bench, audit and audit-publish workflows)",
            "48 dp tap targets; Sheet fits the window it is in (#18)"),
        Telaio.mainline(listOf(c18tip, m18, inAudit, audit, approdo), "f442862"))

    @Test fun pullRequestTitleSkipsCoAuthor() =
        assertEquals("Pull request (#9)", Telaio.words("Merge pull request #9 from x/y\n\nCo-Authored-By: Someone"))

    @Test fun currentSaysNothingOnTheRack() {
        assertNull(Telaio.rackLine(Telaio.Weave("f442862e5fe6d2c8461c67c8bda7e005430046df")))
        assertNull(Telaio.rackLine(Telaio.Weave(null)))
        assertEquals("Kit 37 behind main", Telaio.rackLine(Telaio.Weave("78e2b33eea", behind = 37)))
    }

    @Test fun oneTapOnlyWhenNothingIsLost() {
        assertTrue(Telaio.Weave("78e2b33", behind = 37).canBringUp)
        // Pinned to a Kit branch commit: moving to main would drop it
        assertFalse(Telaio.Weave("f442862", behind = 1, ahead = 1).canBringUp)
        assertFalse(Telaio.Weave("0000000", unknown = true).canBringUp)
        assertFalse(Telaio.Weave("f442862").canBringUp)
        assertFalse(Telaio.Weave(null).canBringUp)
    }

    @Test fun summaryFurthestBehindFirst() = assertEquals(
        "On Kit main: Cielo\nBehind: Solco 37, Fold Motion 33, Dorso 1\nNot on the Kit: Nastro",
        Telaio.summary(listOf("Dorso" to Telaio.Weave("23d4d59", behind = 1), "Cielo" to Telaio.Weave("f442862"),
            "Solco" to Telaio.Weave("78e2b33", behind = 37), "Nastro" to Telaio.Weave(null),
            "Fold Motion" to Telaio.Weave("98a1df4", behind = 33), "Abaco" to null)))

    @Test fun mergeOnlyWhenEveryRunIsGreen() {
        val build = Triple("Build APK", "completed", "success")
        assertEquals(Telaio.Next.MERGE, Telaio.next(listOf(build, Triple("Shapes test", "completed", "success"))))
        assertEquals(Telaio.Next.WAIT, Telaio.next(emptyList()))
        assertEquals(Telaio.Next.WAIT, Telaio.next(listOf(Triple("Build APK", "in_progress", null))))
        assertEquals(Telaio.Next.WAIT, Telaio.next(listOf(build, Triple("Shapes test", "queued", null))))
        assertEquals(Telaio.Next.FAILED, Telaio.next(listOf(build, Triple("Shapes test", "completed", "failure"))))
        assertEquals(Telaio.Next.FAILED, Telaio.next(listOf(Triple("Build APK", "completed", "cancelled"))))
    }

    @Test fun branchNamedForKitMain() = assertEquals("telaio-kit-f442862", Telaio.branch("f442862e5fe6d2c8461c67c8bda7e005430046df"))
}
