package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RackTest {
    @Test fun onlyAnAppWithNothingToSayIsQuiet() {
        assertTrue(Rack.quiet(64, false, 64, rosso = false, kitHeld = false))
        assertFalse("not on the phone", Rack.quiet(64, false, null, false, false))
        assertFalse("an update to install", Rack.quiet(64, false, 63, false, false))
        assertFalse("the phone holds a later build than main", Rack.quiet(64, false, 65, false, false))
        assertFalse("still on a branch, even installed", Rack.quiet(93, true, 93, false, false))
        assertFalse("main failed", Rack.quiet(64, false, 64, true, false))
        assertFalse("its Kit update is held", Rack.quiet(64, false, 64, false, true))
        assertFalse("it closed when it shouldn't have", Rack.quiet(64, false, 64, false, false, closed = true))
        assertFalse("a build with no number", Rack.quiet(null, false, null, false, false))
    }

    @Test fun failedFirstThenWhatAsksThenTheRestEachNewestFirst() {
        val all = listOf("Abaco", "Riserva", "Fold Widgets", "Cielo", "Solco")
        assertEquals(listOf("Cielo", "Riserva", "Fold Widgets", "Abaco", "Solco"),
            Rack.order(all, { it == "Cielo" }, { it == "Abaco" || it == "Solco" }))
    }

    @Test fun whatClosedWhenItShouldNotHaveFollowsAFailedBuild() {
        val all = listOf("Abaco", "Riserva", "Nodo", "Cielo")
        assertEquals(listOf("Cielo", "Nodo", "Riserva", "Abaco"), Rack.order(all, { it == "Cielo" }, { it == "Abaco" }, { it == "Nodo" }))
    }

    @Test fun telaiosTrialsAreNotNews() {
        val b = { x: Pair<Int, String?> -> x.second }
        assertEquals(172, Rack.newest(listOf(175 to "telaio-kit-30f0152", 172 to null), b)?.first)
        assertEquals("a branch of anyone's work still shows", 93, Rack.newest(listOf(94 to "telaio-kit-30f0152", 93 to "trasferta", 91 to null), b)?.first)
        assertEquals(null, Rack.newest(listOf(175 to "telaio-kit-30f0152"), b))
    }

    @Test fun words() {
        assertEquals("Build 64", Rack.line(64, 0))
        assertEquals("Build 64", Rack.line(64, null))
        assertEquals("Build 269 · 1 to see", Rack.line(269, 1))
        assertEquals("Every app is on main, with its newest build on your phone", Rack.caption(15, 15))
        assertEquals("13 apps on main, with their newest builds on your phone", Rack.caption(13, 15))
        assertEquals("1 app on main, with its newest build on your phone", Rack.caption(1, 15))
    }

    @Test fun telaioFoldsOnlyWhenNothingIsGoingOn() {
        fun p(s: Telaio.Stand) = Telaio.Place("x", "X", s, "")
        val ok = p(Telaio.Stand.OK)
        assertTrue(Telaio.settled(listOf(ok, p(Telaio.Stand.OFF)), false, null))
        assertTrue("not read yet: no unlit lamps flashed up", Telaio.settled(listOf(p(Telaio.Stand.UNREAD)), false, null))
        listOf(Telaio.Stand.MOVING, Telaio.Stand.WAITING, Telaio.Stand.STUCK).forEach { assertFalse(it.name, Telaio.settled(listOf(ok, p(it)), false, null)) }
        assertFalse("paused", Telaio.settled(listOf(ok), true, null))
        assertFalse("a problem", Telaio.settled(listOf(ok), false, "The secret isn't set"))
    }
}
