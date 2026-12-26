package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Commessa's rules: the file, what counts as naming a job, and where each one stands. */
class CommessaTest {
    private val day = LocalDate.parse("2026-12-26")
    private fun t(s: String) = Instant.parse(s).toEpochMilli()
    private val empty = "# Commessa\n\nWords, with `- **Job 12** (for Cielo; tweak; noted YYYY-MM-DD): what is wanted` in them.\n\n## Open\n\n## Closed\n\nNewest first.\n"
    private val job = Job(12, "Cielo", JobKind.TWEAK, "Rain words larger", day)
    private fun pull(n: Int, title: String, branch: String, merged: String? = null, open: Boolean = false) =
        Pull(n, title, branch, open, merged?.let { LocalDate.parse(it.take(10)) }, merged?.let { t(it) } ?: 0L)
    private fun work(pulls: List<Pull> = emptyList(), branches: List<String> = listOf("main"), log: List<Pair<String, Long>> = emptyList()) =
        Work(pulls, branches, log.map { it.first }, log)

    @Test fun theFileInTheRepoIsReadable() {
        val f = java.io.File("../JOBS.md").readText()
        assertTrue(Commessa.add(f, "Cielo", JobKind.TWEAK, "x", day) != null)
        assertTrue(Commessa.open(f).size + 1 == Commessa.open(Commessa.add(f, "Cielo", JobKind.TWEAK, "x", day)!!).size)
    }

    @Test fun addsAndNumbers() {
        val one = Commessa.add(empty, "Cielo", JobKind.TWEAK, "  Rain words\n larger ", day)!!
        val two = Commessa.add(one, "Fold Widgets", JobKind.FEATURE, "A (new) widget", day)!!
        assertEquals(listOf(Job(1, "Cielo", JobKind.TWEAK, "Rain words larger", day), Job(2, "Fold Widgets", JobKind.FEATURE, "A (new) widget", day)), Commessa.open(two))
        assertTrue(two.contains("## Open\n\n- **Job 1** (for Cielo; tweak; noted 2026-12-26): Rain words larger\n- **Job 2** (for Fold Widgets; feature; noted 2026-12-26): A (new) widget\n\n## Closed"))
        // A closed job's number is never used again
        val shut = Commessa.close(two, 2, "dropped 2026-12-27")!!
        assertEquals(3, Commessa.next(shut))
        assertEquals("dropped 2026-12-27", Commessa.closed(shut).single().closed)
        assertNull(Commessa.close(shut, 2, "dropped 2026-12-28"))
        val both = Commessa.close(shut, 1, "seen 2026-12-28 in build 151")!!
        assertEquals(listOf(1, 2), Commessa.closed(both).map { it.number })
        assertTrue(Commessa.closed(both)[0].seen)
        assertTrue(Commessa.open(both).isEmpty())
        assertEquals(1, Commessa.open(Commessa.add(both, "Solco", JobKind.TWEAK, "x", day)!!).size)
        assertNull(Commessa.add("# no headings", "Cielo", JobKind.TWEAK, "x", day))
    }

    @Test fun linesSurviveTheRoundTrip() {
        val j = job.copy(backs = listOf(Back(t("2026-12-27T10:00:00Z"), 150), Back(t("2026-12-28T11:30:05Z"), null)), landed = t("2026-12-29T09:00:00Z"))
        val text = "## Open\n" + Commessa.line(j)
        assertEquals(listOf(j), Commessa.open(text))
        assertEquals(text, Commessa.change(text, 12) { it })
    }

    @Test fun naming() {
        for (s in listOf("Job 12: larger", "Jobs 12, 14 and 15: three", "Jobs 11 and 12", "Jobs 11, 12", "job #12", "Merge pull request #30 from cerniera-studio/job-12", "jobs-12-14", "claude/job-12-x", "job-12-2"))
            assertTrue(s, Commessa.names(s, 12))
        for (s in listOf("Job 121", "Job 1: 12 lamps", "job-1-12", "12 jobs", "jobless 12", "Job 13 in 12 steps")) assertFalse(s, Commessa.names(s, 12))
    }

    @Test fun standing() {
        fun s(w: Work, j: Job = job) = Commessa.standing(j, w).stage
        assertEquals(JobStage.NOTED, s(work(log = listOf("Kit up" to t("2026-12-27T10:00:00Z")))))
        assertEquals(JobStage.HAND, s(work(branches = listOf("main", "job-12"))))
        assertEquals(JobStage.HAND, s(work(listOf(pull(31, "Jobs 12 and 14: words", "rain", open = true)))))
        assertEquals(JobStage.FOLD, s(work(listOf(pull(31, "Larger", "job-12", "2026-12-27T10:00:00Z")), listOf("main", "job-12"))))
        assertEquals(JobStage.NOTED, s(work(listOf(pull(31, "Larger", "job-12")), listOf("main", "job-12"))))   // closed unmerged
        assertEquals(JobStage.FOLD, s(work(log = listOf("Job 12: larger" to t("2026-12-27T10:00:00Z")))))
        // Keeping the list, or undoing work, is no work on the job
        assertEquals(JobStage.NOTED, s(work(log = listOf("Commessa: Job 12 noted (Officina)" to 9L, "Revert \"Job 12: larger\"" to 9L))))
        assertEquals(JobStage.FOLD, s(work(), job.copy(landed = t("2026-12-27T10:00:00Z"))))
    }

    @Test fun afterNotRight() {
        val text = Commessa.sendBack("## Open\n" + Commessa.line(job.copy(landed = 5000L)), 12, t("2026-12-28T12:00:00Z") + 400, 151, "still\ntoo small")!!
        val j = Commessa.open(text).single()
        assertEquals("Rain words larger. Not right in build 151: still too small", j.words)
        assertEquals(2, j.round); assertEquals(0L, j.landed); assertEquals("job-12-2", Commessa.branch(j))
        val first = pull(31, "Job 12", "job-12", "2026-12-28T09:00:00Z")
        val log = listOf("Merge pull request #31 from cerniera-studio/job-12" to t("2026-12-28T09:00:00Z"))
        // The work that wasn't right, and its branch, no longer count, whether or not it had a pull request
        assertEquals(JobStage.NOTED, Commessa.standing(j, work(listOf(first), listOf("main", "job-12"), log)).stage)
        assertEquals(JobStage.NOTED, Commessa.standing(j, work(branches = listOf("main", "job-12"), log = log)).stage)
        assertEquals(JobStage.HAND, Commessa.standing(j, work(listOf(first), listOf("main", "job-12", "job-12-2"), log)).stage)
        // Put right the same day
        val again = Commessa.standing(j, work(listOf(first, pull(33, "Job 12 again", "job-12-2", "2026-12-28T15:00:00Z")), listOf("main"), log))
        assertEquals(JobStage.FOLD, again.stage); assertEquals(t("2026-12-28T15:00:00Z"), again.landed)
    }

    @Test fun theBuildThatHoldsIt() {
        fun rel(n: Long, made: String, branch: String? = null) = Release(n, "build-$n", "Cielo build $n", branch != null, branch, 0, "", null, emptyList(), "", t(made))
        val list = listOf(rel(152, "2026-12-27T12:00:00Z"), rel(151, "2026-12-27T10:00:00Z"), rel(150, "2026-12-27T09:59:00Z", "job-12"), rel(149, "2026-12-27T09:50:00Z"))
        assertEquals(151L, Commessa.buildWith(list, t("2026-12-27T10:00:01Z")))
        assertNull(Commessa.buildWith(list, t("2026-12-27T13:00:00Z")))
    }

    @Test fun messages() {
        assertEquals("Start work on the following job from Commessa, Officina's job list (JOBS.md), for Cielo:\n\nJob 12 (tweak): Rain words larger\n\n" +
            "Name the branch job-12 and begin the pull request's title \"Job 12:\", so Officina can follow it.", Commessa.message(listOf(job)))
        val m = Commessa.message(listOf(job, job.copy(number = 14), job.copy(number = 15)))
        assertTrue(m.contains("jobs-12-14-15")); assertTrue(m.contains("\"Jobs 12, 14 and 15:\""))
        assertTrue(Commessa.names("Jobs 12, 14 and 15: x", 15)); assertTrue(Commessa.onBranch("jobs-12-14-15", 14))
    }
}
