package com.aetherglass.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Loads ALL launchable apps (system + user-downloaded games/social/music/etc.),
 * builds iOS-style Home Screen pages with NO app drawer, manages folders & dock,
 * and persists custom arrangement cleanly across reboots.
 */
class AppRepository(private val context: Context, private val prefs: Prefs) {

    val settingsShortcut = HomeItem.App(
        packageName = INTERNAL_SETTINGS_PKG,
        activityName = "Settings",
        label = "Glass Studio",
        isSystemApp = false,
        isGame = false,
        isInternalSettings = true
    )

    fun queryAllInstalledApps(): List<HomeItem.App> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val myPkg = context.packageName
        val seen = HashSet<String>()
        val result = mutableListOf<HomeItem.App>()

        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            val act = ai.name ?: continue
            if (pkg == myPkg) continue
            val key = "$pkg/$act"
            if (!seen.add(key)) continue
            val label = try {
                ri.loadLabel(pm)?.toString()?.trim()?.ifEmpty { pkg } ?: pkg
            } catch (_: Exception) {
                pkg
            }
            val appInfo = ai.applicationInfo
            val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isGame = isAppGame(appInfo)
            result.add(HomeItem.App(pkg, act, label, isSys, isGame))
        }

        result.sortBy { it.label.lowercase() }
        result.add(settingsShortcut)
        return result
    }

    private fun isAppGame(appInfo: ApplicationInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (appInfo.category == ApplicationInfo.CATEGORY_GAME) return true
        }
        @Suppress("DEPRECATION")
        return (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }

    data class HomeState(
        val pages: MutableList<HomePage>,
        val dockApps: MutableList<HomeItem.App>
    )

    fun loadOrBuildHomeState(page0Capacity: Int, otherPageCapacity: Int): HomeState {
        val installed = queryAllInstalledApps()
        val byKey = installed.associateBy { "${it.packageName}/${it.activityName}" }
        val byPkg = installed.groupBy { it.packageName }

        val savedLayout = prefs.loadLayout()
        val savedDock = prefs.loadDock()
        if (savedLayout != null && savedDock != null) {
            val restored = restoreState(savedLayout, savedDock, installed, byKey, byPkg, page0Capacity, otherPageCapacity)
            if (restored != null) {
                return restored
            }
        }
        return buildDefaultState(installed, page0Capacity, otherPageCapacity)
    }

    fun buildDefaultState(
        installed: List<HomeItem.App>,
        page0Capacity: Int,
        otherPageCapacity: Int
    ): HomeState {
        val used = HashSet<String>()
        val dock = mutableListOf<HomeItem.App>()

        fun pickFirst(vararg tokens: String): HomeItem.App? {
            return installed.firstOrNull { app ->
                !app.isInternalSettings && !used.contains(app.stableId) && tokens.any { tok ->
                    val pkg = app.packageName.lowercase()
                    val lbl = app.label.lowercase()
                    pkg.contains(tok) || lbl == tok
                }
            }
        }

        // Dock favorites (Phone, Messages, Browser/Chrome, Camera, optional 5th WhatsApp)
        val dockCandidates = listOf(
            arrayOf("dialer", "telecom", "phone"),
            arrayOf("messaging", "mms", "messages"),
            arrayOf("chrome", "browser", "firefox", "brave"),
            arrayOf("camera")
        )
        for (tokens in dockCandidates) {
            pickFirst(*tokens)?.let {
                dock.add(it)
                used.add(it.stableId)
            }
        }
        if (prefs.dockMaxCount >= 5) {
            pickFirst("whatsapp", "music", "spotify")?.let {
                dock.add(it)
                used.add(it.stableId)
            }
        }
        // Fallback fill dock if any standard app not present
        for (app in installed) {
            if (dock.size >= prefs.dockMaxCount) break
            if (!app.isInternalSettings && used.add(app.stableId)) {
                dock.add(app)
            }
        }

        // Page 1 Hero showcase right below the Depth Clock!
        val page0 = HomePage()
        val heroOrder = listOf(
            arrayOf("whatsapp"),
            arrayOf("youtube"),
            arrayOf("instagram"),
            arrayOf("facebook"),
            arrayOf("photos", "gallery"),
            arrayOf("calculator"),
            arrayOf("vending", "play store"),
            arrayOf("settings"),
            arrayOf("spotify", "music", "ytmusic"),
            arrayOf("clock", "deskclock"),
            arrayOf("maps"),
            arrayOf("gmail", "mail"),
            arrayOf("telegram"),
            arrayOf("snapchat"),
            arrayOf("files", "filemanager")
        )
        for (tokens in heroOrder) {
            if (page0.items.size >= page0Capacity - 1) break
            pickFirst(*tokens)?.let {
                page0.items.add(it)
                used.add(it.stableId)
            }
        }
        // Always pin Glass Studio on Page 1 so customization is 1 tap away!
        page0.items.add(settingsShortcut)
        used.add(settingsShortcut.stableId)

        // Fill remaining Page 1 slots
        val remaining = installed.filter { !used.contains(it.stableId) }
            .sortedWith(compareBy({ it.isSystemApp }, { it.label.lowercase() }))

        val remIter = remaining.iterator()
        while (page0.items.size < page0Capacity && remIter.hasNext()) {
            val a = remIter.next()
            page0.items.add(a)
            used.add(a.stableId)
        }

        val pages = mutableListOf(page0)
        // Distribute EVERY remaining app across Pages 2..N (no app drawer!)
        var currentPage = HomePage()
        while (remIter.hasNext()) {
            val a = remIter.next()
            if (currentPage.items.size >= otherPageCapacity) {
                pages.add(currentPage)
                currentPage = HomePage()
            }
            currentPage.items.add(a)
            used.add(a.stableId)
        }
        if (currentPage.items.isNotEmpty()) pages.add(currentPage)

        val state = HomeState(pages, dock)
        saveHomeState(state)
        return state
    }

    private fun restoreState(
        layoutJson: String,
        dockPackages: List<String>,
        installed: List<HomeItem.App>,
        byKey: Map<String, HomeItem.App>,
        byPkg: Map<String, List<HomeItem.App>>,
        page0Capacity: Int,
        otherPageCapacity: Int
    ): HomeState? {
        return try {
            val used = HashSet<String>()
            val dock = mutableListOf<HomeItem.App>()
            for (pkgKey in dockPackages) {
                val app = byKey[pkgKey] ?: byPkg[pkgKey]?.firstOrNull() ?: continue
                if (dock.size < prefs.dockMaxCount && used.add(app.stableId)) {
                    dock.add(app)
                }
            }

            val arrPages = JSONArray(layoutJson)
            val pages = mutableListOf<HomePage>()
            for (p in 0 until arrPages.length()) {
                val arrItems = arrPages.getJSONArray(p)
                val hp = HomePage()
                for (i in 0 until arrItems.length()) {
                    val obj = arrItems.getJSONObject(i)
                    when (obj.optString("type")) {
                        "app" -> {
                            val key = obj.optString("key")
                            val app = byKey[key] ?: continue
                            if (used.add(app.stableId)) {
                                hp.items.add(app)
                            }
                        }
                        "folder" -> {
                            val fid = obj.optString("id", UUID.randomUUID().toString())
                            val title = obj.optString("title", "Folder")
                            val appsArr = obj.optJSONArray("apps") ?: JSONArray()
                            val fApps = mutableListOf<HomeItem.App>()
                            for (k in 0 until appsArr.length()) {
                                val a = byKey[appsArr.getString(k)] ?: continue
                                if (used.add(a.stableId)) fApps.add(a)
                            }
                            if (fApps.size == 1) {
                                hp.items.add(fApps[0])
                            } else if (fApps.size > 1) {
                                hp.items.add(HomeItem.Folder(fid, title, fApps))
                            }
                        }
                    }
                }
                if (hp.items.isNotEmpty() || p == 0) pages.add(hp)
            }

            if (pages.isEmpty()) pages.add(HomePage())

            // Re-pack cleanly if grid size shrank or add newly installed apps automatically!
            val newApps = installed.filter { !used.contains(it.stableId) }
            // Ensure Glass Studio is always accessible
            val normalizedPages = mutableListOf<HomePage>()
            val overflow = mutableListOf<HomeItem>()
            pages.forEachIndexed { idx, pg ->
                val cap = if (idx == 0) page0Capacity else otherPageCapacity
                val keep = HomePage()
                for (item in pg.items) {
                    if (keep.items.size < cap) keep.items.add(item) else overflow.add(item)
                }
                normalizedPages.add(keep)
            }
            overflow.addAll(newApps)
            for (item in overflow) {
                var placed = false
                for (idx in normalizedPages.indices) {
                    val cap = if (idx == 0) page0Capacity else otherPageCapacity
                    if (normalizedPages[idx].items.size < cap) {
                        normalizedPages[idx].items.add(item)
                        placed = true
                        break
                    }
                }
                if (!placed) {
                    normalizedPages.add(HomePage(mutableListOf(item)))
                }
            }
            val cleaned = normalizedPages.filterIndexed { idx, pg -> idx == 0 || pg.items.isNotEmpty() }.toMutableList()
            val state = HomeState(cleaned, dock)
            saveHomeState(state)
            state
        } catch (_: Exception) {
            null
        }
    }

    fun saveHomeState(state: HomeState) {
        val arrPages = JSONArray()
        for (page in state.pages) {
            val arrItems = JSONArray()
            for (item in page.items) {
                val obj = JSONObject()
                when (item) {
                    is HomeItem.App -> {
                        obj.put("type", "app")
                        obj.put("key", "${item.packageName}/${item.activityName}")
                    }
                    is HomeItem.Folder -> {
                        obj.put("type", "folder")
                        obj.put("id", item.folderId)
                        obj.put("title", item.title)
                        val appsArr = JSONArray()
                        item.apps.forEach { appsArr.put("${it.packageName}/${it.activityName}") }
                        obj.put("apps", appsArr)
                    }
                }
                arrItems.put(obj)
            }
            arrPages.put(arrItems)
        }
        prefs.saveLayout(arrPages.toString())
        prefs.saveDock(state.dockApps.map { "${it.packageName}/${it.activityName}" })
    }
}
