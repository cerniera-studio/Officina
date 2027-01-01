package com.cerniera.officina

import com.cerniera.kit.ScatolaRules
import com.cerniera.kit.ScatolaRules.Closing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Scatola nera (1 Jan 2027), *the black box*. Every app records how it last closed when it shouldn't have (the Kit's
 * ScatolaNera); this is Officina's side: when one is worth a place on the rack, and how it is said. What counts as a
 * closing, and why it happened, are the Kit's rules. Plain Kotlin, tested by ScatolaTest; Boxes reads the phone.
 */
object Scatola {
    enum class State { /** The build on the phone has no black box yet. */ NONE, READ, /** It has one, and didn't answer. */ SILENT }
    /** One app's black box as last read, newest closing first. */
    data class Box(val state: State, val closings: List<Closing> = emptyList())
    /** His say on an app's closings: everything up to [away] is put away, and [back] is one he asked to see again. */
    data class Mark(val away: Long = 0L, val back: Long = 0L)

    /** Older than this it is no longer news for the rack; the bench still has it. */
    const val NEWS_MS = 7 * 24 * 3600_000L

    /** The closing that stands on the rack and heads the bench, if any. */
    fun standing(b: Box?, m: Mark, now: Long): Closing? = b?.closings?.firstOrNull()
        ?.takeIf { it.at == m.back || (it.at > m.away && now - it.at < NEWS_MS) }

    private fun f(p: String) = DateTimeFormatter.ofPattern(p, Locale.UK)

    /** "today at 23:14", "yesterday at 23:14", "28 Dec at 23:14". */
    fun time(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(at).atZone(zone); val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (t.toLocalDate()) { today -> "today"; today.minusDays(1) -> "yesterday"; else -> t.format(f("d MMM")) } + " at " + t.format(f("HH:mm"))
    }

    private fun did(k: ScatolaRules.Kind) = when (k) {
        ScatolaRules.Kind.CRASH -> "Crashed"
        ScatolaRules.Kind.FREEZE -> "Froze"
        ScatolaRules.Kind.FAULT -> "Closed on a native fault"
        ScatolaRules.Kind.START -> "Couldn't start"
        ScatolaRules.Kind.HEAVY -> "Was closed for using too much"
        ScatolaRules.Kind.MEMORY -> "Ran out of memory"
    }

    /** The rack's line. */
    fun line(c: Closing, now: Long, zone: ZoneId = ZoneId.systemDefault()): String = (if (c.kind == ScatolaRules.Kind.FAULT) c.kind.title else did(c.kind)) + " ${time(c.at, now, zone)}: tap for why"

    /** Under the title on the bench: when, and how the phone was held. */
    fun where(c: Closing, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        time(c.at, now, zone).replaceFirstChar { it.uppercase() } + (c.screen?.let { ", ${held(it)}" } ?: "")

    private fun held(s: String) = s.split(' ').let { if (it.size == 2) "${it[0]} screen ${it[1]}" else s }

    /** Which build closed, against the one on the phone now. */
    fun build(c: Closing, have: Long?): String = when {
        c.build == null -> "Not known: it was before the black box"
        have == null || have == c.build -> "Build ${c.build}, still on the phone"
        have > c.build!! -> "Build ${c.build}. The phone has build $have now"
        else -> "Build ${c.build}, newer than the phone's $have"
    }

    /** The closings before this one, or null when there are none. */
    fun before(all: List<Closing>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val one = all.firstOrNull() ?: return null
        val rest = all.drop(1).ifEmpty { return null }
        val same = rest.count { it.kind == one.kind && ScatolaRules.why(it) == ScatolaRules.why(one) }
        val times = when (rest.size) { 1 -> "Once"; 2 -> "Twice"; else -> "${rest.size} times" }
        return "$times before, since ${time(rest.last().at, now, zone).substringBefore(" at")}: " +
            when (same) { rest.size -> "the same way"; 0 -> "for other reasons"; else -> "$same the same way" }
    }

    /** What the bench says while no closing stands at its head; the second says whether there is one to bring back. */
    fun quietly(b: Box, have: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, Boolean> {
        val one = b.closings.firstOrNull()
        return when {
            one != null -> "${did(one.kind)} ${time(one.at, now, zone)}" + (one.build?.let { ", build $it" } ?: "") to true
            b.state == State.NONE -> "Not in " + (have?.let { "build $it" } ?: "this build") + " yet" to false
            b.state == State.SILENT -> "The app didn't answer when it was asked" to false
            else -> "Nothing recorded: it hasn't closed when it shouldn't have" to false
        }
    }

    /** The closing as one message to paste into Claude. */
    fun message(title: String, slug: String, all: List<Closing>, have: Long?, phone: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        val c = all.first()
        append("$title ${did(c.kind).replaceFirstChar { it.lowercase() }} on my phone (Scatola nera, in Officina). Please find the cause and fix it.\n")
        append("\nRepo: $slug")
        append("\nWhen: ").append(Instant.ofEpochMilli(c.at).atZone(zone).format(f("EEE d MMM yyyy, HH:mm")))
        append("\n").append(if (c.build == null) "Build: not known, it was before the black box" else build(c, have))
        c.screen?.let { append("\nScreen: ").append(held(it)) }
        append("\nPhone: ").append(phone)
        append("\nWhat: ").append(ScatolaRules.why(c))
        if (c.words.isNotBlank()) append("\nRecorded as: ").append(c.words)
        before(all, now, zone)?.let { append("\nBefore that: ").append(it) }
        if (c.build != null && have != null && have > c.build!!) append("\n\nThat isn't the build on the phone now, so check first whether a later one already fixed it.")
        append("\n\n").append(if (c.trace.isBlank()) "Android kept no trace of this one." else "The trace:\n${c.trace}")
    }
}
