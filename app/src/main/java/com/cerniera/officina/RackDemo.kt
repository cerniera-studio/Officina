package com.cerniera.officina

/**
 * A full rack for the emulator, where no Cerniera app is installed: the studio as it stood on 30 Dec 2026, with
 * one app rosso, two on a branch and one to update, and Telaio trying a Kit update in three of the others. `--es rack preview`, or `quiet` with nothing to say. Kept nowhere.
 */
object RackDemo {
    private data class One(val title: String, val build: Long, val left: Int, val branch: String? = null, val have: Long = build, val rosso: Boolean = false)

    private fun all(quiet: Boolean) = listOf(
        One("Abaco", 64, 0),
        if (quiet) One("Riserva", 91, 5) else One("Riserva", 93, 5, "trasferta", 91),
        if (quiet) One("Fold Widgets", 257, 5) else One("Fold Widgets", 258, 5, "trasferta", 257),
        One("Fold Taskbar", 269, 1), One("Schedario", 32, 1), One("Fold Motion", 189, 0), One("Officina", 106, 3),
        One("Cielo", 150, 2, rosso = !quiet), One("Solco", 141, 10), if (quiet) One("Dorso", 166, 4) else One("Dorso", 166, 4, have = 165),
        One("Nodo", 172, 0), One("Collaudo", 96, 11), One("Sveglia", 115, 16), One("Stemma", 20, 0), One("Nastro", 149, 0))

    private fun repo(title: String) = "esempio-" + title.lowercase().replace(' ', '-')

    fun installed(repo: String, quiet: Boolean): Long? = all(quiet).firstOrNull { repo(it.title) == repo }?.have

    fun benches(quiet: Boolean): List<Bench> {
        val now = System.currentTimeMillis(); val hour = 3600_000L
        return all(quiet).mapIndexed { i, o ->
            val at = now - (i + 1) * 9 * hour
            fun rel(n: Long, branch: String?, t: Long) = Release(-n, "build-$n", "${o.title} build $n", branch != null, branch, t, "",
                Asset("Esempio.apk", "https://example.invalid/Esempio.apk", 1), emptyList(), "")
            val releases = if (o.branch != null) listOf(rel(o.build, o.branch, at), rel(o.have, null, at - 20 * hour)) else listOf(rel(o.build, null, at))
            val main = if (o.branch != null) o.have else o.build
            // Telaio's trial build, newer than anything else: it must not show (31 Dec 2026)
            val trial = if (o.title in setOf("Nodo", "Fold Taskbar", "Schedario")) listOf(rel(o.build + 1, Telaio.PREFIX + "30f0152", now - 300_000L)) else emptyList()
            val run = BuildRun(-main, main, 1, "main", "completed", if (o.rosso) "failure" else "success", at, "https://github.com/${GitHub.ORG}", "2e58850", "346562d")
            val lines = (1..o.left).joinToString("\n", "## A demonstration\n") { "- [ ] Demonstration check $it" }
            Bench(repo(o.title), o.title, null, trial + releases, run, ChecksFile(lines, ""), false,
                streak = if (o.rosso) Streak(at, 1, o.build - 1, open = false) else null,
                fault = if (o.rosso) MainFault("Emulator walk", "Run on emulator", "A demonstration fault", twin = Twin.None) else null)
        }
    }

    /** Every Kit up to date, so Telaio is a single line. */
    fun places(quiet: Boolean): List<Telaio.Place> = all(quiet).map { Telaio.Place(repo(it.title), it.title, Telaio.Stand.OK, "Has the newest Kit") }
}
