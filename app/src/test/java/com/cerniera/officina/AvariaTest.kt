package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Avaria's rules, on Collaudo's real builds of December 2026 (read from GitHub on the 23rd). */
class AvariaTest {
    private fun run(n: Long, conclusion: String?, at: String, tree: String, branch: String = "main", status: String = "completed") =
        BuildRun(n * 10, n, 1, branch, status, conclusion, Instant.parse(at).toEpochMilli(), "https://example.invalid/$n", "2e58850aaaa", tree)

    private val b53 = run(53, "failure", "2026-12-22T21:05:46Z", "346562d")
    private val b52 = run(52, "success", "2026-12-22T19:43:02Z", "346562d", "android16")
    private val b50 = run(50, "success", "2026-12-20T11:03:46Z", "02530cb", "riscontro")
    private val main = listOf(b53, run(51, "failure", "2026-12-20T12:27:41Z", "dd0d84a"), run(45, "failure", "2026-12-13T23:43:54Z", "07514b8"),
        run(43, "failure", "2026-12-13T16:07:55Z", "8916643"), run(42, "success", "2026-12-11T16:37:05Z", "99e53a1"), run(40, "success", "2026-12-11T12:39:20Z", "3998a13"))

    private val walk = JobRun(1, "emulator-test", "failure", "Run on emulator", true)
    private fun passed(job: String) = JobRun(2, job, "success", null, true)
    /** As GitHub lists them: newest first. */
    private val said = listOf("The process '/usr/bin/sh' failed with exit code 1", "A walk or shape check failed (walk.txt, shapes.txt, deep.txt, riscontro.txt)",
        "Riscontro: gone should be Tiny alone, got ['BAR First', 'BAR Second', 'SMALL Tiny']")

    // ---- Since when

    @Test fun countedBackToTheLastGreen() {
        val s = Avaria.streak(main, whole = false)!!
        assertEquals(4, s.builds); assertEquals(42L, s.lastGreen); assertFalse(s.open)
        assertEquals("Since Sun 13 Dec, 4 builds. Last green: build 42", Avaria.since(s, ZoneOffset.UTC))
    }

    @Test fun greenOrRunningIsNoFault() {
        assertNull(Avaria.streak(main.drop(4), whole = true))
        assertNull(Avaria.streak(listOf(run(54, null, "2026-12-23T09:00:00Z", "x", status = "in_progress")) + main, whole = true))
        assertNull(Avaria.streak(emptyList(), whole = true))
    }

    @Test fun cancelledRunsCountForNothing() =
        assertEquals(4, Avaria.streak(main.take(2) + run(47, "cancelled", "2026-12-14T00:00:00Z", "y") + main.drop(2), whole = true)!!.builds)

    @Test fun aListThatEndsBeforeAGreenSaysSo() {
        assertEquals("Since before Sun 20 Dec, 2 builds or more", Avaria.since(Avaria.streak(main.take(2), whole = false)!!, ZoneOffset.UTC))
        assertEquals("Since Tue 22 Dec, 1 build. No green build yet", Avaria.since(Avaria.streak(main.take(1), whole = true)!!, ZoneOffset.UTC))
    }

    // ---- Which check

    @Test fun theFirstErrorThatSaysSomething() {
        assertEquals("Riscontro: gone should be Tiny alone, got ['BAR First', 'BAR Second', 'SMALL Tiny']", Avaria.firstError(said))
        assertEquals("The process '/usr/bin/sh' failed with exit code 1", Avaria.firstError(said.take(1)))
        assertNull(Avaria.firstError(emptyList()))
    }

    @Test fun theFaultNamesItsCheckAndStep() {
        val f = Avaria.fault(b53, listOf(passed("build"), passed("android-16"), walk), Twin.None) { said }
        assertEquals("Emulator walk", Avaria.title(f))
        assertEquals("Build 53 · stopped at “Run on emulator”", Avaria.where(b53, f))
        assertFalse(f.neverStarted)
    }

    @Test fun aBuildGitHubRefusedIsNotAFailedTest() {
        val f = Avaria.fault(b53, listOf(JobRun(1, "build", "failure", null, false)), Twin.Unknown) { listOf("The job was not started because recent account payments have failed") }
        assertTrue(f.neverStarted)
        assertEquals("Never started", Avaria.title(f))
        assertNull(Avaria.elsewhere(f))
        assertTrue(f.line!!.startsWith("The job was not started"))
        assertTrue(Avaria.fault(b53.copy(conclusion = "startup_failure"), emptyList(), Twin.Unknown) { emptyList() }.neverStarted)
    }

    // ---- Elsewhere

    @Test fun onlyTheSameCodeIsCompared() {
        assertEquals(listOf(52L), Avaria.sameCode(b53, listOf(b53, b52, main[1], b50))!!.map { it.number })
        assertNull("main's build isn't in the list read", Avaria.sameCode(b53, listOf(b52)))
    }

    @Test fun passedElsewhereOnlyWhenItReallyDid() {
        val t = Avaria.twin(listOf("emulator-test"), listOf(b52 to listOf(passed("build"), passed("emulator-test"))))
        assertEquals(Twin.Passed(52, "android16", b52.url), t)
        // Skipped, or another of the failed checks not passing, is no pass
        assertEquals(Twin.None, Avaria.twin(listOf("emulator-test"), listOf(b52 to listOf(JobRun(3, "emulator-test", "skipped", null, false)))))
        assertEquals(Twin.None, Avaria.twin(listOf("emulator-test", "android-16"), listOf(b52 to listOf(passed("emulator-test")))))
        assertEquals(Twin.Failed(52, "android16"), Avaria.twin(listOf("emulator-test"), listOf(b52 to listOf(walk))))
        assertEquals(Twin.None, Avaria.twin(listOf("emulator-test"), emptyList()))
    }

    // ---- Tagliando

    @Test fun tagliandosReason() {
        assertEquals("Holding back build 53: it installs only builds that passed. The phone keeps build 42", Avaria.held(true, b53, true, 42, null))
        assertEquals("Holding back build 53: it installs only builds that passed. Build 42, the last green one, is next", Avaria.held(true, b53, true, 40, 42))
        assertEquals("Build 53 made no app to install. The phone keeps build 42", Avaria.held(true, b53, false, 42, null))
        assertEquals("Build 53 is already on the phone. Waiting for the next green build", Avaria.held(true, b53, true, 53, null))
        assertEquals("Off, so nothing is installed overnight", Avaria.held(false, b53, true, 42, null))
        assertEquals("Not on the phone, so there is nothing to hold back", Avaria.held(true, b53, true, null, null))
    }

    @Test fun heldBackIsNamedOnlyWhenThereIsSomethingToHold() {
        val rel = Release(53, "build-53", "Collaudo build 53", false, null, 0, "", Asset("a.apk", "", 1), emptyList(), "")
        assertEquals(53L, Avaria.heldBack(listOf(rel), main, 42))
        assertNull(Avaria.heldBack(listOf(rel), main, 53))
        assertNull(Avaria.heldBack(emptyList(), main, 42))
        assertNull(Avaria.heldBack(listOf(rel), main.drop(4), 41))
    }

    @Test fun theMessageHoldsItAll() {
        val f = MainFault("Emulator walk", "Run on emulator", said.last(), twin = Twin.Passed(52, "android16", b52.url))
        val m = Avaria.message("Collaudo", b53, Avaria.streak(main, true), f, ZoneOffset.UTC)
        listOf("Collaudo's main is rosso", "Build APK 53, commit 2e58850", "Riscontro: gone", "Since Sun 13 Dec", "build 52 (branch android16)", b53.url, b52.url, "make it steady").forEach { assertTrue(it, m.contains(it)) }
    }
}
