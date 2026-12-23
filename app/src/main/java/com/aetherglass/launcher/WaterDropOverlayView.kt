package com.aetherglass.launcher

import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time interactive Water Drop ripple & splash overlay.
 * Renders concentric refractive meniscus rings + micro-droplet splashes on every tap/swipe,
 * gliding smoothly at 120Hz (Pixel 10a) and 144Hz (Realme C83)!
 * Uses AGSL RuntimeShader enhancement on API 33+ (Android 13-17) with safe Canvas fallback.
 */
class WaterDropOverlayView(context: Context, private val prefs: Prefs) : View(context) {

    private data class Ripple(
        val x: Float,
        val y: Float,
        val startMs: Long,
        val durationMs: Long,
        val maxRadius: Float,
        val accentColor: Int,
        val isSplash: Boolean
    )

    private data class Droplet(
        val x: Float,
        val y: Float,
        val vx: Float,
        val vy: Float,
        val r: Float,
        val startMs: Long,
        val lifeMs: Long
    )

    private val ripples = mutableListOf<Ripple>()
    private val droplets = mutableListOf<Droplet>()

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var shaderPaint: Paint? = null
    private var agslShader: RuntimeShader? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        initAgslIfSupported()
    }

    private fun initAgslIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                // Crisp AGSL caustic ring highlight shader for Android 13+ GPUs (Pixel 10a & Realme C83!)
                val src = """
                    uniform float2 uCenter;
                    uniform float uRadius;
                    uniform float uWidth;
                    uniform float uAlpha;
                    half4 main(float2 fragCoord) {
                        float d = distance(fragCoord, uCenter);
                        float ring = exp(-pow((d - uRadius) / max(uWidth, 1.0), 2.0));
                        float inner = exp(-pow((d - (uRadius - uWidth * 1.4)) / max(uWidth * 0.8, 1.0), 2.0));
                        float angle = atan(fragCoord.y - uCenter.y, fragCoord.x - uCenter.x);
                        float spec = 0.55 + 0.45 * cos(angle + 2.35);
                        half3 col = half3(0.75, 0.96, 1.0) * half(ring * spec) + half3(1.0, 0.84, 1.0) * half(inner * 0.45);
                        half a = half(clamp((ring * spec + inner * 0.35) * uAlpha, 0.0, 1.0));
                        return half4(col * a, a);
                    }
                """.trimIndent()
                val sh = RuntimeShader(src)
                agslShader = sh
                shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sh }
            } catch (_: Throwable) {
                // Gracefully fall back to multi-ring Canvas optics on any driver quirk
                agslShader = null
                shaderPaint = null
            }
        }
    }

    fun spawnRipple(x: Float, y: Float, maxRadius: Float = 240f, accentColor: Int = Color.rgb(120, 232, 255), splash: Boolean = false) {
        if (!prefs.waterRippleEnabled) return
        val now = System.currentTimeMillis()
        val strength = prefs.waterRippleStrength
        if (ripples.size > 14) ripples.removeAt(0)
        ripples.add(Ripple(x, y, now, if (splash) 620L else 540L, maxRadius * strength, accentColor, splash))
        if (splash && prefs.perfMode != PerfMode.BATTERY) {
            val count = 8
            for (i in 0 until count) {
                val ang = (Math.PI * 2.0 * i / count) + (Math.random() - 0.5) * 0.35
                val spd = (240f + Math.random().toFloat() * 210f) * strength
                droplets.add(
                    Droplet(
                        x, y,
                        (cos(ang) * spd).toFloat(),
                        (sin(ang) * spd).toFloat(),
                        5f + Math.random().toFloat() * 8f,
                        now,
                        460L + (Math.random() * 140).toLong()
                    )
                )
            }
        }
        invalidate()
    }

    fun spawnSwipeTrail(x: Float, y: Float) {
        if (!prefs.waterRippleEnabled) return
        val now = System.currentTimeMillis()
        val last = ripples.lastOrNull()
        if (last != null && now - last.startMs < 55L) return
        if (ripples.size > 12) ripples.removeAt(0)
        ripples.add(Ripple(x, y, now, 380L, 120f * prefs.waterRippleStrength, Color.rgb(185, 244, 255), false))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (ripples.isEmpty() && droplets.isEmpty()) return

        val now = System.currentTimeMillis()
        val strength = prefs.waterRippleStrength
        val useAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            agslShader != null &&
            shaderPaint != null &&
            prefs.perfMode != PerfMode.BATTERY

        val rIter = ripples.iterator()
        while (rIter.hasNext()) {
            val rp = rIter.next()
            val t = (now - rp.startMs).toFloat() / rp.durationMs.toFloat()
            if (t >= 1f) {
                rIter.remove()
                continue
            }
            val easeOut = 1f - (1f - t) * (1f - t) * (1f - t)
            val radius = rp.maxRadius * (0.12f + 0.88f * easeOut)
            val alpha = ((1f - t) * (1f - t) * 0.82f * strength).coerceIn(0f, 0.95f)

            if (useAgsl) {
                try {
                    val sh = agslShader!!
                    val p = shaderPaint!!
                    sh.setFloatUniform("uCenter", rp.x, rp.y)
                    sh.setFloatUniform("uRadius", radius)
                    sh.setFloatUniform("uWidth", 10f + 16f * (1f - t))
                    sh.setFloatUniform("uAlpha", alpha)
                    val pad = radius + 48f
                    canvas.drawRect(rp.x - pad, rp.y - pad, rp.x + pad, rp.y + pad, p)
                } catch (_: Throwable) {
                    drawCanvasRipple(canvas, rp, radius, alpha, t)
                }
            } else {
                drawCanvasRipple(canvas, rp, radius, alpha, t)
            }

            // Secondary harmonic water wave ring inside!
            if (t > 0.14f) {
                val innerR = radius * 0.68f
                val innerA = (alpha * 0.60f * 255f).toInt().coerceIn(0, 200)
                ringPaint.strokeWidth = 2.6f * (1f - t * 0.5f)
                ringPaint.color = Color.argb(innerA, 255, 255, 255)
                canvas.drawCircle(rp.x, rp.y, innerR, ringPaint)
            }
        }

        val dIter = droplets.iterator()
        while (dIter.hasNext()) {
            val d = dIter.next()
            val t = (now - d.startMs).toFloat() / d.lifeMs.toFloat()
            if (t >= 1f) {
                dIter.remove()
                continue
            }
            val sec = (now - d.startMs) / 1000f
            val px = d.x + d.vx * sec * (1f - t * 0.35f)
            val py = d.y + d.vy * sec * (1f - t * 0.35f) + 210f * sec * sec
            val rr = d.r * (1f - t * 0.55f)
            val a = ((1f - t) * 215f).toInt().coerceIn(0, 255)
            dropPaint.shader = RadialGradient(
                px - rr * 0.3f, py - rr * 0.3f, rr * 1.1f,
                intArrayOf(Color.argb(a, 255, 255, 255), Color.argb((a * 0.45f).toInt(), 135, 232, 255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, rr, dropPaint)
        }

        if (ripples.isNotEmpty() || droplets.isNotEmpty()) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCanvasRipple(canvas: Canvas, rp: Ripple, radius: Float, alpha: Float, t: Float) {
        val aMain = (alpha * 235f).toInt().coerceIn(0, 255)
        // Soft glossy center bulge on splash
        if (rp.isSplash && t < 0.45f) {
            val fa = ((1f - t / 0.45f) * 95f).toInt().coerceIn(0, 120)
            fillPaint.shader = RadialGradient(
                rp.x, rp.y, radius * 0.9f,
                intArrayOf(Color.argb(fa, 255, 255, 255), Color.argb(fa / 2, Color.red(rp.accentColor), Color.green(rp.accentColor), Color.blue(rp.accentColor)), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(rp.x, rp.y, radius * 0.9f, fillPaint)
        }
        ringPaint.strokeWidth = 6f * (1f - t * 0.6f)
        ringPaint.color = Color.argb(aMain, Color.red(rp.accentColor), Color.green(rp.accentColor), Color.blue(rp.accentColor))
        canvas.drawCircle(rp.x, rp.y, radius, ringPaint)

        ringPaint.strokeWidth = 2.4f
        ringPaint.color = Color.argb(aMain, 255, 255, 255)
        canvas.drawCircle(rp.x, rp.y, radius + 2f, ringPaint)
    }
}
