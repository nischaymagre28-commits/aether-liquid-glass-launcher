package com.aetherglass.launcher

import android.graphics.*
import android.graphics.drawable.Drawable

/**
 * Reusable translucent Liquid Glass UI surface drawable used for Dock, Search Pill,
 * Folder overlay, Context Menus, and Glass Studio Settings cards.
 */
class LiquidGlassDrawable(
    private val cornerRadiusPx: Float,
    private val tintColor: Int = Color.argb(86, 232, 244, 255),
    private val darkGlass: Boolean = false,
    private val rimStrength: Float = 1.0f,
    private val drawShadow: Boolean = false,
    private val accentTint: Int = Color.argb(40, 120, 225, 255)
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val innerRect = RectF()
    private val sheenPath = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return

        val pad = if (drawShadow) 10f else 1.5f
        rect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad)
        val r = cornerRadiusPx.coerceAtMost(minOf(rect.width(), rect.height()) * 0.5f)

        if (drawShadow) {
            shadowPaint.color = Color.argb(72, 2, 6, 20)
            shadowPaint.maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
            val sRect = RectF(rect.left, rect.top + 5f, rect.right, rect.bottom + 7f)
            canvas.drawRoundRect(sRect, r, r, shadowPaint)
        }

        // Translucent liquid glass gradient body
        val alphaBase = Color.alpha(tintColor)
        val topColor = if (darkGlass) {
            Color.argb((alphaBase * 1.05f).toInt().coerceIn(0, 235), 24, 34, 58)
        } else {
            Color.argb((alphaBase * 1.15f).toInt().coerceIn(0, 235),
                minOf(255, Color.red(tintColor) + 22),
                minOf(255, Color.green(tintColor) + 24),
                minOf(255, Color.blue(tintColor) + 28))
        }
        val midColor = if (darkGlass) {
            Color.argb((alphaBase * 0.92f).toInt().coerceIn(0, 225), 14, 22, 42)
        } else {
            tintColor
        }
        val botColor = if (darkGlass) {
            Color.argb((alphaBase * 1.10f).toInt().coerceIn(0, 235), 18, 28, 52)
        } else {
            Color.argb((alphaBase * 0.85f).toInt().coerceIn(0, 225),
                (Color.red(accentTint) * 0.35f + Color.red(tintColor) * 0.65f).toInt(),
                (Color.green(accentTint) * 0.35f + Color.green(tintColor) * 0.65f).toInt(),
                (Color.blue(accentTint) * 0.35f + Color.blue(tintColor) * 0.65f).toInt())
        }
        fillPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(topColor, midColor, botColor),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Subtle curved top liquid sheen
        sheenPath.reset()
        sheenPath.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(sheenPath)
        val sheenH = rect.height() * 0.44f
        sheenPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + sheenH,
            intArrayOf(
                Color.argb((68 * rimStrength).toInt().coerceIn(0, 140), 255, 255, 255),
                Color.argb((12 * rimStrength).toInt().coerceIn(0, 45), 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + sheenH, sheenPaint)
        canvas.restore()

        // Outer bright refractive specular rim (diagonal light catch!)
        rimPaint.strokeWidth = 2.0f
        val aHi = (210 * rimStrength).toInt().coerceIn(0, 255)
        val aMid = (68 * rimStrength).toInt().coerceIn(0, 255)
        val aLo = (128 * rimStrength).toInt().coerceIn(0, 255)
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(aHi, 255, 255, 255),
                Color.argb(aMid, 165, 232, 255),
                Color.argb((aMid * 0.5f).toInt(), 210, 195, 255),
                Color.argb(aLo, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, rimPaint)

        // Inner micro-refraction lip for 3D thick glass depth
        innerRect.set(rect.left + 2.2f, rect.top + 2.2f, rect.right - 2.2f, rect.bottom - 2.2f)
        innerRimPaint.shader = LinearGradient(
            innerRect.left, innerRect.top, innerRect.right, innerRect.bottom,
            intArrayOf(
                Color.argb((42 * rimStrength).toInt().coerceIn(0, 120), 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb((28 * rimStrength).toInt().coerceIn(0, 90), 140, 240, 255)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, (r - 2f).coerceAtLeast(2f), (r - 2f).coerceAtLeast(2f), innerRimPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object GlassHelper {
    fun dp(ctx: android.content.Context, v: Float): Float =
        v * ctx.resources.displayMetrics.density

    fun sp(ctx: android.content.Context, v: Float): Float =
        v * ctx.resources.displayMetrics.scaledDensity

    fun createSuperellipsePath(size: Float, inset: Float, exponent: Float = 4.7f, steps: Int = 96): Path {
        val path = Path()
        val half = size * 0.5f
        val r = half - inset
        val invExp = 2.0 / exponent
        for (i in 0..steps) {
            val angle = (2.0 * Math.PI * i) / steps
            val ca = kotlin.math.cos(angle)
            val sa = kotlin.math.sin(angle)
            val x = half + (if (ca >= 0) 1.0 else -1.0) * Math.pow(kotlin.math.abs(ca), invExp).toFloat() * r
            val y = half + (if (sa >= 0) 1.0 else -1.0) * Math.pow(kotlin.math.abs(sa), invExp).toFloat() * r
            if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
        }
        path.close()
        return path
    }
}
