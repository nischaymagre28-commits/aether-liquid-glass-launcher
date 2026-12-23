package com.aetherglass.launcher

import android.content.ComponentName

const val INTERNAL_SETTINGS_PKG = "com.aetherglass.launcher.__settings__"

sealed class HomeItem {
    abstract val stableId: String
    abstract val label: String

    data class App(
        val packageName: String,
        val activityName: String,
        override val label: String,
        val isSystemApp: Boolean,
        val isGame: Boolean,
        val isInternalSettings: Boolean = false
    ) : HomeItem() {
        override val stableId: String = "app:$packageName/$activityName"
        fun componentName(): ComponentName = ComponentName(packageName, activityName)
    }

    data class Folder(
        val folderId: String,
        var title: String,
        val apps: MutableList<App>
    ) : HomeItem() {
        override val stableId: String = "folder:$folderId"
        override val label: String get() = title
    }
}

data class HomePage(
    val items: MutableList<HomeItem> = mutableListOf()
)

fun HomeItem.App.matchesPackagePrefix(vararg tokens: String): Boolean {
    val pkg = packageName.lowercase()
    val lbl = label.lowercase()
    return tokens.any { pkg.contains(it) || lbl == it }
}
