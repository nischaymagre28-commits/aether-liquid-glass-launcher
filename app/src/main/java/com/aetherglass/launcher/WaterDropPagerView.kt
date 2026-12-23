package com.aetherglass.launcher

import android.content.Context
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller
import kotlin.math.*

/**
 * Custom 120Hz/144Hz paginated Home Screen container (NO App Drawer — all apps live on Home Pages!).
 * Implements ALL 4 requested Water Drop scrolling & transition physics:
 *   1. LIQUID_MENISCUS  - surface-tension stretch & staggered row wave drag
 *   2. WATER_DROP_WAVE  - radial sinusoidal droplet ripple wave across grid icons
 *   3. BUBBLE_MORPH     - droplet zoom dissolve & glass bubble expansion
 *   4. FLUID_CASCADE    - diagonal raindrop cascade trail
 */
class WaterDropPagerView(
    context: Context,
    private val prefs: Prefs,
    private val onPageProgress: (Float) -> Unit,
    private val onSwipeTrail: (Float, Float) -> Unit,
    private val onSwipeDown: () -> Unit,
    private val onEmptyLongPress: (Float, Float) -> Unit
) : ViewGroup(context) {

    var currentPage: Int = 0
        private set

    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxFlingVel = ViewConfiguration.get(context).scaledMaximumFlingVelocity

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var isDraggingH = false
    private var triggeredSwipeDown = false
    private var longPressRunnable: Runnable? = null

    init {
        isMotionEventSplittingEnabled = false
        clipChildren = false
        clipToPadding = false
    }

    fun getPageCount(): Int = childCount

    fun snapToPage(page: Int, animate: Boolean = true) {
        if (childCount == 0) return
        val target = page.coerceIn(0, childCount - 1)
        currentPage = target
        val targetX = target * width
        if (animate && width > 0) {
            val dx = targetX - scrollX
            val dur = (340 + abs(dx) * 140 / max(1, width)).coerceIn(280, 600)
            scroller.startScroll(scrollX, 0, dx, 0, dur)
            postInvalidateOnAnimation()
        } else {
            scroller.abortAnimation()
            scrollTo(targetX, 0)
            applyWaterDropTransforms()
            onPageProgress(target.toFloat())
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(cw, ch)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h)
        }
        if (currentPage >= childCount && childCount > 0) currentPage = childCount - 1
        scrollTo(currentPage * w, 0)
        applyWaterDropTransforms()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                isDraggingH = false
                triggeredSwipeDown = false
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                }
                initVelocity()
                velocityTracker?.addMovement(ev)
                scheduleEmptyLongPress(ev.x, ev.y)
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                    cancelEmptyLongPress()
                }
                if (abs(dx) > touchSlop * 1.1f && abs(dx) > abs(dy) * 1.15f) {
                    isDraggingH = true
                    return true
                }
                if (dy > touchSlop * 3.8f && abs(dy) > abs(dx) * 1.6f && !triggeredSwipeDown) {
                    triggeredSwipeDown = true
                    onSwipeDown()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelEmptyLongPress()
                releaseVelocity()
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        initVelocity()
        velocityTracker?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                scheduleEmptyLongPress(ev.x, ev.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = lastX - ev.x
                lastX = ev.x
                if (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop) {
                    cancelEmptyLongPress()
                }
                if (!isDraggingH && abs(ev.x - downX) > touchSlop) {
                    isDraggingH = true
                }
                if (isDraggingH && width > 0) {
                    val maxScroll = max(0, (childCount - 1) * width)
                    // Elastic water meniscus rubber-band overscroll at page 0 and last page!
                    var newX = scrollX + dx
                    if (newX < 0 || newX > maxScroll) {
                        newX = scrollX + dx * 0.34f
                    }
                    scrollTo(newX.toInt(), 0)
                    onSwipeTrail(ev.x, ev.y)
                    applyWaterDropTransforms()
                    onPageProgress(scrollX.toFloat() / width.toFloat())
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cancelEmptyLongPress()
                velocityTracker?.computeCurrentVelocity(1000, maxFlingVel.toFloat())
                val vx = velocityTracker?.xVelocity ?: 0f
                if (width > 0 && childCount > 0) {
                    val curProg = scrollX.toFloat() / width.toFloat()
                    val target = when {
                        vx < -680f -> ceil(curProg).toInt()
                        vx > 680f -> floor(curProg).toInt()
                        else -> curProg.roundToInt()
                    }.coerceIn(0, childCount - 1)
                    snapToPage(target, animate = true)
                }
                isDraggingH = false
                releaseVelocity()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, scroller.currY)
            applyWaterDropTransforms()
            if (width > 0) {
                onPageProgress(scrollX.toFloat() / width.toFloat())
            }
            postInvalidateOnAnimation()
        } else {
            applyWaterDropTransforms()
        }
    }

    /** Applies genuine fluid Water Drop physics individually to every icon inside visible pages! */
    fun applyWaterDropTransforms() {
        val w = width.toFloat()
        if (w <= 0f) return
        val style = prefs.transitionStyle
        val bounce = prefs.springBounce

        for (p in 0 until childCount) {
            val page = getChildAt(p) as? HomeGridPageView ?: continue
            val pageOffset = (p * w - scrollX) / w // 0 = centered, -1 = left, +1 = right
            val absOff = abs(pageOffset)
            if (absOff > 1.35f) {
                page.alpha = 0f
                continue
            }
            page.alpha = 1f
            val dir = sign(pageOffset)

            // Subtle page-level scale/alpha for bubble morph
            when (style) {
                TransitionStyle.BUBBLE_MORPH -> {
                    page.pivotX = w * (if (pageOffset < 0) 0.25f else 0.75f)
                    page.pivotY = height * 0.52f
                    val s = (1f - absOff * 0.16f).coerceIn(0.75f, 1f)
                    page.scaleX = s
                    page.scaleY = s
                    page.alpha = (1f - absOff * 0.85f).coerceIn(0f, 1f)
                }
                else -> {
                    page.scaleX = 1f
                    page.scaleY = 1f
                }
            }

            // Individual icon liquid meniscus / droplet wave / cascade choreography!
            val totalChildren = page.childCount
            val cols = max(1, page.gridCols)
            val rows = max(1, page.gridRows)
            for (i in 0 until totalChildren) {
                val child = page.getChildAt(i)
                val gridPos = (child.tag as? Int) ?: i
                val row = gridPos / cols
                val col = gridPos % cols
                val normRow = if (rows > 1) row.toFloat() / (rows - 1) else 0.5f
                val normCol = if (cols > 1) col.toFloat() / (cols - 1) else 0.5f

                when (style) {
                    TransitionStyle.LIQUID_MENISCUS -> {
                        // Surface tension meniscus curve: center rows lead, top & bottom trail like a teardrop!
                        val centerCurve = 1f - abs(normRow - 0.45f) * 2.0f
                        val lagX = -dir * absOff * (1f - centerCurve) * w * 0.085f * bounce
                        // Droplet horizontal stretch & vertical squash while moving
                        val stretch = 1f + sin(absOff * PI).toFloat() * 0.13f * bounce
                        val squash = 1f - sin(absOff * PI).toFloat() * 0.08f * bounce
                        child.translationX = lagX
                        child.translationY = sin(absOff * PI).toFloat() * (normRow - 0.5f) * 18f * bounce
                        child.scaleX = stretch
                        child.scaleY = squash
                        child.rotation = -pageOffset * (normRow - 0.45f) * 7.5f * bounce
                        child.alpha = (1f - absOff * 0.35f).coerceIn(0.45f, 1f)
                    }
                    TransitionStyle.WATER_DROP_WAVE -> {
                        // Radial sinusoidal water wave crest travels smoothly across the icons!
                        val distFromEdge = if (pageOffset >= 0) normCol else (1f - normCol)
                        val wavePhase = (absOff * 2.4f - distFromEdge * 0.85f) * PI.toFloat()
                        val wave = sin(wavePhase.coerceIn(0f, PI.toFloat() * 1.4f))
                        child.translationX = pageOffset * distFromEdge * w * 0.05f * bounce
                        child.translationY = -wave * GlassHelper.dp(context, 22f) * bounce * (0.5f + 0.5f * normRow)
                        val swell = 1f + wave * 0.16f * bounce - absOff * 0.12f
                        child.scaleX = swell.coerceIn(0.75f, 1.24f)
                        child.scaleY = swell.coerceIn(0.75f, 1.24f)
                        child.rotation = -wave * dir * 6f * bounce
                        child.alpha = (1f - absOff * 0.45f).coerceIn(0.35f, 1f)
                    }
                    TransitionStyle.BUBBLE_MORPH -> {
                        val radial = hypot(normCol - 0.5f, normRow - 0.45f)
                        val bubbleDelay = (1f - radial).coerceIn(0f, 1f)
                        val shrink = (1f - absOff * (0.28f + 0.25f * bubbleDelay)).coerceIn(0.38f, 1f)
                        child.translationX = (normCol - 0.5f) * -pageOffset * w * 0.16f * bounce
                        child.translationY = (normRow - 0.5f) * -absOff * GlassHelper.dp(context, 48f) * bounce
                        child.scaleX = shrink
                        child.scaleY = shrink
                        child.rotation = 0f
                        child.alpha = (1f - absOff * (0.65f + 0.35f * radial)).coerceIn(0.1f, 1f)
                    }
                    TransitionStyle.FLUID_CASCADE -> {
                        // Diagonal raindrop waterfall slip across glass!
                        val diag = (normRow * 0.65f + (if (pageOffset >= 0) normCol else 1f - normCol) * 0.35f)
                        val trail = absOff * diag * w * 0.18f * bounce
                        child.translationX = dir * trail
                        child.translationY = absOff * (diag - 0.35f) * GlassHelper.dp(context, 38f) * bounce
                        val s = (1f - absOff * 0.18f * diag).coerceIn(0.76f, 1.05f)
                        child.scaleX = s + sin(absOff * PI).toFloat() * 0.06f
                        child.scaleY = s - sin(absOff * PI).toFloat() * 0.04f
                        child.rotation = dir * absOff * 8f * diag * bounce
                        child.alpha = (1f - absOff * 0.42f).coerceIn(0.4f, 1f)
                    }
                }
            }
        }
    }

    private fun scheduleEmptyLongPress(x: Float, y: Float) {
        cancelEmptyLongPress()
        // Only trigger empty-space long press if touch didn't hit an app icon directly
        val page = getChildAt(currentPage) as? HomeGridPageView ?: return
        val hitIcon = page.findIconAt(x, y) != null
        if (hitIcon) return
        val r = Runnable {
            if (!isDraggingH) {
                onEmptyLongPress(x, y)
            }
        }
        longPressRunnable = r
        postDelayed(r, 460L)
    }

    private fun cancelEmptyLongPress() {
        longPressRunnable?.let { removeCallbacks(it) }
        longPressRunnable = null
    }

    private fun initVelocity() {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
    }

    private fun releaseVelocity() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}

/**
 * Single Home Screen page holding a responsive grid of Liquid Glass icons.
 * Page 0 reserves top rows cleanly so the Giant Depth Clock peeks gracefully behind the crystal peak!
 */
class HomeGridPageView(
    context: Context,
    val gridCols: Int,
    val gridRows: Int,
    val reservedTopRows: Int
) : ViewGroup(context) {

    val slotRects = mutableListOf<RectF>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)

        val padH = GlassHelper.dp(context, 14f)
        val cellW = ((w - padH * 2f) / gridCols).toInt()
        val cellH = (h / gridRows.toFloat()).toInt()
        val cw = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(cw, ch)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        val padH = GlassHelper.dp(context, 14f)
        val cellW = (w - padH * 2f) / gridCols
        val cellH = h.toFloat() / gridRows

        slotRects.clear()
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val slotIndex = (child.tag as? Int) ?: i
            val col = slotIndex % gridCols
            val row = (slotIndex / gridCols) + reservedTopRows
            val left = (padH + col * cellW).toInt()
            val top = (row * cellH).toInt()
            child.layout(left, top, (left + cellW).toInt(), (top + cellH).toInt())
            slotRects.add(RectF(left.toFloat(), top.toFloat(), left + cellW, top + cellH))
        }
    }

    fun findIconAt(x: Float, y: Float): View? {
        for (i in childCount - 1 downTo 0) {
            val c = getChildAt(i)
            if (x >= c.left && x <= c.right && y >= c.top && y <= c.bottom) return c
        }
        return null
    }
}
