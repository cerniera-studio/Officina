package com.cerniera.officina

import com.cerniera.kit.ScatolaRules.Closing
import com.cerniera.kit.ScatolaRules.Kind
import com.cerniera.officina.Scatola.Box
import com.cerniera.officina.Scatola.Mark
import com.cerniera.officina.Scatola.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScatolaTest {
    private val leeds = ZoneId.of("Europe/London")
    private fun t(d: Int, h: Int, m: Int = 0, month: Int = 1, y: Int = 2027) = ZonedDateTime.of(y, month, d, h, m, 0, 0, leeds).toInstant().toEpochMilli()
    private val now = t(10, 9)
    private fun c(at: Long, kind: Kind = Kind.FREEZE, build: Long? = 117, trace: String = "") = Closing(kind, at, 1, build, "main upright", "p", "Input dispatching timed out", trace)
    private fun box(vararg l: Closing) = Box(State.READ, l.toList())

    @Test fun itStandsUntilPutAwayOrAWeekOld() {
        val one = c(t(9, 23, 14)); val old = c(t(1, 12))
        assertEquals(one, Scatola.standing(box(one, old), Mark(), now))
        assertNull("put away", Scatola.standing(box(one, old), Mark(away = one.at), now))
        assertEquals("it happened again", one, Scatola.standing(box(one, old), Mark(away = old.at), now))
        assertNull("old news, as on the day the black boxes arrive", Scatola.standing(box(old), Mark(), now))
        assertEquals("brought back", old, Scatola.standing(box(old), Mark(back = old.at), now))
        assertEquals("brought back after being put away", one, Scatola.standing(box(one), Mark(away = one.at, back = one.at), now))
        assertNull(Scatola.standing(box(), Mark(), now))
        assertNull(Scatola.standing(Box(State.NONE), Mark(), now))
        assertNull(Scatola.standing(null, Mark(), now))
    }

    @Test fun theRackSaysWhatAndWhen() {
        assertEquals("Froze yesterday at 23:14: tap for why", Scatola.line(c(t(9, 23, 14)), now, leeds))
        assertEquals("Crashed today at 08:05: tap for why", Scatola.line(c(t(10, 8, 5), Kind.CRASH), now, leeds))
        assertEquals("Closed on a native fault 4 Jan at 00:30: tap for why", Scatola.line(c(t(4, 0, 30), Kind.FAULT), now, leeds))
        assertEquals("Yesterday at 23:14, main screen upright", Scatola.where(c(t(9, 23, 14)), now, leeds))
    }

    @Test fun theBuildIsHeldAgainstThePhones() {
        assertEquals("Build 117, still on the phone", Scatola.build(c(now), 117))
        assertEquals("Build 117. The phone has build 118 now", Scatola.build(c(now), 118))
        assertEquals("Not known: it was before the black box", Scatola.build(c(now, build = null), 118))
    }

    @Test fun whatCameBeforeIsCounted() {
        val a = c(t(9, 23)); val b = c(t(8, 12)); val other = c(t(6, 12), Kind.CRASH)
        assertNull(Scatola.before(listOf(a), now, leeds))
        assertEquals("Once before, since 8 Jan: the same way", Scatola.before(listOf(a, b), now, leeds))
        assertEquals("Twice before, since 6 Jan: 1 the same way", Scatola.before(listOf(a, b, other), now, leeds))
        assertEquals("Once before, since 6 Jan: for other reasons", Scatola.before(listOf(a, other), now, leeds))
    }

    @Test fun theBenchsOneLine() {
        assertEquals("Froze 28 Dec at 10:00, build 117" to true, Scatola.quietly(box(c(t(28, 10, month = 12, y = 2026))), 118, now, leeds))
        assertEquals("Nothing recorded: it hasn't closed when it shouldn't have" to false, Scatola.quietly(box(), 118, now, leeds))
        assertEquals("Not in build 118 yet" to false, Scatola.quietly(Box(State.NONE), 118, now, leeds))
        assertFalse(Scatola.quietly(Box(State.SILENT), 118, now, leeds).second)
    }

    @Test fun theMessageHasAllClaudeNeeds() {
        val m = Scatola.message("Sveglia", "cerniera-studio/sveglia", listOf(c(t(9, 23, 14), trace = "\"main\" prio=5\n  at com.cerniera.sveglia.RingService.go(RingService.kt:89)")), 118, "samsung SM-F, Android 16", now, leeds)
        assertTrue(m, m.startsWith("Sveglia froze on my phone (Scatola nera, in Officina). Please find the cause and fix it.\n"))
        listOf("Repo: cerniera-studio/sveglia", "When: Sat 9 Jan 2027, 23:14", "Build: Build 117. The phone has build 118 now".removePrefix("Build: "), "Screen: main screen upright",
            "What: Didn't answer a touch in time, at RingService.kt:89", "check first whether a later one already fixed it", "The trace:\n\"main\" prio=5").forEach { assertTrue("$it\n\n$m", it in m) }
        assertTrue("says so when there is none", Scatola.message("X", "a/b", listOf(c(now)), 117, "p", now, leeds).endsWith("Android kept no trace of this one."))
        assertFalse("the phone's own build needs no such check", "check first" in Scatola.message("X", "a/b", listOf(c(now)), 117, "p", now, leeds))
    }
}
