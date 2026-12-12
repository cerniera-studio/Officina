package com.cerniera.officina

import android.content.Context

/**
 * Telaio (11 Dec 2026): the frame every app is built on. Which Kit commit each app's main pins, how far
 * that is behind Kit main, what it is missing in plain words, and one tap to bring it up.
 *
 * Bringing an app up follows the family rule (main is the build): a branch `telaio-kit-<sha>` is made
 * from the app's main with only the `kit` pin moved to Kit main; the app's own CI builds and tests it
 * there; once every run on that commit is green, Officina merges it into main and removes the branch.
 * A red run leaves it on the branch, said in amber, and nothing reaches main.
 *
 * Automatic (12 Dec 2026): the Kit's own Telaio workflow now brings every app up by itself, Collaudo
 * first and the rest a day later (or on Release here). Officina reads where it stands from telaio.json
 * on the Kit's telaio-state branch, and can Release or Pause it. A Kit change that touches nothing apps
 * build (outside kit/kit, or Markdown) counts as current: it would rebuild every app for nothing.
 *
 * The rules here are plain Kotlin (no Android, no org.json), so the JVM tests can run them.
 */
object Telaio {
    const val KIT = "kit"
    const val PREFIX = "telaio-kit-"

    /** One Kit commit, as the compare answer gives it. */
    data class Commit(val sha: String, val parents: List<String>, val message: String)

    /** Where an app's Kit stands. [pin] is null when the app has no Kit. */
    data class Weave(
        val pin: String?,
        /** Commits on Kit main the pin hasn't got. */
        val behind: Int = 0,
        /** Commits in the pin that Kit main hasn't got: pinned to a Kit branch. */
        val ahead: Int = 0,
        /** What it is missing, newest first, in plain words: one line per change that reached Kit main. */
        val missing: List<String> = emptyList(),
        /** The pin isn't a commit the Kit has (or couldn't be compared). */
        val unknown: Boolean = false,
        /** Behind only by changes no app builds (text, workflows, the lab): nothing to bring up. */
        val quiet: Boolean = false,
    ) {
        val onKit get() = pin != null
        val current get() = onKit && !unknown && ahead == 0 && (behind == 0 || quiet)
        /** One tap can bring it up only when nothing would be lost: no Kit-branch commits in the pin. */
        val canBringUp get() = onKit && !unknown && behind > 0 && ahead == 0 && !quiet
        val short get() = pin?.take(7)
    }

    /**
     * The changes that reached Kit main since the pin, newest first: Kit main's own line (first parents),
     * not the commits inside each pull request. A pull request is named by its title and number.
     */
    fun mainline(commits: List<Commit>, head: String): List<String> {
        val bySha = commits.associateBy { it.sha }
        val out = ArrayList<String>()
        var at = bySha[head]
        val seen = HashSet<String>()
        while (at != null && seen.add(at.sha)) {
            out += words(at.message)
            at = at.parents.firstOrNull()?.let { bySha[it] }
        }
        return out
    }

    /**
     * Whether a changed Kit file reaches an app's build. Apps take the Kit as kit/kit
     * (project(":kit").projectDir = file("kit/kit")), so the lab, Banco, workflows and Markdown don't.
     * The same rule as the Telaio workflow's builds_apps.
     */
    fun buildsApps(path: String) = path.startsWith("kit/") && !path.lowercase().endsWith(".md")

    /** Behind only by changes no app builds. GitHub lists at most 300 files: a longer list counts as code. */
    fun quiet(files: List<String>) = files.size < 300 && files.none { buildsApps(it) }

    private val PR = Regex("^Merge pull request #(\\d+) from \\S+")

    /** One change in plain words: "48 dp tap targets; Sheet fits the window it is in (#18)". */
    fun words(message: String): String {
        val lines = message.lines().map { it.trim() }
        val subject = lines.firstOrNull().orEmpty()
        PR.find(subject)?.let { m ->
            val title = lines.drop(1).firstOrNull { it.isNotBlank() && !it.startsWith("Co-Authored-By") } ?: "Pull request"
            return "$title (#${m.groupValues[1]})"
        }
        // "Merge audit: the widget audit (…)" reads as "The widget audit (…)"
        Regex("^Merge [^:]+: (.+)").find(subject)?.let { return it.groupValues[1].replaceFirstChar { c -> c.uppercase() } }
        return subject
    }

    /** The line on the rack under an app, or null when there is nothing to say (current, or no Kit). */
    fun rackLine(w: Weave?): String? = when {
        w == null || !w.onKit || w.current -> null
        w.unknown -> "Kit pin ${w.short} not found on the Kit"
        w.ahead > 0 -> "Kit on a branch commit, ${w.behind} behind Kit main"
        else -> "Kit ${w.behind} behind main"
    }

    /** The app's Kit, in a sentence, for its bench and the Telaio sheet. */
    fun state(w: Weave?): String = when {
        w == null -> "Not read yet"
        !w.onKit -> "Not built on the Kit"
        w.unknown -> "Pinned at ${w.short}, a commit the Kit doesn't have. Pin it again by hand."
        w.current && w.quiet -> "Pinned at ${w.short}: Kit main's app code. Kit main has ${commits(w.behind)} since that change nothing apps build"
        w.current -> "Pinned at ${w.short}: Kit main"
        w.ahead > 0 -> "Pinned at ${w.short}, a Kit commit not on Kit main (${commits(w.ahead)} only there), ${commits(w.behind)} behind main. Merge that Kit change into Kit main first, then bring the app up."
        else -> "Pinned at ${w.short}, ${commits(w.behind)} behind Kit main"
    }

    private fun commits(n: Int) = if (n == 1) "1 commit" else "$n commits"

    /** "Kit main: Cielo, Fold Widgets · Behind: Solco 37, Fold Motion 33 · Not on the Kit: Nastro" */
    fun summary(apps: List<Pair<String, Weave?>>): String {
        val read = apps.filter { it.second != null }
        if (read.isEmpty()) return "Not read yet"
        val current = read.filter { it.second!!.current }.map { it.first }
        val behind = read.filter { it.second!!.onKit && !it.second!!.current }
            .sortedByDescending { it.second!!.behind }
            .map { (n, w) -> if (w!!.unknown) "$n ?" else "$n ${w.behind}" }
        val off = read.filter { !it.second!!.onKit }.map { it.first }
        return listOfNotNull(
            current.takeIf { it.isNotEmpty() }?.let { "On Kit main: " + it.joinToString(", ") },
            behind.takeIf { it.isNotEmpty() }?.let { "Behind: " + it.joinToString(", ") },
            off.takeIf { it.isNotEmpty() }?.let { "Not on the Kit: " + it.joinToString(", ") },
        ).joinToString("\n")
    }

    /** The branch a bring-up uses: one per Kit main commit, so a second tap finds the first. */
    fun branch(kitMain: String) = PREFIX + kitMain.take(7)

    // ---- Bringing an app up -------------------------------------------------------------------

    /** A bring-up under way: the branch, its one commit, and the Kit commit it pins. */
    data class Lift(val repo: String, val branch: String, val commit: String, val kit: String, val at: Long,
                    /** null while its runs go; else what happened, in words for the bench. */
                    val outcome: String? = null, val failed: Boolean = false)

    /** What to do with a lift, from the runs on its commit (name, status, conclusion). */
    enum class Next { WAIT, MERGE, FAILED }

    /**
     * Merge only when the build ran and every run on the commit finished green. A run still going, or
     * no Build APK run yet (GitHub takes a moment to start one), waits. Any red run stops it.
     */
    fun next(runs: List<Triple<String, String, String?>>): Next {
        if (runs.any { it.second == "completed" && it.third !in setOf("success", "skipped", "neutral") }) return Next.FAILED
        if (runs.none { it.first == "Build APK" }) return Next.WAIT
        if (runs.any { it.second != "completed" }) return Next.WAIT
        return Next.MERGE
    }

    // ---- Automatic (12 Dec 2026) ------------------------------------------------------------------

    /** One app as the Telaio workflow last left it: current, lifting, landing, landed, red, conflict, waiting, kitbranch, unknown, error. */
    data class AutoApp(val state: String, val words: String, val branch: String?)

    /** telaio.json: the workflow's last word. Times in epoch ms (0 when unknown). */
    data class Auto(val stage: String, val kit: String?, val checked: Long, val canary: String,
                    val canarySince: Long, val releaseAt: Long, val apps: Map<String, AutoApp>, val problem: String?) {
        fun app(repo: String) = apps.entries.firstOrNull { it.key.equals(repo, true) }?.value
        /** Still being worked on: a branch being checked, or apps waiting their turn. */
        val busy get() = apps.values.any { it.state in setOf("lifting", "landing", "waiting") }
        val amber get() = apps.filterValues { it.state in setOf("red", "conflict", "error") }
    }

    /**
     * The Telaio row's first line, in a sentence. [paused]: the workflow is disabled. [stale]: its last
     * word is over an hour old while it should be running every 15 minutes.
     */
    fun autoLine(a: Auto?, paused: Boolean, now: Long, titleOf: (String) -> String): String {
        if (paused) return "Automatic bring-ups paused. Nothing moves until you resume."
        if (a == null) return "Automatic bring-ups haven't reported yet"
        a.problem?.let { return it }
        val c = titleOf(a.canary)
        val kit = a.kit?.take(7) ?: "Kit main"
        val line = when (a.stage) {
            "testing" -> "Automatic: $c is having $kit first"
            "waiting" -> "Automatic: $kit is on $c. The rest follow " + (if (a.releaseAt > 0) "at " + clock(a.releaseAt, now) else "a day after") + ", or tap Release"
            "held" -> "Automatic: held, because $c's bring-up went red"
            "released" -> if (a.busy) "Automatic: bringing the rest up to $kit" else "Automatic: every app follows Kit main"
            else -> "Automatic: every app follows Kit main"
        }
        val stale = a.checked > 0 && now - a.checked > 3600_000L
        return line + if (stale) " (last checked " + clock(a.checked, now) + ")" else ""
    }

    /** "18:20" today, "18:20 tomorrow", or "18:20 on Mon 14 Dec". */
    fun clock(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val t = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val hm = "%02d:%02d".format(t.hour, t.minute)
        return when (t.toLocalDate()) {
            today -> hm
            today.plusDays(1) -> "$hm tomorrow"
            today.minusDays(1) -> "$hm yesterday"
            else -> hm + " on " + t.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.UK))
        }
    }

    // ---- Kept on the phone -----------------------------------------------------------------------

    private fun prefs(c: Context) = c.getSharedPreferences("telaio", Context.MODE_PRIVATE)

    fun lifts(c: Context): List<Lift> = prefs(c).all.keys.filter { it.startsWith("lift:") }.mapNotNull { k ->
        val v = prefs(c).getString(k, null)?.split('\u001F') ?: return@mapNotNull null
        if (v.size < 7) null else Lift(k.removePrefix("lift:"), v[0], v[1], v[2], v[3].toLongOrNull() ?: 0L, v[4].ifBlank { null }, v[5] == "1")
    }

    fun lift(c: Context, repo: String): Lift? = lifts(c).firstOrNull { it.repo == repo }

    fun keep(c: Context, l: Lift) = prefs(c).edit().putString("lift:${l.repo}",
        listOf(l.branch, l.commit, l.kit, l.at.toString(), l.outcome ?: "", if (l.failed) "1" else "0", "").joinToString("\u001F")).apply()

    fun forget(c: Context, repo: String) = prefs(c).edit().remove("lift:$repo").apply()
}
