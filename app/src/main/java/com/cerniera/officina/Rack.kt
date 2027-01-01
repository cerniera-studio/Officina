package com.cerniera.officina

/**
 * How the rack is laid out (Job 22, 30 Dec 2026). It leads the page, so it must be read at a glance: an app
 * that has something to say keeps its full detail at the top, and the rest take a line each beneath.
 * Plain Kotlin, tested by RackTest.
 */
object Rack {
    /**
     * Nothing to say: its newest build is on main, that same build is on the phone, main's build hasn't
     * failed, the Kit isn't held, and it hasn't closed when it shouldn't have ([closed], Scatola nera). Checks still to see don't count: Giro, beneath, already gathers those.
     */
    fun quiet(newest: Long?, onBranch: Boolean, have: Long?, rosso: Boolean, kitHeld: Boolean, closed: Boolean = false): Boolean =
        newest != null && have == newest && !onBranch && !rosso && !kitHeld && !closed

    /** The newest of [builds] (newest first) that isn't one of Telaio's trials of a Kit update; null when they all are. */
    fun <T> newest(builds: List<T>, branch: (T) -> String?): T? = builds.firstOrNull { branch(it)?.startsWith(Telaio.PREFIX) != true }

    /** Failed builds first, then apps that closed when they shouldn't have, then the others with something to say, then the quiet ones; each keeps its order (newest first). */
    fun <T> order(all: List<T>, rosso: (T) -> Boolean, quiet: (T) -> Boolean, closed: (T) -> Boolean = { false }): List<T> =
        all.sortedBy { if (rosso(it)) 0 else if (closed(it)) 1 else if (!quiet(it)) 2 else 3 }

    /** What is true of every app on a single line, said once above them instead of on each. */
    fun caption(quiet: Int, all: Int): String = when {
        quiet == all && all > 1 -> "Every app is on main, with its newest build on your phone"
        quiet == 1 -> "1 app on main, with its newest build on your phone"
        else -> "$quiet apps on main, with their newest builds on your phone"
    }

    /** "Build 64", "Build 269 · 1 to see". */
    fun line(build: Long, left: Int?): String = "Build $build" + if ((left ?: 0) > 0) " · $left to see" else ""
}
