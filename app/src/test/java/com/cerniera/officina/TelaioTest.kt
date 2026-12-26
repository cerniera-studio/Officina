package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun oneTapOnlyWhenNothingIsLost() {
        assertTrue(Telaio.Weave("78e2b33", behind = 37).canBringUp)
        // Pinned to a Kit branch commit: moving to main would drop it
        assertFalse(Telaio.Weave("f442862", behind = 1, ahead = 1).canBringUp)
        assertFalse(Telaio.Weave("0000000", unknown = true).canBringUp)
        assertFalse(Telaio.Weave("f442862").canBringUp)
        assertFalse(Telaio.Weave(null).canBringUp)
    }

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

    // ---- Automatic (12 Dec 2026) ----

    @Test fun onlyKitCodeBuildsApps() {
        assertTrue(Telaio.buildsApps("kit/src/main/java/com/cerniera/kit/Controls.kt"))
        listOf("CLAUDE.md", "kit/NOTES.md", ".github/workflows/telaio.yml", "banco/src/A.kt", "lab/build.gradle.kts")
            .forEach { assertFalse(it, Telaio.buildsApps(it)) }
    }

    @Test fun textOnlyChangeCountsAsCurrent() {
        // 12 Dec 2026: twelve apps on f442862, Kit main fb2e52a only added CLAUDE.md's premium detail (#26)
        val w = Telaio.Weave("f442862", behind = 2, quiet = Telaio.quiet(listOf("CLAUDE.md")))
        assertTrue(w.current)
        assertFalse(w.canBringUp)
        assertTrue(Telaio.state(w).contains("nothing apps build"))
    }

    @Test fun codeChangeStillBehind() {
        val w = Telaio.Weave("78e2b33", behind = 39, quiet = Telaio.quiet(listOf("CLAUDE.md", "kit/src/main/java/com/cerniera/kit/Kit.kt")))
        assertFalse(w.current)
        assertTrue(w.canBringUp)
    }

    private val noon = java.time.ZonedDateTime.of(2026, 12, 12, 12, 0, 0, 0, java.time.ZoneId.of("Europe/London")).toInstant().toEpochMilli()
    private val london = java.time.ZoneId.of("Europe/London")
    private val main = "836d0a9" + "0".repeat(33)
    private val old = "b154648" + "0".repeat(33)
    private val hour = 3600_000L
    private fun auto(stage: String, vararg apps: Pair<String, Telaio.AutoApp>) = Telaio.Auto(stage, main, noon, "Collaudo", mapOf(*apps), null)
    private fun app(state: String, due: Long = 0L) = Telaio.AutoApp(state, "", null, due)
    private val behind = Telaio.Weave(old, behind = 18)
    private fun lift(kit: String = main, outcome: String? = null, failed: Boolean = false) = Telaio.Lift("Solco", "b", "c", kit, noon, outcome, failed)
    private fun place(repo: String, w: Telaio.Weave?, l: Telaio.Lift? = null, a: Telaio.Auto? = null) = Telaio.place(repo, repo, w, l, a, noon, london)

    @Test fun clockWords() = assertEquals("18:20 tomorrow", Telaio.clock(noon + 30 * hour + 20 * 60_000L, noon, london))

    @Test fun oldFailuresAreNotWarnings() {
        // 25 Dec 2026: Cielo already had the newest Kit and still carried an amber line about an older one
        assertTrue(Telaio.outdated(lift(old, "A run failed", true), Telaio.Weave(main), main))
        // Collaudo had taken newer ones since
        assertTrue(Telaio.outdated(lift(old, "A run failed", true), behind.copy(pin = "e141fdb"), main))
        // A failure on the Kit that is still wanted stands, and so does work under way
        assertFalse(Telaio.outdated(lift(main, "A run failed", true), behind, main))
        assertFalse(Telaio.outdated(lift(old), behind, main))
    }

    @Test fun oneAnswerEach() {
        // Tapped on the phone while the workflow still says waiting: it is moving, and only that
        assertEquals(Telaio.Stand.MOVING, place("Solco", behind, lift(), auto("testing", "Solco" to app("waiting"))).stand)
        // Failed on the phone, then tried again by the workflow
        assertEquals(Telaio.Stand.MOVING, place("Solco", behind, lift(outcome = "A run failed", failed = true), auto("released", "Solco" to app("lifting"))).stand)
        assertEquals(Telaio.Stand.STUCK, place("Solco", behind, lift(outcome = "A run failed", failed = true), auto("released", "Solco" to app("waiting"))).stand)
        assertEquals(Telaio.Stand.STUCK, place("Solco", behind, null, auto("released", "Solco" to app("red"))).stand)
        // Whatever the workflow last wrote, an app on the newest Kit is up to date
        assertEquals(Telaio.Stand.OK, place("Solco", Telaio.Weave(main), null, auto("testing", "Solco" to app("red"))).stand)
        assertEquals(Telaio.Stand.OFF, place("Nastro", Telaio.Weave(null)).stand)
        assertEquals(Telaio.Stand.UNREAD, place("Solco", null).stand)
        assertEquals(Telaio.Stand.STUCK, place("Solco", Telaio.Weave(old, ahead = 1)).stand)
    }

    @Test fun theQueueSaysWhen() {
        assertEquals("Due from 14:00", place("Solco", behind, null, auto("waiting", "Solco" to app("waiting", noon + 2 * hour))).words)
        assertEquals("Due now", place("Solco", behind, null, auto("waiting", "Solco" to app("waiting", noon - hour))).words)
        assertTrue(place("Solco", behind, null, auto("testing", "Solco" to app("waiting"))).words.contains("Collaudo"))
        assertTrue(place("Solco", behind, null, auto("held", "Solco" to app("waiting", noon + hour))).words.contains("looked at"))
    }

    @Test fun headlines() {
        fun p(t: String, s: Telaio.Stand, due: Long = 0L) = Telaio.Place(t, t, s, "", due)
        fun head(vararg l: Telaio.Place, paused: Boolean = false, problem: String? = null) = Telaio.headline(l.toList(), paused, problem, noon, london)
        val ok = p("Cielo", Telaio.Stand.OK); val moving = p("Solco", Telaio.Stand.MOVING); val queued = p("Dorso", Telaio.Stand.WAITING, noon + 2 * hour)
        assertEquals("Every app is up to date", head(ok).first)
        assertEquals("Updating Solco" to "Nothing for you to do. 1 in the queue, the next due from 14:00.", head(ok, moving, queued))
        assertEquals("Dorso is in the queue" to "Nothing for you to do. The next is due from 14:00.", head(ok, queued))
        assertEquals("Nodo needs a look", head(ok, moving, p("Nodo", Telaio.Stand.STUCK)).first)
        assertEquals("Updates are paused", head(moving, paused = true).first)
        assertEquals("The secret isn't set", head(ok, problem = "The secret isn't set").second)
        assertEquals("Reading the Kit", head(p("Cielo", Telaio.Stand.UNREAD)).first)
        assertEquals(Telaio.Stand.MOVING, Telaio.together(listOf(ok, moving, queued)))
        assertEquals(Telaio.Stand.OK, Telaio.together(listOf(ok)))
    }
}
