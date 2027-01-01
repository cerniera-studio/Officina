package com.cerniera.officina

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.cerniera.kit.Kit
import com.cerniera.kit.blend
import com.cerniera.kit.primary
import com.cerniera.kit.px
import com.cerniera.kit.rounded
import com.cerniera.kit.text
import com.cerniera.kit.withAlpha
import kotlin.math.min

/**
 * The fault, first on the bench of an app whose main is rosso: the lamp itself, large enough to be a real
 * one, the check it lit for, and three answers beneath it (since when, elsewhere, Tagliando). Nothing of
 * this is drawn for a green app. [app] is named where the bench has no title of its own (the wide panes).
 */
fun Context.avariaBlock(
    app: String?, run: BuildRun, streak: Streak?, fault: MainFault?, held: String, bloom: Boolean, copy: () -> Unit, open: () -> Unit,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    // The surface takes a little of the lamp's light
    background = rounded(blend(Kit.SURFACE, ROSSO_LENS, 0.05f), px(22).toFloat(), withAlpha(ROSSO_LENS, 0.38f), px(1))
    setPadding(px(18), px(18), px(18), px(18))

    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(Telltale(context, bloom), LinearLayout.LayoutParams(px(52), px(52)).apply { marginStart = -px(4); marginEnd = px(12) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(Avaria.title(fault), 25f, Kit.INK, displayFace = true))
            addView(text(joined((app?.let { "$it, b" } ?: "B") + Avaria.where(run, fault).drop(1)), 13f, Kit.MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
    })
    fault?.line?.let { line ->
        addView(text(line, 15f, Kit.INK, 450).apply {
            tag = "avaria-line"
            minHeight = px(48); gravity = Gravity.CENTER_VERTICAL
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            // Two lines at rest; a tap lets the whole of it out
            setOnClickListener { maxLines = if (maxLines == 2) 12 else 2 }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
    }
    addView(View(context).apply { setBackgroundColor(Kit.HAIRLINE) }, LinearLayout.LayoutParams(-1, px(1)).apply { topMargin = px(10); bottomMargin = px(4) })
    listOf("Rosso" to streak?.let { Avaria.since(it) }, "Elsewhere" to Avaria.elsewhere(fault), "Tagliando" to held).forEach { (name, words) ->
        if (words != null) addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(text(name, 13.5f, Kit.CHAMPAGNE, 500), LinearLayout.LayoutParams(px(84), -2))
            addView(text(joined(words), 13.5f, if (name == "Elsewhere" && fault?.twin is Twin.Passed) Kit.WARN else Kit.INK), LinearLayout.LayoutParams(0, -2, 1f))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
    }
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(primary("Copy for Claude", onTap = copy).apply { tag = "avaria-copy" }, LinearLayout.LayoutParams(0, -2, 1.5f).apply { marginEnd = px(10) })
        addView(primary("Open run", filled = false, onTap = open).apply { tag = "avaria-open" }, LinearLayout.LayoutParams(0, -2, 1f))
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(18) })
}

/** A build and its number never part at the end of a line. */
internal fun joined(s: String) = s.replace(Regex("(?i)(build) (?=\\d)"), "$1\u00a0")

private const val ROSSO_LENS = 0xFFE5242F.toInt()

/**
 * The warning lamp: a brass seat, a dark well, a rosso lens nearly white at its heart with the fault mark
 * moulded in it. It blooms once when a fault is first seen, then holds steady. The same in both lights.
 */
class Telltale(c: Context, private val fresh: Boolean) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bloom = 0f

    init { contentDescription = "Main is rosso" }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (fresh) ValueAnimator.ofFloat(1f, 0f).apply { duration = 900; interpolator = Kit.ease; addUpdateListener { bloom = it.animatedValue as Float; invalidate() } }.start()
    }

    private fun lit(s: Shader) { paint.color = Color.BLACK; paint.shader = s }
    private fun flat(colour: Int) { paint.shader = null; paint.color = colour }

    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f; val all = min(x, y); val r = all * 0.52f
        // Its light on the surface round it
        lit(RadialGradient(x, y, all, withAlpha(ROSSO_LENS, 0.42f + 0.4f * bloom), withAlpha(ROSSO_LENS, 0f), Shader.TileMode.CLAMP))
        c.drawCircle(x, y, all, paint)
        lit(LinearGradient(x - r, y - r * 1.4f, x + r, y + r * 1.4f, 0xFFF7E6C2.toInt(), 0xFF5F4D30.toInt(), Shader.TileMode.CLAMP))
        c.drawCircle(x, y, r * 1.3f, paint)
        flat(0xFF0B0908.toInt()); c.drawCircle(x, y, r * 1.14f, paint)
        lit(RadialGradient(x, y - r * 0.1f, r * 1.1f, intArrayOf(blend(ROSSO_LENS, Color.WHITE, 0.42f + 0.4f * bloom), ROSSO_LENS, blend(ROSSO_LENS, Color.BLACK, 0.5f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP))
        c.drawCircle(x, y, r, paint)
        // The fault mark: a stroke and a point
        flat(0xFFFBF3E1.toInt())
        c.drawRoundRect(x - r * 0.1f, y - r * 0.52f, x + r * 0.1f, y + r * 0.16f, r * 0.1f, r * 0.1f, paint)
        c.drawCircle(x, y + r * 0.44f, r * 0.125f, paint)
        // The window's reflection in the glass
        flat(0x66FFFFFF); c.drawOval(x - r * 0.62f, y - r * 0.8f, x - r * 0.14f, y - r * 0.5f, paint)
    }
}
