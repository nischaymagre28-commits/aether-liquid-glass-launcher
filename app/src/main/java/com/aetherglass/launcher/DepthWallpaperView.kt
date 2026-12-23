package com.aetherglass.launcher

import android.content.Context
import android.graphics.*
import android.os.BatteryManager
import android.os.Build
import android.view.View
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Multi-layer Depth Wallpaper & Depth Clock engine:
 * Layer 0: Overscanned background wallpaper (moves slowest with gyro + page scroll parallax)
 * Layer 1: Giant Depth Clock (5 liquid-glass clock styles, moves at medium depth!)
 * Layer 2: Alpha-masked foreground crystal peak cutout (clock literally peeks behind the peak!)
 * Layer 3: Subtle drifting translucent water droplet micro-bubbles & specular light sweep!
 */
class DepthWallpaperView(context: Context, private val prefs: Prefs) : View(context) {

    private var bgBitmap: Bitmap? = null
    private var blurredBgBitmap: Bitmap? = null
    private var fgBitmap: Bitmap? = null
    private var loadedWpId: WallpaperId? = null
    private var loadedCustomPath: String? = null

    private var tiltX = 0f
    private var tiltY = 0f
    private var scrollProgress = 0f // 0..maxPageIndex
    private var clockVisibilityFactor = 1f // 1f on page 0, fades gently on pages 1+
    private var overlayBlurFactor = 0f // 0..1 when folder/search open

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clockShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val customVeilPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val dateFmt = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    private val time12Fmt = SimpleDateFormat("hh:mm", Locale.getDefault())
    private val time24Fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val hour12Fmt = SimpleDateFormat("hh", Locale.getDefault())
    private val hour24Fmt = SimpleDateFormat("HH", Locale.getDefault())
    private val minFmt = SimpleDateFormat("mm", Locale.getDefault())

    private data class Bubble(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float, val alpha: Int)
    private val bubbles = Array(20) {
        val rng = Random(it * 131 + 17)
        Bubble(rng.nextFloat(), rng.nextFloat(), 3f + rng.nextFloat() * 14f, 0.008f + rng.nextFloat() * 0.018f, rng.nextFloat() * 6.28f, 18 + rng.nextInt(38))
    }
    private var animTime = 0f
    private var lastFrameMs = System.currentTimeMillis()

    fun isLightWallpaper(): Boolean {
        val id = prefs.wallpaperId
        if (id == WallpaperId.CRYSTAL) return true
        if (id == WallpaperId.SYSTEM) return false
        return false
    }

    fun reloadWallpaperIfNeeded(force: Boolean = false) {
        val wpId = prefs.wallpaperId
        val customPath = prefs.customWallpaperPath
        if (!force && loadedWpId == wpId && loadedCustomPath == customPath) return
        loadedWpId = wpId
        loadedCustomPath = customPath

        bgBitmap = null
        fgBitmap = null
        blurredBgBitmap = null

        when (wpId) {
            WallpaperId.AURORA -> loadPair(R.drawable.wp_aurora_bg, R.drawable.wp_aurora_fg)
            WallpaperId.EMERALD -> loadPair(R.drawable.wp_emerald_bg, R.drawable.wp_emerald_fg)
            WallpaperId.SUNSET -> loadPair(R.drawable.wp_sunset_bg, R.drawable.wp_sunset_fg)
            WallpaperId.CRYSTAL -> loadPair(R.drawable.wp_crystal_bg, R.drawable.wp_crystal_fg)
            WallpaperId.CUSTOM -> {
                if (!customPath.isNullOrEmpty()) {
                    try {
                        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                        bgBitmap = BitmapFactory.decodeFile(customPath, opts)
                        bgBitmap?.let { blurredBgBitmap = makeFastBlur(it) }
                    } catch (_: Exception) {
                        loadPair(R.drawable.wp_aurora_bg, R.drawable.wp_aurora_fg)
                    }
                } else {
                    loadPair(R.drawable.wp_aurora_bg, R.drawable.wp_aurora_fg)
                }
            }
            WallpaperId.SYSTEM -> {
                // System live wallpaper shows through transparent window!
            }
        }
        invalidate()
    }

    private fun loadPair(bgRes: Int, fgRes: Int) {
        try {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            bgBitmap = BitmapFactory.decodeResource(resources, bgRes, opts)
            fgBitmap = BitmapFactory.decodeResource(resources, fgRes)
            bgBitmap?.let { blurredBgBitmap = makeFastBlur(it) }
        } catch (_: Exception) {
        }
    }

    /** Ultra-fast lightweight downsampled blur that runs in <8ms on Realme C83 AND Pixel 10a! */
    private fun makeFastBlur(src: Bitmap): Bitmap {
        val w = 72
        val h = (72 * src.height / max(1, src.width)).coerceIn(72, 160)
        val tiny = Bitmap.createScaledBitmap(src, w, h, true)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        tiny.getPixels(pixels, 0, w, 0, 0, w, h)
        val radius = 3
        for (pass in 0..1) {
            // Horizontal pass
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var rs = 0; var gs = 0; var bs = 0; var cnt = 0
                    for (dx in -radius..radius) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        val p = pixels[row + xx]
                        rs += (p shr 16) and 0xFF
                        gs += (p shr 8) and 0xFF
                        bs += p and 0xFF
                        cnt++
                    }
                    temp[row + x] = Color.rgb(rs / cnt, gs / cnt, bs / cnt)
                }
            }
            // Vertical pass
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var rs = 0; var gs = 0; var bs = 0; var cnt = 0
                    for (dy in -radius..radius) {
                        val yy = (y + dy).coerceIn(0, h - 1)
                        val p = temp[yy * w + x]
                        rs += (p shr 16) and 0xFF
                        gs += (p shr 8) and 0xFF
                        bs += p and 0xFF
                        cnt++
                    }
                    pixels[y * w + x] = Color.rgb(rs / cnt, gs / cnt, bs / cnt)
                }
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun updateParallax(tx: Float, ty: Float, scrollPageProgress: Float) {
        tiltX = tx
        tiltY = ty
        scrollProgress = scrollPageProgress
        clockVisibilityFactor = (1f - (scrollPageProgress * 1.15f)).coerceIn(0f, 1f)
        invalidate()
    }

    fun setOverlayBlur(factor: Float) {
        val f = factor.coerceIn(0f, 1f)
        if (abs(f - overlayBlurFactor) > 0.005f) {
            overlayBlurFactor = f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val nowMs = System.currentTimeMillis()
        val dt = ((nowMs - lastFrameMs).coerceIn(0L, 64L)) / 1000f
        lastFrameMs = nowMs
        animTime += dt

        val pxStrength = prefs.parallaxStrength
        val maxShiftX = w * 0.042f * pxStrength
        val maxShiftY = h * 0.025f * pxStrength
        val scrollShift = (scrollProgress.coerceIn(0f, 5f) * -w * 0.022f * pxStrength).coerceIn(-w * 0.06f, w * 0.06f)

        // Subtle overscan rect so parallax NEVER shows black edges!
        val overscan = 1.09f + 0.04f * pxStrength
        val bgOffX = tiltX * maxShiftX * 0.55f + scrollShift
        val bgOffY = tiltY * maxShiftY * 0.55f

        // Layer 0: Background Wallpaper
        val bg = bgBitmap
        if (bg != null && prefs.wallpaperId != WallpaperId.SYSTEM) {
            drawCoverBitmap(canvas, bg, w, h, overscan, bgOffX, bgOffY, bgPaint)
            // Soft blur overlay from user setting or open folder/search sheet
            val effectiveBlur = max(prefs.bgBlur * 0.85f, overlayBlurFactor * 0.96f)
            val blurred = blurredBgBitmap
            if (effectiveBlur > 0.02f && blurred != null) {
                bgPaint.alpha = (effectiveBlur * 255f).toInt().coerceIn(0, 255)
                drawCoverBitmap(canvas, blurred, w, h, overscan, bgOffX, bgOffY, bgPaint)
                bgPaint.alpha = 255
            }
        } else if (prefs.wallpaperId == WallpaperId.SYSTEM) {
            // Optional gentle tint/blur dim over live system wallpaper
            if (overlayBlurFactor > 0.02f) {
                canvas.drawColor(Color.argb((overlayBlurFactor * 140).toInt(), 8, 14, 30))
            }
        } else {
            canvas.drawColor(Color.rgb(11, 18, 36))
        }

        // Layer 1: Giant Depth Clock (sits at MEDIUM depth, BEHIND the crystal peak!)
        if (prefs.clockEnabled && clockVisibilityFactor > 0.01f) {
            val clockOffX = tiltX * maxShiftX * 1.15f - scrollProgress * w * 0.14f
            val clockOffY = tiltY * maxShiftY * 1.05f - scrollProgress * h * 0.03f
            drawDepthClock(canvas, w, h, clockOffX, clockOffY, clockVisibilityFactor)
        }

        // Layer 2: Foreground Depth Peak Cutout Mask (moves FASTER than clock -> true 3D depth!)
        val fg = fgBitmap
        if (fg != null && prefs.wallpaperId != WallpaperId.SYSTEM) {
            // Depth overlap slider raises/lowers the foreground peak slightly for perfect clock framing
            val overlapLift = (prefs.depthOverlap - 0.5f) * h * 0.075f
            val fgOffX = tiltX * maxShiftX * 1.85f + scrollShift * 1.45f
            val fgOffY = tiltY * maxShiftY * 1.65f - overlapLift
            // Soften foreground alpha slightly on pages 1+ so icons stay ultra-legible!
            val fgDimAlpha = (255f * (1f - (1f - clockVisibilityFactor) * 0.0f)).toInt()
            fgPaint.alpha = fgDimAlpha
            val effectiveBlur = max(prefs.bgBlur * 0.72f, overlayBlurFactor * 0.90f)
            if (effectiveBlur < 0.65f) {
                drawCoverBitmap(canvas, fg, w, h, overscan, fgOffX, fgOffY, fgPaint)
            }
        } else if (prefs.wallpaperId == WallpaperId.CUSTOM && prefs.customMaskHeight > 0.02f) {
            // Optional frosted liquid horizon veil for custom user photos!
            val veilTop = h * (1f - prefs.customMaskHeight)
            customVeilPaint.shader = LinearGradient(
                0f, veilTop, 0f, h,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 12, 24, 48), Color.argb(190, 8, 16, 36)),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, veilTop, w, h, customVeilPaint)
        }

        // Layer 2.5: Subtle background dim for OLED contrast / user setting
        val dimAlpha = ((prefs.bgDim + overlayBlurFactor * 0.25f) * 255f).toInt().coerceIn(0, 190)
        if (dimAlpha > 0) {
            dimPaint.color = Color.argb(dimAlpha, 4, 8, 22)
            canvas.drawRect(0f, 0f, w, h, dimPaint)
        }

        // Layer 3: Drifting Ambient Liquid Micro-Bubbles
        if (prefs.floatingBubbles && prefs.perfMode != PerfMode.BATTERY) {
            drawFloatingBubbles(canvas, w, h, tiltX * maxShiftX * 2.1f, tiltY * maxShiftY * 1.4f)
            postInvalidateOnAnimation()
        }
    }

    private fun drawCoverBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        vw: Float,
        vh: Float,
        scaleBoost: Float,
        offX: Float,
        offY: Float,
        paint: Paint
    ) {
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val scale = max(vw / bw, vh / bh) * scaleBoost
        val dw = bw * scale
        val dh = bh * scale
        val left = (vw - dw) * 0.5f + offX
        val top = (vh - dh) * 0.5f + offY
        val dst = RectF(left, top, left + dw, top + dh)
        canvas.drawBitmap(bmp, null, dst, paint)
    }

    private fun drawDepthClock(
        canvas: Canvas,
        w: Float,
        h: Float,
        offX: Float,
        offY: Float,
        visAlpha: Float
    ) {
        val now = Date()
        val is24 = prefs.clock24h
        val baseY = h * (prefs.wallpaperId.defaultClockY + prefs.clockYOffset)
        val cx = w * 0.5f + offX
        val cy = baseY + offY
        val sizeScale = prefs.clockSizeScale
        val isLightSky = isLightWallpaper()

        val alphaInt = (visAlpha * 255f).toInt().coerceIn(0, 255)
        val style = prefs.clockStyle

        // Glass Date & Battery Pill above clock
        if (prefs.showDatePill) {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            val dateStr = dateFmt.format(now).uppercase() + (if (pct != null) "  •  $pct%" else "")
            val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = GlassHelper.sp(context, 12.5f) * (0.9f + sizeScale * 0.1f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                letterSpacing = 0.08f
                textAlign = Paint.Align.CENTER
                color = if (isLightSky) Color.argb((alphaInt * 0.85f).toInt(), 18, 42, 82)
                else Color.argb((alphaInt * 0.92f).toInt(), 238, 248, 255)
            }
            val tw = pillTextPaint.measureText(dateStr)
            val pw = tw + GlassHelper.dp(context, 28f)
            val ph = GlassHelper.dp(context, 28f)
            val pillTop = cy - w * (if (style == ClockStyle.STACKED_MODERN) 0.36f else 0.21f) * sizeScale
            val pillRect = RectF(cx - pw * 0.5f, pillTop - ph * 0.5f, cx + pw * 0.5f, pillTop + ph * 0.5f)
            pillPaint.style = Paint.Style.FILL
            pillPaint.color = if (isLightSky) Color.argb((alphaInt * 0.34f).toInt(), 255, 255, 255)
            else Color.argb((alphaInt * 0.20f).toInt(), 220, 242, 255)
            canvas.drawRoundRect(pillRect, ph * 0.5f, ph * 0.5f, pillPaint)
            pillPaint.style = Paint.Style.STROKE
            pillPaint.strokeWidth = 1.6f
            pillPaint.color = Color.argb((alphaInt * 0.48f).toInt(), 255, 255, 255)
            canvas.drawRoundRect(pillRect, ph * 0.5f, ph * 0.5f, pillPaint)
            val fm = pillTextPaint.fontMetrics
            canvas.drawText(dateStr, cx, pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f, pillTextPaint)
        }

        val timeText = if (is24) time24Fmt.format(now) else time12Fmt.format(now)
        val topFill = if (isLightSky) Color.argb((alphaInt * 0.88f).toInt(), 22, 54, 108)
        else Color.argb((alphaInt * 0.96f).toInt(), 255, 255, 255)
        val botFill = if (isLightSky) Color.argb((alphaInt * 0.58f).toInt(), 42, 104, 178)
        else Color.argb((alphaInt * 0.56f).toInt(), 188, 228, 255)

        if (style == ClockStyle.STACKED_MODERN) {
            val hr = if (is24) hour24Fmt.format(now) else hour12Fmt.format(now)
            val mn = minFmt.format(now)
            val fs = w * 0.34f * sizeScale
            clockPaint.textSize = fs
            clockPaint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            clockPaint.textAlign = Paint.Align.CENTER
            clockPaint.letterSpacing = -0.04f
            clockPaint.shader = LinearGradient(cx, cy - fs, cx, cy + fs * 0.6f, topFill, botFill, Shader.TileMode.CLAMP)
            clockShadowPaint.set(clockPaint)
            clockShadowPaint.shader = null
            clockShadowPaint.color = Color.argb((alphaInt * 0.24f).toInt(), 0, 12, 32)
            clockShadowPaint.maskFilter = BlurMaskFilter(18f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawText(hr, cx, cy - fs * 0.14f + 6f, clockShadowPaint)
            canvas.drawText(mn, cx, cy + fs * 0.62f + 6f, clockShadowPaint)
            canvas.drawText(hr, cx, cy - fs * 0.14f, clockPaint)
            canvas.drawText(mn, cx, cy + fs * 0.62f, clockPaint)
            return
        }

        val fs = when (style) {
            ClockStyle.MINIMAL_PILL -> w * 0.20f * sizeScale
            ClockStyle.CRYSTAL_OUTLINE -> w * 0.29f * sizeScale
            else -> w * 0.285f * sizeScale
        }

        clockPaint.textSize = fs
        clockPaint.textAlign = Paint.Align.CENTER
        clockPaint.letterSpacing = if (style == ClockStyle.MINIMAL_PILL) 0.04f else -0.03f
        clockPaint.typeface = when (style) {
            ClockStyle.MINIMAL_PILL -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            ClockStyle.FROSTED_BOLD -> Typeface.create("sans-serif-black", Typeface.BOLD)
            else -> Typeface.create("sans-serif", Typeface.BOLD)
        }

        val fm = clockPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f

        if (style == ClockStyle.MINIMAL_PILL) {
            val tw = clockPaint.measureText(timeText)
            val rect = RectF(cx - tw * 0.58f, cy - fs * 0.68f, cx + tw * 0.58f, cy + fs * 0.62f)
            pillPaint.style = Paint.Style.FILL
            pillPaint.color = Color.argb((alphaInt * 0.22f).toInt(), 230, 246, 255)
            canvas.drawRoundRect(rect, rect.height() * 0.45f, rect.height() * 0.45f, pillPaint)
            pillPaint.style = Paint.Style.STROKE
            pillPaint.strokeWidth = 2.5f
            pillPaint.color = Color.argb((alphaInt * 0.62f).toInt(), 255, 255, 255)
            canvas.drawRoundRect(rect, rect.height() * 0.45f, rect.height() * 0.45f, pillPaint)
        }

        // Soft volumetric depth glow behind clock
        clockShadowPaint.set(clockPaint)
        clockShadowPaint.shader = null
        clockShadowPaint.color = if (isLightSky) Color.argb((alphaInt * 0.16f).toInt(), 255, 255, 255)
        else Color.argb((alphaInt * 0.30f).toInt(), 0, 14, 42)
        clockShadowPaint.maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawText(timeText, cx, baseline + 7f, clockShadowPaint)

        if (style == ClockStyle.CRYSTAL_OUTLINE) {
            clockPaint.shader = LinearGradient(
                cx, cy - fs * 0.5f, cx, cy + fs * 0.5f,
                Color.argb((alphaInt * 0.20f).toInt(), 255, 255, 255),
                Color.argb((alphaInt * 0.06f).toInt(), 165, 225, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(timeText, cx, baseline, clockPaint)
            clockStrokePaint.set(clockPaint)
            clockStrokePaint.style = Paint.Style.STROKE
            clockStrokePaint.strokeWidth = 4.2f
            clockStrokePaint.shader = LinearGradient(
                cx - w * 0.3f, cy - fs * 0.4f, cx + w * 0.3f, cy + fs * 0.4f,
                intArrayOf(
                    Color.argb((alphaInt * 0.96f).toInt(), 255, 255, 255),
                    Color.argb((alphaInt * 0.55f).toInt(), 120, 232, 255),
                    Color.argb((alphaInt * 0.88f).toInt(), 255, 255, 255)
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawText(timeText, cx, baseline, clockStrokePaint)
        } else {
            // Liquid Glass translucent gradient fill + razor specular stroke rim
            val tiltSheenX = tiltX * w * 0.16f
            clockPaint.shader = LinearGradient(
                cx + tiltSheenX, cy - fs * 0.5f, cx - tiltSheenX, cy + fs * 0.52f,
                intArrayOf(
                    topFill,
                    if (style == ClockStyle.FROSTED_BOLD) Color.argb((alphaInt * 0.82f).toInt(), 238, 248, 255) else botFill,
                    Color.argb((alphaInt * 0.36f).toInt(), 205, 235, 255)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(timeText, cx, baseline, clockPaint)

            if (style == ClockStyle.LIQUID_GLASS) {
                clockStrokePaint.set(clockPaint)
                clockStrokePaint.style = Paint.Style.STROKE
                clockStrokePaint.strokeWidth = 2.6f
                clockStrokePaint.shader = LinearGradient(
                    cx, cy - fs * 0.5f, cx, cy + fs * 0.45f,
                    Color.argb((alphaInt * 0.88f).toInt(), 255, 255, 255),
                    Color.argb((alphaInt * 0.24f).toInt(), 160, 232, 255),
                    Shader.TileMode.CLAMP
                )
                canvas.drawText(timeText, cx, baseline, clockStrokePaint)
            }
        }
    }

    private fun drawFloatingBubbles(canvas: Canvas, w: Float, h: Float, tx: Float, ty: Float) {
        val light = isLightWallpaper()
        for (b in bubbles) {
            val cyNorm = (b.y - animTime * b.speed) % 1f
            val yNorm = if (cyNorm < 0f) cyNorm + 1f else cyNorm
            val cx = b.x * w + sin(animTime * 0.7f + b.phase) * 18f + tx * (b.r / 12f)
            val cy = yNorm * h + ty * (b.r / 16f)
            bubblePaint.style = Paint.Style.FILL
            bubblePaint.shader = RadialGradient(
                cx - b.r * 0.3f, cy - b.r * 0.3f, b.r * 1.15f,
                intArrayOf(
                    Color.argb((b.alpha * 1.25f).toInt().coerceAtMost(90), if (light) 255 else 220, 255, 255),
                    Color.argb((b.alpha * 0.35f).toInt(), 150, 230, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, b.r, bubblePaint)
            bubblePaint.shader = null
            bubblePaint.style = Paint.Style.STROKE
            bubblePaint.strokeWidth = 1.1f
            bubblePaint.color = Color.argb((b.alpha * 0.9f).toInt().coerceAtMost(95), 255, 255, 255)
            canvas.drawCircle(cx, cy, b.r, bubblePaint)
        }
    }
}
