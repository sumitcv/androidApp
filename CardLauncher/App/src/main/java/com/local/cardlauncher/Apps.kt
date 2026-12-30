package com.local.cardlauncher

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Collator

/** Reads the list kept in Git, then the optional one that names the apps of one person's own phone. */
fun readLists(context: Context, name: String, onLine: (String) -> Unit) {
    for (file in listOf("$name.txt", "${name}Private.txt")) {
        try { context.assets.open(file).bufferedReader().forEachLine(onLine) } catch (error: java.io.FileNotFoundException) { }
    }
}

class App(
    val key: String, val name: String, val shortName: String, val glyph: String, val hue: Int, var box: String, val rank: Int,
    val component: ComponentName, val user: UserHandle, val isWork: Boolean,
    /** Changes with every update of the app. */
    val stamp: Int,
) {
    val packageId: String get() = component.packageName
    val letter: String = name.first().uppercaseChar().let { if (it.isLetter()) it.toString() else "#" }
}

/** Every app that can be opened, from every profile the phone lets a launcher see. */
class Apps(private val context: Context, private val store: Store) {
    private class Known(val name: String, val box: String, val rank: Int, val hue: Int, val shortName: String)

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val known = HashMap<String, Known>()
    private val moved = store.map("moved")
    var all: List<App> = emptyList()
        private set
    private var byKey: Map<String, App> = emptyMap()

    init {
        readLists(context, "Apps") { line ->
            val part = line.split('|')
            known[part[0]] = Known(part[1], part[2], part[3].toInt(), part[4].toInt(), part[5])
        }
    }

    /** Slow enough to run off the main thread; call [publish] with the result on the main thread. */
    fun read(): List<App> {
        val users = context.getSystemService(UserManager::class.java)
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val result = ArrayList<App>()
        for (user in launcherApps.profiles) {
            val found = try { launcherApps.getActivityList(null, user) } catch (error: SecurityException) { emptyList() }
            val serial = users.getSerialNumberForUser(user)
            val perPackage = found.groupingBy { it.componentName.packageName }.eachCount()
            found.filter { it.componentName.packageName != context.packageName }.mapTo(result) { toApp(it, user, serial, perPackage.getValue(it.componentName.packageName) > 1) }
        }
        return result.sortedWith { a, b -> collator.compare(a.name, b.name).takeIf { it != 0 } ?: a.isWork.compareTo(b.isWork) }
    }

    private fun toApp(info: LauncherActivityInfo, user: UserHandle, serial: Long, hasTwins: Boolean): App {
        val id = info.componentName.packageName
        val key = info.componentName.flattenToShortString() + "#" + serial
        val match = known[id]
        // Reading a label opens that app's files, which is slow, so it is done only for apps not in the list.
        // A package can also hold two different apps; then the phone's own label tells them apart.
        val name = if (match != null && !hasTwins) match.name else info.label?.toString()?.trim().orEmpty().ifEmpty { id }
        return App(
            key, name, match?.shortName?.takeIf { it.isNotEmpty() && !hasTwins } ?: name, match?.name ?: name,
            match?.hue ?: (name.sumOf { it.code } % 8), moved[key] ?: match?.box ?: boxFor(info.applicationInfo), match?.rank ?: 500,
            info.componentName, user, user != Process.myUserHandle(), info.applicationInfo.sourceDir.hashCode(),
        )
    }

    private fun boxFor(info: ApplicationInfo): String = when (info.category) {
        ApplicationInfo.CATEGORY_GAME, ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> "Entertainment"
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_MAPS -> "Travel"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Work"
        else -> if (isSideloaded(info.packageName)) "My apps" else "Utilities"
    }

    /** Apps installed from a file or a cable, not from a store. */
    private fun isSideloaded(id: String): Boolean = try {
        val source = context.packageManager.getInstallSourceInfo(id)
        source.installingPackageName.let { it == null || it.contains("packageinstaller") || it == "com.android.shell" } &&
            context.packageManager.getApplicationInfo(id, 0).flags and ApplicationInfo.FLAG_SYSTEM == 0
    } catch (error: Exception) { false }

    fun publish(apps: List<App>) {
        all = apps
        byKey = apps.associateBy { it.key }
        if (!store.has("favs") && apps.isNotEmpty()) store.put("favs", FIRST_FAVS.mapNotNull { name -> apps.find { it.name == name && !it.isWork }?.key })
    }

    val favs: List<App> get() = store.list("favs", emptyList()).mapNotNull { byKey[it] }.take(Store.MAX_FAVS)
    fun isFav(app: App) = app in favs
    fun toggleFav(app: App) {
        // Only apps that are still installed and shown are kept, so nothing hidden uses up a place.
        val shown = favs
        if (app in shown) store.put("favs", (shown - app).map { it.key })
        else if (shown.size < Store.MAX_FAVS) store.put("favs", (shown + app).map { it.key })
    }

    fun move(app: App, box: String) {
        app.box = box
        moved[app.key] = box
        store.put("moved", moved)
    }

    fun inBox(box: String) = all.filter { it.box == box }.sortedBy { it.rank }
    fun search(query: String): List<App> {
        val text = query.trim()
        return all.filter { it.name.contains(text, true) || it.box.startsWith(text, true) }.sortedByDescending { it.name.startsWith(text, true) }
    }
    fun find(packageId: String) = all.firstOrNull { it.packageId == packageId && !it.isWork } ?: all.firstOrNull { it.packageId == packageId }

    companion object {
        /** category to (colour, sign); always A to Z */
        val BOXES = sortedMapOf(
            "Banking" to 1, "Travel" to 2, "Shopping" to 3, "Tools" to 7, "Utilities" to 5, "My apps" to 4, "Work" to 1,
            "Social" to 2, "Entertainment" to 0, "Food" to 3, "Health" to 6, "Home" to 4,
        )
        private val FIRST_FAVS = listOf(
            "Google Pay", "YouTube", "Instagram", "Amazon", "Camera", "Chrome", "Gmail",
            "RouteFinderX", "Paper AQI", "Flipkart", "Hydro Pulse",
        )
    }
}
