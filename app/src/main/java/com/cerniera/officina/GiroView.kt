package com.cerniera.officina

import android.app.Activity
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.cerniera.kit.Card
import com.cerniera.kit.Fit
import com.cerniera.kit.Hinge
import com.cerniera.kit.Kit
import com.cerniera.kit.Row
import com.cerniera.kit.Sheet
import com.cerniera.kit.field
import com.cerniera.kit.primary
import com.cerniera.kit.px
import com.cerniera.kit.text
import kotlin.math.abs

/** What Giro asks of Officina. */
interface GiroHost {
    val store: GiroStore
    /** Every line still to see, in every app on this phone, newest build first. */
    fun stops(): List<Stop>
    /** Lines in apps that aren't on this phone, which can't be seen from here. */
    fun absent(): Int
    /** Lines said to be not right in the build on the phone: they wait for a newer one. */
    fun reported(): Int
    /** The build on the phone, and the newest there is when that is higher. */
    fun builds(repo: String): Pair<Long, Long?>
    fun moments(): Set<Moment>
    fun tick(stop: Stop, on: Boolean)
    fun open(stop: Stop)
    /** Ticks on the phone not yet in the repos, or null when there is no token to save them with. */
    fun unsaved(): Int?
    fun saveTicks()
    fun share(report: String)
    fun copy(report: String)
    fun sheet(s: Sheet?)
    fun leave()
}

/**
 * Giro's one screen (19 Dec 2026), composed for however the phone is held. Upright cover: the check fills
 * the glass, the answers at its foot. Turned cover: the check left, the answers right. Main screen: the
 * check on one side of the crease, the lap so far on the other; turned, above and below it, which is also
 * how it stands half-folded.
 *
 * Membrane: turn the phone and the round turns with it, to what can be seen that way. Concentrato: while
 * the hinge or the screen is moving only the app's name is left, and the check settles in once it is still.
 * Giulietta: words are asked for only after Not right.
 */
class GiroView(private val a: Activity, private val host: GiroHost) : Hinge.Listener {
    private val store = host.store
    private val hinge = Hinge(a, this)
    val root = FrameLayout(a).apply {
        setBackgroundColor(Kit.GROUND)
        setOnApplyWindowInsetsListener { v, i ->
            val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsets.CONSUMED
        }
    }
    private var stops = emptyList<Stop>()
    private var now = emptySet<Moment>()
    private var shape = Shape.COVER_UPRIGHT
    private var rested = Float.NaN
    private var moving = false
    /** All that steps back while the phone moves: everything but the app's name. */
    private val recede = ArrayList<View>()
    private val parts = LinkedHashMap<String, View?>()

    fun start() { hinge.start(); settle(entering = true) }
    fun stop() { hinge.stop(); root.removeCallbacks(still); root.removeCallbacks(still2) }

    // ---- The phone in the hand ------------------------------------------------------------------------

    private fun left() = stops.size + host.absent() + host.reported()

    private fun held() = Shape.held(Hinge.unfolded(a), (a.display?.rotation ?: 0) % 2 == 1, hinge.angle)

    override fun onAngle(angle: Float) {
        // The sensor speaks in coarse steps; a hand's tremor is not a fold
        if (rested.isNaN()) { rested = angle; if (held() != shape) settle(); return }
        if (abs(angle - rested) < 6f) return
        rested = angle
        if (!moving) { moving = true; recede.forEach { it.animate().alpha(0f).setDuration(120).start() } }
        root.removeCallbacks(still); root.postDelayed(still, STILL_MS)
    }

    private val still = Runnable { moving = false; settle(fade = true) }

    /** Reads how the phone is held, finds the check for it, and draws. */
    private fun settle(entering: Boolean = false, answered: Boolean = false, fade: Boolean = answered) {
        if (a.isDestroyed) return
        shape = held(); now = host.moments(); stops = host.stops()
        val round = store.round() ?: Round(System.currentTimeMillis()).also { store.keep(it) }
        val cur = stops.firstOrNull { it.id == round.current }
        // A check opened to be looked at holds still until it is answered, however the phone is turned meanwhile
        val stop = if (round.over) null else cur?.takeIf { round.opened != null || (it.fits(shape) && (it.sight.moment == null || it.sight.moment in now)) }
            ?: Giro.next(stops, round, shape, now)
        val r = if (round.over) round else round.copy(current = stop?.id, opened = if (stop?.id == round.current) round.opened else null)
        if (r != round) store.keep(r)
        draw(r, stop, entering, answered, fade)
    }

    // ---- Answering ------------------------------------------------------------------------------------

    private fun answer(stop: Stop, how: Answer, words: String? = null) {
        val round = store.round() ?: return
        val at = asked(stop, round)
        val given = round.given + Given(stop.id, stop.app, stop.check.text, how, at)
        when (how) {
            Answer.SEEN -> {
                val seen = stop.seenIn + at
                // A line that names its shapes is seen once it has been seen in every one
                if (stop.sight.each && !seen.containsAll(stop.sight.shapes)) store.setSeenIn(stop.id, seen) else host.tick(stop, true)
                store.forget(stop.id)
            }
            Answer.WRONG -> store.keep(Fault(stop.repo, stop.app, stop.check.text, words.orEmpty(), host.builds(stop.repo).first, at.words, System.currentTimeMillis()))
            Answer.LATER -> {}
        }
        root.performHapticFeedback(if (how == Answer.SEEN) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CLOCK_TICK)
        store.keep(round.copy(given = given, current = null, opened = null))
        settle(answered = true)
    }

    /** The last answer taken back, with its tick or its note. */
    private fun undo() {
        val round = store.round() ?: return
        val last = round.given.lastOrNull() ?: return
        when (last.answer) {
            Answer.SEEN -> {
                val repo = last.id.substringBefore('|')
                val check = Check("", last.text, false)
                val before = store.seenIn(last.id)
                host.tick(Stop(repo, last.app, check, Giro.sight(check), 0), false)
                store.setSeenIn(last.id, before - last.shape)
            }
            Answer.WRONG -> store.forget(last.id)
            Answer.LATER -> {}
        }
        store.keep(round.copy(given = round.given.dropLast(1), current = last.id, opened = null, ended = false))
        settle()
    }

    /** The shape a check is being seen in: the one it was opened for, else the one in the hand. */
    private fun asked(stop: Stop, round: Round): Shape = round.opened ?: if (stop.fits(shape)) shape else stop.left.firstOrNull() ?: shape

    private fun open(stop: Stop) {
        val round = store.round() ?: return
        store.keep(round.copy(current = stop.id, opened = asked(stop, round)))
        host.open(stop)
    }

    /** Not right: a few words, kept with the app, its build and the shape. */
    private fun notRight(stop: Stop) {
        val f = a.field("What was wrong?", store.fault(stop.id)?.words.orEmpty()).apply {
            setHorizontallyScrolling(false); maxLines = 5; imeOptions = EditorInfo.IME_ACTION_DONE
        }
        fun save(s: Sheet) {
            val w = f.text.toString().trim()
            if (w.isEmpty()) { f.hint = "A few words first"; f.setHintTextColor(Kit.WARN); f.requestFocus(); return }
            a.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
            s.dismiss(); answer(stop, Answer.WRONG, w)
        }
        val s = Sheet.show(a, "Not right", onClose = { host.sheet(null) }, action = "Keep" to { s -> save(s) }) { s ->
            s.body.addView(f)
            s.body.addView(a.text("${stop.app}: ${stop.check.text}", 13.5f, Kit.MUTED).apply { setPadding(a.px(4), a.px(12), a.px(4), 0) })
            f.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { save(s); true } else false }
        }
        host.sheet(s)
        f.postDelayed({
            f.requestFocus(); f.setSelection(f.text.length)
            a.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0)
        }, Kit.GLIDE + 40)
    }

    // ---- Drawing --------------------------------------------------------------------------------------

    private fun <T : View> T.steps(): T { recede += this; return this }
    private fun column() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun fill(w: Int = -1, h: Int = -2, weight: Float = 0f, top: Int = 0) = LinearLayout.LayoutParams(w, h, weight).apply { topMargin = a.px(top) }

    private fun draw(round: Round, stop: Stop?, entering: Boolean, answered: Boolean, fade: Boolean) {
        root.removeAllViews(); recede.clear(); parts.clear()
        val view = if (stop != null) check(round, stop, answered) else if (round.over) finish(round, answered) else pause(round, answered)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        recordLayout(a, pages(), root, parts, "giro.json")
        if (entering) { recede.forEach { it.alpha = 0f }; moving = true; root.removeCallbacks(still2); root.postDelayed(still2, STILL_MS) }
        else if (fade) recede.forEach { it.alpha = 0f; it.animate().alpha(1f).setDuration(Kit.SETTLE).setInterpolator(Kit.ease).start() }
    }

    /** The end of the entrance: nothing is read again, only the rest comes in round the name. */
    private val still2 = Runnable { moving = false; recede.forEach { it.animate().alpha(1f).setDuration(Kit.GLIDE).setInterpolator(Kit.ease).start() } }

    /**
     * What the composition depends on: the shape, which way the crease runs, the page sizes, the light. A
     * taskbar sliding in only takes a little height, and the check gives way to it where it stands; started
     * again for each such change, the entrance never finished (the emulator's launcher, 19 Dec 2026).
     */
    private fun cut() = listOf(Hinge.unfolded(a), a.display?.rotation, short(), pages(), Kit.dark, a.resources.displayMetrics.densityDpi)
    private val mine = cut()
    fun stands() = mine == cut()

    private fun short() = Fit.shortAndWide(a)
    private fun pages() = Fit.twoPanes(a) && !short()
    /** Which way the crease runs: down the screen when it is upright, across it when it is turned. */
    private fun across() = (a.display?.rotation ?: 0) % 2 == 1

    /** Two pages, one each side of the crease, with nothing lying on it. */
    private fun spread(first: View, second: View): View = LinearLayout(a).apply {
        val across = across()
        orientation = if (across) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        val lp = { if (across) LinearLayout.LayoutParams(-1, 0, 1f) else LinearLayout.LayoutParams(0, -1, 1f) }
        if (across) { first.setPadding(a.px(40), a.px(18), a.px(40), a.px(18)); second.setPadding(a.px(40), a.px(18), a.px(40), a.px(18)) }
        else { first.setPadding(a.px(32), a.px(24), a.px(26), a.px(24)); second.setPadding(a.px(26), a.px(24), a.px(32), a.px(24)) }
        addView(first, lp()); addView(second, lp())
    }

    /** "GIRO", Undo and Close; on the cover the rail of lamps stands beneath it. */
    private fun head(round: Round): View = row().apply {
        addView(a.text("GIRO", 11.5f, Kit.CHAMPAGNE, 500).apply { letterSpacing = 0.2f }, LinearLayout.LayoutParams(0, -2, 1f))
        if (round.given.isNotEmpty()) addView(quiet("Undo") { undo() })
        addView(quiet("Close") { host.leave() })
    }.steps()

    private fun quiet(label: String, tap: () -> Unit) = a.text(label, 14f, Kit.MUTED, 500).apply {
        gravity = Gravity.CENTER; minWidth = a.px(56); minHeight = a.px(48); setPadding(a.px(12), 0, a.px(12), 0)
        isClickable = true; setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); tap() }
    }

    private fun dial(round: Round, ring: Boolean, live: Boolean, fresh: Boolean) = GiroDial(a, ring).apply { set(round.given, live, fresh) }.steps()

    private fun check(round: Round, stop: Stop, fresh: Boolean): View = when {
        short() -> row().apply {
            gravity = Gravity.TOP
            setPadding(a.px(24), a.px(8), a.px(24), a.px(12))
            addView(column().apply {
                addView(dial(round, false, true, fresh), fill(top = 6))
                addView(words(round, stop), fill(-1, 0, 1f, top = 10))
            }, LinearLayout.LayoutParams(0, -1, 1.5f).apply { marginEnd = a.px(28) })
            addView(column().apply {
                addView(head(round)); addView(View(a), fill(-1, 0, 1f)); addView(answers(stop, stacked = true))
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        pages() && across() -> spread(
            column().apply { addView(head(round)); addView(words(round, stop), fill(-1, 0, 1f)) },
            row().apply {
                addView(FrameLayout(a).apply { addView(dial(round, true, true, fresh), FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)) }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = a.px(32) })
                addView(column().apply { gravity = Gravity.CENTER_VERTICAL; addView(tally(round), fill()); addView(answers(stop, stacked = true), fill(top = 14)) }, LinearLayout.LayoutParams(0, -1, 1f))
            })
        pages() -> spread(
            column().apply { addView(words(round, stop), fill(-1, 0, 1f)); addView(answers(stop, stacked = false)) },
            column().apply {
                addView(head(round))
                addView(FrameLayout(a).apply { addView(dial(round, true, true, fresh), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, fill(-1, 0, 1f))
                addView(tally(round).apply { gravity = Gravity.CENTER })
            })
        else -> column().apply {
            setPadding(a.px(24), a.px(6), a.px(24), a.px(18))
            addView(head(round)); addView(dial(round, false, true, fresh), fill(top = 2))
            addView(words(round, stop), fill(-1, 0, 1f, top = 14)); addView(answers(stop, stacked = false), fill(top = 12))
        }
    }

    /** The app's name and the line to check, with how to hold the phone for it and the build it is on. */
    private fun words(round: Round, stop: Stop): View {
        val at = asked(stop, round)
        val body = column().apply { gravity = Gravity.CENTER_VERTICAL }
        body.addView(row().apply {
            addView(ShapeGlyph(a, at, Kit.CHAMPAGNE), LinearLayout.LayoutParams(a.px(30), a.px(30)).apply { marginEnd = a.px(10) })
            addView(a.text(listOfNotNull(stop.sight.moment?.now, if (stop.sight.shapes.isEmpty()) "Any way you hold it" else at.words).joinToString(" · "), 14f, Kit.CHAMPAGNE, 500))
        }.steps())
        body.addView(a.text(stop.app, if (short()) 34f else 46f, Kit.INK, displayFace = true).also { parts["giro-name"] = it }, fill(top = 12))
        if (stop.check.section.isNotBlank()) body.addView(a.text(stop.check.section, 14f, Kit.MUTED).steps(), fill(top = 6))
        body.addView(a.text(stop.check.text, if (short()) 18f else 22f, Kit.INK, 400).steps().also { parts["giro-line"] = it }, fill(top = 14))
        val (have, newer) = host.builds(stop.repo)
        val others = if (stop.sight.each) stop.left - at else emptySet()
        val fault = store.fault(stop.id)
        body.addView(a.text(listOfNotNull(
            "Build $have on the phone",
            if (others.isNotEmpty()) "Then also " + others.joinToString(", ") { it.words.lowercase() } else null,
        ).joinToString("\n"), 13.5f, Kit.MUTED).steps(), fill(top = 14))
        if (newer != null) body.addView(a.text("Build $newer is out: install it from the rack first", 13.5f, Kit.WARN).steps(), fill(top = 4))
        if (fault != null) body.addView(a.text("Not right in build ${fault.build}: ${fault.words}", 13.5f, Kit.WARN).steps(), fill(top = 4))
        // A long line scrolls within its own space; the answers never move
        return ScrollView(a).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; addView(body, FrameLayout.LayoutParams(-1, -2)) }
    }

    private fun answers(stop: Stop, stacked: Boolean): View {
        val seen = a.primary("Seen") { answer(stop, Answer.SEEN) }
        val wrong = a.primary("Not right", filled = false) { notRight(stop) }
        val later = a.primary("Later", filled = false) { answer(stop, Answer.LATER) }
        val open = a.primary("Open ${stop.app}", filled = false) { open(stop) }.apply { setTextColor(Kit.CHAMPAGNE) }
        listOf(seen, wrong, later, open).forEach { it.maxLines = 1; it.minHeight = a.px(52); it.setPadding(a.px(8), a.px(10), a.px(8), a.px(10)); it.steps() }
        parts["giro-seen"] = seen; parts["giro-wrong"] = wrong; parts["giro-later"] = later; parts["giro-open"] = open
        return column().apply {
            addView(open)
            if (stacked) {
                addView(seen, fill(top = 10))
                addView(row().apply { addView(wrong, LinearLayout.LayoutParams(0, -2, 1.25f).apply { marginEnd = a.px(10) }); addView(later, LinearLayout.LayoutParams(0, -2, 1f)) }, fill(top = 10))
            } else addView(row().apply {
                addView(later, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = a.px(8) })
                addView(wrong, LinearLayout.LayoutParams(0, -2, 1.2f).apply { marginEnd = a.px(8) })
                addView(seen, LinearLayout.LayoutParams(0, -2, 1.2f))
            }, fill(top = 10))
        }
    }

    /** "7 seen · 1 not right", and what is left. */
    private fun tally(round: Round): TextView {
        val g = round.given
        val mine = listOfNotNull(count(g, Answer.SEEN, "seen"), count(g, Answer.WRONG, "not right"), count(g, Answer.LATER, "put off")).joinToString(" · ")
        return a.text(listOfNotNull(mine.ifBlank { null }, "${left()} still to see").joinToString("\n"), 14f, Kit.MUTED).steps()
    }

    private fun count(g: List<Given>, how: Answer, word: String) = g.count { it.answer == how }.takeIf { it > 0 }?.let { "$it $word" }

    // ---- Nothing more this way round, and the end of the round -------------------------------------------

    private fun pause(round: Round, fresh: Boolean): View {
        val turn = Giro.turnTo(stops, round, shape, now)
        val waiting = Giro.waiting(stops, now)
        val lead = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            if (turn != null) {
                addView(ShapeGlyph(a, turn.first, Kit.CHAMPAGNE).steps(), LinearLayout.LayoutParams(a.px(72), a.px(72)))
                addView(a.text(turn.first.words, if (short()) 34f else 38f, Kit.INK, displayFace = true), fill(top = 14))
                addView(a.text("${turn.first.how}. ${turn.second} to see that way; nothing more this way.", 16f, Kit.INK).steps(), fill(top = 10))
            } else {
                addView(a.text(if (left() == 0) "Every check seen" else "Nothing more just now", if (short()) 34f else 38f, Kit.INK, displayFace = true))
                addView(a.text(listOfNotNull(
                    if (round.given.any { it.answer != Answer.SEEN }) "What you put aside comes back in the next round." else null,
                    waiting?.let { "Waiting for their moment: $it." },
                    host.absent().takeIf { it > 0 }?.let { "$it are for apps not on this phone." },
                    host.reported().takeIf { it > 0 }?.let { "$it not right, until a newer build is here." },
                ).joinToString("\n"), 16f, Kit.INK).steps(), fill(top = 10))
            }
        }
        val end = a.primary(if (round.given.isEmpty()) "Back to Officina" else "End the round here", filled = turn == null) {
            if (round.given.isEmpty()) host.leave() else { store.keep(round.copy(ended = true, current = null, opened = null)); settle(answered = true) }
        }.steps()
        return around(round, lead, column().apply { addView(end) }, fresh)
    }

    /** The lap done: what came of it, and the one report. */
    private fun finish(round: Round, fresh: Boolean): View {
        val faults = store.faults().filter { !it.shared || it.at >= round.started }
        val left = left()
        val report = Giro.report(round, faults, left, round.given.map { it.app to it.id.substringBefore('|') }.toSet().associate { (app, repo) -> app to host.builds(repo).first },
            java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(java.util.Date()))
        val sent = { faults.forEach { store.keep(it.copy(shared = true)) } }
        val lead = column().apply {
            addView(a.text(if (round.full) "The lap is done" else "Round ended", if (short()) 34f else 38f, Kit.INK, displayFace = true))
            val g = round.given
            addView(a.text(listOfNotNull(count(g, Answer.SEEN, "seen"), count(g, Answer.WRONG, "not right"), count(g, Answer.LATER, "put off")).joinToString(" · "), 16f, Kit.INK, 500).steps(), fill(top = 10))
            addView(a.text(listOfNotNull("$left still to see.", Giro.waiting(stops, now)?.let { "Waiting for their moment: $it." }).joinToString(" "), 14f, Kit.MUTED).steps(), fill(top = 6))
            if (faults.isNotEmpty()) addView(Card(a).apply { faults.forEach { f -> row(Row(a, "${f.app}, build ${f.build}", "${f.text}\n${f.shape}: ${f.words}")) } }.steps(), fill(top = 16))
        }
        val acts = column().apply {
            lateinit var copy: TextView
            copy = a.primary("Copy the report") { host.copy(report); sent(); copy.text = "Copied: paste it into Claude" }.steps()
            parts["giro-copy"] = copy
            addView(copy)
            addView(row().apply {
                val share = a.primary("Share", filled = false) { host.share(report); sent() }.steps()
                addView(share, LinearLayout.LayoutParams(0, -2, 1f))
                host.unsaved()?.takeIf { it > 0 }?.let { n ->
                    addView(a.primary("Save $n to GitHub", filled = false) { host.saveTicks() }.apply { maxLines = 1; setPadding(a.px(6), paddingTop, a.px(6), paddingBottom) }.steps(),
                        LinearLayout.LayoutParams(0, -2, 1.5f).apply { marginStart = a.px(10) })
                }
            }, fill(top = 10))
            if (Giro.open(stops, now).isNotEmpty()) addView(a.primary("Another ten", filled = false) { store.keep(Round(System.currentTimeMillis())); settle(answered = true) }.steps(), fill(top = 10))
        }
        return around(round, lead, acts, fresh)
    }

    /** The frame the pause and the finish share: words that scroll, the lap, and what can be done. */
    private fun around(round: Round, lead: View, acts: View, fresh: Boolean): View {
        val words = ScrollView(a).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; addView(lead, FrameLayout.LayoutParams(-1, -2)) }
        val ring = { FrameLayout(a).apply { addView(dial(round, true, false, fresh), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) } }
        return when {
            short() -> row().apply {
                gravity = Gravity.TOP; setPadding(a.px(24), a.px(8), a.px(24), a.px(12))
                addView(column().apply { addView(dial(round, false, false, fresh), fill(top = 6)); addView(words, fill(-1, 0, 1f, top = 10)) }, LinearLayout.LayoutParams(0, -1, 1.5f).apply { marginEnd = a.px(28) })
                addView(column().apply { addView(head(round)); addView(View(a), fill(-1, 0, 1f)); addView(acts) }, LinearLayout.LayoutParams(0, -1, 1f))
            }
            pages() && across() -> spread(column().apply { addView(head(round)); addView(words, fill(-1, 0, 1f)) },
                row().apply { addView(ring(), LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = a.px(32) }); addView(acts, LinearLayout.LayoutParams(0, -2, 1f)) })
            pages() -> spread(column().apply { addView(words, fill(-1, 0, 1f)); addView(acts, fill(top = 12)) }, column().apply { addView(head(round)); addView(ring(), fill(-1, 0, 1f)) })
            else -> column().apply {
                setPadding(a.px(24), a.px(6), a.px(24), a.px(18))
                addView(head(round)); addView(dial(round, false, false, fresh), fill(top = 2)); addView(words, fill(-1, 0, 1f, top = 20)); addView(acts, fill(top = 12))
            }
        }
    }

    companion object {
        /** How long the phone must be still before the check settles in. */
        const val STILL_MS = 380L
    }
}
