package com.cerniera.officina

import java.time.Instant
import java.time.LocalDate

/**
 * Commessa (26 Dec 2026), a workshop's job order: every tweak or feature decided on for an app that already
 * exists, from the moment it is noted until it has been seen on the Fold. The list is JOBS.md in this repo;
 * where each job stands is worked out from the app's own repo, as the Workshop's ideas are, never kept by hand.
 */
enum class JobStage(val title: String, val line: String) {
    NOTED("Noted", "Wanted; no work on it has begun"),
    HAND("In hand", "Being worked on, not on main yet"),
    FOLD("On your Fold", "On main, for you to look at"),
}

enum class JobKind(val title: String) { TWEAK("Tweak"), FEATURE("Feature") }

/** A job sent back as not right: when, and the build it was seen in, if it was known. */
data class Back(val at: Long, val build: Long?)

/** One job. [landed]: when it reached main under another name, as Mechack said, or 0. [closed]: "seen 2026-12-28 in build 151" or "dropped …". */
data class Job(val number: Int, val app: String, val kind: JobKind, val words: String, val noted: LocalDate? = null,
               val backs: List<Back> = emptyList(), val landed: Long = 0L, val closed: String? = null) {
    /** 1 for a new job, 2 once it has come back, and so on. */
    val round get() = backs.size + 1
    /** Work on it counts only from here: what landed before it came back is what wasn't right. */
    val since get() = backs.maxOfOrNull { it.at } ?: 0L
    val seen get() = closed?.startsWith("seen") == true
}

/** Where a job stands, the plain reason why, and when it reached main (0 before it has). */
data class JobStanding(val stage: JobStage, val why: String, val landed: Long = 0L)

/** A job as the page shows it: where it stands, the main build that holds it, and the build on the phone. */
data class JobAt(val job: Job, val at: JobStanding, val build: Long? = null, val phone: Long? = null) {
    val stage get() = at.stage
    /** On the phone, so there is something to look at. */
    val ready get() = stage == JobStage.FOLD && build != null && phone != null && phone >= build

    /** Why it stands where it does, down to what the phone has. */
    val why get() = if (stage != JobStage.FOLD) at.why else when {
        build == null -> "On main; its build isn't out yet"
        phone == null -> "In build $build, not on your phone"
        ready -> "In build $build, on your phone: ready to look at"
        else -> "In build $build; your phone has $phone"
    }
}

object Commessa {
    /** What each stage's cards are in: what can be looked at first, what came back first, then the oldest. */
    fun inOrder(jobs: List<JobAt>): List<JobAt> = jobs.sortedWith(compareBy({ !it.ready }, { it.job.backs.isEmpty() }, { it.job.number }))

    /** The page's answer in a few words, and the line beneath it. */
    fun headline(jobs: List<JobAt>): Pair<String, String> {
        val by = jobs.groupingBy { it.stage }.eachCount()
        val ready = jobs.count { it.ready }
        val fold = by[JobStage.FOLD] ?: 0; val hand = by[JobStage.HAND] ?: 0; val noted = by[JobStage.NOTED] ?: 0
        return when {
            ready > 0 -> "$ready to look at" to "Built and on your phone. Open each one, then say Seen or Not right."
            fold > 0 -> "$fold on the way to your Fold" to "On main. Each is ready to look at once its build is on the phone."
            hand > 0 -> "$hand in hand" to "Being worked on now." + if (noted > 0) " $noted more noted." else ""
            noted > 0 -> "$noted noted" to "Nothing has begun. Open Noted for the message that starts the work in Claude."
            else -> "Nothing on the list" to "Add a tweak or a feature the moment you think of it, and it is followed from there to your Fold."
        }
    }

    const val FILE = "JOBS.md"

    /** "- **Job 12** (for Cielo; tweak; noted 2026-12-26): what is wanted" */
    private val ITEM = Regex("""^\s*[-*]\s+\*\*Job (\d+)\*\*\s*\(([^)]*)\)\s*:?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private const val STAMP = """(\d{4}-\d{2}-\d{2}T[\d:]+Z)"""
    private val BACK = Regex("""^back $STAMP(?: from build (\d+))?$""")
    private val LANDED = Regex("""^landed $STAMP$""")

    private fun parse(line: String): Job? {
        val m = ITEM.find(line) ?: return null
        val parts = m.groupValues[2].split(';').map { it.trim() }
        fun after(word: String) = parts.firstOrNull { it.startsWith("$word ", ignoreCase = true) }?.substring(word.length + 1)?.trim()
        return Job(m.groupValues[1].toIntOrNull() ?: return null, after("for") ?: return null,
            if (parts.any { it.equals("feature", true) }) JobKind.FEATURE else JobKind.TWEAK, m.groupValues[3].trim(),
            after("noted")?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() },
            parts.mapNotNull { BACK.find(it) }.mapNotNull { b -> time(b.groupValues[1])?.let { Back(it, b.groupValues[2].toLongOrNull()) } },
            parts.firstNotNullOfOrNull { LANDED.find(it) }?.let { time(it.groupValues[1]) } ?: 0L,
            parts.firstOrNull { it.startsWith("seen ") || it.startsWith("dropped ") })
    }

    private fun time(s: String): Long? = runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
    private fun stamp(t: Long) = Instant.ofEpochSecond(t / 1000).toString()

    /** One job's line, as JOBS.md writes it. */
    fun line(j: Job): String = "- **Job ${j.number}** (" + (listOf("for ${j.app}", j.kind.title.lowercase()) +
        listOfNotNull(j.noted?.let { "noted $it" }) +
        j.backs.map { "back ${stamp(it.at)}" + (it.build?.let { b -> " from build $b" } ?: "") } +
        listOfNotNull(j.landed.takeIf { it > 0 }?.let { "landed ${stamp(it)}" }, j.closed)).joinToString("; ") + "): " + j.words

    /** Every job under the "## [heading]" heading, each with the index of its line. */
    private fun under(text: String, heading: String): List<Pair<Int, Job>> {
        val lines = text.lines()
        val head = lines.indexOfFirst { it.trim().equals("## $heading", ignoreCase = true) }
        if (head < 0) return emptyList()
        val end = (head + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("## ") } ?: lines.size
        return (head + 1 until end).mapNotNull { i -> parse(lines[i])?.let { i to it } }
    }

    fun open(text: String): List<Job> = under(text, "Open").map { it.second }
    fun closed(text: String): List<Job> = under(text, "Closed").map { it.second }

    /** The next number: one past the highest ever used, closed jobs included. */
    fun next(text: String): Int = (text.lines().mapNotNull { parse(it)?.number }.maxOrNull() ?: 0) + 1

    /** What was typed, as one line of the file. */
    fun tidy(words: String): String = words.trim().replace(Regex("\\s+"), " ")

    /** JOBS.md with a new job at the foot of Open, or null when the file has no such heading. */
    fun add(text: String, app: String, kind: JobKind, words: String, today: LocalDate): String? {
        val lines = text.lines().toMutableList()
        val head = lines.indexOfFirst { it.trim().equals("## Open", ignoreCase = true) }
        if (head < 0) return null
        val said = line(Job(next(text), app, kind, tidy(words), today))
        val last = under(text, "Open").lastOrNull()?.first
        if (last != null) lines.add(last + 1, said) else lines.addAll(head + 1, listOf("", said))
        return lines.joinToString("\n")
    }

    /** JOBS.md with open job [number] changed by [edit], or null when it isn't open any more. */
    fun change(text: String, number: Int, edit: (Job) -> Job): String? {
        val (at, job) = under(text, "Open").firstOrNull { it.second.number == number } ?: return null
        return text.lines().toMutableList().also { it[at] = line(edit(job)) }.joinToString("\n")
    }

    /** Not right: back to Noted, with what was wrong. */
    fun sendBack(text: String, number: Int, at: Long, build: Long?, wrong: String): String? = change(text, number) { j ->
        val before = j.words.trimEnd()
        // Whole seconds, as the file keeps them: a landing in this same second is the one being sent back
        j.copy(backs = j.backs + Back(at / 1000 * 1000, build), landed = 0L,
            words = before + (if (before.lastOrNull() in setOf('.', '!', '?')) " " else ". ") + "Not right" + (build?.let { " in build $it" } ?: "") + ": " + tidy(wrong))
    }

    /** Seen, or dropped: the line moves to the top of Closed, with how it left. */
    fun close(text: String, number: Int, how: String): String? {
        val (at, job) = under(text, "Open").firstOrNull { it.second.number == number } ?: return null
        val lines = text.lines().toMutableList().also { it.removeAt(at) }
        val said = line(job.copy(closed = how))
        val rest = lines.joinToString("\n")
        val first = under(rest, "Closed").firstOrNull()?.first
        val head = lines.indexOfFirst { it.trim().equals("## Closed", ignoreCase = true) }
        when {
            first != null -> lines.add(first, said)
            head < 0 -> { while (lines.lastOrNull()?.isBlank() == true) lines.removeAt(lines.size - 1); lines.addAll(listOf("", "## Closed", "", said, "")) }
            else -> {
                var i = (head + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("## ") } ?: lines.size
                while (i > head + 1 && lines[i - 1].isBlank()) i--
                lines.addAll(i, listOf("", said))
            }
        }
        return lines.joinToString("\n")
    }

    // ---- Where a job stands ----------------------------------------------------------------------------

    private val NAMED = Regex("""(?<![\p{L}\p{N}])(jobs?)[\s_#-]*(\d+(?:(?:\s*(?:,|&|\+|\band\b)\s*)+#?\d+)*)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val BRANCH = Regex("""(?<![\p{L}\p{N}])(jobs?)[_-]+(\d+(?:[_-]\d+)*)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val DIGITS = Regex("""\d+""")

    /** Whether a title or a commit names the job: "Job 12: …", "Jobs 12, 14 and 15", "Merge … from cerniera-studio/job-12". */
    fun names(text: String, number: Int): Boolean =
        NAMED.findAll(text).any { m -> DIGITS.findAll(m.groupValues[2]).any { it.value.toInt() == number } } || onBranch(text, number)

    /** Whether a branch names the job: "job-12", its second round "job-12-2", or several at once, "jobs-12-14". */
    fun onBranch(branch: String, number: Int): Boolean = branchOf(branch, number) > 0

    /** The round a branch is for: 1 for "job-12", 2 for "job-12-2", 0 when it isn't this job's. */
    private fun branchOf(branch: String, number: Int): Int = BRANCH.findAll(branch).maxOfOrNull { m ->
        val n = DIGITS.findAll(m.groupValues[2]).map { it.value.toIntOrNull() ?: 0 }.toList()
        when {
            m.groupValues[1].length == 4 -> if (number in n) 1 else 0
            n.first() == number -> n.getOrNull(1)?.coerceAtLeast(1) ?: 1
            else -> 0
        }
    } ?: 0

    /** A line that keeps this list's own book, or undoes work, builds nothing. */
    private fun counts(s: String) = !s.contains("commessa", ignoreCase = true) && !s.trim().startsWith("Revert", ignoreCase = true)

    /**
     * How far a job has got, by what its app's repo says about the job itself. An open pull request comes
     * first, then work on main, then a branch. After Not right only what came later counts, so the fix that
     * wasn't one, and the branch it was made on, don't pass for the next.
     */
    fun standing(j: Job, w: Work): JobStanding {
        val pulls = w.pulls.filter { onBranch(it.branch, j.number) || (counts(it.title) && names(it.title, j.number)) }
        pulls.firstOrNull { it.open }?.let { return JobStanding(JobStage.HAND, "Open in ${j.app}: #${it.number} ${it.branch}") }
        val merged = pulls.filter { it.mergedAt > j.since }.maxByOrNull { it.mergedAt }
        val commit = w.log.filter { (said, at) -> at > j.since && counts(said) && names(said, j.number) }.maxOfOrNull { it.second } ?: 0L
        val landed = maxOf(merged?.mergedAt ?: 0L, commit, j.landed.takeIf { it > j.since } ?: 0L)
        if (landed > 0L) return JobStanding(JobStage.FOLD, "On ${j.app}'s main" + (merged?.let { ": #${it.number} ${it.branch}" } ?: ""), landed)
        w.branches.firstOrNull { b -> b != "main" && pulls.none { it.branch == b } && branchOf(b, j.number) >= j.round }
            ?.let { return JobStanding(JobStage.HAND, "Started in ${j.app} on branch $it") }
        return noted(j)
    }

    /** Before anything has been read, and when nothing names it. */
    fun noted(j: Job) = JobStanding(JobStage.NOTED, if (j.backs.isEmpty()) "Nothing in ${j.app} names it yet" else "Sent back: waiting to be put right")

    /**
     * The first build on main that holds what landed at [landed]. A release carries the time of the commit it
     * was built from, so a build started just before and published just after isn't taken for it. The few
     * seconds' grace are GitHub's: a merge's own commit can be stamped a moment before the merge.
     */
    fun buildWith(releases: List<Release>, landed: Long): Long? =
        releases.filter { !it.prerelease && it.made >= landed - 5_000L }.mapNotNull { it.number }.minOrNull()

    // ---- The messages that start the work ----------------------------------------------------------------

    fun branch(j: Job) = "job-${j.number}" + if (j.round > 1) "-${j.round}" else ""

    /** Ready to paste into Claude: one job, or every noted job of one app as one piece of work. */
    fun message(jobs: List<Job>): String {
        val one = jobs.singleOrNull()
        val app = jobs.first().app
        val list = numbers(jobs)
        return "Start work on the following " + (if (one != null) "job" else "${jobs.size} jobs, as one piece of work,") + " from Commessa, Officina's job list ($FILE), for $app:\n\n" +
            jobs.joinToString("\n\n") { "Job ${it.number} (${it.kind.title.lowercase()}): ${it.words}" } +
            "\n\nName the branch " + (one?.let { branch(it) } ?: ("jobs-" + jobs.joinToString("-") { "${it.number}" })) +
            " and begin the pull request's title \"$list:\", so Officina can follow " + (if (one != null) "it." else "them.")
    }

    /** "Job 12", "Jobs 12 and 14", "Jobs 12, 14 and 15". */
    fun numbers(jobs: List<Job>): String {
        val n = jobs.map { "${it.number}" }
        return if (n.size == 1) "Job ${n[0]}" else "Jobs " + n.dropLast(1).joinToString(", ") + " and " + n.last()
    }
}
