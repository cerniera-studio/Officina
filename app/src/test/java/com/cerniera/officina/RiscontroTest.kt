package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Walks with findings set aside: cleared, but never called plainly clean. */
class RiscontroTest {
    private val w = Walked("app", 61, 1, listOf("cover-upright", "cover-turned", "main-upright"), listOf("cover-upright"), 1, mapOf("cover-turned" to 2), "4 gone, 1 new, since build 60")

    @Test fun aLineIsClearedPlainlyOrWithHowManyWereSetAside() {
        assertEquals(0, Collaudo.clears(setOf("cover-upright"), w))
        assertEquals(2, Collaudo.clears(setOf("cover-upright", "cover-turned"), w))
        assertNull(Collaudo.clears(setOf("cover-upright", "main-upright"), w))
        assertNull(Collaudo.clears(setOf("half-folded"), w))
    }

    @Test fun theBenchSaysEachApart() {
        assertEquals("1 of 3 shapes clean; clean but for what was set aside: cover turned (2); to look at: main upright\n4 gone, 1 new, since build 60", Collaudo.words(w))
        // A Collaudo from before Riscontro sends neither
        assertEquals("1 of 1 shapes clean", Collaudo.words(Walked("app", 60, 1, listOf("cover-upright"), listOf("cover-upright"), 0)))
    }
}
