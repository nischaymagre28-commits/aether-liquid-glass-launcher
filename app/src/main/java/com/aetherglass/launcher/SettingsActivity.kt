package com.aetherglass.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.*
import java.io.File
import java.io.FileOutputStream

/**
 * Glass Studio — 100% Liquid Glass transparent customization panel.
 * Every tweak takes effect immediately when returning to the Home Screen!
 */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var iconEngine: LiquidGlassIconEngine
    private lateinit var contentContainer: LinearLayout
    private lateinit var tabBar: LinearLayout
    private var currentTab = "icons"
    private var topInsetPx = 0
    private var botInsetPx = 0
    private var previewStrip: LinearLayout? = null

    private val PICK_IMAGE_REQ = 202

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        iconEngine = LiquidGlassIconEngine(this, prefs)
        currentTab = intent.getStringExtra("tab") ?: "icons"

        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val root = FrameLayout(this)
        // Rich deep translucent aurora glass backdrop so settings feel truly floating liquid glass
        val bgView = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.argb(232, 10, 18, 38), Color.argb(236, 12, 26, 48), Color.argb(238, 18, 14, 42))
            )
        }
        root.addView(bgView, FrameLayout.LayoutParams(MATCH, MATCH))

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(18))
        }

        // Top Glass Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Glass Studio"
            textSize = 24f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        titleCol.addView(TextView(this).apply {
            text = "No App Drawer • All Apps on Home Screen"
            textSize = 12f
            setTextColor(Color.argb(190, 165, 224, 255))
        })
        header.addView(titleCol)

        val doneBtn = TextView(this).apply {
            text = "Apply"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            background = LiquidGlassDrawable(dp(20).toFloat(), Color.argb(148, 38, 182, 240), darkGlass = false, rimStrength = 1.15f)
            setOnClickListener {
                finish()
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }
        header.addView(doneBtn)
        mainCol.addView(header)

        // Pill Tabs
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = LiquidGlassDrawable(dp(22).toFloat(), Color.argb(56, 200, 230, 255), darkGlass = false, rimStrength = 0.85f)
        }
        mainCol.addView(tabBar, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(28))
        }
        scroll.addView(contentContainer)
        mainCol.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        root.addView(mainCol, FrameLayout.LayoutParams(MATCH, MATCH))
        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                topInsetPx = sys.top
                botInsetPx = sys.bottom
            } else {
                @Suppress("DEPRECATION")
                topInsetPx = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                botInsetPx = insets.systemWindowInsetBottom
            }
            mainCol.setPadding(dp(16), maxOf(topInsetPx, dp(28)) + dp(10), dp(16), maxOf(botInsetPx, dp(14)))
            insets
        }

        setContentView(root)
        renderTabs()
        renderCurrentTab()
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        val tabs = listOf("icons" to "Icons", "depth" to "Depth", "water" to "Water", "layout" to "Layout")
        tabs.forEach { (id, label) ->
            val selected = id == currentTab
            val tv = TextView(this).apply {
                text = label
                textSize = 13.5f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else Color.argb(185, 210, 232, 255))
                setPadding(dp(8), dp(9), dp(8), dp(9))
                background = if (selected) {
                    LiquidGlassDrawable(dp(18).toFloat(), Color.argb(132, 72, 188, 255), darkGlass = false, rimStrength = 1.1f)
                } else null
                setOnClickListener {
                    currentTab = id
                    renderTabs()
                    renderCurrentTab()
                }
            }
            tabBar.addView(tv, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
    }

    private fun renderCurrentTab() {
        contentContainer.removeAllViews()
        previewStrip = null
        when (currentTab) {
            "icons" -> buildIconsTab()
            "depth" -> buildDepthTab()
            "water" -> buildWaterTab()
            "layout" -> buildLayoutTab()
        }
    }

    private fun buildIconsTab() {
        // Live 3D Glass Icon Preview Card
        val previewCard = makeGlassCard("Live Liquid Glass Preview")
        previewStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        }
        previewCard.addView(previewStrip)
        contentContainer.addView(previewCard)
        refreshIconPreview()

        val styleCard = makeGlassCard("Glass Icon Style (Applied to ALL Apps)")
        val row = makeChipGrid(GlassStyle.entries.map { it.label }, GlassStyle.entries.indexOf(prefs.glassStyle)) { idx ->
            prefs.glassStyle = GlassStyle.entries[idx]
            prefs.bumpIconCacheVersion()
            renderCurrentTab()
        }
        styleCard.addView(row)
        styleCard.addView(makeSwitchRow("Use Bespoke Hero Crystal Icons", "WhatsApp, YouTube, Instagram, Facebook, Calculator, Photos", prefs.useHeroIcons) {
            prefs.useHeroIcons = it
            prefs.bumpIconCacheVersion()
            refreshIconPreview()
        })
        contentContainer.addView(styleCard)

        val opticsCard = makeGlassCard("Optical Glass Controls")
        opticsCard.addView(makeSliderRow("Glass Opacity", prefs.glassOpacity, 0.42f, 1.0f, "${(prefs.glassOpacity * 100).toInt()}%") { v ->
            prefs.glassOpacity = v
            prefs.bumpIconCacheVersion()
            refreshIconPreview()
        })
        opticsCard.addView(makeSliderRow("Specular Gloss & Star Glints", prefs.specularStrength, 0.15f, 1.35f, "${(prefs.specularStrength * 100).toInt()}%") { v ->
            prefs.specularStrength = v
            prefs.bumpIconCacheVersion()
            refreshIconPreview()
        })
        opticsCard.addView(makeSliderRow("Corner Curvature (Squircle ↔ Droplet)", prefs.cornerRoundness, 0.15f, 1.0f, "${(prefs.cornerRoundness * 100).toInt()}%") { v ->
            prefs.cornerRoundness = v
            prefs.bumpIconCacheVersion()
            refreshIconPreview()
        })
        opticsCard.addView(makeSliderRow("Icon Size", prefs.iconSizeScale, 0.75f, 1.18f, "${(prefs.iconSizeScale * 100).toInt()}%") { v ->
            prefs.iconSizeScale = v
            prefs.bumpConfigVersion()
        })
        opticsCard.addView(makeSwitchRow("Show App Labels", "Display names beneath icons", prefs.showLabels) {
            prefs.showLabels = it
            prefs.bumpConfigVersion()
        })
        contentContainer.addView(opticsCard)

        val animCard = makeGlassCard("Icon Animations")
        animCard.addView(makeChipGrid(AnimMode.entries.map { it.label }, AnimMode.entries.indexOf(prefs.animMode)) { idx ->
            prefs.animMode = AnimMode.entries[idx]
            prefs.bumpConfigVersion()
            renderCurrentTab()
        })
        contentContainer.addView(animCard)
    }

    private fun refreshIconPreview() {
        val strip = previewStrip ?: return
        strip.removeAllViews()
        val sampleSpecs = listOf(
            Triple(Color.rgb(22, 185, 98), "✆", GlassStyle.JEWEL_CRYSTAL),
            Triple(Color.rgb(34, 152, 245), "♪", GlassStyle.CLEAR_PRISM),
            Triple(Color.rgb(218, 52, 138), "★", GlassStyle.FROSTED_TINT),
            Triple(Color.rgb(122, 72, 242), "◆", GlassStyle.DARK_OBSIDIAN)
        )
        sampleSpecs.forEach { (color, glyph, _) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            }
            val bmp = iconEngine.renderPreviewIcon(null, prefs.glassStyle, 148, color, glyph)
            val iv = ImageView(this).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
            }
            col.addView(iv, LinearLayout.LayoutParams(dp(64), dp(64)))
            strip.addView(col)
        }
    }

    private fun buildDepthTab() {
        val wpCard = makeGlassCard("Depth Wallpaper Pack")
        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(8), 0, dp(6))
        }
        val presets = listOf(
            WallpaperId.AURORA to R.drawable.wp_aurora_bg,
            WallpaperId.EMERALD to R.drawable.wp_emerald_bg,
            WallpaperId.SUNSET to R.drawable.wp_sunset_bg,
            WallpaperId.CRYSTAL to R.drawable.wp_crystal_bg,
            WallpaperId.CUSTOM to null,
            WallpaperId.SYSTEM to null
        )
        val thumbW = (resources.displayMetrics.widthPixels - dp(88)) / 3
        presets.forEach { (wp, resId) ->
            val selected = prefs.wallpaperId == wp
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(6))
                background = if (selected) {
                    LiquidGlassDrawable(dp(16).toFloat(), Color.argb(110, 62, 200, 255), darkGlass = false, rimStrength = 1.2f)
                } else null
                setOnClickListener {
                    if (wp == WallpaperId.CUSTOM) {
                        val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        try {
                            startActivityForResult(Intent.createChooser(pick, "Choose Depth Wallpaper"), PICK_IMAGE_REQ)
                        } catch (_: Exception) {
                            Toast.makeText(this@SettingsActivity, "Could not open Gallery picker", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        prefs.wallpaperId = wp
                        prefs.bumpConfigVersion()
                        renderCurrentTab()
                    }
                }
            }
            val thumb = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (resId != null) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    setImageBitmap(BitmapFactory.decodeResource(resources, resId, opts))
                } else {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        if (wp == WallpaperId.CUSTOM) intArrayOf(Color.rgb(52, 82, 168), Color.rgb(168, 72, 198))
                        else intArrayOf(Color.rgb(24, 118, 128), Color.rgb(28, 62, 142))
                    )
                }
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                    }
                }
            }
            val tv = TextView(this).apply {
                text = when (wp) {
                    WallpaperId.CUSTOM -> "Gallery Photo"
                    WallpaperId.SYSTEM -> "System Live"
                    else -> wp.label
                }
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            }
            item.addView(thumb, LinearLayout.LayoutParams(thumbW - dp(8), dp(104)))
            item.addView(tv)
            grid.addView(item, GridLayout.LayoutParams().apply {
                width = thumbW
                height = WRAP
            })
        }
        wpCard.addView(grid)
        wpCard.addView(makeSliderRow("3D Gyro Depth Parallax", prefs.parallaxStrength, 0f, 1.4f, "${(prefs.parallaxStrength * 100).toInt()}%") {
            prefs.parallaxStrength = it; prefs.bumpConfigVersion()
        })
        wpCard.addView(makeSliderRow("Background Blur", prefs.bgBlur, 0f, 1.0f, "${(prefs.bgBlur * 100).toInt()}%") {
            prefs.bgBlur = it; prefs.bumpConfigVersion()
        })
        wpCard.addView(makeSliderRow("Background Dim", prefs.bgDim, 0f, 0.55f, "${(prefs.bgDim * 100).toInt()}%") {
            prefs.bgDim = it; prefs.bumpConfigVersion()
        })
        if (prefs.wallpaperId == WallpaperId.CUSTOM) {
            wpCard.addView(makeSliderRow("Custom Foreground Mist Veil", prefs.customMaskHeight, 0f, 0.55f, "${(prefs.customMaskHeight * 100).toInt()}%") {
                prefs.customMaskHeight = it; prefs.bumpConfigVersion()
            })
        }
        contentContainer.addView(wpCard)

        val clockCard = makeGlassCard("Depth Clock (Behind Crystal Peak)")
        clockCard.addView(makeSwitchRow("Show Depth Clock", "Place clock behind wallpaper foreground", prefs.clockEnabled) {
            prefs.clockEnabled = it; prefs.bumpConfigVersion()
        })
        clockCard.addView(makeChipGrid(ClockStyle.entries.map { it.label }, ClockStyle.entries.indexOf(prefs.clockStyle)) { idx ->
            prefs.clockStyle = ClockStyle.entries[idx]
            prefs.bumpConfigVersion()
            renderCurrentTab()
        })
        clockCard.addView(makeSliderRow("Clock Size", prefs.clockSizeScale, 0.65f, 1.35f, "${(prefs.clockSizeScale * 100).toInt()}%") {
            prefs.clockSizeScale = it; prefs.bumpConfigVersion()
        })
        clockCard.addView(makeSliderRow("Clock Vertical Position", prefs.clockYOffset, -0.18f, 0.20f, "${(prefs.clockYOffset * 100).toInt()}%") {
            prefs.clockYOffset = it; prefs.bumpConfigVersion()
        })
        clockCard.addView(makeSliderRow("Peak Depth Overlap", prefs.depthOverlap, 0f, 1.0f, "${(prefs.depthOverlap * 100).toInt()}%") {
            prefs.depthOverlap = it; prefs.bumpConfigVersion()
        })
        clockCard.addView(makeSwitchRow("24-Hour Clock Format", "Switch between 12h & 24h", prefs.clock24h) {
            prefs.clock24h = it; prefs.bumpConfigVersion()
        })
        clockCard.addView(makeSwitchRow("Date & Battery Glass Pill", "Floating translucent pill above clock", prefs.showDatePill) {
            prefs.showDatePill = it; prefs.bumpConfigVersion()
        })
        contentContainer.addView(clockCard)
    }

    private fun buildWaterTab() {
        val card = makeGlassCard("Water Drop Page Transition Effects")
        TransitionStyle.entries.forEach { st ->
            val selected = prefs.transitionStyle == st
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = LiquidGlassDrawable(
                    dp(16).toFloat(),
                    if (selected) Color.argb(115, 38, 198, 224) else Color.argb(34, 225, 244, 255),
                    darkGlass = false,
                    rimStrength = if (selected) 1.2f else 0.65f
                )
                setOnClickListener {
                    prefs.transitionStyle = st
                    prefs.bumpConfigVersion()
                    renderCurrentTab()
                }
            }
            row.addView(TextView(this).apply {
                text = (if (selected) "✓  " else "○  ") + st.label
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(Color.WHITE)
            })
            row.addView(TextView(this).apply {
                text = st.subtitle
                textSize = 12f
                setTextColor(Color.argb(195, 210, 238, 255))
                setPadding(dp(22), dp(2), 0, 0)
            })
            card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        }
        contentContainer.addView(card)

        val fxCard = makeGlassCard("Touch Ripple & Fluid Physics")
        fxCard.addView(makeSwitchRow("Water Drop Touch Ripples", "Concentric caustic waves & splashes on tap", prefs.waterRippleEnabled) {
            prefs.waterRippleEnabled = it; prefs.bumpConfigVersion()
        })
        fxCard.addView(makeSliderRow("Ripple Intensity", prefs.waterRippleStrength, 0.2f, 1.4f, "${(prefs.waterRippleStrength * 100).toInt()}%") {
            prefs.waterRippleStrength = it; prefs.bumpConfigVersion()
        })
        fxCard.addView(makeSliderRow("Liquid Spring Bounce", prefs.springBounce, 0.2f, 1.2f, "${(prefs.springBounce * 100).toInt()}%") {
            prefs.springBounce = it; prefs.bumpConfigVersion()
        })
        fxCard.addView(makeSwitchRow("Ambient Floating Bubbles", "Subtle drifting water micro-droplets", prefs.floatingBubbles) {
            prefs.floatingBubbles = it; prefs.bumpConfigVersion()
        })
        contentContainer.addView(fxCard)
    }

    private fun buildLayoutTab() {
        val gridCard = makeGlassCard("Home Screen Grid & Dock")
        gridCard.addView(TextView(this).apply {
            text = "Columns"
            textSize = 13f
            setTextColor(Color.argb(215, 220, 240, 255))
            setPadding(0, dp(4), 0, dp(4))
        })
        gridCard.addView(makeChipGrid(listOf("4 Columns", "5 Columns"), prefs.gridCols - 4) { idx ->
            prefs.gridCols = 4 + idx
            prefs.bumpConfigVersion()
            renderCurrentTab()
        })

        gridCard.addView(TextView(this).apply {
            text = "Rows"
            textSize = 13f
            setTextColor(Color.argb(215, 220, 240, 255))
            setPadding(0, dp(10), 0, dp(4))
        })
        gridCard.addView(makeChipGrid(listOf("5 Rows", "6 Rows", "7 Rows"), prefs.gridRows - 5) { idx ->
            prefs.gridRows = 5 + idx
            prefs.bumpConfigVersion()
            renderCurrentTab()
        })

        gridCard.addView(makeSwitchRow("Floating Liquid Glass Dock", "Bottom translucent pinned bar", prefs.dockEnabled) {
            prefs.dockEnabled = it; prefs.bumpConfigVersion()
        })
        gridCard.addView(makeSliderRow("Dock Opacity", prefs.dockOpacity, 0.12f, 0.88f, "${(prefs.dockOpacity * 100).toInt()}%") {
            prefs.dockOpacity = it; prefs.bumpConfigVersion()
        })
        gridCard.addView(makeChipGrid(listOf("4 Dock Apps", "5 Dock Apps"), prefs.dockMaxCount - 4) { idx ->
            prefs.dockMaxCount = 4 + idx
            prefs.bumpConfigVersion()
            renderCurrentTab()
        })
        gridCard.addView(makeSwitchRow("Spotlight Search Pill", "Quick glass app filter above dock", prefs.searchPillEnabled) {
            prefs.searchPillEnabled = it; prefs.bumpConfigVersion()
        })
        contentContainer.addView(gridCard)

        val perfCard = makeGlassCard("Device Optimization (Pixel 10a • Realme C83 • All Android)")
        perfCard.addView(makeChipGrid(PerfMode.entries.map { it.label }, PerfMode.entries.indexOf(prefs.perfMode)) { idx ->
            prefs.perfMode = PerfMode.entries[idx]
            prefs.bumpIconCacheVersion()
            renderCurrentTab()
        })
        perfCard.addView(TextView(this).apply {
            text = "Auto uses crisp 256px glass icons & AGSL shader on FHD+ phones (Pixel 10a) and fast 192px caching on HD+ displays (Realme C83 144Hz)."
            textSize = 11.5f
            setTextColor(Color.argb(185, 200, 228, 255))
            setPadding(0, dp(8), 0, 0)
        })
        contentContainer.addView(perfCard)

        val actionCard = makeGlassCard("Launcher Actions")
        actionCard.addView(makeActionButton("⌂  Set Liquid Glass as Default Home", Color.argb(128, 32, 198, 122)) {
            requestDefaultHome()
        })
        actionCard.addView(makeActionButton("✦  Refresh All Glass App Icons", Color.argb(95, 58, 178, 248)) {
            iconEngine.clearCache()
            prefs.bumpIconCacheVersion()
            Toast.makeText(this, "Refreshing every app icon into Liquid Glass!", Toast.LENGTH_SHORT).show()
        })
        actionCard.addView(makeActionButton("↻  Auto-Arrange All Apps on Home Screen", Color.argb(65, 255, 255, 255)) {
            prefs.clearLayout()
            prefs.clearDock()
            prefs.bumpConfigVersion()
            Toast.makeText(this, "Home screen layout refreshed!", Toast.LENGTH_SHORT).show()
        })
        actionCard.addView(makeActionButton("Reset Default Settings", Color.argb(80, 240, 78, 98)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Reset Liquid Glass?")
                .setMessage("Restores default icons, wallpaper, clock & water effects.")
                .setPositiveButton("Reset") { _, _ ->
                    getSharedPreferences("liquid_glass_prefs", MODE_PRIVATE).edit().clear().apply()
                    iconEngine.clearCache()
                    renderCurrentTab()
                    Toast.makeText(this, "Defaults restored!", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        contentContainer.addView(actionCard)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE_REQ && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                val input = contentResolver.openInputStream(uri) ?: return
                val raw = BitmapFactory.decodeStream(input)
                input.close()
                if (raw != null) {
                    val file = File(filesDir, "custom_depth_wp.jpg")
                    FileOutputStream(file).use { out ->
                        raw.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    prefs.customWallpaperPath = file.absolutePath
                    prefs.wallpaperId = WallpaperId.CUSTOM
                    if (prefs.customMaskHeight < 0.1f) prefs.customMaskHeight = 0.28f
                    prefs.bumpConfigVersion()
                    renderCurrentTab()
                    Toast.makeText(this, "Custom wallpaper applied!", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Failed to load selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestDefaultHome() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 303)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Settings → Apps → Default Apps → Home App → Liquid Glass", Toast.LENGTH_LONG).show()
        }
    }

    private fun makeGlassCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = LiquidGlassDrawable(dp(24).toFloat(), Color.argb(46, 210, 236, 255), darkGlass = false, rimStrength = 0.85f)
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(4))
        })
        val lp = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) }
        card.layoutParams = lp
        return card
    }

    private fun makeChipGrid(labels: List<String>, selectedIndex: Int, onPick: (Int) -> Unit): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(4))
        }
        var row: LinearLayout? = null
        labels.forEachIndexed { idx, lbl ->
            if (idx % 3 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                wrap.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (idx > 0) dp(6) else 0 })
            }
            val selected = idx == selectedIndex
            val chip = TextView(this).apply {
                text = lbl
                textSize = 12f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else Color.argb(215, 220, 238, 255))
                setPadding(dp(8), dp(9), dp(8), dp(9))
                background = LiquidGlassDrawable(
                    dp(14).toFloat(),
                    if (selected) Color.argb(132, 60, 192, 255) else Color.argb(32, 255, 255, 255),
                    darkGlass = false,
                    rimStrength = if (selected) 1.1f else 0.55f
                )
                setOnClickListener { onPick(idx) }
            }
            row?.addView(chip, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                if (idx % 3 != 0) leftMargin = dp(6)
            })
        }
        return wrap
    }

    private fun makeSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(4))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 13.5f
            setTextColor(Color.WHITE)
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            textSize = 11.2f
            setTextColor(Color.argb(175, 200, 228, 255))
        })
        val sw = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList.valueOf(if (checked) Color.rgb(120, 240, 255) else Color.rgb(210, 225, 240))
            trackTintList = ColorStateList.valueOf(if (checked) Color.argb(160, 42, 180, 235) else Color.argb(80, 255, 255, 255))
            setOnCheckedChangeListener { _, isChecked ->
                thumbTintList = ColorStateList.valueOf(if (isChecked) Color.rgb(120, 240, 255) else Color.rgb(210, 225, 240))
                trackTintList = ColorStateList.valueOf(if (isChecked) Color.argb(160, 42, 180, 235) else Color.argb(80, 255, 255, 255))
                onChange(isChecked)
            }
        }
        row.addView(textCol)
        row.addView(sw)
        return row
    }

    private fun makeSliderRow(label: String, value: Float, minVal: Float, maxVal: Float, display: String, onChange: (Float) -> Unit): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(2))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lblTv = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        val valTv = TextView(this).apply {
            text = display
            textSize = 12.5f
            setTextColor(Color.rgb(140, 238, 255))
        }
        top.addView(lblTv)
        top.addView(valTv)
        col.addView(top)

        val steps = 100
        val sb = SeekBar(this).apply {
            max = steps
            progress = (((value - minVal) / (maxVal - minVal)) * steps).toInt().coerceIn(0, steps)
            progressTintList = ColorStateList.valueOf(Color.rgb(88, 222, 255))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = minVal + (progress.toFloat() / steps) * (maxVal - minVal)
                    valTv.text = "${(v * 100).toInt()}%"
                    onChange(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        col.addView(sb, LinearLayout.LayoutParams(MATCH, WRAP))
        return col
    }

    private fun makeActionButton(label: String, tint: Int, onClick: () -> Unit): View {
        return TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = LiquidGlassDrawable(dp(16).toFloat(), tint, darkGlass = false, rimStrength = 0.95f)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(v: Int): Int = GlassHelper.dp(this, v.toFloat()).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
