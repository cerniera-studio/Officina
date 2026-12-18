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

    private fun day(s: String): java.time.LocalDate = java.time.LocalDate.parse(s)

    @Test fun basketDates() {
        val text = "## In the basket\n- **Faro** (added 2026-11-23): a lamp\n- **Albo** (added 2026-12-04; reviewed 2026-12-09): the register\n- **Vaglio**: a sieve\n"
        assertEquals(listOf(
            Idea("Faro", "a lamp", day("2026-11-23")),
            Idea("Albo", "the register", day("2026-12-04"), day("2026-12-09")),
            Idea("Vaglio", "a sieve")), Stages.basket(text))
    }

    @Test fun ageLamps() {
        val today = day("2026-12-09")
        assertEquals(Age.FRESH, Stages.age(Idea("A", "", day("2026-12-03")), today))
        assertEquals(Age.DUE, Stages.age(Idea("A", "", day("2026-12-02")), today))
        assertEquals(Age.DUE, Stages.age(Idea("A", "", day("2026-11-26")), today))
        assertEquals(Age.OVERDUE, Stages.age(Idea("A", "", day("2026-11-25")), today))
        // Keeping it counts as a look
        assertEquals(Age.FRESH, Stages.age(Idea("A", "", day("2026-11-01"), day("2026-12-08")), today))
        assertEquals(Age.UNKNOWN, Stages.age(Idea("A", ""), today))
    }

    @Test fun oldestLookFirst() {
        val ideas = listOf(Idea("New", "", day("2026-12-07")), Idea("Undated", ""), Idea("Old", "", day("2026-11-23")), Idea("Kept", "", day("2026-11-20"), day("2026-12-08")))
        assertEquals(listOf("Old", "New", "Kept", "Undated"), Stages.byAge(ideas).map { it.name })
    }

    @Test fun removeAndKeep() {
        val text = "# Holding basket\n\n## In the basket\n\n- **Faro** (added 2026-11-23): a lamp\n- **Albo** (added 2026-12-04): the register\n"
        assertEquals("# Holding basket\n\n## In the basket\n\n- **Albo** (added 2026-12-04): the register\n", Stages.without(text, "faro"))
        assertEquals(null, Stages.without(text, "Coda"))
        assertEquals("# Holding basket\n\n## In the basket\n\n- **Faro** (added 2026-11-23; reviewed 2026-12-09): a lamp\n- **Albo** (added 2026-12-04): the register\n",
            Stages.kept(text, "Faro", day("2026-12-09")))
    }

    @Test fun leaveSaysHow() {
        val text = "# Holding basket\n\n## In the basket\n\n- **Faro** (added 2026-11-23): a lamp\n- **Albo** (added 2026-12-04): the register\n"
        val d = day("2026-12-10")
        assertEquals("# Holding basket\n\n## In the basket\n\n- **Albo** (added 2026-12-04): the register\n\n## Left the basket\n\n- **Faro** (dropped 2026-12-10): a lamp\n",
            Stages.leave(text, "faro", d, dropped = true))
        assertEquals(null, Stages.leave(text, "Coda", d, dropped = true))
        // A second departure goes above the first; the basket itself is untouched otherwise
        val once = Stages.leave(text, "Faro", d, dropped = false, host = "Cielo")!!
        val twice = Stages.leave(once, "Albo", d, dropped = false)!!
        assertEquals("# Holding basket\n\n## In the basket\n\n\n## Left the basket\n\n- **Albo** (into development 2026-12-10; own app): the register\n- **Faro** (into development 2026-12-10; in Cielo): a lamp\n", twice)
        assertEquals(emptyList<Idea>(), Stages.basket(twice))
        // Under a heading with words of its own
        val withWords = "## In the basket\n- **Faro**: a lamp\n\n## Left the basket\n\nHow each idea left.\n"
        assertEquals("## In the basket\n\n## Left the basket\n\nHow each idea left.\n\n- **Faro** (dropped 2026-12-10): a lamp\n", Stages.leave(withWords, "Faro", d, dropped = true))
    }

    @Test fun homesAndGroups() {
        val text = "## In the basket\n- **Faro** (added 2026-11-23; reviewed 2026-12-09; new app): a lamp\n- **Albo** (added 2026-12-04; for Indagine): the register\n" +
            "- **Reperto** (added 2026-12-06; for Indagine): evidence\n- **Cucitura** (added 2026-11-23; reviewed 2026-12-09; for Fold Taskbar): the seam\n- **Bare**: no bracket\n"
        val ideas = Stages.basket(text)
        assertEquals(listOf(Idea.NEW_APP, "Indagine", "Indagine", "Fold Taskbar", null), ideas.map { it.home })
        // By last look: Albo (4 Dec) and Reperto (6 Dec) before the two kept on 9 Dec
        assertEquals(listOf("Indagine" to listOf("Albo", "Reperto"), "New apps" to listOf("Faro"), "Fold Taskbar" to listOf("Cucitura"), "Not yet placed" to listOf("Bare")),
            Stages.grouped(ideas, BasketSort.LAST_LOOK).map { (g, l) -> g to l.map { it.name } })
        // By time in the basket: Faro and Cucitura went in first
        assertEquals(listOf("Faro", "Cucitura", "Albo", "Reperto", "Bare"), Stages.sorted(ideas, BasketSort.IN_BASKET).map { it.name })
        assertEquals(17L, Stages.inBasket(ideas[0], day("2026-12-10")))
        // Keeping keeps the home
        assertEquals(true, Stages.kept(text, "Albo", day("2026-12-10"))!!.contains("- **Albo** (added 2026-12-04; reviewed 2026-12-10; for Indagine): the register"))
    }

    @Test fun namesAnIdea() {
        listOf("fino-in-fondo", "claude/fino-in-fondo-x1", "Fino in fondo: every list", "Merge pull request #7 from cerniera-studio/fino-in-fondo")
            .forEach { assertEquals(it, true, Stages.names(it, "Fino in fondo")) }
        assertEquals(true, Stages.names("basket_albo", "Albo"))
        assertEquals(false, Stages.names("Albore: first light", "Albo"))
    }

    @Test fun decidedIdeas() {
        val text = "## In the basket\n- **Faro** (added 2026-11-23): a lamp\n\n## Left the basket\n\nHow each left.\n\n" +
            "- **Rifornimento** (into development 2026-12-17; in Riserva): on the charger\n- **Albo** (into development 2026-12-10; in Indagine; built 2026-12-11): the register (FCA)\n" +
            "- **Stemma** (into development 2026-12-10; own app): icons\n- **Vaglio** (dropped 2026-12-09): a sieve\n"
        assertEquals(listOf(Decided("Rifornimento", "on the charger", day("2026-12-17"), "Riserva"),
            Decided("Albo", "the register (FCA)", day("2026-12-10"), "Indagine", day("2026-12-11")),
            Decided("Stemma", "icons", day("2026-12-10"), null)), Stages.decided(text))
        val done = Stages.built(text, "rifornimento", day("2026-12-19"))!!
        assertEquals(true, done.contains("- **Rifornimento** (into development 2026-12-17; in Riserva; built 2026-12-19): on the charger"))
        assertEquals(null, Stages.built(done, "Rifornimento", day("2026-12-20")))
        assertEquals(null, Stages.built(text, "Vaglio", day("2026-12-20")))
        assertEquals("Start development of the following idea taken from the Holding Basket:\n\nRifornimento (for Riserva): on the charger", Stages.startMessage(Stages.decided(text)[0]))
    }

    @Test fun standings() {
        val d = Decided("Rifornimento", "", day("2026-12-17"), "Riserva")
        fun at(pulls: List<Pull> = emptyList(), branches: List<String> = listOf("main"), commits: List<String> = emptyList()) = Stages.standing(d, Work(pulls, branches, commits)).progress
        // The host being on main, with work of its own, says nothing about the idea
        assertEquals(Progress.WAITING, at(listOf(Pull(10, "Andatura", "andatura", false, day("2026-12-10"))), commits = listOf("Kit up to 389596b")))
        assertEquals(Progress.BUILDING, at(branches = listOf("main", "rifornimento")))
        assertEquals(Progress.BUILDING, at(listOf(Pull(12, "Rifornimento: hours put back", "charge", true, null)), commits = listOf("Rifornimento: first part")))
        assertEquals(Progress.BUILT, at(listOf(Pull(12, "On the charger", "rifornimento", false, day("2026-12-19")))))
        assertEquals(Progress.WAITING, at(listOf(Pull(12, "On the charger", "rifornimento", false, null))))
        assertEquals(Progress.BUILT, at(branches = listOf("main", "rifornimento"), commits = listOf("Rifornimento: hours put back")))
        assertEquals(Progress.WAITING, at(commits = listOf("Basket: Rifornimento into development in Riserva (Officina)", "Revert \"Rifornimento\"")))
        val alone = Decided("Faro", "", null, null)
        assertEquals(listOf(Progress.WAITING, Progress.BUILDING, Progress.BUILT),
            listOf(Stages.standingAlone(alone, false, false), Stages.standingAlone(alone, true, false), Stages.standingAlone(alone, true, true)).map { it.progress })
        assertEquals(true, Stages.same("Fold Widgets", "fold-widgets"))
    }
}
