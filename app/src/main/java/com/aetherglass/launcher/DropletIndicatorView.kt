package com.aetherglass.launcher

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs

/**
 * Translucent Liquid Glass droplet page indicator:
 * Active droplet stretches smoothly like water/mercury bridging between dots as you scroll pages!
 */
class DropletIndicatorView(context: Context) : View(context) {

    var pageCount: Int = 1
        set(value) {
            field = value.coerceAtLeast(1)
            invalidate()
        }

    var pageProgress: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var isLightBackdrop: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.4f }
    private val activeRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pageCount <= 1) return

        val dotR = GlassHelper.dp(context, 3.8f)
        val gap = GlassHelper.dp(context, 14f)
        val totalW = (pageCount - 1) * gap + dotR * 2f
        val startX = (width - totalW) * 0.5f + dotR
        val cy = height * 0.5f

        for (i in 0 until pageCount) {
            val cx = startX + i * gap
            val dist = abs(pageProgress - i).coerceIn(0f, 1f)
            dotPaint.style = Paint.Style.FILL
            dotPaint.color = if (isLightBackdrop) {
                Color.argb((68 + (1 - dist) * 60).toInt(), 28, 62, 118)
            } else {
                Color.argb((72 + (1 - dist) * 60).toInt(), 220, 244, 255)
            }
            canvas.drawCircle(cx, cy, dotR * 0.9f, dotPaint)
        }

        // Stretched glowing liquid droplet pill connecting current & next dot!
        val clamped = pageProgress.coerceIn(0f, (pageCount - 1).toFloat())
        val frac = clamped - Math.floor(clamped.toDouble()).toFloat()
        val stretch = kotlin.math.sin(frac * Math.PI).toFloat() * gap * 0.85f
        val activeCx = startX + clamped * gap
        val halfW = dotR * 1.45f + stretch * 0.5f
        val activeH = dotR * 2.15f - stretch * 0.14f
        activeRect.set(activeCx - halfW, cy - activeH * 0.5f, activeCx + halfW, cy + activeH * 0.5f)

        dotPaint.shader = LinearGradient(
            activeRect.left, activeRect.top, activeRect.right, activeRect.bottom,
            if (isLightBackdrop) Color.argb(235, 32, 92, 185) else Color.argb(245, 255, 255, 255),
            if (isLightBackdrop) Color.argb(200, 62, 152, 224) else Color.argb(220, 145, 236, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(activeRect, activeH * 0.5f, activeH * 0.5f, dotPaint)
        dotPaint.shader = null

        rimPaint.color = Color.argb(220, 255, 255, 255)
        canvas.drawRoundRect(activeRect, activeH * 0.5f, activeH * 0.5f, rimPaint)
    }
}
