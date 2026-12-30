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
 * first and each other app a day after Collaudo first had something it lacks (or on Release here). Officina reads where it stands from telaio.json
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

    /** One app as the Telaio workflow last left it: current, lifting, landing, landed, red, conflict, waiting, kitbranch, unknown, error. [due]: when its day in the queue is up (0: not queued). */
    data class AutoApp(val state: String, val words: String, val branch: String?, val due: Long = 0L)

    /** telaio.json: the workflow's last word. Times in epoch ms (0 when unknown). */
    data class Auto(val stage: String, val kit: String?, val checked: Long, val canary: String,
                    val apps: Map<String, AutoApp>, val problem: String?) {
        fun app(repo: String) = apps.entries.firstOrNull { it.key.equals(repo, true) }?.value
    }

    // ---- Where each app stands, for the eye (25 Dec 2026) ------------------------------------------

    /** One answer per app, as a lamp: green, amber, unlit, rosso; no lamp for an app off the Kit. */
    enum class Stand(val heading: String) {
        STUCK("Needs a look"), MOVING("Updating now"), WAITING("In the queue"), OK("Up to date"), UNREAD("Not read yet"), OFF("Not on the Kit")
    }

    data class Place(val repo: String, val title: String, val stand: Stand, val words: String, val due: Long = 0L)

    /**
     * A finished bring-up that no longer says anything: the app has the Kit it brought (or is current), or
     * Kit main has moved on and a newer one takes its place. A failure on an old Kit is not a warning.
     */
    fun outdated(l: Lift, w: Weave?, kitMain: String?): Boolean =
        l.outcome != null && (w?.current == true || w?.pin == l.kit || (kitMain != null && l.kit != kitMain))

    /**
     * Where one app stands, once: what the phone started, what the workflow is doing and what its pin says
     * can each say something different, and the page used to print all three.
     * [l] is the phone's own bring-up, already cleared of outdated ones.
     */
    fun place(repo: String, title: String, w: Weave?, l: Lift?, auto: Auto?, now: Long,
              zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Place {
        val a = auto?.app(repo)
        val first = repo.equals(auto?.canary ?: "Collaudo", true)
        fun at(s: Stand, words: String, due: Long = 0L) = Place(repo, title, s, words, due)
        return when {
            w == null -> at(Stand.UNREAD, "Not read yet")
            !w.onKit -> at(Stand.OFF, "Has its own parts, so Kit changes don't touch it")
            w.current -> at(Stand.OK, "Has the newest Kit")
            w.unknown || w.ahead > 0 -> at(Stand.STUCK, "On a Kit version of its own, so it can't be updated by itself")
            l != null && l.outcome == null -> at(Stand.MOVING, "Being updated: its tests are running")
            a?.state == "lifting" -> at(Stand.MOVING, if (first) "Trying the new Kit first: its tests are running" else "Being updated: its tests are running")
            a?.state == "landing" || (a?.state == "landed" && l?.failed != true) -> at(Stand.MOVING, "Passed its tests: joining main")
            a?.state == "conflict" -> at(Stand.STUCK, "Passed its tests, but the app changed meanwhile. The update is held; the app is unchanged.")
            a?.state == "error" -> at(Stand.STUCK, "GitHub wouldn't make the change. The app is unchanged.")
            a?.state == "red" || l?.failed == true -> at(Stand.STUCK, "Its tests failed on the new Kit. The update is held; the app is unchanged.")
            first -> at(Stand.WAITING, "Tries the new Kit next")
            auto?.stage == "held" -> at(Stand.WAITING, "Waits until Collaudo has been looked at")
            (a?.due ?: 0L) > now -> at(Stand.WAITING, "Due from " + clock(a!!.due, now, zone), a.due)
            (a?.due ?: 0L) > 0L -> at(Stand.WAITING, "Due now", a!!.due)
            else -> at(Stand.WAITING, "Waits for Collaudo to try the new Kit")
        }
    }

    /** The one lamp for several apps: what most needs saying. */
    fun together(places: List<Place>): Stand =
        listOf(Stand.STUCK, Stand.MOVING, Stand.WAITING, Stand.OK).firstOrNull { s -> places.any { it.stand == s } } ?: Stand.UNREAD

    /** Nothing updating, waiting or stuck, and nothing in the way: the page then gives Telaio one line, not its lamps (30 Dec 2026). */
    fun settled(places: List<Place>, paused: Boolean, problem: String?): Boolean =
        !paused && problem == null && places.none { it.stand == Stand.MOVING || it.stand == Stand.WAITING || it.stand == Stand.STUCK }

    /** The answer in a few words, then whether anything is asked of him. */
    fun headline(places: List<Place>, paused: Boolean, problem: String?, now: Long,
                 zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Pair<String, String> {
        val stuck = places.filter { it.stand == Stand.STUCK }
        val moving = places.filter { it.stand == Stand.MOVING }
        val queue = places.filter { it.stand == Stand.WAITING }
        val next = queue.filter { it.due > 0L }.minOfOrNull { it.due }
        val line = when {
            queue.isEmpty() -> ""
            next == null -> " ${queue.size} waiting for Collaudo."
            next <= now -> " ${queue.size} in the queue, the next due now."
            else -> " ${queue.size} in the queue, the next due from ${clock(next, now, zone)}."
        }
        return when {
            problem != null -> "Updates can't run" to problem
            paused -> "Updates are paused" to "Nothing moves until you resume."
            places.none { it.stand != Stand.UNREAD } -> "Reading the Kit" to "Where each app stands will show here."
            stuck.isNotEmpty() -> (if (stuck.size == 1) "${stuck[0].title} needs a look" else "${stuck.size} apps need a look") to "Its update is held and the app is unchanged.".let { if (stuck.size == 1) it else "Their updates are held and the apps are unchanged." } + line
            moving.isNotEmpty() -> (if (moving.size <= 2) "Updating " + moving.joinToString(" and ") { it.title } else "Updating ${moving.size} apps") to "Nothing for you to do.$line"
            queue.isNotEmpty() -> (if (queue.size == 1) "${queue[0].title} is in the queue" else "${queue.size} apps in the queue") to
                "Nothing for you to do." + (when { next == null -> " They wait for Collaudo to try the new Kit."; next <= now -> " The next is due now."; else -> " The next is due from ${clock(next, now, zone)}." })
            else -> "Every app is up to date" to "All on the newest Kit."
        }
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
