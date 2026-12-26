package com.cerniera.officina

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import com.cerniera.kit.Kit
import com.cerniera.kit.pressable
import com.cerniera.kit.px
import com.cerniera.kit.text

/** The lamp on a card whose build is on the phone. */
private const val READY = 0xFF3FD37C.toInt()

/** The papers a job card is cut from: ivory for a tweak, champagne for a feature. A card sent back has its corner in rosso. */
private object Paper {
    fun of(k: JobKind) = if (k == JobKind.TWEAK) 0xFFF3ECDC.toInt() to 0xFFD9CFBA.toInt() else 0xFFE6C78F.toInt() to 0xFFC29F63.toInt()
    const val INK = 0xFF2A231A.toInt()
    const val BACK = 0xFFC4202A.toInt()

    /** The card's head at [r], with a corner turned when it has come back. */
    fun head(c: Canvas, p: Paint, r: RectF, k: JobKind, back: Boolean, corner: Float) {
        val (light, deep) = of(k)
        p.color = Color.BLACK
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, light, deep, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, corner, corner, p)
        p.shader = null
        if (back) {
            val s = r.height() * 0.5f
            c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
            p.color = BACK
            c.drawPath(Path().apply { moveTo(r.right - s, r.top); lineTo(r.right, r.top); lineTo(r.right, r.top + s); close() }, p)
            c.restore()
        }
        // The light along its upper edge
        p.color = 0x8CFFFFFF.toInt()
        c.drawRect(r.left + corner, r.top, r.right - corner - if (back) r.height() * 0.5f else 0f, r.top + maxOf(1f, r.height() * 0.035f), p)
    }
}

/**
 * Commessa's board (26 Dec 2026): the rack of T-cards a workshop hangs by the door. Three columns, one to a
 * stage; every job is a card standing in its slot, its number and app on the head, and it moves a column to
 * the right as the work does. The same dark metal as Telaio's, in both lights. A tap on a column opens it.
 */
@SuppressLint("ViewConstructor")
class CommessaBoard(c: Context, jobs: List<JobAt>, moved: Set<Int>, tapped: (JobStage) -> Unit) : LinearLayout(c) {
    init {
        orientation = VERTICAL
        background = Plate(c.px(16).toFloat(), c.px(1).toFloat())
        setPadding(c.px(8), c.px(12), c.px(8), c.px(10))
        addView(LinearLayout(c).apply {
            JobStage.values().forEachIndexed { i, st ->
                if (i > 0) addView(View(c).apply { setBackgroundColor(0x1FF6E4BF) }, LayoutParams(c.px(1), -1).apply { setMargins(c.px(5), c.px(2), c.px(5), c.px(6)) })
                addView(JobColumn(c, st, Commessa.inOrder(jobs.filter { it.stage == st }), moved, tapped), LayoutParams(0, -2, 1f))
            }
        }, LayoutParams(-1, -2))
        addView(View(c).apply { setBackgroundColor(0x1FF6E4BF) }, LayoutParams(-1, c.px(1)).apply { setMargins(c.px(6), c.px(8), c.px(6), c.px(8)) })
        // What the papers mean
        listOf(Triple(JobKind.TWEAK, false, "Tweak"), Triple(JobKind.FEATURE, false, "Feature"), Triple(JobKind.TWEAK, true, "Sent back"), Triple(null, false, "Ready to look at")).chunked(2).forEach { pair -> addView(LinearLayout(c).apply {
            setPadding(0, c.px(3), 0, c.px(3))
            gravity = Gravity.CENTER_VERTICAL
            pair.forEach { (k, back, words) ->
                addView(LinearLayout(c).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(c.px(6), 0, 0, 0)
                    addView(object : View(c) {
                        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
                        private val lens = LampPainter()
                        override fun onDraw(c: Canvas) {
                            if (k == null) lens.draw(c, width / 2f, height / 2f, context.px(4).toFloat(), READY, 0f, 0.3f)
                            else Paper.head(c, p, RectF(0f, 0f, width.toFloat(), height.toFloat()), k, back, context.px(2).toFloat())
                        }
                    }, LayoutParams(c.px(18), c.px(12)))
                    addView(c.text(words, 12.5f, 0xFFB9B1A2.toInt()), LayoutParams(0, -2, 1f).apply { marginStart = c.px(7) })
                }, LayoutParams(0, -2, 1f))
            }
        }, LayoutParams(-1, -2)) }
    }
}

/** One column of the board: its name, how many, and its slots. */
@SuppressLint("ViewConstructor")
class JobColumn(c: Context, private val stage: JobStage, private val jobs: List<JobAt>, moved: Set<Int>, tapped: (JobStage) -> Unit) : View(c) {
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, context.resources.displayMetrics)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val name = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.sans(c, 500); textSize = sp(13f); color = 0xFFCFC6B4.toInt() }
    private val count = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.display(c); textSize = sp(30f) }
    private val print = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.sans(c, 600); textSize = sp(12.5f); color = Paper.INK }
    private val app = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.sans(c, 450); textSize = sp(12.5f); color = Paper.INK }
    private val more = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.sans(c, 500); textSize = sp(12.5f); color = 0xFFB9B1A2.toInt() }

    private val lens = LampPainter()
    private val head = maxOf(c.px(23).toFloat(), print.textSize * 1.55f)
    private val pitch = head + c.px(13)
    private val top = name.textSize * 1.3f + count.textSize * 1.25f + c.px(6)
    /** Cards that have just arrived in this column stand in their slots a moment after the rest. */
    private val arriving = jobs.filter { it.job.number in moved }.map { it.job.number }.toSet()
    private var landed = if (arriving.isEmpty()) 1f else 0f
    private var drop: ValueAnimator? = null

    init {
        contentDescription = "${stage.title}: " + when (jobs.size) { 0 -> "no jobs"; 1 -> "1 job"; else -> "${jobs.size} jobs" } +
            if (jobs.isEmpty()) "" else ". " + jobs.take(SLOTS).joinToString(", ") { "Job ${it.job.number}, ${it.job.app}" + if (it.ready) ", ready to look at" else "" }
        isClickable = true
        setOnClickListener { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); tapped(stage) }
        pressable()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (landed < 1f) {
            if (!ValueAnimator.areAnimatorsEnabled()) landed = 1f
            else drop = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = Kit.GLIDE; duration = 420; interpolator = Kit.ease
                addUpdateListener { landed = it.animatedValue as Float; invalidate() }
                start()
            }
        }
    }
    override fun onDetachedFromWindow() { drop?.cancel(); drop = null; landed = 1f; super.onDetachedFromWindow() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (top + pitch * SLOTS + context.px(2)).toInt())

    override fun onDraw(c: Canvas) {
        val side = context.px(3).toFloat()
        val room = width - side * 2
        // The name, drawn smaller only if the phone's own text size leaves no room for it
        val keep = name.textSize
        val wide = name.measureText(stage.title)
        if (wide > room) name.textSize = keep * room / wide
        c.drawText(stage.title, side, keep, name)
        name.textSize = keep
        count.color = if (jobs.isEmpty()) 0xFF7C7466.toInt() else Kit.Fixed.IVORY
        c.drawText("${jobs.size}", side, keep * 1.3f + count.textSize, count)
        for (i in 0 until SLOTS) {
            val y = top + pitch * i
            val rest = jobs.size - SLOTS
            val job = jobs.getOrNull(i)
            slot(c, y + head + context.px(4), side)
            if (i == SLOTS - 1 && rest > 0) { c.drawText("and ${rest + 1} more", side + context.px(4), y + head * 0.72f, more); continue }
            job?.let { card(c, it, y, side) }
            // The slot's front lip, over the card's foot, so the card stands in it
            lip(c, y + head + context.px(4), side)
        }
    }

    private fun slot(c: Canvas, y: Float, side: Float) {
        p.shader = null; p.color = 0xFF0C0A08.toInt()
        val h = context.px(5).toFloat()
        c.drawRoundRect(side, y, width - side, y + h, h / 2, h / 2, p)
    }

    private fun lip(c: Canvas, y: Float, side: Float) {
        val h = context.px(2.5f).toFloat(); val at = y + context.px(2.5f)
        p.color = Color.BLACK
        p.shader = LinearGradient(0f, at, 0f, at + h, 0xFF8F7A54.toInt(), 0xFF3B3122.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(side, at, width - side, at + h, h / 2, h / 2, p)
        p.shader = null
    }

    private fun card(c: Canvas, j: JobAt, y: Float, side: Float) {
        val fresh = j.job.number in arriving
        val lift = if (fresh) (1f - landed) * -context.px(16) else 0f
        val r = RectF(side, y + lift, width - side, y + lift + head)
        val corner = context.px(3).toFloat()
        val seen = if (fresh) landed.coerceIn(0f, 1f) else 1f
        if (seen <= 0f) return
        if (seen < 1f) c.saveLayerAlpha(0f, y - context.px(18), width.toFloat(), y + pitch, (seen * 255).toInt())
        // The stem that goes down into the slot, narrower than the head: a T, as the real card is
        val stem = context.px(9).toFloat()
        p.shader = null; p.color = Paper.of(j.job.kind).second
        c.drawRect(r.left + stem, r.bottom - corner, r.right - stem, y + head + context.px(6), p)
        p.color = 0x33000000
        c.drawRect(r.left + stem, r.bottom, r.right - stem, r.bottom + context.px(1.5f), p)
        Paper.head(c, p, r, j.job.kind, j.job.backs.isNotEmpty(), corner)
        val base = r.top + head / 2 - (print.ascent() + print.descent()) / 2
        val number = "${j.job.number}"
        val x = r.left + context.px(7)
        c.drawText(number, x, base, print)
        val from = x + print.measureText(number) + context.px(6)
        val until = r.right - context.px(5) - when { j.ready -> context.px(15).toFloat(); j.job.backs.isNotEmpty() -> head * 0.35f; else -> 0f }
        // A long name is set a little smaller before any of it is cut
        val size = app.textSize
        val long = app.measureText(j.job.app)
        if (long > until - from) app.textSize = size * ((until - from) / long).coerceIn(0.84f, 1f) * 0.995f
        c.drawText(TextUtils.ellipsize(j.job.app, app, until - from, TextUtils.TruncateAt.END).toString(), from, base, app)
        app.textSize = size
        if (j.ready) lens.draw(c, r.right - context.px(11), r.centerY(), context.px(3.6f).toFloat(), READY, 0f, 0.35f)
        if (seen < 1f) c.restore()
    }

    companion object { const val SLOTS = 4 }
}
