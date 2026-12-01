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
 *
 * Retired apps have no stage here: they are never shown or named in the app (29 Nov 2026).
 */
enum class Stage(val title: String, val line: String) {
    BASKET("Holding basket", "Undecided: re-review before building"),
    BUILDING("Building", "Being built or reworked"),
    POLISH("Polish", "Built; refining on the Fold"),
    SHIPPED("Shipped", "Merged and living on the Fold"),
}

/** Where one app stands, and the plain reason why. */
data class Placed(val stage: Stage, val why: String)

/** One idea waiting in the holding basket. */
data class Idea(val name: String, val line: String)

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
    fun basket(text: String): List<Idea> {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim().startsWith("## ") && it.contains("basket", ignoreCase = true) }
        val body = if (start < 0) lines else lines.drop(start + 1).takeWhile { !it.trim().startsWith("## ") }
        val item = Regex("""^\s*[-*]\s+\*\*(.+?)\*\*\s*[:—–-]?\s*(.*)$""")
        return body.mapNotNull { l -> item.find(l)?.let { Idea(it.groupValues[1].trim(), it.groupValues[2].trim()) } }
    }
}
