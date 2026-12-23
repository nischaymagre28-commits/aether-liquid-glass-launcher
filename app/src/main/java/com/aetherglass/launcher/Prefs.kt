package com.aetherglass.launcher

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class GlassStyle(val id: String, val label: String) {
    JEWEL_CRYSTAL("jewel", "Jewel Crystal"),
    CLEAR_PRISM("clear", "Clear Prism"),
    FROSTED_TINT("frosted", "Frosted Tint"),
    DARK_OBSIDIAN("obsidian", "Dark Obsidian"),
    GLASS_OVERLAY("overlay", "Glass Lens");

    companion object {
        fun fromId(id: String?): GlassStyle =
            entries.firstOrNull { it.id == id } ?: JEWEL_CRYSTAL
    }
}

enum class TransitionStyle(val id: String, val label: String, val subtitle: String) {
    LIQUID_MENISCUS("meniscus", "Liquid Meniscus", "Surface tension stretch & bounce"),
    WATER_DROP_WAVE("wave", "Water Drop Wave", "Radial ripple wave across icons"),
    BUBBLE_MORPH("bubble", "Bubble Morph", "Droplet zoom dissolve & expand"),
    FLUID_CASCADE("cascade", "Fluid Cascade", "Raindrop glide with elastic trail");

    companion object {
        fun fromId(id: String?): TransitionStyle =
            entries.firstOrNull { it.id == id } ?: LIQUID_MENISCUS
    }
}

enum class ClockStyle(val id: String, val label: String) {
    LIQUID_GLASS("liquid", "Liquid Glass"),
    FROSTED_BOLD("frosted", "Frosted Bold"),
    CRYSTAL_OUTLINE("outline", "Crystal Outline"),
    STACKED_MODERN("stacked", "Stacked Depth"),
    MINIMAL_PILL("minimal", "Minimal Pill");

    companion object {
        fun fromId(id: String?): ClockStyle =
            entries.firstOrNull { it.id == id } ?: LIQUID_GLASS
    }
}

enum class AnimMode(val id: String, val label: String) {
    FLOAT_TILT("float_tilt", "Float + Tilt"),
    TILT_ONLY("tilt", "Gyro Tilt"),
    SHIMMER("shimmer", "Glass Shimmer"),
    CALM("calm", "Calm");

    companion object {
        fun fromId(id: String?): AnimMode =
            entries.firstOrNull { it.id == id } ?: FLOAT_TILT
    }
}

enum class PerfMode(val id: String, val label: String) {
    AUTO("auto", "Auto"),
    ULTRA("ultra", "Ultra 144Hz"),
    BATTERY("battery", "Battery Saver");

    companion object {
        fun fromId(id: String?): PerfMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class WallpaperId(val id: String, val label: String, val isLightSky: Boolean, val defaultClockY: Float) {
    AURORA("aurora", "Aurora Glass", false, 0.34f),
    EMERALD("emerald", "Emerald Lagoon", false, 0.35f),
    SUNSET("sunset", "Sunset Obsidian", false, 0.34f),
    CRYSTAL("crystal", "Crystal Bloom", true, 0.42f),
    CUSTOM("custom", "Custom Photo", false, 0.34f),
    SYSTEM("system", "System Live", false, 0.34f);

    companion object {
        fun fromId(id: String?): WallpaperId =
            entries.firstOrNull { it.id == id } ?: AURORA
    }
}

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("liquid_glass_prefs", Context.MODE_PRIVATE)

    var glassStyle: GlassStyle
        get() = GlassStyle.fromId(sp.getString("glass_style", GlassStyle.JEWEL_CRYSTAL.id))
        set(v) = sp.edit().putString("glass_style", v.id).apply()

    var useHeroIcons: Boolean
        get() = sp.getBoolean("use_hero_icons", true)
        set(v) = sp.edit().putBoolean("use_hero_icons", v).apply()

    var glassOpacity: Float
        get() = sp.getFloat("glass_opacity", 0.88f).coerceIn(0.42f, 1.0f)
        set(v) = sp.edit().putFloat("glass_opacity", v.coerceIn(0.42f, 1.0f)).apply()

    var specularStrength: Float
        get() = sp.getFloat("specular_strength", 0.92f).coerceIn(0.15f, 1.35f)
        set(v) = sp.edit().putFloat("specular_strength", v.coerceIn(0.15f, 1.35f)).apply()

    var cornerRoundness: Float
        get() = sp.getFloat("corner_roundness", 0.50f).coerceIn(0.15f, 1.0f)
        set(v) = sp.edit().putFloat("corner_roundness", v.coerceIn(0.15f, 1.0f)).apply()

    var iconSizeScale: Float
        get() = sp.getFloat("icon_size_scale", 1.0f).coerceIn(0.75f, 1.25f)
        set(v) = sp.edit().putFloat("icon_size_scale", v.coerceIn(0.75f, 1.25f)).apply()

    var gridCols: Int
        get() = sp.getInt("grid_cols", 4).coerceIn(4, 5)
        set(v) = sp.edit().putInt("grid_cols", v.coerceIn(4, 5)).apply()

    var gridRows: Int
        get() = sp.getInt("grid_rows", 6).coerceIn(5, 7)
        set(v) = sp.edit().putInt("grid_rows", v.coerceIn(5, 7)).apply()

    var showLabels: Boolean
        get() = sp.getBoolean("show_labels", true)
        set(v) = sp.edit().putBoolean("show_labels", v).apply()

    var animMode: AnimMode
        get() = AnimMode.fromId(sp.getString("anim_mode", AnimMode.FLOAT_TILT.id))
        set(v) = sp.edit().putString("anim_mode", v.id).apply()

    var wallpaperId: WallpaperId
        get() = WallpaperId.fromId(sp.getString("wallpaper_id", WallpaperId.AURORA.id))
        set(v) = sp.edit().putString("wallpaper_id", v.id).apply()

    var customWallpaperPath: String?
        get() = sp.getString("custom_wp_path", null)
        set(v) = sp.edit().putString("custom_wp_path", v).apply()

    var customMaskHeight: Float
        get() = sp.getFloat("custom_mask_height", 0.0f).coerceIn(0f, 0.55f)
        set(v) = sp.edit().putFloat("custom_mask_height", v.coerceIn(0f, 0.55f)).apply()

    var parallaxStrength: Float
        get() = sp.getFloat("parallax_strength", 0.78f).coerceIn(0f, 1.4f)
        set(v) = sp.edit().putFloat("parallax_strength", v.coerceIn(0f, 1.4f)).apply()

    var clockEnabled: Boolean
        get() = sp.getBoolean("clock_enabled", true)
        set(v) = sp.edit().putBoolean("clock_enabled", v).apply()

    var clockStyle: ClockStyle
        get() = ClockStyle.fromId(sp.getString("clock_style", ClockStyle.LIQUID_GLASS.id))
        set(v) = sp.edit().putString("clock_style", v.id).apply()

    var clockSizeScale: Float
        get() = sp.getFloat("clock_size_scale", 1.0f).coerceIn(0.65f, 1.35f)
        set(v) = sp.edit().putFloat("clock_size_scale", v.coerceIn(0.65f, 1.35f)).apply()

    var clockYOffset: Float
        get() = sp.getFloat("clock_y_offset", 0.0f).coerceIn(-0.18f, 0.22f)
        set(v) = sp.edit().putFloat("clock_y_offset", v.coerceIn(-0.18f, 0.22f)).apply()

    var depthOverlap: Float
        get() = sp.getFloat("depth_overlap", 0.55f).coerceIn(0.0f, 1.0f)
        set(v) = sp.edit().putFloat("depth_overlap", v.coerceIn(0.0f, 1.0f)).apply()

    var clock24h: Boolean
        get() = sp.getBoolean("clock_24h", false)
        set(v) = sp.edit().putBoolean("clock_24h", v).apply()

    var showDatePill: Boolean
        get() = sp.getBoolean("show_date_pill", true)
        set(v) = sp.edit().putBoolean("show_date_pill", v).apply()

    var bgBlur: Float
        get() = sp.getFloat("bg_blur", 0.0f).coerceIn(0f, 1.0f)
        set(v) = sp.edit().putFloat("bg_blur", v.coerceIn(0f, 1.0f)).apply()

    var bgDim: Float
        get() = sp.getFloat("bg_dim", 0.08f).coerceIn(0f, 0.6f)
        set(v) = sp.edit().putFloat("bg_dim", v.coerceIn(0f, 0.6f)).apply()

    var transitionStyle: TransitionStyle
        get() = TransitionStyle.fromId(sp.getString("transition_style", TransitionStyle.LIQUID_MENISCUS.id))
        set(v) = sp.edit().putString("transition_style", v.id).apply()

    var waterRippleEnabled: Boolean
        get() = sp.getBoolean("water_ripple_enabled", true)
        set(v) = sp.edit().putBoolean("water_ripple_enabled", v).apply()

    var waterRippleStrength: Float
        get() = sp.getFloat("water_ripple_strength", 0.85f).coerceIn(0.2f, 1.4f)
        set(v) = sp.edit().putFloat("water_ripple_strength", v.coerceIn(0.2f, 1.4f)).apply()

    var springBounce: Float
        get() = sp.getFloat("spring_bounce", 0.72f).coerceIn(0.2f, 1.2f)
        set(v) = sp.edit().putFloat("spring_bounce", v.coerceIn(0.2f, 1.2f)).apply()

    var floatingBubbles: Boolean
        get() = sp.getBoolean("floating_bubbles", true)
        set(v) = sp.edit().putBoolean("floating_bubbles", v).apply()

    var dockEnabled: Boolean
        get() = sp.getBoolean("dock_enabled", true)
        set(v) = sp.edit().putBoolean("dock_enabled", v).apply()

    var dockOpacity: Float
        get() = sp.getFloat("dock_opacity", 0.42f).coerceIn(0.12f, 0.88f)
        set(v) = sp.edit().putFloat("dock_opacity", v.coerceIn(0.12f, 0.88f)).apply()

    var dockMaxCount: Int
        get() = sp.getInt("dock_max_count", 4).coerceIn(4, 5)
        set(v) = sp.edit().putInt("dock_max_count", v.coerceIn(4, 5)).apply()

    var searchPillEnabled: Boolean
        get() = sp.getBoolean("search_pill_enabled", true)
        set(v) = sp.edit().putBoolean("search_pill_enabled", v).apply()

    var perfMode: PerfMode
        get() = PerfMode.fromId(sp.getString("perf_mode", PerfMode.AUTO.id))
        set(v) = sp.edit().putString("perf_mode", v.id).apply()

    var configVersion: Long
        get() = sp.getLong("config_version", 1L)
        set(v) = sp.edit().putLong("config_version", v).apply()

    var iconCacheVersion: Long
        get() = sp.getLong("icon_cache_version", 1L)
        set(v) = sp.edit().putLong("icon_cache_version", v).apply()

    fun bumpConfigVersion() {
        configVersion = configVersion + 1L
    }

    fun bumpIconCacheVersion() {
        iconCacheVersion = iconCacheVersion + 1L
        configVersion = configVersion + 1L
    }

    fun getAppGlassOverride(packageName: String): GlassStyle? {
        val raw = sp.getString("app_style_overrides", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            if (obj.has(packageName)) GlassStyle.fromId(obj.getString(packageName)) else null
        } catch (_: Exception) {
            null
        }
    }

    fun setAppGlassOverride(packageName: String, style: GlassStyle?) {
        val raw = sp.getString("app_style_overrides", "{}") ?: "{}"
        val obj = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (style == null) obj.remove(packageName) else obj.put(packageName, style.id)
        sp.edit().putString("app_style_overrides", obj.toString()).apply()
        bumpIconCacheVersion()
    }

    fun saveLayout(json: String) {
        sp.edit().putString("home_layout_v1", json).apply()
    }

    fun loadLayout(): String? = sp.getString("home_layout_v1", null)

    fun clearLayout() {
        sp.edit().remove("home_layout_v1").apply()
    }

    fun saveDock(packages: List<String>) {
        val arr = JSONArray()
        packages.forEach { arr.put(it) }
        sp.edit().putString("dock_packages_v1", arr.toString()).apply()
    }

    fun loadDock(): List<String>? {
        val raw = sp.getString("dock_packages_v1", null) ?: return null
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun clearDock() {
        sp.edit().remove("dock_packages_v1").apply()
    }

    fun effectiveIconRes(screenWidthPx: Int): Int {
        return when (perfMode) {
            PerfMode.ULTRA -> 256
            PerfMode.BATTERY -> 168
            PerfMode.AUTO -> if (screenWidthPx >= 960) 256 else 192
        }
    }
}
