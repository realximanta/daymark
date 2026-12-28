package com.ximanta.opendiary

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
val GOLD = 0xFFE8B86A.toInt()
val GOLD_LIGHT = 0xFFF5D9A8.toInt()
val GOLD_DEEP = 0xFFC98F3D.toInt()
val ON_GOLD = 0xFF221A08.toInt()

fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a * 255).toInt() shl 24)

class Palette(val dark: Boolean) {
    val bg = if (dark) 0xFF0A0A18.toInt() else 0xFFF6F1E7.toInt()
    val panel = alpha(Color.WHITE, if (dark) 0.055f else 0.62f)
    val panel2 = alpha(Color.WHITE, if (dark) 0.09f else 0.85f)
    val line = if (dark) alpha(Color.WHITE, 0.10f) else alpha(0x3C2D14, 0.12f)
    val text = if (dark) 0xFFF4F1EA.toInt() else 0xFF221C12.toInt()
    val sub = alpha(text, if (dark) 0.58f else 0.62f)
    val faint = alpha(text, if (dark) 0.42f else 0.46f)
}

/** Small view toolkit so the whole UI stays dependency-free. */
class Ui(val ctx: Context, val p: Palette) {
    private val outfit = ctx.resources.getFont(R.font.outfit)
    private val serif = ctx.resources.getFont(R.font.fraunces)
    private val serifItalic = ctx.resources.getFont(R.font.fraunces_italic)

    fun dp(v: Number) = (v.toFloat() * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun text(
        s: CharSequence, size: Float, color: Int = p.text, weight: Int = 400,
        isSerif: Boolean = false, italic: Boolean = false
    ) = TextView(ctx).apply {
        text = s
        textSize = size
        setTextColor(color)
        style(this, weight, isSerif, italic)
    }

    fun style(view: TextView, weight: Int = 400, isSerif: Boolean = false, italic: Boolean = false) {
        view.typeface = if (italic) serifItalic else if (isSerif) serif else outfit
        view.fontVariationSettings = "'wght' $weight"
    }

    fun column(vararg children: View) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        children.forEach { addView(it) }
    }

    fun row(vararg children: View) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        children.forEach { addView(it) }
    }

    fun box(color: Int, radius: Number, stroke: Int? = p.line) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun gradient(
        vararg colors: Int, radius: Number = 16, stroke: Int? = null,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
    ) = GradientDrawable(orientation, colors).apply {
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun gold(radius: Number = 16) =
        gradient(GOLD_LIGHT, GOLD, radius = radius, orientation = GradientDrawable.Orientation.LEFT_RIGHT)

    fun icon(res: Int, color: Int, size: Number) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    /** Rounded gradient square holding a white icon. */
    fun badge(res: Int, from: Int, to: Int, size: Number, iconSize: Number, radius: Number = 12) =
        FrameLayout(ctx).apply {
            background = gradient(from, to, radius = radius)
            addView(icon(res, Color.WHITE, iconSize), FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }

    fun iconButton(res: Int, color: Int, label: String, size: Number = 40, glass: Boolean = true, onClick: () -> Unit) =
        FrameLayout(ctx).apply {
            if (glass) background = box(p.panel, size.toFloat() / 2)
            val inner = dp(size.toFloat() * 0.44f)
            addView(icon(res, color, 18), FrameLayout.LayoutParams(inner, inner, Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
            contentDescription = label
            press(this, onClick)
        }

    /** A rounded, centred, tappable label. */
    fun pill(label: String, selected: Boolean, onGradient: GradientDrawable? = null, textColor: Int = ON_GOLD, onClick: () -> Unit) =
        text(label, 12f, if (selected) textColor else p.sub, 700).apply {
            gravity = Gravity.CENTER
            background = if (selected) onGradient ?: gold(50) else box(p.panel, 50)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isSelected = selected
            press(this, onClick)
        }

    fun press(view: View, onClick: () -> Unit) {
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener { onClick() }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            false
        }
    }

    fun lp(w: Int = MATCH, h: Int = WRAP, weight: Float = 0f, l: Number = 0, t: Number = 0, r: Number = 0, b: Number = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dp(l), dp(t), dp(r), dp(b)) }

    fun View.pad(h: Number, v: Number = h) = apply { setPadding(dp(h), dp(v), dp(h), dp(v)) }

    fun rise(view: View, index: Int) {
        view.alpha = 0f
        view.translationY = dp(18).toFloat()
        view.animate().alpha(1f).translationY(0f).setStartDelay(index * 55L)
            .setDuration(450).setInterpolator(DecelerateInterpolator(2f)).start()
    }
}

/** Page background with three soft colour washes. */
class AuroraView(ctx: Context, private val p: Palette) : View(ctx) {
    private val paint = Paint()

    override fun onDraw(c: Canvas) {
        c.drawColor(p.bg)
        glow(c, 0f, 0f, 0.85f, if (p.dark) 0x5B3DF0 else 0xC4B5FD, 0.40f)
        glow(c, 1f, 0.30f, 0.75f, if (p.dark) 0xB45309 else 0xFCD34D, 0.28f)
        glow(c, 0.30f, 1f, 0.75f, if (p.dark) 0x0E7490 else 0x7DD3FC, 0.22f)
    }

    private fun glow(c: Canvas, x: Float, y: Float, radius: Float, color: Int, strength: Float) {
        if (width == 0) return
        val r = width * radius
        paint.shader = RadialGradient(width * x, height * y, r, alpha(color, strength), alpha(color, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(width * x, height * y, r, paint)
    }
}

/** Progress ring for the chapters written today. */
class RingView(ctx: Context, private val p: Palette, private val percent: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val bounds = RectF()
    private var sweep = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, percent * 3.6f).apply {
            duration = 900
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val stroke = width * 0.09f
        paint.strokeWidth = stroke
        bounds.set(stroke, stroke, width - stroke, height - stroke)
        paint.shader = null
        paint.color = p.line
        c.drawOval(bounds, paint)
        if (sweep <= 0f) return
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), GOLD, 0xFFF43F5E.toInt(), Shader.TileMode.CLAMP)
        c.drawArc(bounds, -90f, sweep, false, paint)
    }
}

/** 35-day grid, seven per row. */
class HeatView(ctx: Context, private val p: Palette, private val counts: IntArray) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gap = 6 * resources.displayMetrics.density

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val cell = (w - gap * 6) / 7
        val rows = (counts.size + 6) / 7
        setMeasuredDimension(w, (cell * rows + gap * (rows - 1)).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cell = (width - gap * 6) / 7
        counts.forEachIndexed { i, n ->
            val x = (i % 7) * (cell + gap)
            val y = (i / 7) * (cell + gap)
            paint.color = when (n) {
                0 -> if (p.dark) p.panel2 else alpha(0x3C2D14, 0.08f)
                1 -> alpha(GOLD, 0.45f)
                2 -> alpha(GOLD, 0.75f)
                else -> GOLD
            }
            c.drawRoundRect(x, y, x + cell, y + cell, gap, gap, paint)
        }
    }
}

/** Lays children left to right and wraps them onto new lines. */
class FlowLayout(ctx: Context, private val gap: Int) : ViewGroup(ctx) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var x = 0
        var y = 0
        var line = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            v.measure(free, free)
            if (x > 0 && x + v.measuredWidth > width) { x = 0; y += line + gap; line = 0 }
            x += v.measuredWidth + gap
            line = maxOf(line, v.measuredHeight)
        }
        setMeasuredDimension(width, y + line)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = 0
        var y = 0
        var line = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (x > 0 && x + v.measuredWidth > r - l) { x = 0; y += line + gap; line = 0 }
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            x += v.measuredWidth + gap
            line = maxOf(line, v.measuredHeight)
        }
    }
}
