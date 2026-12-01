package com.cerniera.officina

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Workshop's rules. tools/test_bottega.py checks the board sync against the same cases. */
class StagesTest {
    @Test fun branchBuildIsBuilding() {
        val p = Stages.place("claude-md", 46, 45, emptyList(), 0)
        assertEquals(Stage.BUILDING, p.stage)
        assertEquals("Build 46 on branch claude-md, not on main", p.why)
    }

    @Test fun noMainBuildIsBuilding() = assertEquals(Stage.BUILDING, Stages.place(null, 3, null, emptyList(), null).stage)

    @Test fun openPullIsBuilding() {
        val p = Stages.place(null, 75, 75, listOf("#8 tape"), 0)
        assertEquals(Stage.BUILDING, p.stage)
        assertEquals("Open: #8 tape", p.why)
    }

    @Test fun checksLeftIsPolish() {
        val p = Stages.place(null, 38, 38, emptyList(), 13)
        assertEquals(Stage.POLISH, p.stage)
        assertEquals("Build 38 on main · 13 still to see on the Fold", p.why)
    }

    @Test fun nothingLeftIsShipped() {
        assertEquals(Stage.SHIPPED, Stages.place(null, 153, 153, emptyList(), 0).stage)
        assertEquals("Build 153 on main", Stages.place(null, 153, 153, emptyList(), null).why)
    }

    @Test fun basketLines() {
        val text = "# Holding basket\n\n- **Not this**: above the heading\n\n## In the basket\n\n- **Faro**: a lamp\n- **Stemma** icons\n* **Vaglio** — a sieve\n\n## Left\n- **Coda**: gone\n"
        assertEquals(listOf(Idea("Faro", "a lamp"), Idea("Stemma", "icons"), Idea("Vaglio", "a sieve")), Stages.basket(text))
    }
}
