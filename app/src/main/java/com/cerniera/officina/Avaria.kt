package com.cerniera.officina

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One run of an app's Build APK workflow. [number] is the build number; [tree] names the code it built. */
data class BuildRun(
    val id: Long, val number: Long, val attempt: Int, val branch: String, val status: String, val conclusion: String?,
    val created: Long, val url: String, val sha: String, val tree: String,
) {
    val done get() = status == "completed"
    val green get() = done && conclusion == "success"
    /** Failed, out of time, or refused by GitHub before it began. A cancelled run is none of these. */
    val rosso get() = done && conclusion in setOf("failure", "timed_out", "startup_failure")
}

/** One check (a job) of a run, and the step it stopped at. [begun] is false when GitHub never gave it a machine. */
data class JobRun(val id: Long, val job: String, val conclusion: String?, val step: String?, val begun: Boolean) {
    val failed get() = conclusion == "failure" || conclusion == "timed_out"
}

/** How long main has been rosso: since when, over how many builds, and the last green one. */
data class Streak(val since: Long, val builds: Int, val lastGreen: Long?, /** True when the list read ends before a green build. */ val open: Boolean)

/** The same code, built elsewhere: whether the check that failed on main passed there. */
sealed class Twin {
    data class Passed(val number: Long, val branch: String, val url: String) : Twin()
    data class Failed(val number: Long, val branch: String) : Twin()
    /** No other build of this code. */
    object None : Twin()
    /** It couldn't be read, or main's build is older than the builds read. */
    object Unknown : Twin()
}

/** What is wrong with a rosso main, in words. */
data class MainFault(
    val check: String?, val step: String?, val line: String?, val others: List<String> = emptyList(),
    val neverStarted: Boolean = false, val twin: Twin = Twin.Unknown,
)

/**
 * Avaria (23 Dec 2026), *a fault, as named on a warning lamp*. The rack's lamp reads one thing only, the
 * app's Build APK on main; when it is rosso the bench says which check failed, since when, whether the same
 * check passed elsewhere on the same code, and why Tagliando is holding the app back.
 *
 * Before this the lamp showed the newest run of any workflow on any branch: a green branch, or the Bottega
 * board's sync, could light it while main was rosso. Pure rules, tested by AvariaTest on real runs.
 */
object Avaria {
    /** The workflow file, the same in every app, and its name where a repo keeps it elsewhere. */
    const val FLOW = "build.yml"
    const val NAME = "Build APK"

    /** [runs] newest first, main only. Null unless the newest is rosso. Cancelled runs count for nothing. */
    fun streak(runs: List<BuildRun>, whole: Boolean): Streak? {
        if (runs.firstOrNull()?.rosso != true) return null
        val red = runs.takeWhile { !it.green }.filter { it.rosso }
        val green = runs.firstOrNull { it.green }
        return Streak(red.last().created, red.size, green?.number, open = green == null && !whole)
    }

    // ---- Which check --------------------------------------------------------------------------------

    /** A job's name in plain words. */
    fun checkName(job: String): String = when (job) {
        "build" -> "The build itself"
        "emulator-test" -> "Emulator walk"
        "android-16" -> "Android 16 check"
        "windows-test" -> "Pop-up windows test"
        "release-bundle" -> "Google Play bundle"
        else -> job.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    /** Lines that only say that something failed, not what. */
    private val EMPTY_WORDS = listOf(
        Regex("^The process '.*' failed with exit code \\d+"), Regex("^Process completed with exit code \\d+"),
        Regex("^A walk or shape check failed"), Regex("^The operation was canceled"),
    )

    /**
     * The first error a check gave. GitHub lists them newest first, so the last is the first that happened;
     * later ones often follow from it.
     */
    fun firstError(failures: List<String>): String? {
        val lines = failures.map { oneLine(it) }.filter { it.isNotBlank() }
        return lines.lastOrNull { l -> EMPTY_WORDS.none { it.containsMatchIn(l) } } ?: lines.lastOrNull()
    }

    fun oneLine(s: String): String = s.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().replace(Regex("\\s+"), " ")

    /** The fault of a rosso run, from its [checks]; [errors] gives the failure annotations of a check. */
    fun fault(run: BuildRun, checks: List<JobRun>, twin: Twin, errors: (JobRun) -> List<String>): MainFault {
        val failed = checks.filter { it.failed }
        if (run.conclusion == "startup_failure" || (failed.isNotEmpty() && failed.none { it.begun }))
            return MainFault(null, null, failed.firstOrNull()?.let { firstError(errors(it)) }, neverStarted = true, twin = Twin.None)
        val lead = failed.firstOrNull { it.begun } ?: return MainFault(null, null, null, twin = twin)
        return MainFault(checkName(lead.job), lead.step, firstError(errors(lead)), failed.filter { it != lead }.map { checkName(it.job) }, twin = twin)
    }

    // ---- Elsewhere --------------------------------------------------------------------------------------

    /** Finished builds of exactly the code [run] built, from [all] branches; null when [all] doesn't reach back to it. */
    fun sameCode(run: BuildRun, all: List<BuildRun>): List<BuildRun>? {
        if (all.none { it.id == run.id }) return null
        return all.filter { it.id != run.id && it.done && it.tree.isNotBlank() && it.tree == run.tree }
    }

    /**
     * Whether the checks that failed on main passed on the same code. Passed only when every one of them
     * really ran and passed in one other build: a guess here could excuse a real fault.
     */
    fun twin(failed: List<String>, others: List<Pair<BuildRun, List<JobRun>>>): Twin {
        if (failed.isEmpty()) return Twin.Unknown
        others.firstOrNull { (_, checks) -> failed.all { f -> checks.any { it.job == f && it.conclusion == "success" } } }
            ?.let { (r, _) -> return Twin.Passed(r.number, r.branch, r.url) }
        others.firstOrNull { (_, checks) -> checks.any { it.job in failed && it.failed && it.begun } }
            ?.let { (r, _) -> return Twin.Failed(r.number, r.branch) }
        return Twin.None
    }

    // ---- The words ---------------------------------------------------------------------------------------

    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private fun day(t: Long, zone: ZoneId) = Instant.ofEpochMilli(t).atZone(zone).format(DAY)

    fun title(f: MainFault?): String = when {
        f == null || (f.check == null && !f.neverStarted) -> "Main didn't pass"
        f.neverStarted -> "Never started"
        else -> f.check!!
    }

    fun where(run: BuildRun, f: MainFault?): String = "Build ${run.number}" + when {
        f == null -> " · which check failed couldn't be read"
        f.neverStarted -> " · GitHub refused to start it, so nothing was tested"
        else -> (f.step?.let { " · stopped at “$it”" } ?: "") + if (f.others.isNotEmpty()) "\nAlso failed: " + f.others.joinToString(", ") else ""
    }

    fun since(s: Streak, zone: ZoneId = ZoneId.systemDefault()): String {
        val n = if (s.builds == 1) "1 build" else "${s.builds} builds"
        return if (s.open) "Since before ${day(s.since, zone)}, $n or more"
        else "Since ${day(s.since, zone)}, $n. " + (s.lastGreen?.let { "Last green: build $it" } ?: "No green build yet")
    }

    fun elsewhere(f: MainFault?): String? = when {
        f == null || f.neverStarted || f.check == null -> null
        else -> {
            val it = if (f.others.isEmpty()) "it" else "they"
            when (val t = f.twin) {
                is Twin.Passed -> "Passed on the same code in build ${t.number} (${place(t.branch)}), so $it may be flaky"
                is Twin.Failed -> "Failed on the same code in build ${t.number} too (${place(t.branch)})"
                Twin.None -> "No other build of this same code to compare"
                Twin.Unknown -> "Couldn't be compared with other builds"
            }
        }
    }

    private fun place(branch: String) = if (branch == "main") "main" else "branch $branch"

    /**
     * Why Tagliando leaves the app as it is. [apk]: main's rosso build published an app; [have]: the phone's
     * build; [next]: the green build Tagliando would still install, if any.
     */
    fun held(on: Boolean, run: BuildRun, apk: Boolean, have: Long?, next: Long?): String = when {
        have == null -> "Not on the phone, so there is nothing to hold back"
        !on -> "Off, so nothing is installed overnight"
        have == run.number -> "Build $have is already on the phone. Waiting for the next green build"
        have > run.number -> "The phone has build $have, newer than main's. Waiting for a newer green build"
        else -> (if (apk) "Holding back build ${run.number}: it installs only builds that passed. " else "Build ${run.number} made no app to install. ") +
            if (next != null) "Build $next, the last green one, is next" else "The phone keeps build $have"
    }

    /** The main build Tagliando won't install because it is rosso, when the phone hasn't got it: for the morning line. */
    fun heldBack(releases: List<Release>, runs: List<BuildRun>, have: Long): Long? {
        val run = runs.firstOrNull()?.takeIf { it.rosso } ?: return null
        return run.number.takeIf { n -> n > have && releases.any { !it.prerelease && it.number == n } }
    }

    /** The fault as one message to paste into Claude. */
    fun message(title: String, run: BuildRun, s: Streak?, f: MainFault?, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        append("$title's main is rosso (Avaria, in Officina). Please find the cause and fix it.\n")
        append("\nBuild APK ${run.number}, commit ${run.sha.take(7)}")
        append("\nFailed: ").append(title(f)).append(f?.step?.let { ", at the step \"$it\"" } ?: "")
        if (!f?.others.isNullOrEmpty()) append("\nAlso failed: ").append(f!!.others.joinToString(", "))
        f?.line?.let { append("\nFirst error: ").append(it) }
        s?.let { append("\nMain rosso: ").append(since(it, zone)) }
        elsewhere(f)?.let { append("\nThe same check elsewhere: ").append(it) }
        (f?.twin as? Twin.Passed)?.let { append("\nThat build: ").append(it.url) }
        append("\nThe run: ").append(run.url)
        if (f?.twin is Twin.Passed) append("\n\nIf the check is flaky, make it steady rather than only running it again.")
    }
}
