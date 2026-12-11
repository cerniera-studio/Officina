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
    ) {
        val onKit get() = pin != null
        val current get() = onKit && !unknown && behind == 0 && ahead == 0
        /** One tap can bring it up only when nothing would be lost: no Kit-branch commits in the pin. */
        val canBringUp get() = onKit && !unknown && behind > 0 && ahead == 0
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
