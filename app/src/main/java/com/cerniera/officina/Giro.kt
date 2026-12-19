package com.cerniera.officina

/**
 * Giro (19 Dec 2026): a lap. Every "still to see on the Fold" line from every app, walked as one round
 * in the order the phone is held: all that can be seen one way round, across all the apps, before it is
 * turned again. This file is the rules, with nothing of Android in it, tested by GiroTest on the
 * studio's real lists; GiroView.kt draws it and GiroStore.kt keeps it.
 */

/** A way of holding the phone. [key] is Collaudo's name for the shape. */
enum class Shape(val key: String, val words: String, val how: String) {
    COVER_UPRIGHT("cover-upright", "Cover upright", "Fold the phone and hold it upright"),
    COVER_TURNED("cover-turned", "Cover turned", "Fold the phone and turn it on its side"),
    MAIN_UPRIGHT("main-upright", "Main screen upright", "Open the phone and hold it upright"),
    MAIN_TURNED("main-turned", "Main screen turned", "Open the phone and turn it on its side"),
    HALF_FOLDED("half-folded", "Half-folded", "Open the phone halfway");

    companion object {
        val COVER = setOf(COVER_UPRIGHT, COVER_TURNED)
        val MAIN = setOf(MAIN_UPRIGHT, MAIN_TURNED)
        fun of(key: String) = values().firstOrNull { it.key == key }

        /** [angle] is the hinge's, or NaN where there is none. 35 to 145 degrees is half-folded, as in Collaudo. */
        fun held(unfolded: Boolean, turned: Boolean, angle: Float): Shape = when {
            unfolded && angle in 35f..145f -> HALF_FOLDED
            unfolded -> if (turned) MAIN_TURNED else MAIN_UPRIGHT
            else -> if (turned) COVER_TURNED else COVER_UPRIGHT
        }
    }
}

/** A check that can only be seen at a certain time. It sits apart until Officina is opened in that moment. */
enum class Moment(val words: String, val now: String) {
    NIGHT("after a night", "This morning"),
    CHARGING("on the charger", "While it charges"),
    HEAVY("on a heavy day", "On a heavy day"),
    DARK("in the dark", "Now it's dark");

    companion object {
        /**
         * The moments it is now. A heavy day is judged by the battery: 40% or less, off the charger,
         * between noon and nine in the evening.
         */
        fun at(hour: Int, plugged: Boolean, level: Int): Set<Moment> = buildSet {
            if (hour in 5..11) add(NIGHT)
            if (plugged) add(CHARGING)
            if (!plugged && level in 1..40 && hour in 12..20) add(HEAVY)
            if (hour >= 19 || hour < 6) add(DARK)
        }
    }
}

/**
 * How a check can be seen. [shapes] is empty when any way round will do. [each]: the line names its
 * shapes ("Cover turned and main screen: …"), so it is seen only once it has been seen in all of them.
 */
data class Sight(val shapes: Set<Shape>, val each: Boolean, val moment: Moment?)

/** One open line on the lap. [rank] is its place: newest build first, then the list's own order. */
data class Stop(val repo: String, val app: String, val check: Check, val sight: Sight, val rank: Int,
                /** The shapes it has already been seen in, for a line that names more than one. */
                val seenIn: Set<Shape> = emptySet()) {
    val id get() = id(repo, check.text)
    /** The shapes still to see it in; empty when any will do. */
    val left get() = if (sight.each) sight.shapes - seenIn else sight.shapes
    fun fits(s: Shape) = sight.shapes.isEmpty() || s in left

    companion object { fun id(repo: String, text: String) = "$repo|${text.hashCode()}" }
}

enum class Answer { SEEN, WRONG, LATER }

/** What was not right, in Mechack's words, with the build and the shape it was seen in. */
data class Fault(val repo: String, val app: String, val text: String, val words: String, val build: Long, val shape: String, val at: Long, val shared: Boolean = false)

/** One answer given in a round, kept for the report. */
data class Given(val id: String, val app: String, val text: String, val answer: Answer, val shape: Shape)

/** A round under way: its answers so far, and the check on the glass. */
data class Round(val started: Long, val given: List<Given> = emptyList(), val current: String? = null,
                 /** The shape the check was opened to be seen in: it then holds still until it is answered. */
                 val opened: Shape? = null, val ended: Boolean = false) {
    val full get() = given.size >= Giro.LAP
    val over get() = ended || full
}

object Giro {
    /** Ten is a round. */
    const val LAP = 10

    // ---- Reading a line -----------------------------------------------------------------------------

    /** Names a shape outright: "on the cover", "main screen", "turned cover", "half-folded". */
    private val NAMES = Regex("\\b(cover (screen|upright|turned)|(upright|turned) cover|(on|from) the cover|main (screen|upright|turned)|half[- ]folded)")
    /** Things only the open screen has. */
    private val OPEN_ONLY = Regex("\\bcrease\\b|\\bspine\\b|split screen|pop-up window")
    private val SIDEWAYS = Regex("\\b(turned on its side|on its side)\\b|, turned$")

    fun sight(ch: Check): Sight {
        val moment = moment(ch)
        tagged(ch)?.let { (shapes, m) -> return Sight(shapes, false, m ?: moment) }
        // The label before the colon, where there is one, says where to look; the rest says what for
        val whole = ch.text.lowercase()
        val label = whole.substringBefore(':')
        val colon = ':' in whole
        Collaudo.shapesNamed(ch.section, ch.text)?.let { return Sight(shapes(it), true, moment) }
        if (OPEN_ONLY.containsMatchIn(whole) && !NAMES.containsMatchIn(label)) {
            return Sight(if (SIDEWAYS.containsMatchIn(label)) setOf(Shape.MAIN_TURNED) else Shape.MAIN, false, moment)
        }
        if (NAMES.containsMatchIn(label)) {
            Collaudo.shapesNamed("Shapes", label)?.let { return Sight(shapes(it), colon, moment) }
        }
        if (SIDEWAYS.containsMatchIn(label)) return Sight(setOf(Shape.COVER_TURNED, Shape.MAIN_TURNED), false, moment)
        // A heading can name the screen for every line under it ("## Cover screen")
        if (NAMES.containsMatchIn(ch.section.lowercase()))
            Collaudo.shapesNamed("Shapes", ch.section)?.let { return Sight(shapes(it), false, moment) }
        return Sight(emptySet(), false, moment)
    }

    private fun shapes(keys: Set<String>) = keys.mapNotNull { Shape.of(it) }.toSet()

    private fun moment(ch: Check): Moment? {
        val t = ch.text.lowercase()
        val s = ch.section.lowercase()
        return when {
            Regex("after a night|overnight|\\bmorning\\b|next day").containsMatchIn(t) -> Moment.NIGHT
            Regex("heavy (day|afternoon)").containsMatchIn(t) -> Moment.HEAVY
            Regex("on the charger|\\bplug(ged|ging)?\\b|\\bunplug|while charging|full charges?").containsMatchIn(t) || "on the charger" in s -> Moment.CHARGING
            Regex("in the dark\\b").containsMatchIn(t) -> Moment.DARK
            else -> null
        }
    }

    /**
     * A line may say outright how it is seen, where its words don't:
     * `- [ ] The bezel catches the light <!-- giro: main turned, charging -->`. GitHub doesn't show it.
     */
    private fun tagged(ch: Check): Pair<Set<Shape>, Moment?>? {
        val words = ch.tag?.lowercase()?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
        val out = LinkedHashSet<Shape>()
        var moment: Moment? = null
        words.forEach { w ->
            when (w) {
                "cover" -> out += Shape.COVER
                "main" -> out += Shape.MAIN
                "turned" -> { out += Shape.COVER_TURNED; out += Shape.MAIN_TURNED }
                "night" -> moment = Moment.NIGHT
                "charging" -> moment = Moment.CHARGING
                "heavy day" -> moment = Moment.HEAVY
                "dark" -> moment = Moment.DARK
                else -> Shape.of(w.replace(' ', '-'))?.let { out += it }
            }
        }
        return out to moment
    }

    // ---- The order ----------------------------------------------------------------------------------

    /**
     * The next check for the phone as it is held: a moment that is now comes first, then what can only
     * be seen half-folded while it is half-folded, then the newest build. Null when nothing more can be
     * seen this way round.
     */
    fun next(stops: List<Stop>, round: Round, shape: Shape, now: Set<Moment>): Stop? {
        val done = put(round)
        return open(stops, now).filter { it.id !in done && it.fits(shape) }
            .minWithOrNull(compareBy({ it.sight.moment == null }, { shape != Shape.HALF_FOLDED || it.sight.shapes.isEmpty() }, { it.rank }))
    }

    /** What can be seen today: no moment needed, or the moment is now. */
    fun open(stops: List<Stop>, now: Set<Moment>) = stops.filter { it.sight.moment == null || it.sight.moment in now }

    /**
     * The shape to turn to once nothing more can be seen this way, with how many wait there. The lap's own
     * order: cover upright, cover turned, main upright, main turned, half-folded, and round again.
     */
    fun turnTo(stops: List<Stop>, round: Round, shape: Shape, now: Set<Moment>): Pair<Shape, Int>? {
        val done = put(round)
        val left = open(stops, now).filter { it.id !in done }
        val all = Shape.values()
        return (1 until all.size).map { all[(shape.ordinal + it) % all.size] }.map { s -> s to left.count { it.fits(s) } }.firstOrNull { it.second > 0 }
    }

    /**
     * Put aside for this round: Not right and Later. A line seen in one of its shapes isn't here, because
     * it still has the others to be seen in; seen in all of them it is ticked, and no longer a stop.
     */
    private fun put(round: Round) = round.given.filter { it.answer != Answer.SEEN }.map { it.id }.toSet()

    /** Checks waiting for a moment that isn't now: "7 on the charger, 3 after a night". */
    fun waiting(stops: List<Stop>, now: Set<Moment>): String? = stops.mapNotNull { it.sight.moment }.filter { it !in now }
        .groupingBy { it }.eachCount().toSortedMap().entries.joinToString(", ") { "${it.value} ${it.key.words}" }.ifBlank { null }

    // ---- The report ---------------------------------------------------------------------------------

    /** One report of the round, in plain words, to paste into Claude. Faults first: they are what needs doing. */
    fun report(round: Round, faults: List<Fault>, left: Int, builds: Map<String, Long>, day: String): String = buildString {
        append("Giro, $day: ${round.given.size} ${if (round.given.size == 1) "check" else "checks"} on the Fold (Officina)\n")
        if (faults.isNotEmpty()) {
            append("\nNot right\n")
            faults.groupBy { it.app }.forEach { (app, list) ->
                list.forEach { f ->
                    append("✗ $app, build ${f.build}, ${f.shape.lowercase()}: ${f.text}\n")
                    append("  What I saw: ${f.words}\n")
                }
            }
        }
        val seen = round.given.filter { it.answer == Answer.SEEN }
        if (seen.isNotEmpty()) {
            append("\nSeen\n")
            seen.forEach { g -> append("✓ ${g.app}${builds[g.app]?.let { ", build $it" } ?: ""}, ${g.shape.words.lowercase()}: ${g.text}\n") }
        }
        val later = round.given.filter { it.answer == Answer.LATER }
        if (later.isNotEmpty()) {
            append("\nPut off\n")
            later.forEach { g -> append("· ${g.app}: ${g.text}\n") }
        }
        append("\n$left still to see\n")
    }
}
