package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Giro's rules, on the eight lists as they stood on main on 19 Dec 2026 (src/test/resources/checks). */
class GiroTest {
    private val apps = listOf("collaudo", "officina", "riserva", "abaco", "dorso", "fold-taskbar", "sveglia", "stemma")
    private val stops = apps.flatMapIndexed { n, r ->
        Checks.parse(javaClass.getResource("/checks/$r.md")!!.readText()).filter { !it.doneInFile }.mapIndexed { i, c -> Stop(r, r, c, Giro.sight(c), n * 1000 + i) }
    }
    private fun stop(start: String) = stops.single { it.check.text.startsWith(start) }
    private fun sight(start: String) = stop(start).sight
    private val fresh = Round(0L)

    @Test fun allOfThemAreOnTheLap() = assertEquals(129, stops.size)

    @Test fun labelsNameTheirShapes() {
        assertEquals(setOf(Shape.COVER_UPRIGHT), sight("Cover upright: the tape").shapes)
        assertEquals(setOf(Shape.COVER_TURNED) + Shape.MAIN, sight("Cover turned, main screen both ways").shapes)
        assertTrue(sight("Cover turned, main screen both ways").each)
        assertEquals(setOf(Shape.MAIN_TURNED), sight("Riserva on the main screen turned").shapes)
        assertEquals(setOf(Shape.HALF_FOLDED), sight("Half-folded is recognised").shapes)
        assertEquals(setOf(Shape.COVER_TURNED), sight("The heads-up notification").shapes)
    }

    @Test fun wordsInPassingDoNotNameAShape() {
        assertTrue(sight("After a day, the main and cover rates").shapes.isEmpty())
        assertTrue(sight("Turning or half-folding the phone").shapes.isEmpty())
        assertTrue(sight("Bars: the status bar on the cover").shapes.isEmpty())
        assertTrue(sight("Enough for: the usual day").shapes.isEmpty())
    }

    @Test fun theCreaseAndAHeadingNameTheScreen() {
        assertEquals(Shape.MAIN, sight("Tapping the spine").shapes)
        assertEquals(Shape.MAIN, sight("Full-screen video: sliding on the crease").shapes)
        assertEquals(Shape.COVER, sight("The six jackets").shapes)
        assertFalse(sight("The six jackets").each)
    }

    @Test fun momentsSitApart() {
        assertEquals(Moment.CHARGING, sight("Plug in with Riserva open").moment)
        assertEquals(Moment.NIGHT, sight("After a night on the charger").moment)
        assertEquals(Moment.HEAVY, sight("On a heavy afternoon").moment)
        assertEquals(Moment.DARK, sight("In the dark with a video").moment)
        assertNull(sight("Samsung reports the charge counter").moment)
        assertEquals("4 after a night, 7 on the charger, 3 on a heavy day, 1 in the dark".replace("7", stops.count { it.sight.moment == Moment.CHARGING }.toString()), Giro.waiting(stops, emptySet()))
        assertTrue(stops.none { it.sight.moment != null && it in Giro.open(stops, emptySet()) })
    }

    @Test fun aTagSaysWhatTheWordsDoNot() {
        val c = Checks.parse("## Light\n- [ ] The bezel catches it <!-- giro: main turned, charging -->").single()
        assertEquals("The bezel catches it", c.text)
        assertEquals(Sight(setOf(Shape.MAIN_TURNED), false, Moment.CHARGING), Giro.sight(c))
    }

    @Test fun whatTheMomentIs() {
        assertEquals(setOf(Moment.NIGHT), Moment.at(8, false, 90))
        assertEquals(setOf(Moment.CHARGING), Moment.at(14, true, 30))
        assertEquals(setOf(Moment.HEAVY), Moment.at(14, false, 30))
        assertEquals(setOf(Moment.DARK), Moment.at(22, false, 30))
        assertEquals(emptySet<Moment>(), Moment.at(14, false, 70))
    }

    @Test fun howItIsHeld() {
        assertEquals(Shape.COVER_TURNED, Shape.held(false, true, 0f))
        assertEquals(Shape.HALF_FOLDED, Shape.held(true, true, 90f))
        assertEquals(Shape.MAIN_UPRIGHT, Shape.held(true, false, 180f))
        assertEquals(Shape.MAIN_UPRIGHT, Shape.held(true, false, Float.NaN))
    }

    @Test fun theNewestBuildFirstAndOnlyWhatCanBeSeenThisWay() {
        var round = fresh
        val seen = ArrayList<Stop>()
        repeat(Giro.LAP) {
            val s = Giro.next(stops, round, Shape.COVER_UPRIGHT, emptySet())!!
            assertTrue(s.fits(Shape.COVER_UPRIGHT)); seen += s
            round = round.copy(given = round.given + Given(s.id, s.app, s.check.text, Answer.LATER, Shape.COVER_UPRIGHT))
        }
        assertTrue(round.over)
        assertEquals(seen.map { it.rank }.sorted(), seen.map { it.rank })
        assertEquals(Giro.LAP, seen.map { it.id }.toSet().size)
    }

    @Test fun theMomentComesForward() =
        assertEquals("riserva", Giro.next(stops, fresh, Shape.COVER_UPRIGHT, setOf(Moment.CHARGING))!!.repo)

    @Test fun halfFoldedAsksFirstForWhatOnlyItCanShow() =
        assertTrue(Giro.next(stops, fresh, Shape.HALF_FOLDED, emptySet())!!.check.text.startsWith("Half-folded"))

    @Test fun aLineNamingThreeShapesIsAskedInEach() {
        val s = stop("Cover turned, main screen both ways")
        assertTrue(s.fits(Shape.MAIN_TURNED))
        assertFalse(s.copy(seenIn = setOf(Shape.MAIN_TURNED)).fits(Shape.MAIN_TURNED))
        assertTrue(s.copy(seenIn = setOf(Shape.MAIN_TURNED)).fits(Shape.COVER_TURNED))
    }

    @Test fun theLapTurnsInItsOwnOrder() {
        val few = stops.filter { it.sight.shapes.isNotEmpty() && it.sight.moment == null && Shape.COVER_UPRIGHT !in it.sight.shapes }
        assertNull(Giro.next(few, fresh, Shape.COVER_UPRIGHT, emptySet()))
        assertEquals(Shape.COVER_TURNED, Giro.turnTo(few, fresh, Shape.COVER_UPRIGHT, emptySet())!!.first)
        assertEquals(Shape.HALF_FOLDED, Giro.turnTo(few, fresh, Shape.MAIN_TURNED, emptySet())!!.first)
    }

    @Test fun everyCheckCanBeReached() {
        val all = Moment.values().toSet()
        assertTrue(stops.all { s -> Shape.values().any { Giro.next(listOf(s), fresh, it, all) != null } })
    }

    @Test fun theReportPutsFaultsFirst() {
        val r = Giro.report(fresh.copy(given = listOf(Given("a", "Cielo", "The curve", Answer.SEEN, Shape.COVER_TURNED), Given("b", "Abaco", "The dimple", Answer.WRONG, Shape.COVER_UPRIGHT))),
            listOf(Fault("abaco", "Abaco", "The dimple", "leans away", 14, "Cover upright", 0L)), 127, mapOf("Cielo" to 66L), "19 Dec 14:00")
        assertTrue(r.startsWith("Giro, 19 Dec 14:00: 2 checks on the Fold (Officina)\n\nNot right\n✗ Abaco, build 14, cover upright: The dimple\n  What I saw: leans away\n\nSeen\n✓ Cielo, build 66, cover turned: The curve"))
        assertTrue(r.endsWith("127 still to see\n"))
    }
}
