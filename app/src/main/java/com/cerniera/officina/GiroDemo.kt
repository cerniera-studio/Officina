package com.cerniera.officina

/**
 * A demonstration round for the emulator (`--es giro fresh`, then `--es giro nearly`), where none of the
 * studio's apps are installed. Its ticks and notes live in a drawer of their own (GiroStore.demo).
 */
object GiroDemo {
    private val lists = listOf(
        "Abaco" to """
            ## Calculator
            - [ ] Cover upright: the tape, the sum and every key in view; the keys reachable with a thumb
            - [ ] Cover turned: tape and sum on the left, keys on the right, nothing clipped
            - [ ] Main screen both ways round: the scientific keys appear, and only here
            - [ ] The keypad's dimple: neighbours lean towards a press and settle
            ## Tape
            - [ ] Tap a line uses its answer; hold copies it
            - [ ] Dragging the tape sideways tears it off
        """,
        "Riserva" to """
            ## Rifornimento: on the charger
            - [ ] Plug in with Riserva open: the main figure turns to the hours put back, with "Enough by …" beneath
            ## Andatura: the pace
            - [ ] On a heavy afternoon, an amber line under the figures: "… at this pace · … usually"
            - [ ] On an ordinary day there's no pace line
            ## Widget
            - [ ] Turning the phone shows the picture made for that shape
        """,
        "Dorso" to """
            ## Reading
            - [ ] The weight of the turn, and the recorded page sound, feel like paper
            - [ ] Holding a word near the right margin of a justified line takes that word, not its neighbour
            - [ ] Tapping the spine gives a small tick and goes back to the shelf
            ## Plates (Tavole)
            - [ ] The plate reads softly through the tissue; the tissue turns by hand, lighter and quieter than a page, the plate showing through it as it goes
            - [ ] Turned, the tissue lies on the facing page with the plate's faint mirrored offset
            ## Shapes
            - [ ] Cover upright: the shelf in one column, nothing cut off; the book shows its jacket
            - [ ] Main upright and main turned: the shelf at a comfortable measure; the book open as a spread, the camera hole kept clear
        """)

    fun all(store: GiroStore): List<Stop> = lists.flatMapIndexed { n, (app, md) ->
        Checks.parse(md.trimIndent()).mapIndexed { i, ch -> Stop(app.lowercase(), app, ch, Giro.sight(ch), n * 1000 + i, store.seenIn(Stop.id(app.lowercase(), ch.text))) }
    }.filter { !store.demoTicked(it.id) }

    fun stops(store: GiroStore) = all(store).filter { store.fault(it.id) == null }

    /** Nine answered, with one not right and one put off: the next answer ends the round. */
    fun nearly(store: GiroStore) {
        store.clear()
        val some = stops(store).filter { it.sight.moment == null }.take(Giro.LAP - 1)
        store.keep(Round(System.currentTimeMillis(), some.mapIndexed { i, s ->
            val how = when (i) { 3 -> Answer.WRONG; 6 -> Answer.LATER; else -> Answer.SEEN }
            if (how == Answer.SEEN) store.demoTick(s.id, true)
            if (how == Answer.WRONG) store.keep(Fault(s.repo, s.app, s.check.text, "the neighbours lean away from my finger, not towards it", 41, Shape.COVER_UPRIGHT.words, System.currentTimeMillis()))
            Given(s.id, s.app, s.check.text, how, Shape.COVER_UPRIGHT)
        }))
    }
}
