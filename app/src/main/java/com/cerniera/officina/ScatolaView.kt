package com.cerniera.officina

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.cerniera.kit.Kit
import com.cerniera.kit.ScatolaRules
import com.cerniera.kit.ScatolaRules.Closing
import com.cerniera.kit.ScatolaRules.Kind
import com.cerniera.kit.blend
import com.cerniera.kit.primary
import com.cerniera.kit.px
import com.cerniera.kit.rounded
import com.cerniera.kit.text
import com.cerniera.kit.withAlpha

/**
 * An app's last closing, at the head of its bench: the box itself, what happened and when, why in a line, and the
 * build it happened on. [app] is named where the bench has no title of its own (the wide panes). Nothing of this is
 * drawn for an app that hasn't closed when it shouldn't have.
 */
fun Context.scatolaBlock(app: String?, all: List<Closing>, have: Long?, fresh: Boolean, copy: () -> Unit, away: () -> Unit): View = LinearLayout(this).apply {
    val c = all.first(); val now = System.currentTimeMillis()
    orientation = LinearLayout.VERTICAL
    background = rounded(blend(Kit.SURFACE, Kit.WARN, 0.05f), px(22).toFloat(), withAlpha(Kit.WARN, 0.38f), px(1))
    setPadding(px(18), px(18), px(18), px(18))

    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(Recorder(context, c.kind, fresh), LinearLayout.LayoutParams(px(72), px(52)).apply { marginEnd = px(14) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(c.kind.title, 25f, Kit.INK, displayFace = true))
            addView(text((app?.let { "$it, " } ?: "") + Scatola.where(c, now).let { if (app == null) it else it.replaceFirstChar { f -> f.lowercase() } }, 13f, Kit.MUTED),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
    })
    addView(text(ScatolaRules.why(c), 15f, Kit.INK, 450).apply {
        tag = "scatola-why"
        minHeight = px(48); gravity = Gravity.CENTER_VERTICAL
        setPadding(0, px(6), 0, px(6))
        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        // Two lines at rest; a tap lets the whole of it out
        setOnClickListener { maxLines = if (maxLines == 2) 12 else 2 }
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
    addView(View(context).apply { setBackgroundColor(Kit.HAIRLINE) }, LinearLayout.LayoutParams(-1, px(1)).apply { topMargin = px(10); bottomMargin = px(4) })
    listOf("Build" to Scatola.build(c, have), "Before" to Scatola.before(all, now)).forEach { (name, words) ->
        if (words != null) addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(text(name, 13.5f, Kit.CHAMPAGNE, 500), LinearLayout.LayoutParams(px(84), -2))
            addView(text(joined(words), 13.5f, Kit.INK), LinearLayout.LayoutParams(0, -2, 1f))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
    }
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(primary("Copy for Claude", onTap = copy).apply { tag = "scatola-copy" }, LinearLayout.LayoutParams(0, -2, 1.5f).apply { marginEnd = px(10) })
        addView(primary("Put away", filled = false, onTap = away).apply { tag = "scatola-away" }, LinearLayout.LayoutParams(0, -2, 1f))
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(18) })
}

/**
 * The box: a black case with its edge caught by the light, four brass screws, and a window on the last of its trace.
 * The trace is the closing itself, so the kind is read before the word is: a crash breaks off downwards, a freeze
 * goes flat, a native fault leaps, and the others die away. Drawn once as it is first seen, then still.
 */
class Recorder(c: Context, private val kind: Kind, private val fresh: Boolean) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF(); private val glass = RectF()
    private val trace = Path(); private val drawn = Path(); private val end = FloatArray(2)
    private var run = if (fresh) 0f else 1f

    init { contentDescription = "Black box: ${kind.title}" }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (fresh) ValueAnimator.ofFloat(0f, 1f).apply { duration = 900; interpolator = Kit.ease; addUpdateListener { run = it.animatedValue as Float; invalidate() } }.start()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val u = h / 52f
        box.set(1f * u, 3f * u, w - 1f * u, h - 3f * u)
        glass.set(box.left + 10f * u, box.top + 10f * u, box.right - 10f * u, box.bottom - 10f * u)
        val l = glass.left + 3f * u; val k = (glass.width() - 6f * u) / 100f; val m = glass.centerY(); val a = glass.height() * 0.36f
        fun to(x: Float, y: Float) = trace.lineTo(l + x * k, m - y * a)
        trace.reset(); trace.moveTo(l, m)
        // Running as it should
        to(8f, 0f); to(13f, 0.55f); to(19f, -0.45f); to(24f, 0f); to(32f, 0f); to(37f, 0.55f); to(43f, -0.45f); to(48f, 0f)
        when (kind) {
            Kind.CRASH -> { to(58f, 0f); to(63f, 0.6f); to(72f, -1f) }
            Kind.FREEZE -> to(100f, 0f)
            Kind.FAULT -> { to(56f, 0f); to(61f, 1.05f); to(67f, -1.05f); to(73f, 1.05f); to(78f, -0.3f) }
            else -> { to(54f, 0f); to(59f, 0.3f); to(64f, -0.22f); to(69f, 0f); to(74f, 0.12f); to(79f, 0f); to(86f, 0f) }
        }
    }

    override fun onDraw(c: Canvas) {
        val u = height / 52f; val r = 7f * u
        fun lit(s: Shader) { paint.style = Paint.Style.FILL; paint.color = Color.BLACK; paint.shader = s }
        // The case, lit from above, and the edge that catches it
        lit(LinearGradient(0f, box.top, 0f, box.bottom, 0xFF34302C.toInt(), 0xFF0E0C0B.toInt(), Shader.TileMode.CLAMP)); c.drawRoundRect(box, r, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f * u
        paint.shader = LinearGradient(0f, box.top, 0f, box.bottom, 0xFF8A7F70.toInt(), 0xFF1C1917.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(box.left + u / 2, box.top + u / 2, box.right - u / 2, box.bottom - u / 2, r, r, paint)
        // Brass screws, each turned its own way
        var turn = 20f
        for (x in listOf(box.left + 5.2f * u, box.right - 5.2f * u)) for (y in listOf(box.top + 5.2f * u, box.bottom - 5.2f * u)) {
            lit(LinearGradient(x, y - 2f * u, x, y + 2f * u, 0xFFF0DCB0.toInt(), 0xFF7A6238.toInt(), Shader.TileMode.CLAMP)); c.drawCircle(x, y, 2f * u, paint)
            paint.shader = null; paint.color = 0xFF2A2012.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 0.7f * u
            c.save(); c.rotate(turn, x, y); c.drawLine(x - 1.4f * u, y, x + 1.4f * u, y, paint); c.restore(); turn += 47f
        }
        // The window, set into the case
        paint.style = Paint.Style.FILL; paint.shader = null; paint.color = 0xFF050403.toInt(); c.drawRoundRect(glass, 3f * u, 3f * u, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 0.8f * u
        paint.shader = LinearGradient(0f, glass.top, 0f, glass.bottom, 0xFF000000.toInt(), 0xFF5E5548.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(glass, 3f * u, 3f * u, paint)
        // The trace, and where it ends
        val pm = PathMeasure(trace, false); val far = pm.length * run
        drawn.reset(); pm.getSegment(0f, far, drawn, true)
        paint.shader = null; paint.strokeJoin = Paint.Join.ROUND; paint.strokeCap = Paint.Cap.ROUND
        paint.color = withAlpha(0xFFD9BB86.toInt(), 0.28f); paint.strokeWidth = 3.4f * u; c.drawPath(drawn, paint)
        paint.color = 0xFFEFD6A4.toInt(); paint.strokeWidth = 1.3f * u; c.drawPath(drawn, paint)
        if (pm.getPosTan(far, end, null)) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66E5242F; c.drawCircle(end[0], end[1], 3.6f * u, paint)
            paint.color = 0xFFFF4A52.toInt(); c.drawCircle(end[0], end[1], 1.8f * u, paint)
        }
    }
}
