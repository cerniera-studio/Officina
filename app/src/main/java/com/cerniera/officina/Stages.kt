package com.cerniera.officina

/**
 * The Workshop (1 Dec 2026): where each app stands, worked out from what GitHub and the phone already
 * say, so the state of play never has to be kept by hand. The same rules run in tools/bottega.py,
 * which moves the cards on the Bottega board to match.
 *
 * - Building: the newest build is from a branch, not main, or a pull request is open.
 * - Polish: on main, with lines still to see on the Fold.
 * - Shipped: on main, nothing left to see.
 * - Holding basket: undecided ideas, kept in BASKET.md in this repo (they have no repo yet).
 * - Waiting to start: ideas sent into development that no work in their app's repo names yet (18 Dec 2026).
 *
 * Retired apps have no stage here: they are never shown or named in the app (29 Nov 2026).
 */
enum class Stage(val title: String, val line: String) {
    BASKET("Holding basket", "Undecided: re-review before building"),
    WAITING("Waiting to start", "You said yes; no work on them has begun"),
    BUILDING("Building", "Being built or reworked"),
    POLISH("Polish", "Built; refining on the Fold"),
    SHIPPED("Shipped", "Merged and living on the Fold"),
}

/** Where one app stands, and the plain reason why. */
data class Placed(val stage: Stage, val why: String)

/**
 * One idea waiting in the holding basket, with the day it went in and the day Mechack last looked at it
 * and kept it (9 Dec 2026). Either may be missing on a line written without them.
 */
data class Idea(val name: String, val line: String, val added: java.time.LocalDate? = null, val reviewed: java.time.LocalDate? = null,
                /** The app it would join ("Indagine"), [NEW_APP] for an app of its own, or null if not yet said (10 Dec 2026). */
                val home: String? = null) {
    /** The last time the idea was looked at: kept on review, or else put in. */
    val lastLook get() = reviewed ?: added

    companion object { const val NEW_APP = "new app" }
}

/**
 * An idea sent into development (18 Dec 2026): its line under "## Left the basket". [host] is the app it
 * is built in, or null for an app of its own; [built] is the day it was recorded as on main, if it was.
 */
data class Decided(val name: String, val line: String, val day: java.time.LocalDate?, val host: String?, val built: java.time.LocalDate? = null)

/** One pull request, as far as an idea needs it. [merged] is the day it went into main, if it did. */
data class Pull(val number: Int, val title: String, val branch: String, val open: Boolean, val merged: java.time.LocalDate?,
                /** The moment it was merged, for Commessa, where a job can land, come back and land again in a day. */
                val mergedAt: Long = 0L)

/** What a repo shows since an idea was decided: its pull requests, its branches, and main's commits (first lines). */
data class Work(val pulls: List<Pull>, val branches: List<String>, val commits: List<String>,
                /** The same commits, each with when it reached the repo (Commessa). */
                val log: List<Pair<String, Long>> = emptyList())

enum class Progress { WAITING, BUILDING, BUILT }

/** How far a decided idea has got, and the plain reason why. */
data class Standing(val progress: Progress, val why: String)

/** How the basket sheet orders its ideas (10 Dec 2026). */
enum class BasketSort(val label: String) { LAST_LOOK("Last look"), IN_BASKET("Time in basket") }

/**
 * How long an idea has gone without a look (9 Dec 2026), shown with the rack's own lamps. Not a deadline:
 * a lamp asks for a look, and "Keep for now" is as good an answer as a decision.
 */
enum class Age(val words: String) {
    FRESH("Looked at this week"),
    DUE("A week or more without a look"),
    OVERDUE("Two weeks or more without a look: ready for a decision?"),
    UNKNOWN("No date on its line"),
}

object Stages {
    /**
     * @param newestBranch the branch of the newest build when it is a pre-release, else null
     * @param newestNumber the newest build's number
     * @param mainNumber the newest build on main, or null if main has none yet
     * @param pulls open pull requests as "#12 branch-name"; empty when unknown (no token)
     * @param checksLeft lines still to see on the Fold, or null when the repo keeps no FOLD_CHECKS.md
     */
    fun place(newestBranch: String?, newestNumber: Long?, mainNumber: Long?, pulls: List<String>, checksLeft: Int?): Placed {
        if (newestBranch != null || mainNumber == null) {
            val why = buildString {
                if (newestBranch != null) append("Build ${newestNumber ?: "?"} on branch $newestBranch, not on main")
                else append("No build on main yet")
                if (pulls.isNotEmpty()) append(" · open: " + pulls.joinToString(", "))
            }
            return Placed(Stage.BUILDING, why)
        }
        if (pulls.isNotEmpty()) return Placed(Stage.BUILDING, "Open: " + pulls.joinToString(", "))
        if (checksLeft != null && checksLeft > 0)
            return Placed(Stage.POLISH, "Build $mainNumber on main · $checksLeft still to see on the Fold")
        return Placed(Stage.SHIPPED, "Build $mainNumber on main" + if (checksLeft == null) "" else " · every check seen")
    }

    /**
     * The ideas in BASKET.md: every "- **Name**: what it is" line under a "## In the basket" heading
     * (or anywhere, if the file has no such heading).
     */
    fun basket(text: String): List<Idea> = basketLines(text).map { it.second }

    /** Each idea with the index of its line in [text], so one line can be changed or taken out. */
    private fun basketLines(text: String): List<Pair<Int, Idea>> {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim().startsWith("## ") && it.contains("basket", ignoreCase = true) }
        val end = if (start < 0) lines.size else (start + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("## ") } ?: lines.size
        val from = if (start < 0) 0 else start + 1
        return (from until end).mapNotNull { i ->
            ITEM.find(lines[i])?.let { m ->
                val meta = m.groupValues[2]
                i to Idea(m.groupValues[1].trim(), m.groupValues[3].trim(), date(meta, "added") ?: date(meta, ""), date(meta, "reviewed"), home(meta))
            }
        }
    }

    /** "- **Name** (added 2026-11-23; reviewed 2026-12-09): what it is". The bracket is optional. */
    private val ITEM = Regex("""^\s*[-*]\s+\*\*(.+?)\*\*\s*(?:\(([^)]*)\))?\s*[:—–-]?\s*(.*)$""")

    private fun date(meta: String, word: String): java.time.LocalDate? {
        val m = Regex((if (word.isEmpty()) "^\\s*" else "$word\\s+") + "(\\d{4}-\\d{2}-\\d{2})").find(meta) ?: return null
        return runCatching { java.time.LocalDate.parse(m.groupValues[1]) }.getOrNull()
    }

    /** "for Indagine" names the app an idea would join; "new app" one that would be its own. */
    private fun home(meta: String): String? {
        val parts = meta.split(';').map { it.trim() }
        if (parts.any { it.equals(Idea.NEW_APP, ignoreCase = true) }) return Idea.NEW_APP
        return parts.firstOrNull { it.startsWith("for ", ignoreCase = true) }?.substring(4)?.trim()?.ifBlank { null }
    }

    /** One idea's line, as BASKET.md writes it. */
    fun line(i: Idea): String {
        val meta = listOfNotNull(i.added?.let { "added $it" }, i.reviewed?.let { "reviewed $it" },
            i.home?.let { if (it == Idea.NEW_APP) it else "for $it" }).joinToString("; ")
        return "- **${i.name}**" + (if (meta.isEmpty()) "" else " ($meta)") + ": " + i.line
    }

    /** The basket's cap (8 Dec 2026): at 13, one idea has to leave before another goes in. */
    const val CAP = 13

    /** Days since the idea was last looked at, or null without a date. */
    fun days(i: Idea, today: java.time.LocalDate): Long? = i.lastLook?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    /** Its lamp: green under a week since a look, amber from a week, rosso from two. */
    fun age(i: Idea, today: java.time.LocalDate): Age = when (val d = days(i, today)) {
        null -> Age.UNKNOWN
        in 0 until 7 -> Age.FRESH
        in 7 until 14 -> Age.DUE
        else -> Age.OVERDUE
    }

    /** The basket in the order to look at it: longest without a look first, undated last. */
    fun byAge(ideas: List<Idea>): List<Idea> = ideas.sortedWith(compareBy(nullsLast()) { it.lastLook })

    /** Days since the idea went into the basket, or null without a date. */
    fun inBasket(i: Idea, today: java.time.LocalDate): Long? = i.added?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    /** The basket in either order: by last look, or longest in the basket first (undated last either way). */
    fun sorted(ideas: List<Idea>, by: BasketSort): List<Idea> = when (by) {
        BasketSort.LAST_LOOK -> byAge(ideas)
        BasketSort.IN_BASKET -> ideas.sortedWith(compareBy<Idea, java.time.LocalDate?>(nullsLast()) { it.added }.thenBy(nullsLast()) { it.lastLook })
    }

    /** The heading an idea is grouped under: the app it would join, "New apps", or "Not yet placed". */
    fun group(i: Idea): String = when (i.home) {
        null -> "Not yet placed"
        Idea.NEW_APP -> "New apps"
        else -> i.home
    }

    /**
     * The ideas grouped by the app they would join, in [by] order: the group holding the first idea
     * comes first, and so on, so the order still reads top to bottom.
     */
    fun grouped(ideas: List<Idea>, by: BasketSort): List<Pair<String, List<Idea>>> =
        sorted(ideas, by).groupBy { group(it) }.toList()

    /** BASKET.md without [name]'s line, or null if it isn't there. */
    fun without(text: String, name: String): String? {
        val at = basketLines(text).firstOrNull { it.second.name.equals(name, ignoreCase = true) }?.first ?: return null
        return text.lines().filterIndexed { i, _ -> i != at }.joinToString("\n")
    }

    /**
     * BASKET.md with [name] moved to "## Left the basket", saying how it left (10 Dec 2026), or null if
     * it isn't in the basket. The Bottega sync reads that line: [host] null and [dropped] true archives
     * the card; a [host] app moves it to Building until that app's work is on main; [ownApp] leaves it to
     * the app of the same name. The newest departure goes first in the list.
     */
    fun leave(text: String, name: String, day: java.time.LocalDate, dropped: Boolean, host: String? = null): String? {
        val (at, idea) = basketLines(text).firstOrNull { it.second.name.equals(name, ignoreCase = true) } ?: return null
        val how = when {
            dropped -> "dropped $day"
            host != null -> "into development $day; in $host"
            else -> "into development $day; own app"
        }
        val gone = "- **${idea.name}** ($how): ${idea.line}"
        val lines = text.lines().filterIndexed { i, _ -> i != at }.toMutableList()
        val head = lines.indexOfFirst { it.trim().startsWith("## ") && it.contains("left", ignoreCase = true) }
        if (head < 0) {
            while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.size - 1)
            lines += listOf("", "## Left the basket", "", gone, "")
        } else {
            // Above the first departure already listed, or else after the heading's own words
            val next = (head + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("## ") } ?: lines.size
            val first = (head + 1 until next).firstOrNull { ITEM.containsMatchIn(lines[it]) }
            if (first != null) lines.add(first, gone)
            else {
                var i = next
                while (i > head + 1 && lines[i - 1].isBlank()) i--
                lines.add(i, ""); lines.add(i + 1, gone)
            }
        }
        return lines.joinToString("\n")
    }

    // ---- Ideas sent into development (18 Dec 2026) -------------------------------------------------

    /** Every "(into development …)" line under "## Left the basket", with its index in [text]. */
    private fun decidedLines(text: String): List<Pair<Int, Decided>> {
        val lines = text.lines()
        val head = lines.indexOfFirst { it.trim().startsWith("## ") && it.contains("left", ignoreCase = true) }
        if (head < 0) return emptyList()
        val end = (head + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("## ") } ?: lines.size
        return (head + 1 until end).mapNotNull { i ->
            val m = ITEM.find(lines[i]) ?: return@mapNotNull null
            val meta = m.groupValues[2]
            if (!meta.trim().startsWith("into development", ignoreCase = true)) return@mapNotNull null
            val host = meta.split(';').map { it.trim() }.firstOrNull { it.startsWith("in ", ignoreCase = true) }?.substring(3)?.trim()?.ifBlank { null }
            i to Decided(m.groupValues[1].trim(), m.groupValues[3].trim(), date(meta, "development"), host, date(meta, "built"))
        }
    }

    fun decided(text: String): List<Decided> = decidedLines(text).map { it.second }

    /** One app, however its name is written: "Fold Widgets", "fold-widgets" and "FoldWidgets". */
    fun same(a: String, b: String): Boolean = norm(a) == norm(b)
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Whether [text] (a branch, a title, a commit) names the idea, as whole words: "fino-in-fondo" and
     * "Fino in fondo: …" both name Fino in fondo, but "Albore" doesn't name Albo.
     */
    fun names(text: String, idea: String): Boolean {
        val words = idea.trim().split(Regex("[\\s_-]+")).joinToString("[\\s_-]+") { Regex.escape(it) }
        return Regex("(?<![\\p{L}\\p{N}])$words(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    /** A commit that keeps the basket's own book ("Basket: Faro into development"), or undoes work, builds nothing. */
    private fun counts(commit: String) = !commit.contains("basket", ignoreCase = true) && !commit.trim().startsWith("Revert", ignoreCase = true)

    /**
     * How far an idea built inside [Decided.host] has got: by what that app's repo says about the idea
     * itself, never by whether the app happens to be on main. An open pull request comes first, then work
     * on main, then a branch; with none of them, it is waiting to start.
     */
    fun standing(d: Decided, w: Work): Standing {
        val host = d.host ?: d.name
        if (d.built != null) return Standing(Progress.BUILT, "On $host's main since ${d.built}")
        val pulls = w.pulls.filter { names(it.title, d.name) || names(it.branch, d.name) }
        pulls.firstOrNull { it.open }?.let { return Standing(Progress.BUILDING, "Open in $host: #${it.number} ${it.branch}") }
        pulls.firstOrNull { it.merged != null && (d.day == null || !it.merged.isBefore(d.day)) }
            ?.let { return Standing(Progress.BUILT, "On $host's main: #${it.number} ${it.branch}") }
        if (w.commits.any { counts(it) && names(it, d.name) }) return Standing(Progress.BUILT, "On $host's main")
        w.branches.firstOrNull { it != "main" && names(it, d.name) }?.let { return Standing(Progress.BUILDING, "Started in $host on branch $it") }
        return Standing(Progress.WAITING, "Nothing in $host names it yet")
    }

    /** The same for an idea that is an app of its own: whether its repo exists, and has a build on main. */
    fun standingAlone(d: Decided, hasRepo: Boolean, onMain: Boolean): Standing = when {
        d.built != null || onMain -> Standing(Progress.BUILT, "${d.name} has a build on main")
        hasRepo -> Standing(Progress.BUILDING, "${d.name} has a repo, no build on main yet")
        else -> Standing(Progress.WAITING, "It has no repo yet")
    }

    /** The message that starts the work, ready to paste into Claude: Mechack's own wording, with the idea's line. */
    fun startMessage(d: Decided): String =
        "Start development of the following idea taken from the Holding Basket:\n\n${d.name} (" + (d.host?.let { "for $it" } ?: "its own app") + ")" +
            (if (d.line.isBlank()) "" else ": ${d.line}")

    /** BASKET.md with [name] recorded as built on [day], or null if it isn't there or already is. */
    fun built(text: String, name: String, day: java.time.LocalDate): String? {
        val at = decidedLines(text).firstOrNull { it.second.name.equals(name, ignoreCase = true) && it.second.built == null }?.first ?: return null
        return text.lines().mapIndexed { i, l -> if (i == at) l.replaceFirst(")", "; built $day)") else l }.joinToString("\n")
    }

    /** BASKET.md with [name] marked as looked at and kept on [day], or null if it isn't there. */
    fun kept(text: String, name: String, day: java.time.LocalDate): String? {
        val (at, idea) = basketLines(text).firstOrNull { it.second.name.equals(name, ignoreCase = true) } ?: return null
        return text.lines().mapIndexed { i, l -> if (i == at) line(idea.copy(reviewed = day)) else l }.joinToString("\n")
    }
}
