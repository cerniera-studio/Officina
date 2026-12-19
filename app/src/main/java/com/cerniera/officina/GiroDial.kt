package com.cerniera.officina

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import com.cerniera.kit.Kit
import com.cerniera.kit.blend
import com.cerniera.kit.px
import com.cerniera.kit.withAlpha
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The lap as an instrument: ten lamps, one for each check of the round. On the main screen they stand
 * round a spun-metal dial with the count at its centre; on the cover, in a single rail. Each is a real
 * lamp: a brass seat pressed into the metal, dark glass when unlit, a lens nearly white at its heart when
 * lit. Green was seen, rosso was not right, amber was put off, and champagne is the one on the glass now.
 * The instrument is the same in both lights, as a car's is.
 */
class GiroDial(c: Context, private val ring: Boolean) : View(c) {
    private var lamps: List<Answer?> = List(Giro.LAP) { null }
    private var now = 0
    private var bloom = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val figure = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.display(c); textAlign = Paint.Align.CENTER; color = Kit.Fixed.IVORY }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.sans(c, 500); textAlign = Paint.Align.CENTER; color = Kit.Fixed.CHAMPAGNE; letterSpacing = 0.2f }

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    /** The answers so far, and whether a check is on the glass. The newest lamp blooms once as it lights. */
    fun set(given: List<Given>, live: Boolean, fresh: Boolean) {
        lamps = List(Giro.LAP) { given.getOrNull(it)?.answer }
        now = if (live && given.size < Giro.LAP) given.size else -1
        val n = given.size.coerceAtMost(Giro.LAP)
        contentDescription = "$n of ${Giro.LAP} on this round: " + Answer.values().joinToString(", ") { a ->
            "${given.count { it.answer == a }} " + when (a) { Answer.SEEN -> "seen"; Answer.WRONG -> "not right"; Answer.LATER -> "put off" } }
        if (fresh && n > 0) ValueAnimator.ofFloat(1f, 0f).apply { duration = 900; interpolator = Kit.ease; addUpdateListener { bloom = it.animatedValue as Float; invalidate() } }.start()
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        if (ring) {
            val most = context.px(340)
            val width = MeasureSpec.getSize(w).coerceAtMost(most)
            val height = if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) width else MeasureSpec.getSize(h).coerceAtMost(most)
            val side = min(width, height)
            setMeasuredDimension(side, side)
        } else setMeasuredDimension(MeasureSpec.getSize(w).coerceAtMost(context.px(380)), context.px(34))
    }

    private fun colour(i: Int): Int? = when {
        lamps[i] == Answer.SEEN -> 0xFF3FD37C.toInt()
        lamps[i] == Answer.WRONG -> 0xFFE5242F.toInt()
        lamps[i] == Answer.LATER -> 0xFFF5A232.toInt()
        i == now -> 0xFFF0CF8F.toInt()
        else -> null
    }

    private fun latest(i: Int) = i == lamps.indexOfLast { it != null }

    override fun onDraw(c: Canvas) { if (ring) dial(c) else rail(c) }

    /** A material at full strength: a gradient takes on the opacity of whatever was painted before it. */
    private fun metal(s: Shader) { paint.color = Color.BLACK; paint.shader = s }
    private fun solid(colour: Int) { paint.shader = null; paint.color = colour }

    private fun rail(c: Canvas) {
        val h = height.toFloat(); val r = h * 0.17f
        val body = RectF(0.5f, h * 0.16f, width - 0.5f, h * 0.84f)
        // A milled bar with a lit upper edge and a groove for the lamps to sit in
        metal(LinearGradient(0f, body.top, 0f, body.bottom, intArrayOf(0xFF39342C.toInt(), 0xFF221E19.toInt(), 0xFF2B2721.toInt()), null, Shader.TileMode.CLAMP))
        c.drawRoundRect(body, body.height() / 2, body.height() / 2, paint)
        line.strokeWidth = context.px(1).toFloat()
        line.shader = LinearGradient(0f, body.top, 0f, body.bottom, 0x66F6E4BF, 0x14F6E4BF, Shader.TileMode.CLAMP)
        c.drawRoundRect(body, body.height() / 2, body.height() / 2, line)
        val step = (width - h) / (Giro.LAP - 1f)
        for (i in 0 until Giro.LAP) lamp(c, h / 2 + step * i, h / 2, r, colour(i), latest(i))
    }

    private fun dial(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val rad = min(cx, cy) - context.px(8)
        // The shadow it throws on the ground
        glow.maskFilter = BlurMaskFilter(context.px(7).toFloat(), BlurMaskFilter.Blur.NORMAL); glow.shader = null
        glow.color = if (Kit.dark) 0xB0000000.toInt() else 0x50201810
        c.drawCircle(cx, cy + context.px(2), rad - context.px(2), glow)
        // Polished bezel: light from the upper left, its return at the lower right
        metal(SweepGradient(cx, cy, intArrayOf(0xFF6E5B3C.toInt(), 0xFFB8995F.toInt(), 0xFF57462C.toInt(), 0xFFD9BB86.toInt(), 0xFFF7E6C2.toInt(), 0xFF8C7347.toInt(), 0xFF6E5B3C.toInt()), null))
        c.drawCircle(cx, cy, rad, paint)
        // The face, spun: the streaks a lathe leaves, fanning from the centre
        val face = rad - context.px(5)
        metal(SweepGradient(cx, cy, IntArray(17) { if (it % 4 == 0) 0xFF3A352D.toInt() else if (it % 2 == 0) 0xFF211E19.toInt() else 0xFF2B2721.toInt() }.also { it[16] = it[0] }, null))
        c.drawCircle(cx, cy, face, paint)
        line.shader = null
        line.strokeWidth = context.px(1) * 0.5f
        var t = face - context.px(3)
        while (t > face * 0.56f) { line.color = if (((face - t) / context.px(3)).toInt() % 2 == 0) 0x10F6E4BF else 0x22000000; c.drawCircle(cx, cy, t, line); t -= context.px(3) }
        // The channel the lamps stand in, and the well with the count, each with its own bevel
        val track = face * 0.79f
        line.strokeWidth = rad * 0.17f; line.color = 0xFF14110E.toInt(); c.drawCircle(cx, cy, track, line)
        line.strokeWidth = context.px(1).toFloat()
        line.color = 0x55F6E4BF; c.drawCircle(cx, cy, track - rad * 0.085f, line)
        line.color = 0x22F6E4BF; c.drawCircle(cx, cy, track + rad * 0.085f, line)
        val well = face * 0.52f
        metal(RadialGradient(cx, cy - well * 0.3f, well * 1.3f, 0xFF1D1915.toInt(), 0xFF0C0A08.toInt(), Shader.TileMode.CLAMP))
        c.drawCircle(cx, cy, well, paint)
        line.color = 0x80B8995F.toInt(); c.drawCircle(cx, cy, well, line)
        for (i in 0 until Giro.LAP) {
            val a = Math.toRadians(-90.0 + 360.0 / Giro.LAP * i)
            lamp(c, cx + track * cos(a).toFloat(), cy + track * sin(a).toFloat(), rad * 0.058f, colour(i), latest(i))
        }
        figure.textSize = well * 0.98f
        val n = lamps.count { it != null }
        c.drawText("$n", cx, cy + figure.textSize * 0.2f, figure)
        small.textSize = well * 0.155f
        c.drawText("OF ${Giro.LAP}", cx + small.textSize * 0.1f, cy + well * 0.55f, small)
    }

    private fun lamp(c: Canvas, x: Float, y: Float, r: Float, colour: Int?, newest: Boolean) {
        // The halo on the metal round it, wider for a moment as it lights
        if (colour != null) {
            val spread = r * (2.3f + if (newest) bloom * 2.2f else 0f)
            glow.maskFilter = null
            glow.shader = RadialGradient(x, y, spread, withAlpha(colour, 0.5f), withAlpha(colour, 0f), Shader.TileMode.CLAMP)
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

/** The phone as it should be held, drawn small: its outline, its crease, and for half-folded the bend. */
class ShapeGlyph(c: Context, private val shape: Shape, private val tint: Int) : View(c) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = c.px(1) * 1.4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = tint }

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
        val (w, h) = when (shape) {
            Shape.COVER_UPRIGHT -> s * 0.36f to s * 0.84f
            Shape.COVER_TURNED -> s * 0.84f to s * 0.36f
            Shape.MAIN_UPRIGHT -> s * 0.76f to s * 0.80f
            Shape.MAIN_TURNED -> s * 0.80f to s * 0.76f
            Shape.HALF_FOLDED -> s * 0.84f to s * 0.6f
        }
        if (shape == Shape.HALF_FOLDED) {
            // Standing on its lower half, seen from the side
            c.drawPath(Path().apply { moveTo(cx - w * 0.22f, cy - h / 2); lineTo(cx - w / 2 + w * 0.12f, cy + h / 2); lineTo(cx + w / 2, cy + h / 2) }, line)
            line.alpha = 110
            c.drawArc(cx - w * 0.66f, cy + h * 0.14f, cx - w * 0.1f, cy + h * 0.86f, -68f, 68f, false, line)
            line.alpha = 255
            return
        }
        c.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, s * 0.08f, s * 0.08f, line)
        line.alpha = 120
        if (shape == Shape.MAIN_UPRIGHT) c.drawLine(cx, cy - h / 2, cx, cy + h / 2, line)
        if (shape == Shape.MAIN_TURNED) c.drawLine(cx - w / 2, cy, cx + w / 2, cy, line)
        line.alpha = 255
    }
}
