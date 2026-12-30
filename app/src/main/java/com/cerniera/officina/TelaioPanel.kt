package com.cerniera.officina

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import com.cerniera.kit.Kit
import com.cerniera.kit.blend
import com.cerniera.kit.pressable
import com.cerniera.kit.px
import com.cerniera.kit.text
import com.cerniera.kit.withAlpha

/** A real lamp: a brass seat, dark glass when unlit, a lens nearly white at its heart when lit. Giro's, shared. */
class LampPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun metal(s: Shader) { paint.color = Color.BLACK; paint.shader = s }
    private fun solid(colour: Int) { paint.shader = null; paint.color = colour }

    /** [colour] null is unlit. [wider]: how much further its halo reaches just now, in radii. */
    fun draw(c: Canvas, x: Float, y: Float, r: Float, colour: Int?, wider: Float = 0f, halo: Float = 0.5f) {
        // The halo on the metal round it
        if (colour != null) {
            val spread = r * (2.3f + wider)
            glow.shader = RadialGradient(x, y, spread, withAlpha(colour, halo), withAlpha(colour, 0f), Shader.TileMode.CLAMP)
            glow.color = Color.BLACK
            c.drawCircle(x, y, spread, glow)
        }
        // Its brass seat
        metal(LinearGradient(x - r, y - r * 1.4f, x + r, y + r * 1.4f, 0xFFF7E6C2.toInt(), 0xFF5F4D30.toInt(), Shader.TileMode.CLAMP))
        c.drawCircle(x, y, r * 1.34f, paint)
        solid(0xFF0B0908.toInt())
        c.drawCircle(x, y, r * 1.14f, paint)
        // The lens
        metal(if (colour != null) RadialGradient(x, y - r * 0.12f, r * 1.05f, intArrayOf(blend(colour, Color.WHITE, 0.82f), colour, blend(colour, Color.BLACK, 0.45f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            else RadialGradient(x, y + r * 0.4f, r * 1.2f, 0xFF39332A.toInt(), 0xFF171410.toInt(), Shader.TileMode.CLAMP))
        c.drawCircle(x, y, r, paint)
        // The window's reflection in the glass
        solid(if (colour != null) 0x99FFFFFF.toInt() else 0x33F6E4BF)
        c.drawOval(x - r * 0.48f, y - r * 0.72f, x + r * 0.2f, y - r * 0.36f, paint)
    }
}

/** The lamp's colour for a standing: only rosso asks for him; unlit is waiting its turn. */
fun lampOf(s: Telaio.Stand): Int? = when (s) {
    Telaio.Stand.OK -> 0xFF3FD37C.toInt()
    Telaio.Stand.MOVING -> 0xFFF5A232.toInt()
    Telaio.Stand.STUCK -> 0xFFE5242F.toInt()
    else -> null
}

/** Something that breathes while work is going on, and is still the moment it is off the glass. */
private class Breath(private val v: View) {
    var at = 0f; private set
    private var turn: ValueAnimator? = null
    fun follow(on: Boolean) {
        if (on == (turn != null)) return
        turn?.cancel(); turn = null; at = 0f
        if (on && ValueAnimator.areAnimatorsEnabled()) turn = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            addUpdateListener { at = it.animatedValue as Float; v.invalidate() }
            start()
        }
    }
}

/** One lamp on its own. An app being updated breathes, so what moves is what is moving. */
@SuppressLint("ViewConstructor")
class LampView(c: Context, private val stand: Telaio.Stand) : View(c) {
    private val lens = LampPainter()
    private val breath = Breath(this)
    override fun onVisibilityAggregated(seen: Boolean) { super.onVisibilityAggregated(seen); breath.follow(seen && stand == Telaio.Stand.MOVING) }
    override fun onDetachedFromWindow() { breath.follow(false); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) / 2f / 2.45f
        lens.draw(c, width / 2f, height / 2f, r, lampOf(stand), 0.12f * breath.at, 0.38f + 0.34f * breath.at)
    }
}

/**
 * The journey of a new Kit, as a line of three lamps: the Kit, Collaudo, the apps. The channel between two
 * lamps fills as far as the Kit has got, so the eye reads where it is without a word.
 */
@SuppressLint("ViewConstructor")
class TelaioLine(c: Context, private val collaudo: Telaio.Stand, private val apps: Telaio.Stand, private val read: Boolean) : View(c) {
    private val lens = LampPainter()
    private val breath = Breath(this)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = c.px(1).toFloat() }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Kit.sans(c, 500); textAlign = Paint.Align.CENTER; color = Kit.Fixed.IVORY
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, c.resources.displayMetrics)
    }
    private val names = listOf("New Kit", "Collaudo", "Your apps")

    init {
        fun say(s: Telaio.Stand) = when (s) {
            Telaio.Stand.OK -> "up to date"; Telaio.Stand.MOVING -> "being updated"; Telaio.Stand.STUCK -> "needs a look"
            Telaio.Stand.WAITING -> "waiting"; else -> "not read yet"
        }
        contentDescription = "The new Kit's journey. Collaudo: ${say(collaudo)}. Your apps: ${say(apps)}."
    }

    override fun onVisibilityAggregated(seen: Boolean) { super.onVisibilityAggregated(seen); breath.follow(seen && (collaudo == Telaio.Stand.MOVING || apps == Telaio.Stand.MOVING)) }
    override fun onDetachedFromWindow() { breath.follow(false); super.onDetachedFromWindow() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (context.px(56) + words.textSize * 1.6f).toInt())

    override fun onDraw(c: Canvas) {
        val y = context.px(28).toFloat(); val r = context.px(8.5f).toFloat()
        val xs = listOf(width / 6f, width / 2f, width * 5 / 6f)
        val stands = listOf(if (read) Telaio.Stand.OK else Telaio.Stand.UNREAD, collaudo, apps)
        for (i in 0..1) channel(c, xs[i] + r * 2.1f, xs[i + 1] - r * 2.1f, y, stands[i + 1])
        val most = width / 3f - context.px(4)
        for (i in 0..2) {
            val moving = stands[i] == Telaio.Stand.MOVING
            lens.draw(c, xs[i], y, r, lampOf(stands[i]), if (moving) 0.35f * breath.at else 0f, if (moving) 0.38f + 0.34f * breath.at else 0.45f)
            val keep = words.textSize
            val wide = words.measureText(names[i])
            if (wide > most) words.textSize = keep * most / wide
            c.drawText(names[i], xs[i], context.px(52) + keep, words)
            words.textSize = keep
        }
    }

    /** A groove milled between two lamps, filled with light as far as the Kit has got. */
    private fun channel(c: Canvas, from: Float, to: Float, y: Float, next: Telaio.Stand) {
        val h = context.px(3).toFloat()
        val groove = RectF(from, y - h, to, y + h)
        paint.shader = null; paint.color = 0xFF0F0D0B.toInt()
        c.drawRoundRect(groove, h, h, paint)
        line.color = 0x2EF6E4BF
        c.drawRoundRect(groove, h, h, line)
        val colour = lampOf(next) ?: return
        val reach = if (next == Telaio.Stand.OK) 1f else 0.55f + 0.12f * breath.at
        val end = from + (to - from) * reach
        val lit = RectF(from + h * 0.5f, y - h * 0.5f, end, y + h * 0.5f)
        paint.color = Color.BLACK
        paint.shader = LinearGradient(from, 0f, end, 0f, withAlpha(colour, 0.55f), blend(colour, Color.WHITE, 0.35f), Shader.TileMode.CLAMP)
        c.drawRoundRect(lit, h * 0.5f, h * 0.5f, paint)
        // Which way it runs
        val s = h * 0.95f; val mid = (from + to) / 2
        paint.shader = null; paint.color = 0xB3F6E4BF.toInt()
        c.drawPath(Path().apply { moveTo(mid - s * 0.6f, y - h - s * 2.6f); lineTo(mid + s, y - h - s * 1.5f); lineTo(mid - s * 0.6f, y - h - s * 0.4f); close() }, paint)
    }
}

/**
 * Telaio's instrument: the line above, a named lamp for every app beneath, and what the lamps mean along
 * the foot. The same dark metal in both lights, as a car's is. Lamps keep their places, so one that
 * changes is noticed. Each is a tap to that app's bench.
 */
@SuppressLint("ViewConstructor")
class TelaioPanel(c: Context, all: List<Telaio.Place>, first: String, columns: Int, tapped: (Telaio.Place) -> Unit) : LinearLayout(c) {
    init {
        orientation = VERTICAL
        background = Plate(c.px(16).toFloat(), c.px(1).toFloat())
        setPadding(c.px(8), c.px(10), c.px(8), c.px(12))
        val apps = all.filter { !it.repo.equals(first, true) && it.stand != Telaio.Stand.OFF }.sortedBy { it.title.lowercase() }
        addView(TelaioLine(c, all.firstOrNull { it.repo.equals(first, true) }?.stand ?: Telaio.Stand.UNREAD, Telaio.together(apps),
            all.any { it.stand != Telaio.Stand.UNREAD }), LayoutParams(-1, -2))
        if (apps.isNotEmpty()) addView(rule(), LayoutParams(-1, c.px(1)).apply { setMargins(c.px(8), c.px(12), c.px(8), c.px(6)) })
        apps.chunked(columns).forEach { some ->
            addView(LinearLayout(c).apply {
                some.forEach { addView(cell(it, tapped), LayoutParams(0, -1, 1f)) }
                // As tall as the lamps beside them: at a fixed 1 px they made the whole row 1 px, and a last row
                // that wasn't full (Sveglia's, from the 13th app) was squashed out of sight (30 Dec 2026)
                repeat(columns - some.size) { addView(android.widget.Space(c), LayoutParams(0, -1, 1f)) }
            }, LayoutParams(-1, -2))
        }
        addView(rule(), LayoutParams(-1, c.px(1)).apply { setMargins(c.px(8), c.px(6), c.px(8), c.px(8)) })
        listOf(Telaio.Stand.OK to "Up to date", Telaio.Stand.MOVING to "Updating now", Telaio.Stand.WAITING to "Waiting its turn", Telaio.Stand.STUCK to "Needs a look")
            .chunked(2).forEach { pair ->
                addView(LinearLayout(c).apply {
                    pair.forEach { (s, w) -> addView(key(s, w), LayoutParams(0, -2, 1f)) }
                }, LayoutParams(-1, -2))
            }
    }

    private fun rule() = View(context).apply { setBackgroundColor(0x1FF6E4BF) }

    private fun cell(p: Telaio.Place, tapped: (Telaio.Place) -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.px(48)
        setPadding(context.px(3), 0, 0, 0)
        addView(LampView(context, p.stand), LayoutParams(context.px(24), context.px(24)))
        addView(context.text(p.title, 13f, if (p.stand == Telaio.Stand.WAITING) 0xFFB9B1A2.toInt() else Kit.Fixed.IVORY, 450), LayoutParams(0, -2, 1f).apply { marginStart = context.px(3) })
        contentDescription = "${p.title}: ${p.words}"
        isClickable = true
        setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); tapped(p) }
        pressable()
    }

    /** A line of the key: the lamp itself, small and still, and its meaning. */
    private fun key(s: Telaio.Stand, words: String) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.px(7), context.px(3), 0, context.px(3))
        val lens = LampPainter()
        addView(object : View(context) {
            override fun onDraw(c: Canvas) = lens.draw(c, width / 2f, height / 2f, width / 2f / 2.45f, lampOf(s), 0f, 0.35f)
        }, LayoutParams(context.px(18), context.px(18)))
        addView(context.text(words, 12.5f, 0xFFB9B1A2.toInt()), LayoutParams(0, -2, 1f).apply { marginStart = context.px(6) })
    }
}

/** The instrument's plate: dark brushed metal, lit along its upper edge. */
class Plate(private val corner: Float, private val hair: Float) : android.graphics.drawable.Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    override fun draw(c: Canvas) {
        val b = RectF(bounds)
        paint.shader = LinearGradient(0f, b.top, 0f, b.bottom, intArrayOf(0xFF312C25.toInt(), 0xFF211D18.toInt(), 0xFF1B1814.toInt()), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(b, corner, corner, paint)
        // The brushing: fine lines along the metal
        c.save()
        c.clipPath(Path().apply { addRoundRect(b, corner, corner, Path.Direction.CW) })
        line.shader = null; line.strokeWidth = hair * 0.5f
        var y = b.top + hair; var i = 0
        while (y < b.bottom) { line.color = if (i++ % 3 == 0) 0x0CF6E4BF else 0x12000000; c.drawLine(b.left, y, b.right, y, line); y += hair * 1.5f }
        c.restore()
        line.strokeWidth = hair
        line.color = Color.BLACK
        line.shader = LinearGradient(0f, b.top, 0f, b.bottom, 0x70F6E4BF, 0x18F6E4BF, Shader.TileMode.CLAMP)
        b.inset(hair / 2, hair / 2)
        c.drawRoundRect(b, corner, corner, line)
    }
    override fun setAlpha(a: Int) { paint.alpha = a }
    override fun setColorFilter(f: android.graphics.ColorFilter?) { paint.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
