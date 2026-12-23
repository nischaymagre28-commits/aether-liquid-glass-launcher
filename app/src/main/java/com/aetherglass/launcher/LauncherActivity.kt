package com.aetherglass.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*
import java.util.UUID
import kotlin.math.abs

/**
 * Main Liquid Glass Home Screen Launcher Activity:
 * - Zero app drawer: ALL apps live across smooth Water Drop paginated home screens!
 * - Multi-layer Depth Wallpaper + Depth Clock peeking behind crystal peaks with gyro parallax!
 * - Every app icon rendered in 3D refractive liquid glass crystal style!
 * - Full translucent glass Dock, Search Pill, Folders, Context Menu, and Edit Wobble Mode!
 * - Optimized for 120Hz Pixel 10a & 144Hz Realme C83, compatible with Android 8.0 - 17!
 */
class LauncherActivity : Activity(), SensorEventListener {

    private lateinit var prefs: Prefs
    private lateinit var iconEngine: LiquidGlassIconEngine
    private lateinit var repo: AppRepository
    private lateinit var homeState: AppRepository.HomeState

    private lateinit var rootFrame: FrameLayout
    private lateinit var depthView: DepthWallpaperView
    private lateinit var pager: WaterDropPagerView
    private lateinit var indicator: DropletIndicatorView
    private lateinit var searchPill: TextView
    private lateinit var dockContainer: FrameLayout
    private lateinit var dockRow: LinearLayout
    private lateinit var waterOverlay: WaterDropOverlayView
    private lateinit var editDonePill: TextView
    private lateinit var overlayHost: FrameLayout

    private var sensorManager: SensorManager? = null
    private var rotSensor: Sensor? = null
    private var accelSensor: Sensor? = null
    private var tiltX = 0f
    private var tiltY = 0f
    private var currentScrollProg = 0f
    private var editMode = false
    private var lastConfigVer = -1L
    private var topInsetPx = 0
    private var botInsetPx = 0
    private var iconTargetSizePx = 192
    private val allIconViews = mutableListOf<GlassIconView>()

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BATTERY_CHANGED -> {
                    depthView.invalidate()
                }
                Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_REPLACED -> {
                    reloadHomeData(forceRebuildViews = true)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        iconEngine = LiquidGlassIconEngine(this, prefs)
        repo = AppRepository(this, prefs)

        setupEdgeToEdgeAndRefreshRate()
        buildUiHierarchy()
        initSensors()
        registerSystemReceivers()

        rootFrame.post {
            updateInsetsAndLayout()
            reloadHomeData(forceRebuildViews = true)
            lastConfigVer = prefs.configVersion
        }
    }

    private fun setupEdgeToEdgeAndRefreshRate() {
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // Enable native 120Hz (Pixel 10a) / 144Hz (Realme C83) high refresh mode when available!
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val modes = display?.supportedModes ?: return
                val cur = display?.mode ?: return
                val best = modes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                if (best != null && best.refreshRate > cur.refreshRate) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = best.modeId
                    window.attributes = lp
                }
            }
        } catch (_: Exception) {
        }
        applySystemWallpaperFlag()
    }

    private fun applySystemWallpaperFlag() {
        if (prefs.wallpaperId == WallpaperId.SYSTEM) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        }
        updateStatusBarIcons()
    }

    private fun updateStatusBarIcons() {
        val light = depthViewOrNull()?.isLightWallpaper() ?: false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            var vis = window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            @Suppress("DEPRECATION")
            vis = if (light) vis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = vis
        }
    }

    private fun depthViewOrNull(): DepthWallpaperView? =
        if (::depthView.isInitialized) depthView else null

    private fun buildUiHierarchy() {
        rootFrame = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        // Layer 0-3: Depth Wallpaper + Depth Clock + Foreground Crystal Peak + Micro-bubbles
        depthView = DepthWallpaperView(this, prefs)
        rootFrame.addView(depthView, FrameLayout.LayoutParams(MATCH, MATCH))

        // Layer 4: Water Drop Paginated Home Screen (NO App Drawer!)
        pager = WaterDropPagerView(
            this,
            prefs,
            onPageProgress = { prog ->
                currentScrollProg = prog
                indicator.pageProgress = prog
                depthView.updateParallax(tiltX, tiltY, prog)
            },
            onSwipeTrail = { x, y ->
                waterOverlay.spawnSwipeTrail(x, y)
            },
            onSwipeDown = {
                openSpotlightSearch()
            },
            onEmptyLongPress = { x, y ->
                hapticTick()
                waterOverlay.spawnRipple(x, y, 220f, Color.rgb(120, 232, 255), splash = true)
                showQuickLauncherSheet()
            }
        )
        rootFrame.addView(pager, FrameLayout.LayoutParams(MATCH, MATCH))

        // Edit Mode Done Pill (top right when wobbling icons)
        editDonePill = TextView(this).apply {
            text = "Done"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(8), dp(20), dp(8))
            background = LiquidGlassDrawable(dp(22).toFloat(), Color.argb(140, 42, 165, 240), darkGlass = false, rimStrength = 1.1f)
            visibility = View.GONE
            setOnClickListener {
                setEditMode(false)
            }
        }
        rootFrame.addView(editDonePill, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END))

        // Droplet Page Indicator
        indicator = DropletIndicatorView(this)
        rootFrame.addView(indicator, FrameLayout.LayoutParams(MATCH, dp(22), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        // Optional Translucent Liquid Glass Spotlight Search Pill (jumps to or filters Home apps)
        searchPill = TextView(this).apply {
            text = "⌕  Search"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(7), dp(20), dp(7))
            setOnClickListener {
                hapticTick()
                openSpotlightSearch()
            }
        }
        rootFrame.addView(searchPill, FrameLayout.LayoutParams(WRAP, dp(32), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        // Floating Translucent Liquid Glass Dock
        dockContainer = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        dockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
        }
        dockContainer.addView(dockRow, FrameLayout.LayoutParams(MATCH, MATCH))
        rootFrame.addView(dockContainer, FrameLayout.LayoutParams(MATCH, dp(88), Gravity.BOTTOM))

        // Overlay host for Folder Bubble, Quick Sheet, Spotlight Search, Context Menu
        overlayHost = FrameLayout(this).apply {
            visibility = View.GONE
            clipChildren = false
            clipToPadding = false
        }
        rootFrame.addView(overlayHost, FrameLayout.LayoutParams(MATCH, MATCH))

        // Topmost Water Drop Ripple & Splash Shader Overlay (passthrough touches!)
        waterOverlay = WaterDropOverlayView(this, prefs)
        rootFrame.addView(waterOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        rootFrame.setOnApplyWindowInsetsListener { _, insets ->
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
            updateInsetsAndLayout()
            insets
        }

        setContentView(rootFrame)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            waterOverlay.spawnRipple(ev.rawX, ev.rawY, 150f, Color.rgb(155, 238, 255), splash = false)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun updateInsetsAndLayout() {
        val topPad = maxOf(topInsetPx, dp(24))
        val botPad = maxOf(botInsetPx, dp(12))
        val dockH = if (prefs.dockEnabled) dp(86) else 0
        val dockMarginBottom = botPad + dp(10)
        val searchH = if (prefs.searchPillEnabled) dp(34) else 0
        val indicatorH = dp(20)

        (editDonePill.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topPad + dp(10)
            rightMargin = dp(18)
            editDonePill.layoutParams = this
        }

        dockContainer.visibility = if (prefs.dockEnabled) View.VISIBLE else View.GONE
        (dockContainer.layoutParams as FrameLayout.LayoutParams).apply {
            height = dockH
            leftMargin = dp(16)
            rightMargin = dp(16)
            bottomMargin = dockMarginBottom
            dockContainer.layoutParams = this
        }
        styleGlassChrome()

        val searchBottom = dockMarginBottom + (if (prefs.dockEnabled) dockH + dp(10) else dp(4))
        searchPill.visibility = if (prefs.searchPillEnabled) View.VISIBLE else View.GONE
        (searchPill.layoutParams as FrameLayout.LayoutParams).apply {
            bottomMargin = searchBottom
            searchPill.layoutParams = this
        }

        val indBottom = searchBottom + (if (prefs.searchPillEnabled) searchH + dp(4) else 0)
        (indicator.layoutParams as FrameLayout.LayoutParams).apply {
            bottomMargin = indBottom
            indicator.layoutParams = this
        }

        val pagerBottom = indBottom + indicatorH + dp(4)
        (pager.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topPad
            bottomMargin = pagerBottom
            pager.layoutParams = this
        }
    }

    private fun styleGlassChrome() {
        val light = depthView.isLightWallpaper()
        val dockAlpha = (prefs.dockOpacity * 255f).toInt().coerceIn(30, 220)
        val dockTint = if (light) Color.argb(dockAlpha, 245, 250, 255) else Color.argb(dockAlpha, 210, 232, 255)
        dockContainer.background = LiquidGlassDrawable(
            cornerRadiusPx = dp(32).toFloat(),
            tintColor = dockTint,
            darkGlass = !light && prefs.glassStyle == GlassStyle.DARK_OBSIDIAN,
            rimStrength = prefs.specularStrength.coerceIn(0.4f, 1.3f),
            drawShadow = true
        )

        searchPill.setTextColor(if (light) Color.argb(225, 18, 42, 82) else Color.argb(238, 244, 250, 255))
        searchPill.background = LiquidGlassDrawable(
            cornerRadiusPx = dp(16).toFloat(),
            tintColor = if (light) Color.argb(95, 255, 255, 255) else Color.argb(56, 215, 240, 255),
            darkGlass = false,
            rimStrength = 0.85f
        )
        indicator.isLightBackdrop = light
    }

    private fun computePageCapacities(): Pair<Int, Int> {
        val cols = prefs.gridCols
        val rows = prefs.gridRows
        // Reserve top rows on Page 1 so the Giant Depth Clock sits completely clear behind the crystal peak!
        val reservedOnPage0 = if (prefs.clockEnabled) {
            when {
                rows >= 7 -> 3
                rows == 6 -> 3
                else -> 2
            }
        } else 0
        val cap0 = maxOf(cols, (rows - reservedOnPage0) * cols)
        val capOther = rows * cols
        return cap0 to capOther
    }

    private fun reloadHomeData(forceRebuildViews: Boolean) {
        val screenW = resources.displayMetrics.widthPixels
        iconTargetSizePx = prefs.effectiveIconRes(screenW)
        val (cap0, capOther) = computePageCapacities()
        homeState = repo.loadOrBuildHomeState(cap0, capOther)
        depthView.reloadWallpaperIfNeeded(force = false)
        applySystemWallpaperFlag()
        styleGlassChrome()
        if (forceRebuildViews) {
            renderAllPagesAndDock()
        }
    }

    private fun renderAllPagesAndDock() {
        val savedPage = pager.currentPage
        pager.removeAllViews()
        dockRow.removeAllViews()
        allIconViews.clear()

        val cols = prefs.gridCols
        val rows = prefs.gridRows
        val reserved0 = if (prefs.clockEnabled) {
            when {
                rows >= 6 -> 3
                else -> 2
            }
        } else 0
        val isLight = depthView.isLightWallpaper()

        homeState.pages.forEachIndexed { pageIndex, page ->
            val reserved = if (pageIndex == 0) reserved0 else 0
            val grid = HomeGridPageView(this, cols, rows, reserved)
            page.items.forEachIndexed { slotIdx, item ->
                val iv = makeIconView(item, inDock = false, isLight = isLight)
                iv.tag = slotIdx
                grid.addView(iv)
                allIconViews.add(iv)
            }
            pager.addView(grid)
        }

        // Dock Icons
        dockRow.setPadding(dp(10), dp(6), dp(10), dp(6))
        homeState.dockApps.take(prefs.dockMaxCount).forEach { app ->
            val iv = makeIconView(app, inDock = true, isLight = isLight)
            val lp = LinearLayout.LayoutParams(0, MATCH, 1f)
            dockRow.addView(iv, lp)
            allIconViews.add(iv)
        }

        indicator.pageCount = homeState.pages.size
        pager.snapToPage(savedPage.coerceIn(0, (homeState.pages.size - 1).coerceAtLeast(0)), animate = false)
        depthView.updateParallax(tiltX, tiltY, pager.currentPage.toFloat())
    }

    private fun makeIconView(item: HomeItem, inDock: Boolean, isLight: Boolean): GlassIconView {
        val view = GlassIconView(this, prefs, iconEngine).apply {
            isInDock = inDock
            isLightBackdrop = isLight
            editMode = this@LauncherActivity.editMode
            bind(item, iconTargetSizePx, forceReload = true)
        }
        var longPressed = false
        val lpRunnable = Runnable {
            longPressed = true
            hapticTick()
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            waterOverlay.spawnRipple(loc[0] + view.width * 0.5f, loc[1] + view.height * 0.5f, 200f, Color.rgb(180, 232, 255), splash = true)
            showItemContextMenu(item, view, inDock)
        }

        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    view.animatePressDown()
                    v.postDelayed(lpRunnable, 430L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.x - v.width * 0.5f) > v.width * 0.58f || abs(ev.y - v.height * 0.5f) > v.height * 0.58f) {
                        v.removeCallbacks(lpRunnable)
                        view.animatePressUp()
                    }
                    false
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(lpRunnable)
                    view.animatePressUp()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.removeCallbacks(lpRunnable)
                    view.animatePressUp()
                    if (!longPressed) {
                        hapticTick()
                        val loc = IntArray(2)
                        v.getLocationOnScreen(loc)
                        val cx = loc[0] + v.width * 0.5f
                        val cy = loc[1] + v.height * 0.5f
                        when (item) {
                            is HomeItem.App -> {
                                val accent = iconEngine.getAccentColor(item)
                                waterOverlay.spawnRipple(cx, cy, 290f, accent, splash = true)
                                launchApp(item, v)
                            }
                            is HomeItem.Folder -> {
                                waterOverlay.spawnRipple(cx, cy, 260f, Color.rgb(155, 228, 255), splash = true)
                                openFolderOverlay(item)
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }
        return view
    }

    private fun launchApp(app: HomeItem.App, anchor: View) {
        if (app.isInternalSettings) {
            openSettings(null)
            return
        }
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = app.componentName()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            val opts = ActivityOptions.makeScaleUpAnimation(
                anchor, anchor.width / 2, anchor.height / 2, anchor.width, anchor.height
            )
            startActivity(intent, opts.toBundle())
        } catch (_: Exception) {
            Toast.makeText(this, "Could not launch ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings(tab: String?) {
        val intent = Intent(this, SettingsActivity::class.java)
        if (tab != null) intent.putExtra("tab", tab)
        startActivity(intent)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun setEditMode(enable: Boolean) {
        editMode = enable
        editDonePill.visibility = if (enable) View.VISIBLE else View.GONE
        allIconViews.forEach { it.editMode = enable }
    }

    private fun showItemContextMenu(item: HomeItem, anchor: View, inDock: Boolean) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = LiquidGlassDrawable(dp(26).toFloat(), Color.argb(182, 16, 28, 52), darkGlass = true, rimStrength = 1.15f, drawShadow = true)
        }

        val title = TextView(this).apply {
            text = item.label
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(2), dp(8), dp(10))
        }
        panel.addView(title)

        fun addRow(label: String, textColor: Int = Color.WHITE, action: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 14.5f
                setTextColor(textColor)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.argb(24, 255, 255, 255))
                }
                setOnClickListener {
                    closeOverlay()
                    action()
                }
            }
            val lp = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
            panel.addView(tv, lp)
        }

        when (item) {
            is HomeItem.App -> {
                if (!item.isInternalSettings) {
                    addRow("Open App") { launchApp(item, anchor) }
                    addRow("Icon Glass Style…") { showPerAppGlassStyleDialog(item) }
                    if (inDock) {
                        addRow("Remove from Dock") {
                            homeState.dockApps.removeAll { it.stableId == item.stableId }
                            addAppToFirstAvailablePage(item)
                            repo.saveHomeState(homeState)
                            renderAllPagesAndDock()
                        }
                    } else if (homeState.dockApps.size < prefs.dockMaxCount) {
                        addRow("Pin to Liquid Dock") {
                            removeAppFromPages(item)
                            homeState.dockApps.add(item)
                            repo.saveHomeState(homeState)
                            renderAllPagesAndDock()
                        }
                    }
                    if (!inDock) {
                        addRow("Move into Folder…") { showMoveToFolderDialog(item) }
                        addRow("Reorder: Shift Earlier / Later") { showShiftPositionDialog(item) }
                    }
                    addRow("App Info") {
                        try {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${item.packageName}")))
                        } catch (_: Exception) {
                        }
                    }
                    if (!item.isSystemApp) {
                        addRow("Uninstall", Color.rgb(255, 130, 145)) {
                            try {
                                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${item.packageName}")))
                            } catch (_: Exception) {
                            }
                        }
                    }
                } else {
                    addRow("Open Glass Studio") { openSettings(null) }
                    addRow("Toggle Wobble Edit Mode") { setEditMode(!editMode) }
                }
            }
            is HomeItem.Folder -> {
                addRow("Open Folder") { openFolderOverlay(item) }
                addRow("Rename Folder") { showRenameFolderDialog(item) }
                addRow("Ungroup Folder") {
                    homeState.pages.forEach { pg ->
                        val idx = pg.items.indexOfFirst { it.stableId == item.stableId }
                        if (idx >= 0) {
                            pg.items.removeAt(idx)
                            pg.items.addAll(idx, item.apps)
                        }
                    }
                    repackPages()
                    repo.saveHomeState(homeState)
                    renderAllPagesAndDock()
                }
            }
        }
        addRow("Cancel", Color.argb(190, 220, 236, 255)) {}

        showCenteredOverlayCard(panel, maxWidthDp = 280)
    }

    private fun showQuickLauncherSheet() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = LiquidGlassDrawable(dp(30).toFloat(), Color.argb(180, 14, 24, 48), darkGlass = true, rimStrength = 1.15f, drawShadow = true)
        }
        val title = TextView(this).apply {
            text = "Liquid Glass Studio"
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(6), 0, dp(6), dp(4))
        }
        val sub = TextView(this).apply {
            text = "Customize icons, depth wallpaper, clock & water transitions"
            textSize = 12.5f
            setTextColor(Color.argb(195, 200, 230, 255))
            setPadding(dp(6), 0, dp(6), dp(12))
        }
        panel.addView(title)
        panel.addView(sub)

        fun addBtn(label: String, accent: Int, onClick: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 14.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.WHITE)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = LiquidGlassDrawable(dp(16).toFloat(), accent, darkGlass = false, rimStrength = 0.85f)
                setOnClickListener {
                    closeOverlay()
                    onClick()
                }
            }
            val lp = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
            panel.addView(tv, lp)
        }

        addBtn("✦  Icon Glass Style & Animations", Color.argb(85, 70, 195, 255)) { openSettings("icons") }
        addBtn("⛰  Depth Wallpaper & Depth Clock", Color.argb(85, 130, 95, 255)) { openSettings("depth") }
        addBtn("💧  Water Drop Transitions", Color.argb(85, 45, 210, 195)) { openSettings("water") }
        addBtn("⊞  Grid, Dock & Performance", Color.argb(70, 255, 255, 255)) { openSettings("layout") }
        addBtn("⌂  Set as Default Launcher", Color.argb(95, 38, 198, 118)) { requestDefaultHome() }
        addBtn("↻  Auto-Arrange All Apps", Color.argb(56, 255, 255, 255)) {
            prefs.clearLayout()
            prefs.clearDock()
            reloadHomeData(forceRebuildViews = true)
            Toast.makeText(this, "All apps arranged on Home Screen!", Toast.LENGTH_SHORT).show()
        }

        showCenteredOverlayCard(panel, maxWidthDp = 320)
    }

    private fun openFolderOverlay(folder: HomeItem.Folder) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = LiquidGlassDrawable(dp(34).toFloat(), Color.argb(122, 210, 234, 255), darkGlass = false, rimStrength = 1.2f, drawShadow = true)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = folder.title
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            setOnClickListener {
                closeOverlay()
                showRenameFolderDialog(folder)
            }
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { closeOverlay() }
        }
        header.addView(titleTv)
        header.addView(closeBtn)
        box.addView(header)

        val scroll = ScrollView(this)
        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(14), 0, dp(6))
        }
        val cellW = dp(88)
        val cellH = dp(102)
        folder.apps.forEach { app ->
            val iv = GlassIconView(this, prefs, iconEngine).apply {
                isLightBackdrop = false
                showLabel = true
                bind(app, iconTargetSizePx, forceReload = false)
                setOnClickListener {
                    closeOverlay()
                    launchApp(app, this)
                }
                setOnLongClickListener {
                    folder.apps.remove(app)
                    addAppToFirstAvailablePage(app)
                    repackPages()
                    repo.saveHomeState(homeState)
                    closeOverlay()
                    renderAllPagesAndDock()
                    Toast.makeText(this@LauncherActivity, "${app.label} moved out of folder", Toast.LENGTH_SHORT).show()
                    true
                }
            }
            grid.addView(iv, GridLayout.LayoutParams().apply {
                width = cellW
                height = cellH
            })
        }
        scroll.addView(grid)
        box.addView(scroll, LinearLayout.LayoutParams(WRAP, WRAP))

        showCenteredOverlayCard(box, maxWidthDp = 320)
    }

    private fun openSpotlightSearch() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), maxOf(topInsetPx, dp(28)) + dp(14), dp(18), dp(24))
        }
        val searchBox = EditText(this).apply {
            hint = "Search any app or game…"
            setHintTextColor(Color.argb(175, 220, 238, 255))
            setTextColor(Color.WHITE)
            textSize = 15.5f
            isSingleLine = true
            setPadding(dp(20), dp(13), dp(20), dp(13))
            background = LiquidGlassDrawable(dp(26).toFloat(), Color.argb(110, 215, 240, 255), darkGlass = false, rimStrength = 1.1f)
        }
        container.addView(searchBox, LinearLayout.LayoutParams(MATCH, WRAP))

        val hintNote = TextView(this).apply {
            text = "All apps live on your Home Screen pages • Tap to launch"
            textSize = 11.5f
            setTextColor(Color.argb(185, 220, 240, 255))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        container.addView(hintNote)

        val scroll = ScrollView(this)
        val grid = GridLayout(this).apply {
            columnCount = 4
            setPadding(0, dp(8), 0, dp(20))
        }
        scroll.addView(grid)
        container.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val allApps = mutableListOf<HomeItem.App>()
        homeState.dockApps.forEach { allApps.add(it) }
        homeState.pages.forEach { pg ->
            pg.items.forEach {
                when (it) {
                    is HomeItem.App -> allApps.add(it)
                    is HomeItem.Folder -> allApps.addAll(it.apps)
                }
            }
        }
        val uniqueApps = allApps.distinctBy { it.stableId }.sortedBy { it.label.lowercase() }

        fun populate(q: String) {
            grid.removeAllViews()
            val matches = if (q.isBlank()) uniqueApps.take(24)
            else uniqueApps.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
            val screenW = resources.displayMetrics.widthPixels
            val cellW = (screenW - dp(36)) / 4
            val cellH = dp(96)
            matches.forEach { app ->
                val iv = GlassIconView(this, prefs, iconEngine).apply {
                    isLightBackdrop = false
                    showLabel = true
                    bind(app, iconTargetSizePx, forceReload = false)
                    setOnClickListener {
                        closeOverlay()
                        launchApp(app, this)
                    }
                }
                grid.addView(iv, GridLayout.LayoutParams().apply {
                    width = cellW
                    height = cellH
                })
            }
        }
        populate("")

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                populate(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        overlayHost.removeAllViews()
        overlayHost.setBackgroundColor(Color.argb(120, 4, 10, 26))
        overlayHost.addView(container, FrameLayout.LayoutParams(MATCH, MATCH))
        overlayHost.setOnClickListener { closeOverlay() }
        overlayHost.visibility = View.VISIBLE
        overlayHost.alpha = 0f
        overlayHost.animate().alpha(1f).setDuration(200).start()
        depthView.setOverlayBlur(1f)
    }

    private fun showCenteredOverlayCard(card: View, maxWidthDp: Int) {
        overlayHost.removeAllViews()
        overlayHost.setBackgroundColor(Color.argb(95, 4, 10, 26))
        val lp = FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels - dp(40), dp(maxWidthDp)), WRAP, Gravity.CENTER)
        card.scaleX = 0.86f
        card.scaleY = 0.86f
        card.alpha = 0f
        overlayHost.addView(card, lp)
        overlayHost.setOnClickListener { closeOverlay() }
        overlayHost.visibility = View.VISIBLE
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240).setInterpolator(OvershootInterpolator(1.4f)).start()
        depthView.setOverlayBlur(0.95f)
    }

    private fun closeOverlay() {
        overlayHost.visibility = View.GONE
        overlayHost.removeAllViews()
        depthView.setOverlayBlur(0f)
    }

    private fun showPerAppGlassStyleDialog(app: HomeItem.App) {
        val options = arrayOf("Use Global Default", "Jewel Crystal", "Clear Prism", "Frosted Tint", "Dark Obsidian", "Glass Lens (Full Art)")
        val styles = arrayOf<GlassStyle?>(null, GlassStyle.JEWEL_CRYSTAL, GlassStyle.CLEAR_PRISM, GlassStyle.FROSTED_TINT, GlassStyle.DARK_OBSIDIAN, GlassStyle.GLASS_OVERLAY)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("${app.label} — Glass Style")
            .setItems(options) { _, which ->
                prefs.setAppGlassOverride(app.packageName, styles[which])
                iconEngine.clearCache()
                renderAllPagesAndDock()
            }.show()
    }

    private fun showMoveToFolderDialog(app: HomeItem.App) {
        val folders = mutableListOf<HomeItem.Folder>()
        homeState.pages.forEach { pg -> pg.items.filterIsInstance<HomeItem.Folder>().forEach { folders.add(it) } }
        val names = mutableListOf("+ New Liquid Folder")
        folders.forEach { names.add(it.title) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Move ${app.label}")
            .setItems(names.toTypedArray()) { _, which ->
                removeAppFromPages(app)
                if (which == 0) {
                    val f = HomeItem.Folder(UUID.randomUUID().toString(), "Folder", mutableListOf(app))
                    val targetPg = homeState.pages.getOrNull(pager.currentPage) ?: homeState.pages.first()
                    targetPg.items.add(f)
                } else {
                    folders[which - 1].apps.add(app)
                }
                repackPages()
                repo.saveHomeState(homeState)
                renderAllPagesAndDock()
            }.show()
    }

    private fun showShiftPositionDialog(app: HomeItem.App) {
        val opts = arrayOf("← Move Earlier", "→ Move Later", "Move to Next Page", "Move to Previous Page")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Reorder ${app.label}")
            .setItems(opts) { _, which ->
                var foundPage = -1
                var foundIdx = -1
                homeState.pages.forEachIndexed { pi, pg ->
                    val idx = pg.items.indexOfFirst { it.stableId == app.stableId }
                    if (idx >= 0) {
                        foundPage = pi
                        foundIdx = idx
                    }
                }
                if (foundPage < 0) return@setItems
                val pg = homeState.pages[foundPage]
                when (which) {
                    0 -> if (foundIdx > 0) {
                        pg.items.removeAt(foundIdx)
                        pg.items.add(foundIdx - 1, app)
                    }
                    1 -> if (foundIdx < pg.items.size - 1) {
                        pg.items.removeAt(foundIdx)
                        pg.items.add(foundIdx + 1, app)
                    }
                    2 -> {
                        pg.items.removeAt(foundIdx)
                        if (foundPage + 1 >= homeState.pages.size) homeState.pages.add(HomePage())
                        homeState.pages[foundPage + 1].items.add(0, app)
                    }
                    3 -> if (foundPage > 0) {
                        pg.items.removeAt(foundIdx)
                        homeState.pages[foundPage - 1].items.add(app)
                    }
                }
                repackPages()
                repo.saveHomeState(homeState)
                renderAllPagesAndDock()
            }.show()
    }

    private fun showRenameFolderDialog(folder: HomeItem.Folder) {
        val input = EditText(this).apply { setText(folder.title); setSingleLine() }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rename Folder")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                folder.title = input.text.toString().trim().ifEmpty { "Folder" }
                repo.saveHomeState(homeState)
                renderAllPagesAndDock()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeAppFromPages(app: HomeItem.App) {
        homeState.pages.forEach { pg ->
            pg.items.removeAll { it.stableId == app.stableId }
            pg.items.filterIsInstance<HomeItem.Folder>().forEach { f -> f.apps.removeAll { it.stableId == app.stableId } }
            pg.items.removeAll { it is HomeItem.Folder && it.apps.isEmpty() }
        }
    }

    private fun addAppToFirstAvailablePage(app: HomeItem.App) {
        val (cap0, capOther) = computePageCapacities()
        for (i in homeState.pages.indices) {
            val cap = if (i == 0) cap0 else capOther
            if (homeState.pages[i].items.size < cap) {
                homeState.pages[i].items.add(app)
                return
            }
        }
        homeState.pages.add(HomePage(mutableListOf(app)))
    }

    private fun repackPages() {
        val (cap0, capOther) = computePageCapacities()
        val all = mutableListOf<HomeItem>()
        homeState.pages.forEach { all.addAll(it.items) }
        val newPages = mutableListOf<HomePage>()
        var cur = HomePage()
        var cap = cap0
        for (it in all) {
            if (cur.items.size >= cap) {
                newPages.add(cur)
                cur = HomePage()
                cap = capOther
            }
            cur.items.add(it)
        }
        if (cur.items.isNotEmpty() || newPages.isEmpty()) newPages.add(cur)
        homeState.pages.clear()
        homeState.pages.addAll(newPages)
    }

    private fun requestDefaultHome() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 101)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Open Settings → Apps → Default Apps → Home App → Liquid Glass", Toast.LENGTH_LONG).show()
        }
    }

    private fun initSensors() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        rotSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (prefs.perfMode == PerfMode.BATTERY) return
        val rawX: Float
        val rawY: Float
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            rawX = (-event.values[0] / 5.5f).coerceIn(-1f, 1f)
            rawY = ((event.values[1] - 4.5f) / 5.5f).coerceIn(-1f, 1f)
        } else {
            val mat = FloatArray(9)
            SensorManager.getRotationMatrixFromVector(mat, event.values)
            val orient = FloatArray(3)
            SensorManager.getOrientation(mat, orient)
            rawX = (orient[2] * 1.9f).coerceIn(-1f, 1f)
            rawY = ((orient[1] + 0.65f) * 1.9f).coerceIn(-1f, 1f)
        }
        // Smooth low-pass filter for buttery liquid depth feel!
        tiltX += (rawX - tiltX) * 0.14f
        tiltY += (rawY - tiltY) * 0.14f
        depthView.updateParallax(tiltX, tiltY, currentScrollProg)
        allIconViews.forEach { it.setTilt(tiltX, tiltY) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun registerSystemReceivers() {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val pf = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemReceiver, f, RECEIVER_NOT_EXPORTED)
            registerReceiver(systemReceiver, pf, RECEIVER_EXPORTED)
        } else {
            registerReceiver(systemReceiver, f)
            registerReceiver(systemReceiver, pf)
        }
    }

    override fun onResume() {
        super.onResume()
        val s = rotSensor ?: accelSensor
        if (s != null) {
            sensorManager?.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        }
        if (lastConfigVer != prefs.configVersion && lastConfigVer != -1L) {
            lastConfigVer = prefs.configVersion
            iconEngine.clearCache()
            updateInsetsAndLayout()
            reloadHomeData(forceRebuildViews = true)
            depthView.reloadWallpaperIfNeeded(force = true)
        } else {
            depthView.invalidate()
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (overlayHost.visibility == View.VISIBLE) {
            closeOverlay()
        } else if (editMode) {
            setEditMode(false)
        } else {
            pager.snapToPage(0, animate = true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            overlayHost.visibility == View.VISIBLE -> closeOverlay()
            editMode -> setEditMode(false)
            pager.currentPage > 0 -> pager.snapToPage(0, animate = true)
            // Stay on home screen!
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(systemReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun hapticTick() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    private fun dp(v: Int): Int = GlassHelper.dp(this, v.toFloat()).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
