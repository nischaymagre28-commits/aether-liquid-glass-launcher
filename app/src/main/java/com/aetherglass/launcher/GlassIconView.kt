package com.aetherglass.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Animated Liquid Glass Icon Tile:
 * - Renders cached 3D refractive glass crystal bitmap (or translucent glass folder with 4 mini icons)
 * - Continuous organic water-float breathing drift (phase-offset per icon)
 * - Real-time gyroscope-driven diagonal specular shimmer sweep
 * - Squishy water-droplet spring squash/stretch animation on press & launch
 * - Edit/Jiggle mode liquid wobble
 */
class GlassIconView(
    context: Context,
    private val prefs: Prefs,
    private val iconEngine: LiquidGlassIconEngine
) : View(context) {

    var item: HomeItem? = null
        private set

    var showLabel: Boolean = true
    var isLightBackdrop: Boolean = false
    var isInDock: Boolean = false
    var editMode: Boolean = false
        set(value) {
            field = value
            if (value) postInvalidateOnAnimation() else invalidate()
        }

    private var iconBitmap: Bitmap? = null
    private val folderBitmaps = arrayOfNulls<Bitmap>(4)
    private var accentColor: Int = Color.rgb(72, 185, 255)
    private var fadeAlpha: Float = 0f

    private var pressScaleX = 1f
    private var pressScaleY = 1f
    private var pressAnimator: ValueAnimator? = null
    private var iconFadeAnim: ValueAnimator? = null

    private var tiltX = 0f
    private var tiltY = 0f
    private var phaseOffset = 0f
    private var iconSizePx = 160

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val labelShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconRect = RectF()
    private val sheenClipPath = Path()
    private var lastBoundId: String? = null
    private var lastBoundConfigVersion: Long = -1L

    fun bind(homeItem: HomeItem, targetBitmapSizePx: Int, forceReload: Boolean = false) {
        val cfgVer = prefs.configVersion
        if (!forceReload && lastBoundId == homeItem.stableId && lastBoundConfigVersion == cfgVer && iconSizePx == targetBitmapSizePx) {
            return
        }
        item = homeItem
        iconSizePx = targetBitmapSizePx
        lastBoundId = homeItem.stableId
        lastBoundConfigVersion = cfgVer
        phaseOffset = (abs(homeItem.stableId.hashCode()) % 628) / 100f

        when (homeItem) {
            is HomeItem.App -> {
                iconBitmap = null
                fadeAlpha = 0f
                iconEngine.loadIconAsync(homeItem, targetBitmapSizePx) { bmp, accent ->
                    if (item?.stableId == homeItem.stableId) {
                        iconBitmap = bmp
                        accentColor = accent
                        animateFadeIn()
                    }
                }
            }
            is HomeItem.Folder -> {
                for (i in 0 until 4) folderBitmaps[i] = null
                fadeAlpha = 1f
                accentColor = Color.rgb(120, 200, 255)
                homeItem.apps.take(4).forEachIndexed { idx, app ->
                    iconEngine.loadIconAsync(app, (targetBitmapSizePx * 0.55f).toInt().coerceAtLeast(64)) { bmp, accent ->
                        if (item?.stableId == homeItem.stableId) {
                            folderBitmaps[idx] = bmp
                            if (idx == 0) accentColor = accent
                            invalidate()
                        }
                    }
                }
            }
        }
        invalidate()
    }

    private fun animateFadeIn() {
        iconFadeAnim?.cancel()
        iconFadeAnim = ValueAnimator.ofFloat(fadeAlpha, 1f).apply {
            duration = 220L
            addUpdateListener {
                fadeAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setTilt(tx: Float, ty: Float) {
        tiltX = tx
        tiltY = ty
        if (prefs.animMode != AnimMode.CALM) {
            invalidate()
        }
    }

    fun animatePressDown() {
        pressAnimator?.cancel()
        val bounce = prefs.springBounce
        pressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 140L
            addUpdateListener {
                val t = it.animatedValue as Float
                // Liquid droplet squash slightly wider when pressed!
                pressScaleX = 1f - 0.08f * t
                pressScaleY = 1f - 0.13f * t
                invalidate()
            }
            start()
        }
        if (bounce > 0.5f) invalidate()
    }

    fun animatePressUp(onComplete: (() -> Unit)? = null) {
        pressAnimator?.cancel()
        val startX = pressScaleX
        val startY = pressScaleY
        val overshoot = 1.6f + prefs.springBounce * 2.2f
        pressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (280L + (prefs.springBounce * 120L).toLong())
            interpolator = OvershootInterpolator(overshoot)
            addUpdateListener {
                val t = it.animatedValue as Float
                pressScaleX = startX + (1f - startX) * t
                pressScaleY = startY + (1f - startY) * t
                invalidate()
            }
            start()
        }
        onComplete?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cur = item ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val showLbl = showLabel && !isInDock && prefs.showLabels
        val labelSpace = if (showLbl) GlassHelper.dp(context, 19f) else 0f
        val availW = w * 0.90f
        val availH = (h - labelSpace) * 0.92f
        val drawSize = minOf(availW, availH) * prefs.iconSizeScale.coerceIn(0.75f, 1.12f)
        val cx = w * 0.5f
        val cy = (h - labelSpace) * 0.50f

        val nowSec = (System.nanoTime() / 1_000_000_000.0)
        val animMode = prefs.animMode
        val perfOk = prefs.perfMode != PerfMode.BATTERY

        var floatDy = 0f
        var floatScale = 1f
        var wobbleDeg = 0f
        if (perfOk && (animMode == AnimMode.FLOAT_TILT || animMode == AnimMode.SHIMMER)) {
            floatDy = sin(nowSec * 1.65 + phaseOffset).toFloat() * GlassHelper.dp(context, 1.8f)
            floatScale = 1f + sin(nowSec * 1.25 + phaseOffset * 1.4).toFloat() * 0.014f
        }
        if (editMode) {
            wobbleDeg = sin(nowSec * 14.0 + phaseOffset * 3.0).toFloat() * 2.8f
        }

        val effCx = cx + (if (animMode == AnimMode.FLOAT_TILT || animMode == AnimMode.TILT_ONLY) tiltX * GlassHelper.dp(context, 2.2f) else 0f)
        val effCy = cy + floatDy + (if (animMode == AnimMode.FLOAT_TILT || animMode == AnimMode.TILT_ONLY) tiltY * GlassHelper.dp(context, 1.8f) else 0f)

        iconRect.set(
            effCx - drawSize * 0.5f,
            effCy - drawSize * 0.5f,
            effCx + drawSize * 0.5f,
            effCy + drawSize * 0.5f
        )

        canvas.save()
        canvas.translate(effCx, effCy)
        canvas.rotate(wobbleDeg)
        canvas.scale(pressScaleX * floatScale, pressScaleY * floatScale)
        canvas.translate(-effCx, -effCy)

        // Ambient colored glass ground refraction shadow (subtle jewel glow underneath!)
        val shOffY = drawSize * 0.075f
        shadowPaint.shader = RadialGradient(
            effCx, effCy + shOffY + drawSize * 0.24f, drawSize * 0.52f,
            intArrayOf(
                Color.argb(if (isInDock) 72 else 82, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.argb(46, 0, 0, 14),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(
            RectF(effCx - drawSize * 0.44f, effCy + drawSize * 0.28f, effCx + drawSize * 0.44f, effCy + drawSize * 0.62f),
            shadowPaint
        )

        // Draw icon or liquid glass folder
        when (cur) {
            is HomeItem.App -> {
                val bmp = iconBitmap
                if (bmp != null && !bmp.isRecycled) {
                    bmpPaint.alpha = (fadeAlpha * 255f).toInt().coerceIn(0, 255)
                    canvas.drawBitmap(bmp, null, iconRect, bmpPaint)
                } else {
                    drawPlaceholderGlassCube(canvas, iconRect)
                }
            }
            is HomeItem.Folder -> {
                drawLiquidFolder(canvas, iconRect)
            }
        }

        // Dynamic live specular shimmer sweep driven by gyroscope tilt & continuous gentle time wave!
        if (perfOk && animMode != AnimMode.CALM && fadeAlpha > 0.35f) {
            val inset = drawSize * 0.035f
            val exp = 6.0f - prefs.cornerRoundness * 3.2f
            canvas.save()
            canvas.translate(iconRect.left, iconRect.top)
            sheenClipPath.reset()
            sheenClipPath.addPath(GlassHelper.createSuperellipsePath(drawSize, inset, exp, 44))
            canvas.clipPath(sheenClipPath)

            val sweepWave = if (animMode == AnimMode.SHIMMER || animMode == AnimMode.FLOAT_TILT) {
                ((nowSec * 0.28 + phaseOffset * 0.19) % 1.8 - 0.4).toFloat()
            } else {
                0.5f
            }
            val pos = drawSize * (sweepWave + tiltX * 0.42f + tiltY * 0.18f)
            val sheenAlpha = (46f * prefs.specularStrength).toInt().coerceIn(10, 88)
            sheenPaint.shader = LinearGradient(
                pos - drawSize * 0.24f, 0f,
                pos + drawSize * 0.24f, drawSize * 0.85f,
                intArrayOf(Color.TRANSPARENT, Color.argb(sheenAlpha, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, drawSize, drawSize, sheenPaint)
            canvas.restore()
        }

        // Edit mode frosted glass indicator dot
        if (editMode && cur is HomeItem.App && !cur.isInternalSettings) {
            val br = GlassHelper.dp(context, 9.5f)
            val bx = iconRect.left + br * 0.55f
            val by = iconRect.top + br * 0.55f
            badgePaint.style = Paint.Style.FILL
            badgePaint.color = Color.argb(210, 235, 245, 255)
            canvas.drawCircle(bx, by, br, badgePaint)
            badgePaint.style = Paint.Style.STROKE
            badgePaint.strokeWidth = 2.6f
            badgePaint.color = Color.rgb(30, 50, 80)
            canvas.drawLine(bx - br * 0.42f, by, bx + br * 0.42f, by, badgePaint)
        }

        canvas.restore()

        // Crisp translucent label beneath icon
        if (showLbl) {
            val lblY = iconRect.bottom + GlassHelper.dp(context, 13.5f)
            val text = ellipsize(cur.label, w * 0.94f)
            labelPaint.textSize = GlassHelper.sp(context, 11.2f)
            labelPaint.color = if (isLightBackdrop) Color.argb(235, 16, 36, 72) else Color.argb(242, 246, 251, 255)
            labelShadowPaint.set(labelPaint)
            labelShadowPaint.color = if (isLightBackdrop) Color.argb(110, 255, 255, 255) else Color.argb(150, 4, 8, 22)
            canvas.drawText(text, cx, lblY + 1.8f, labelShadowPaint)
            canvas.drawText(text, cx, lblY, labelPaint)
        }

        // Keep fluid animations alive only when visible & animation enabled
        if (perfOk && isAttachedToWindow && (editMode || animMode == AnimMode.FLOAT_TILT || animMode == AnimMode.SHIMMER)) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawPlaceholderGlassCube(canvas: Canvas, rect: RectF) {
        val sz = rect.width()
        canvas.save()
        canvas.translate(rect.left, rect.top)
        val p = GlassHelper.createSuperellipsePath(sz, sz * 0.03f, 4.7f, 40)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, sz, sz, Color.argb(115, 180, 230, 255), Color.argb(65, 90, 140, 210), Shader.TileMode.CLAMP)
        }
        canvas.drawPath(p, fill)
        rimPaint.strokeWidth = 2.2f
        rimPaint.color = Color.argb(170, 255, 255, 255)
        canvas.drawPath(p, rimPaint)
        canvas.restore()
    }

    private fun drawLiquidFolder(canvas: Canvas, rect: RectF) {
        val sz = rect.width()
        val exp = 6.0f - prefs.cornerRoundness * 3.2f
        canvas.save()
        canvas.translate(rect.left, rect.top)
        val sq = GlassHelper.createSuperellipsePath(sz, sz * 0.035f, exp, 56)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, sz, sz,
                intArrayOf(
                    Color.argb(122, 235, 248, 255),
                    Color.argb(72, 180, 222, 255),
                    Color.argb(98, 165, 200, 248)
                ),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(sq, bg)

        // Draw up to 4 mini liquid glass icons inside!
        val pad = sz * 0.16f
        val gap = sz * 0.06f
        val cell = (sz - pad * 2f - gap) * 0.5f
        for (i in 0 until 4) {
            val bmp = folderBitmaps[i] ?: continue
            val col = i % 2
            val row = i / 2
            val l = pad + col * (cell + gap)
            val t = pad + row * (cell + gap)
            bmpPaint.alpha = 248
            canvas.drawBitmap(bmp, null, RectF(l, t, l + cell, t + cell), bmpPaint)
        }

        // Outer thick crystal rim
        rimPaint.strokeWidth = sz * 0.025f
        rimPaint.shader = LinearGradient(
            0f, 0f, sz, sz,
            intArrayOf(Color.argb(235, 255, 255, 255), Color.argb(70, 145, 235, 255), Color.argb(175, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(sq, rimPaint)
        rimPaint.shader = null
        canvas.restore()
    }

    private fun ellipsize(text: String, maxW: Float): String {
        labelPaint.textSize = GlassHelper.sp(context, 11.2f)
        if (labelPaint.measureText(text) <= maxW) return text
        var end = text.length - 1
        while (end > 2 && labelPaint.measureText(text.substring(0, end) + "…") > maxW) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }
}
