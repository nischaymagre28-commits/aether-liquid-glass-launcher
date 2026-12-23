package com.aetherglass.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.*
import kotlin.random.Random

/**
 * Synthesizes 3D refractive liquid glass crystal icons matching the exact jewel-cube & clear-prism
 * reference aesthetic for ALL installed apps (system apps, social apps, games, music players, etc.).
 */
class LiquidGlassIconEngine(private val context: Context, private val prefs: Prefs) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(3)
    private val diskDir = File(context.cacheDir, "glass_icons_v2").apply { mkdirs() }

    private val maxMemKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheKb = (maxMemKb / 7).coerceIn(12 * 1024, 56 * 1024)
    private val memCache = object : LruCache<String, Bitmap>(cacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private var specTemplate: Bitmap? = null
    private var shadowTemplate: Bitmap? = null
    private var templateLock = Any()

    // Dominant hue cache so GlassIconView can draw tinted ambient ground shadows
    private val accentCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private fun ensureTemplates() {
        if (specTemplate != null && shadowTemplate != null) return
        synchronized(templateLock) {
            if (specTemplate == null) {
                specTemplate = BitmapFactory.decodeResource(context.resources, R.drawable.glass_cube_spec)
            }
            if (shadowTemplate == null) {
                shadowTemplate = BitmapFactory.decodeResource(context.resources, R.drawable.glass_cube_shadow)
            }
        }
    }

    fun getAccentColor(app: HomeItem.App): Int =
        accentCache[app.packageName] ?: fallbackAccentFor(app)

    fun clearCache() {
        memCache.evictAll()
        executor.execute {
            try {
                diskDir.listFiles()?.forEach { it.delete() }
            } catch (_: Exception) {
            }
        }
    }

    fun loadIconAsync(app: HomeItem.App, targetSizePx: Int, callback: (Bitmap, Int) -> Unit) {
        val style = prefs.getAppGlassOverride(app.packageName) ?: prefs.glassStyle
        val cacheKey = buildCacheKey(app, style, targetSizePx)
        val cached = memCache.get(cacheKey)
        if (cached != null && !cached.isRecycled) {
            callback(cached, getAccentColor(app))
            return
        }

        executor.execute {
            // Check disk cache
            val diskFile = File(diskDir, "${cacheKey.hashCode().toUInt()}.png")
            var bmp: Bitmap? = null
            if (diskFile.exists()) {
                try {
                    bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
                } catch (_: Exception) {
                }
            }
            if (bmp == null) {
                bmp = renderAppIcon(app, style, targetSizePx)
                try {
                    FileOutputStream(diskFile).use { out ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
                    }
                } catch (_: Exception) {
                }
            }
            if (bmp != null) {
                memCache.put(cacheKey, bmp)
                val accent = getAccentColor(app)
                mainHandler.post { callback(bmp, accent) }
            }
        }
    }

    fun renderPreviewIcon(
        app: HomeItem.App?,
        style: GlassStyle,
        sizePx: Int,
        sampleColor: Int,
        sampleGlyph: String
    ): Bitmap {
        ensureTemplates()
        if (app != null) {
            return renderAppIcon(app, style, sizePx)
        }
        return renderSyntheticCrystalCube(
            sizePx = sizePx,
            glyphBitmap = makeSampleGlyphBitmap(sizePx, sampleGlyph),
            dominantColor = sampleColor,
            isMultiColorArtwork = false,
            style = style,
            seed = sampleGlyph.hashCode(),
            opacity = prefs.glassOpacity,
            specStrength = prefs.specularStrength,
            roundness = prefs.cornerRoundness
        )
    }

    private fun buildCacheKey(app: HomeItem.App, style: GlassStyle, sizePx: Int): String {
        val op = (prefs.glassOpacity * 20).toInt()
        val sp = (prefs.specularStrength * 20).toInt()
        val rn = (prefs.cornerRoundness * 20).toInt()
        val hero = if (prefs.useHeroIcons) 1 else 0
        return "${app.packageName}_${app.activityName}_${style.id}_${sizePx}_${op}_${sp}_${rn}_${hero}_${prefs.iconCacheVersion}"
    }

    private fun renderAppIcon(app: HomeItem.App, style: GlassStyle, sizePx: Int): Bitmap {
        ensureTemplates()

        // Internal Glass Studio settings icon
        if (app.isInternalSettings) {
            val gearBmp = makeSettingsGearGlyph(sizePx)
            accentCache[app.packageName] = Color.rgb(42, 185, 240)
            return renderSyntheticCrystalCube(
                sizePx = sizePx,
                glyphBitmap = gearBmp,
                dominantColor = Color.rgb(22, 128, 212),
                isMultiColorArtwork = false,
                style = if (style == GlassStyle.CLEAR_PRISM) GlassStyle.CLEAR_PRISM else GlassStyle.JEWEL_CRYSTAL,
                seed = 777,
                opacity = prefs.glassOpacity,
                specStrength = prefs.specularStrength,
                roundness = prefs.cornerRoundness
            )
        }

        // Tier 1: Bespoke 3D Liquid Glass hero icons (matching user's exact reference images!)
        if (prefs.useHeroIcons && style != GlassStyle.DARK_OBSIDIAN) {
            val heroRes = matchHeroDrawable(app)
            if (heroRes != null) {
                val raw = BitmapFactory.decodeResource(context.resources, heroRes)
                if (raw != null) {
                    val accent = matchHeroAccent(heroRes)
                    accentCache[app.packageName] = accent
                    return applyCornerAndAlphaTweaks(raw, sizePx, style)
                }
            }
        }

        // Tier 2: Real-time 3D Refractive Liquid Glass synthesis for ANY installed app!
        val extracted = extractAppDrawableParts(app)
        val dominantColor = extractVibrantJewelColor(extracted.bgBitmap, extracted.fgBitmap, app)
        accentCache[app.packageName] = dominantColor

        val treatAsArtwork = style == GlassStyle.GLASS_OVERLAY ||
            app.isGame ||
            isLikelyRichMultiColorArtwork(app, extracted.fgBitmap, extracted.hasAdaptiveFg)

        val glyph = if (treatAsArtwork) {
            extracted.fullBitmap
        } else {
            extracted.fgBitmap ?: extracted.fullBitmap
        }

        return renderSyntheticCrystalCube(
            sizePx = sizePx,
            glyphBitmap = glyph,
            dominantColor = dominantColor,
            isMultiColorArtwork = treatAsArtwork,
            style = style,
            seed = app.packageName.hashCode(),
            opacity = prefs.glassOpacity,
            specStrength = prefs.specularStrength,
            roundness = prefs.cornerRoundness
        )
    }

    private fun matchHeroDrawable(app: HomeItem.App): Int? {
        val pkg = app.packageName.lowercase()
        val lbl = app.label.lowercase().trim()
        return when {
            pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b" || pkg.contains("whatsapp") || lbl == "whatsapp" ->
                R.drawable.icon_whatsapp
            pkg == "com.facebook.katana" || pkg == "com.facebook.lite" || lbl == "facebook" || lbl == "facebook lite" ->
                R.drawable.icon_facebook
            pkg == "com.instagram.android" || pkg == "com.instagram.lite" || lbl == "instagram" ->
                R.drawable.icon_instagram
            pkg.contains("youtube") && !pkg.contains("music") && !pkg.contains("studio") || lbl == "youtube" ->
                R.drawable.icon_youtube
            pkg.contains("calculator") || pkg.contains("popupcalculator") || lbl == "calculator" ->
                R.drawable.icon_calculator
            pkg == "com.google.android.apps.photos" ||
                pkg == "com.coloros.gallery3d" ||
                pkg == "com.oneplus.gallery" ||
                pkg == "com.realme.gallery" ||
                pkg.contains("gallery") ||
                lbl == "photos" || lbl == "gallery" ->
                R.drawable.icon_photos
            else -> null
        }
    }

    private fun matchHeroAccent(resId: Int): Int = when (resId) {
        R.drawable.icon_whatsapp -> Color.rgb(16, 185, 95)
        R.drawable.icon_facebook -> Color.rgb(30, 108, 240)
        R.drawable.icon_instagram -> Color.rgb(225, 62, 138)
        R.drawable.icon_youtube -> Color.rgb(228, 30, 38)
        R.drawable.icon_calculator -> Color.rgb(38, 198, 92)
        R.drawable.icon_photos -> Color.rgb(92, 186, 255)
        else -> Color.rgb(80, 180, 255)
    }

    private fun applyCornerAndAlphaTweaks(src: Bitmap, sizePx: Int, style: GlassStyle): Bitmap {
        val scaled = Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
        if (prefs.glassOpacity > 0.96f && abs(prefs.cornerRoundness - 0.5f) < 0.08f && style == GlassStyle.JEWEL_CRYSTAL) {
            return scaled
        }
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // Slight translucency if user lowers opacity
        p.alpha = (255f * (0.68f + 0.32f * prefs.glassOpacity)).toInt().coerceIn(170, 255)

        val inset = sizePx * 0.03f
        val exp = 6.2f - prefs.cornerRoundness * 3.4f // 0.15 -> crisp square-ish, 0.5 -> reference squircle, 1.0 -> droplet round!
        val maskPath = GlassHelper.createSuperellipsePath(sizePx.toFloat(), inset, exp)

        if (abs(prefs.cornerRoundness - 0.5f) > 0.08f) {
            c.save()
            c.clipPath(maskPath)
            c.drawBitmap(scaled, 0f, 0f, p)
            c.restore()
            // Re-trace subtle glass specular rim on reshaped edge
            val rimP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = sizePx * 0.015f
                shader = LinearGradient(
                    0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                    intArrayOf(Color.argb(190, 255, 255, 255), Color.argb(40, 200, 235, 255), Color.argb(120, 255, 255, 255)),
                    null, Shader.TileMode.CLAMP
                )
            }
            c.drawPath(maskPath, rimP)
        } else {
            c.drawBitmap(scaled, 0f, 0f, p)
        }

        if (style == GlassStyle.CLEAR_PRISM || style == GlassStyle.FROSTED_TINT) {
            c.save()
            c.clipPath(maskPath)
            c.drawColor(if (style == GlassStyle.CLEAR_PRISM) Color.argb(32, 235, 250, 255) else Color.argb(54, 240, 246, 255))
            c.restore()
        }
        return out
    }

    private data class ExtractedIcon(
        val fullBitmap: Bitmap,
        val fgBitmap: Bitmap?,
        val bgBitmap: Bitmap?,
        val hasAdaptiveFg: Boolean
    )

    private fun extractAppDrawableParts(app: HomeItem.App): ExtractedIcon {
        val pm = context.packageManager
        val drawable: Drawable = try {
            pm.getActivityIcon(app.componentName())
        } catch (_: Exception) {
            try {
                pm.getApplicationIcon(app.packageName)
            } catch (_: Exception) {
                context.applicationInfo.loadIcon(pm)
            }
        }
        val sz = 192
        val full = drawableToBitmap(drawable, sz, sz)
        var fg: Bitmap? = null
        var bg: Bitmap? = null
        var hasAdaptive = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            hasAdaptive = true
            drawable.background?.let {
                bg = drawableToBitmap(it, sz, sz)
            }
            drawable.foreground?.let {
                // Render adaptive foreground at 1.48x to trim the 108dp safe-zone inset cleanly!
                val rawFg = drawableToBitmap(it, sz, sz)
                fg = trimAndCenterAdaptiveForeground(rawFg, sz)
            }
        } else if (drawable is BitmapDrawable && drawable.bitmap != null) {
            fg = trimTransparentBounds(drawable.bitmap, sz)
        }
        return ExtractedIcon(full, fg, bg, hasAdaptive)
    }

    private fun drawableToBitmap(drawable: Drawable, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(c)
        return bmp
    }

    private fun trimAndCenterAdaptiveForeground(src: Bitmap, outSize: Int): Bitmap {
        // First crop adaptive safe margin (~16% each side) so glyph pops large inside glass cube
        val w = src.width
        val h = src.height
        val crop = (w * 0.14f).toInt()
        val cropped = Bitmap.createBitmap(src, crop, crop, w - crop * 2, h - crop * 2)
        return trimTransparentBounds(cropped, outSize)
    }

    private fun trimTransparentBounds(src: Bitmap, outSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w
        var maxX = -1
        var minY = h
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val a = (px[row + x] ushr 24) and 0xFF
                if (a > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) {
            return Bitmap.createScaledBitmap(src, outSize, outSize, true)
        }
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        val crop = Bitmap.createBitmap(src, minX, minY, bw, bh)
        val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val targetMax = outSize * 0.56f
        val scale = targetMax / max(bw, bh).toFloat()
        val dw = bw * scale
        val dh = bh * scale
        val dst = RectF((outSize - dw) * 0.5f, (outSize - dh) * 0.5f, (outSize + dw) * 0.5f, (outSize + dh) * 0.5f)
        c.drawBitmap(crop, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun isLikelyRichMultiColorArtwork(app: HomeItem.App, fg: Bitmap?, hasAdaptive: Boolean): Boolean {
        val pkg = app.packageName.lowercase()
        // Multi-color iconic apps look best with preserved jewel-encased color glyphs inside the thick crystal cube!
        if (pkg.contains("chrome") || pkg.contains("maps") || pkg.contains("vending") || pkg.contains("play")) {
            return true
        }
        if (fg == null) return false
        val w = fg.width
        val h = fg.height
        val px = IntArray(w * h)
        fg.getPixels(px, 0, w, 0, 0, w, h)
        val hueBins = BooleanArray(12)
        var opaqueCount = 0
        var whiteCount = 0
        var satCount = 0
        val hsv = FloatArray(3)
        for (i in px.indices step 7) {
            val col = px[i]
            val a = (col ushr 24) and 0xFF
            if (a < 80) continue
            opaqueCount++
            Color.colorToHSV(col, hsv)
            if (hsv[1] < 0.22f && hsv[2] > 0.72f) whiteCount++
            if (hsv[1] > 0.35f && hsv[2] > 0.25f) {
                satCount++
                val bin = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                hueBins[bin] = true
            }
        }
        if (opaqueCount == 0) return false
        val distinctHues = hueBins.count { it }
        val coverage = (opaqueCount * 7f) / (w * h).toFloat()
        // If legacy icon fills almost entire square with busy photo/game art, encase it!
        if (!hasAdaptive && coverage > 0.58f && distinctHues >= 3) return true
        // If clean white foreground glyph -> frost-emboss it!
        if (whiteCount.toFloat() / opaqueCount > 0.55f) return false
        // If 4+ vibrant colors (e.g. Chrome/Google/Game icon) -> preserve jewel-refracted colors!
        return distinctHues >= 4 && satCount.toFloat() / opaqueCount > 0.32f
    }

    private fun extractVibrantJewelColor(bg: Bitmap?, fg: Bitmap?, app: HomeItem.App): Int {
        // Sample background first (most brand colors live in AdaptiveIconDrawable background!), then foreground
        val sampleTargets = listOfNotNull(bg, fg)
        val hueWeights = FloatArray(36)
        val rSum = FloatArray(36)
        val gSum = FloatArray(36)
        val bSum = FloatArray(36)
        val hsv = FloatArray(3)

        for (bmp in sampleTargets) {
            val step = max(1, bmp.width / 32)
            for (y in 0 until bmp.height step step) {
                for (x in 0 until bmp.width step step) {
                    val col = bmp.getPixel(x, y)
                    if (Color.alpha(col) < 120) continue
                    Color.colorToHSV(col, hsv)
                    val sat = hsv[1]
                    val valC = hsv[2]
                    if (sat < 0.24f || valC < 0.18f) continue
                    val weight = sat * sat * (0.4f + valC * 0.6f)
                    val bin = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
                    hueWeights[bin] += weight
                    rSum[bin] += Color.red(col) * weight
                    gSum[bin] += Color.green(col) * weight
                    bSum[bin] += Color.blue(col) * weight
                }
            }
            if (hueWeights.maxOrNull() ?: 0f > 6f) break
        }

        val bestBin = hueWeights.indices.maxByOrNull { hueWeights[it] } ?: -1
        if (bestBin >= 0 && hueWeights[bestBin] > 2.5f) {
            val w = hueWeights[bestBin]
            val r = (rSum[bestBin] / w).toInt().coerceIn(0, 255)
            val g = (gSum[bestBin] / w).toInt().coerceIn(0, 255)
            val b = (bSum[bestBin] / w).toInt().coerceIn(0, 255)
            Color.colorToHSV(Color.rgb(r, g, b), hsv)
            // Push saturation & brightness into rich luminous crystal jewel range!
            hsv[1] = hsv[1].coerceIn(0.68f, 0.94f)
            hsv[2] = hsv[2].coerceIn(0.68f, 0.96f)
            return Color.HSVToColor(hsv)
        }
        return fallbackAccentFor(app)
    }

    private fun fallbackAccentFor(app: HomeItem.App): Int {
        val pkg = app.packageName.lowercase()
        val lbl = app.label.lowercase()
        return when {
            pkg.contains("dialer") || pkg.contains("phone") || lbl == "phone" -> Color.rgb(18, 198, 108)
            pkg.contains("messaging") || pkg.contains("sms") || lbl == "messages" -> Color.rgb(24, 168, 250)
            pkg.contains("camera") || lbl == "camera" -> Color.rgb(52, 82, 118)
            pkg.contains("settings") || lbl == "settings" -> Color.rgb(78, 102, 138)
            pkg.contains("clock") || pkg.contains("deskclock") || lbl == "clock" -> Color.rgb(46, 86, 212)
            pkg.contains("music") || pkg.contains("spotify") || pkg.contains("audio") -> Color.rgb(28, 206, 132)
            pkg.contains("calendar") -> Color.rgb(48, 132, 248)
            pkg.contains("mail") || pkg.contains("gm") -> Color.rgb(232, 68, 62)
            pkg.contains("maps") -> Color.rgb(34, 188, 128)
            pkg.contains("chrome") || pkg.contains("browser") -> Color.rgb(34, 148, 244)
            pkg.contains("vending") || lbl.contains("play store") -> Color.rgb(32, 182, 218)
            pkg.contains("telegram") -> Color.rgb(36, 164, 232)
            pkg.contains("snapchat") -> Color.rgb(252, 212, 20)
            pkg.contains("notes") || pkg.contains("keep") -> Color.rgb(246, 182, 24)
            pkg.contains("file") -> Color.rgb(58, 148, 246)
            app.isGame -> Color.rgb(142, 62, 242)
            else -> {
                val hues = floatArrayOf(202f, 224f, 265f, 326f, 152f, 182f, 28f, 352f)
                val h = hues[abs(pkg.hashCode()) % hues.size]
                Color.HSVToColor(floatArrayOf(h, 0.76f, 0.88f))
            }
        }
    }

    /**
     * Core 3D Refractive Crystal Cube Synthesizer:
     * Combines continuous superellipse mask, Beer-Lambert tinted glass body, inner concave chamfer well,
     * trapped micro-bubbles, suspended frosted-3D-embossed OR jewel-encased app glyph,
     * real extracted raytraced glass bevel templates, and Calculator-style corner star glints!
     */
    private fun renderSyntheticCrystalCube(
        sizePx: Int,
        glyphBitmap: Bitmap,
        dominantColor: Int,
        isMultiColorArtwork: Boolean,
        style: GlassStyle,
        seed: Int,
        opacity: Float,
        specStrength: Float,
        roundness: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val inset = sizePx * 0.03f
        val exp = 6.2f - roundness * 3.4f // Reference crystal cube ~ 4.5-4.9
        val outerPath = GlassHelper.createSuperellipsePath(sizePx.toFloat(), inset, exp)

        val hsv = FloatArray(3)
        Color.colorToHSV(dominantColor, hsv)
        val brightJewel = Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 0.86f).coerceIn(0f, 1f), min(1f, hsv[2] * 1.12f)))
        val deepJewel = Color.HSVToColor(floatArrayOf(hsv[0], min(1f, hsv[1] * 1.08f), (hsv[2] * 0.42f).coerceIn(0.10f, 0.55f)))
        val midJewel = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(0f, 1f), (hsv[2] * 0.84f).coerceIn(0.2f, 0.94f)))
        val bodyAlpha = (255f * (0.48f + 0.48f * opacity)).toInt().coerceIn(115, 248)

        c.save()
        c.clipPath(outerPath)

        // 1. Beer-Lambert Translucent Crystal Volume Base
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = sizePx * 0.5f
        val cy = sizePx * 0.48f
        val rad = sizePx * 0.62f

        when (style) {
            GlassStyle.JEWEL_CRYSTAL -> {
                bodyPaint.shader = RadialGradient(
                    cx, cy, rad,
                    intArrayOf(
                        withAlpha(brightJewel, bodyAlpha),
                        withAlpha(midJewel, (bodyAlpha * 1.02f).toInt().coerceAtMost(250)),
                        withAlpha(deepJewel, (bodyAlpha * 1.06f).toInt().coerceAtMost(252))
                    ),
                    floatArrayOf(0f, 0.60f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bodyPaint)
            }
            GlassStyle.CLEAR_PRISM -> {
                // Ultra-clear crystal glass like the Calculator reference icon!
                val clearAlpha = (bodyAlpha * 0.72f).toInt().coerceIn(110, 210)
                bodyPaint.shader = RadialGradient(
                    cx, cy, rad,
                    intArrayOf(
                        Color.argb(clearAlpha, 246, 250, 255),
                        Color.argb((clearAlpha * 0.96f).toInt(), 218, 232, 246),
                        Color.argb((clearAlpha * 1.15f).toInt().coerceAtMost(235),
                            (Color.red(midJewel) * 0.45f + 120).toInt().coerceAtMost(255),
                            (Color.green(midJewel) * 0.45f + 126).toInt().coerceAtMost(255),
                            (Color.blue(midJewel) * 0.45f + 132).toInt().coerceAtMost(255))
                    ),
                    floatArrayOf(0f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bodyPaint)
            }
            GlassStyle.FROSTED_TINT -> {
                val fa = (bodyAlpha * 0.78f).toInt().coerceIn(105, 215)
                bodyPaint.shader = LinearGradient(
                    0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                    intArrayOf(
                        withAlpha(blendWhite(brightJewel, 0.38f), fa),
                        withAlpha(blendWhite(midJewel, 0.24f), fa),
                        withAlpha(deepJewel, (fa * 1.05f).toInt().coerceAtMost(228))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bodyPaint)
            }
            GlassStyle.DARK_OBSIDIAN -> {
                val da = (bodyAlpha * 1.02f).toInt().coerceIn(165, 245)
                bodyPaint.shader = RadialGradient(
                    cx, cy, rad,
                    intArrayOf(
                        Color.argb(da, 34 + (Color.red(midJewel) / 10), 38 + (Color.green(midJewel) / 10), 48 + (Color.blue(midJewel) / 10)),
                        Color.argb(da, 14, 18, 28),
                        Color.argb((da * 1.04f).toInt().coerceAtMost(252), (Color.red(midJewel) * 0.28f).toInt(), (Color.green(midJewel) * 0.28f).toInt(), (Color.blue(midJewel) * 0.30f).toInt())
                    ),
                    floatArrayOf(0f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bodyPaint)
            }
            GlassStyle.GLASS_OVERLAY -> {
                bodyPaint.shader = RadialGradient(
                    cx, cy, rad,
                    intArrayOf(
                        withAlpha(midJewel, (bodyAlpha * 0.85f).toInt()),
                        withAlpha(deepJewel, bodyAlpha)
                    ),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bodyPaint)
            }
        }

        // 2. Concave Inner Rounded-Square Recess Well (signature YouTube/WhatsApp/Instagram 3D depth!)
        val innerInset = sizePx * 0.19f
        val innerPath = GlassHelper.createSuperellipsePath(sizePx.toFloat(), innerInset, exp.coerceAtLeast(3.4f))
        val wellFill = Paint(Paint.ANTI_ALIAS_FLAG)
        wellFill.shader = LinearGradient(
            0f, innerInset, 0f, sizePx - innerInset,
            intArrayOf(
                Color.argb(if (style == GlassStyle.CLEAR_PRISM) 38 else 58, 255, 255, 255),
                Color.argb(12, 255, 255, 255),
                Color.argb(if (style == GlassStyle.DARK_OBSIDIAN) 90 else 58, 0, 0, 12)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(innerPath, wellFill)

        // Inner caustic glow right behind the glyph
        val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val causticColor = when (style) {
            GlassStyle.CLEAR_PRISM -> withAlpha(brightJewel, 88)
            GlassStyle.DARK_OBSIDIAN -> withAlpha(brightJewel, 108)
            else -> Color.argb(66, 255, 255, 255)
        }
        causticPaint.shader = RadialGradient(
            sizePx * 0.46f, sizePx * 0.44f, sizePx * 0.30f,
            intArrayOf(causticColor, Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        c.drawCircle(sizePx * 0.46f, sizePx * 0.44f, sizePx * 0.30f, causticPaint)

        // 3. Suspended Micro-Bubbles & Liquid Splash Streaks (inside the glass cube!)
        drawMicroBubblesAndCaustics(c, sizePx, seed, brightJewel, style)

        // 4. App Glyph / Artwork Layer suspended inside the glass well!
        if (isMultiColorArtwork) {
            // Encase full artwork smoothly inside the concave crystal lens
            val artSize = if (style == GlassStyle.GLASS_OVERLAY) sizePx * 0.86f else sizePx * 0.62f
            val artOffset = (sizePx - artSize) * 0.5f
            val artDst = RectF(artOffset, artOffset, artOffset + artSize, artOffset + artSize)
            val clipP = if (style == GlassStyle.GLASS_OVERLAY) outerPath else innerPath
            c.save()
            c.clipPath(clipP)
            val ap = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            ap.alpha = if (style == GlassStyle.GLASS_OVERLAY) 232 else 240
            c.drawBitmap(glyphBitmap, null, artDst, ap)
            c.restore()
        } else {
            // Crisp Frosted Translucent 3D Embossed Glyph (matching YouTube Play / WhatsApp / Facebook!)
            val glyphSize = sizePx * 0.64f
            val off = (sizePx - glyphSize) * 0.5f
            val dst = RectF(off, off, off + glyphSize, off + glyphSize)

            // 4a. Refracted dark depth shadow under the suspended glyph
            val shPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(
                    if (style == GlassStyle.CLEAR_PRISM) withAlpha(deepJewel, 110) else Color.argb(128, 0, 0, 18),
                    PorterDuff.Mode.SRC_IN
                )
                maskFilter = BlurMaskFilter(sizePx * 0.032f, BlurMaskFilter.Blur.NORMAL)
            }
            val shDst = RectF(dst.left + sizePx * 0.014f, dst.top + sizePx * 0.022f, dst.right + sizePx * 0.014f, dst.bottom + sizePx * 0.022f)
            c.drawBitmap(glyphBitmap, null, shDst, shPaint)

            // 4b. Colored rim bloom behind glyph for Dark Obsidian / Clear Prism
            if (style == GlassStyle.DARK_OBSIDIAN || style == GlassStyle.CLEAR_PRISM) {
                val glowP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(
                        withAlpha(brightJewel, if (style == GlassStyle.DARK_OBSIDIAN) 190 else 115),
                        PorterDuff.Mode.SRC_IN
                    )
                    maskFilter = BlurMaskFilter(sizePx * 0.036f, BlurMaskFilter.Blur.NORMAL)
                }
                c.drawBitmap(glyphBitmap, null, dst, glowP)
            }

            // 4c. Main frosted translucent glyph fill
            val glyphTint = when (style) {
                GlassStyle.CLEAR_PRISM -> withAlpha(midJewel, 232)
                GlassStyle.DARK_OBSIDIAN -> blendWhite(brightJewel, 0.52f)
                else -> Color.argb(232, 248, 252, 255)
            }
            val gp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(glyphTint, PorterDuff.Mode.SRC_IN)
            }
            c.drawBitmap(glyphBitmap, null, dst, gp)

            // 4d. Bright inner top-left specular bevel highlight on glyph
            val hiP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(Color.argb(115, 255, 255, 255), PorterDuff.Mode.SRC_IN)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            val hiDst = RectF(dst.left - sizePx * 0.008f, dst.top - sizePx * 0.009f, dst.right - sizePx * 0.008f, dst.bottom - sizePx * 0.009f)
            c.saveLayer(dst, null)
            c.drawBitmap(glyphBitmap, null, dst, gp)
            c.drawBitmap(glyphBitmap, null, hiDst, hiP)
            c.restore()
        }

        // 5. Inner concave chamfer rim line
        val wellRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.012f
            shader = LinearGradient(
                0f, innerInset, sizePx.toFloat(), sizePx - innerInset,
                intArrayOf(
                    Color.argb((175 * specStrength).toInt().coerceIn(0, 240), 255, 255, 255),
                    Color.argb(40, 255, 255, 255),
                    Color.argb((125 * specStrength).toInt().coerceIn(0, 200), 255, 255, 255)
                ),
                null, Shader.TileMode.CLAMP
            )
        }
        c.drawPath(innerPath, wellRim)

        // 6. Real extracted raytraced 3D refractive glass bevel templates!
        val fullDst = Rect(0, 0, sizePx, sizePx)
        shadowTemplate?.let {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            sp.alpha = when (style) {
                GlassStyle.CLEAR_PRISM -> 135
                GlassStyle.DARK_OBSIDIAN -> 220
                else -> 195
            }
            c.drawBitmap(it, null, fullDst, sp)
        }
        specTemplate?.let {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            sp.alpha = (225f * specStrength.coerceIn(0.2f, 1.25f)).toInt().coerceIn(40, 255)
            c.drawBitmap(it, null, fullDst, sp)
        }

        // 7. Subtle outer chromatic prism sheen (emerald/cyan top edge + warm rose bottom-right corner!)
        val prismRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.022f
            shader = SweepGradient(
                sizePx * 0.5f, sizePx * 0.5f,
                intArrayOf(
                    Color.argb((58 * specStrength).toInt().coerceIn(0, 140), 120, 255, 235),
                    Color.argb((36 * specStrength).toInt().coerceIn(0, 100), 255, 255, 255),
                    Color.argb((48 * specStrength).toInt().coerceIn(0, 120), 255, 160, 240),
                    Color.argb((64 * specStrength).toInt().coerceIn(0, 150), 255, 255, 255),
                    Color.argb((58 * specStrength).toInt().coerceIn(0, 140), 120, 255, 235)
                ),
                null
            )
        }
        c.drawPath(outerPath, prismRim)

        // 8. Top meniscus specular gloss reflection arc
        val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        glossPaint.shader = LinearGradient(
            sizePx * 0.1f, inset, sizePx * 0.55f, sizePx * 0.42f,
            intArrayOf(
                Color.argb((84 * specStrength).toInt().coerceIn(0, 150), 255, 255, 255),
                Color.argb((14 * specStrength).toInt().coerceIn(0, 40), 255, 255, 255),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        c.drawOval(RectF(sizePx * 0.10f, inset + 2f, sizePx * 0.90f, sizePx * 0.40f), glossPaint)

        // 9. Crisp 4-point star-glint sparkles on opposite bevel corners (like Calculator reference!)
        if (specStrength > 0.35f) {
            drawStarGlint(c, sizePx * 0.81f, sizePx * 0.21f, sizePx * 0.068f * specStrength.coerceAtMost(1.15f))
            drawStarGlint(c, sizePx * 0.18f, sizePx * 0.78f, sizePx * 0.052f * specStrength.coerceAtMost(1.15f))
        }

        c.restore()
        return out
    }

    private fun drawMicroBubblesAndCaustics(
        c: Canvas,
        sizePx: Int,
        seed: Int,
        jewelColor: Int,
        style: GlassStyle
    ) {
        val rng = Random(seed)
        val bPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        // 1-2 translucent liquid caustics inside the well
        for (i in 0..1) {
            val rx = sizePx * (0.28f + rng.nextFloat() * 0.44f)
            val ry = sizePx * (0.28f + rng.nextFloat() * 0.44f)
            val r = sizePx * (0.09f + rng.nextFloat() * 0.09f)
            bPaint.style = Paint.Style.FILL
            bPaint.shader = RadialGradient(
                rx, ry, r,
                intArrayOf(withAlpha(if (style == GlassStyle.CLEAR_PRISM) jewelColor else Color.WHITE, 46), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            c.drawCircle(rx, ry, r, bPaint)
        }
        bPaint.shader = null
        // 7-10 crisp micro-bubbles trapped in the crystal!
        val bubbleCount = 8 + rng.nextInt(4)
        for (i in 0 until bubbleCount) {
            val bx = sizePx * (0.24f + rng.nextFloat() * 0.52f)
            val by = sizePx * (0.24f + rng.nextFloat() * 0.52f)
            val br = sizePx * (0.008f + rng.nextFloat() * 0.015f)
            bPaint.style = Paint.Style.FILL
            bPaint.color = Color.argb(48 + rng.nextInt(65), 255, 255, 255)
            c.drawCircle(bx, by, br, bPaint)
            bPaint.style = Paint.Style.STROKE
            bPaint.strokeWidth = 1f
            bPaint.color = Color.argb(95, 255, 255, 255)
            c.drawCircle(bx, by, br, bPaint)
        }
    }

    private fun drawStarGlint(c: Canvas, cx: Float, cy: Float, radius: Float) {
        val core = Paint(Paint.ANTI_ALIAS_FLAG)
        core.shader = RadialGradient(
            cx, cy, radius * 0.9f,
            intArrayOf(Color.argb(235, 255, 255, 255), Color.argb(72, 215, 248, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, radius * 0.9f, core)

        val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 255, 255, 255)
            strokeWidth = (radius * 0.14f).coerceAtLeast(1.2f)
            strokeCap = Paint.Cap.ROUND
        }
        c.drawLine(cx - radius, cy, cx + radius, cy, ray)
        c.drawLine(cx, cy - radius, cx, cy + radius, ray)
        val diag = radius * 0.45f
        ray.alpha = 140
        c.drawLine(cx - diag, cy - diag, cx + diag, cy + diag, ray)
        c.drawLine(cx - diag, cy + diag, cx + diag, cy - diag, ray)
    }

    private fun makeSettingsGearGlyph(sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val cx = sizePx * 0.5f
        val cy = sizePx * 0.5f
        val outerR = sizePx * 0.34f
        val toothW = sizePx * 0.10f
        for (i in 0 until 8) {
            c.save()
            c.rotate(i * 45f, cx, cy)
            c.drawRoundRect(RectF(cx - toothW * 0.5f, cy - outerR, cx + toothW * 0.5f, cy - outerR * 0.5f), toothW * 0.35f, toothW * 0.35f, p)
            c.restore()
        }
        c.drawCircle(cx, cy, sizePx * 0.25f, p)
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        c.drawCircle(cx, cy, sizePx * 0.11f, hole)
        return bmp
    }

    private fun makeSampleGlyphBitmap(sizePx: Int, glyph: String): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val fm = p.fontMetrics
        c.drawText(glyph, sizePx * 0.5f, sizePx * 0.5f - (fm.ascent + fm.descent) * 0.5f, p)
        return bmp
    }

    private fun withAlpha(color: Int, a: Int): Int =
        Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blendWhite(color: Int, fraction: Float): Int {
        val r = (Color.red(color) * (1f - fraction) + 255f * fraction).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * (1f - fraction) + 255f * fraction).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * (1f - fraction) + 255f * fraction).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
