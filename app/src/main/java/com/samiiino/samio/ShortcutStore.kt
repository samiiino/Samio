package com.samiiino.samio

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Prefix of the pseudo package name used for pinned shortcuts (for example from a browser). */
internal const val SHORTCUT_PREFIX = "shortcut:"

internal data class PinnedShortcut(
    val packageName: String,
    val id: String,
    val label: String
) {
    val key: String get() = "$SHORTCUT_PREFIX$packageName/$id"
}

internal object ShortcutStore {
    private const val PREF_KEY = "pinned_shortcuts_json"

    /** Changes whenever shortcuts are added or removed, so the launcher can reload its app list. */
    var revision by mutableStateOf(0)
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): List<PinnedShortcut> {
        val raw = prefs(context).getString(PREF_KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val pkg = item.optString("pkg")
                val id = item.optString("id")
                if (pkg.isBlank() || id.isBlank()) return@mapNotNull null
                PinnedShortcut(pkg, id, item.optString("label").ifBlank { id })
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, list: List<PinnedShortcut>) {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("pkg", it.packageName).put("id", it.id).put("label", it.label))
        }
        prefs(context).edit().putString(PREF_KEY, array.toString()).apply()
        revision++
    }

    private fun iconFile(context: Context, key: String): File {
        val dir = File(context.filesDir, "shortcut_icons").apply { mkdirs() }
        return File(dir, key.hashCode().toUInt().toString(16) + ".png")
    }

    fun add(context: Context, shortcut: PinnedShortcut, icon: Drawable?) {
        if (icon != null) {
            runCatching {
                val width = icon.intrinsicWidth.coerceIn(1, 192)
                val height = icon.intrinsicHeight.coerceIn(1, 192)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                icon.setBounds(0, 0, width, height)
                icon.draw(Canvas(bitmap))
                iconFile(context, shortcut.key).outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
        }
        val current = load(context).filterNot { it.key == shortcut.key }
        save(context, current + shortcut)
        invalidateAppIconCaches(shortcut.key.substringBefore('/'))
    }

    fun remove(context: Context, key: String) {
        save(context, load(context).filterNot { it.key == key })
        runCatching { iconFile(context, key).delete() }
        // Drop it from Home favourites too.
        val p = prefs(context)
        val favorites = p.getStringSet("favorite_packages", emptySet()).orEmpty()
        if (key in favorites) {
            p.edit().putStringSet("favorite_packages", favorites - key).apply()
        }
        invalidateAppIconCaches(key.substringBefore('/'))
    }

    fun loadIcon(context: Context, key: String): Drawable? {
        val bitmap = runCatching {
            BitmapFactory.decodeFile(iconFile(context, key).absolutePath)
        }.getOrNull() ?: return null
        return BitmapDrawable(context.resources, bitmap)
    }

    fun asLauncherApps(context: Context): List<LauncherApp> =
        load(context).map {
            LauncherApp(
                packageName = it.key,
                activityName = it.id,
                label = it.label,
                isSystem = false
            )
        }
}

internal fun launchPinnedShortcut(context: Context, app: LauncherApp) {
    val shortcut = ShortcutStore.load(context).firstOrNull { it.key == app.packageName }
    if (shortcut == null) {
        Toast.makeText(context, "This shortcut no longer exists.", Toast.LENGTH_SHORT).show()
        return
    }
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val started = runCatching {
        launcherApps.startShortcut(
            shortcut.packageName, shortcut.id, null, null, Process.myUserHandle()
        )
        true
    }.getOrDefault(false)
    if (!started) {
        Toast.makeText(
            context,
            "Could not open the shortcut. Samio must be your default Home app, and the source app must still be installed.",
            Toast.LENGTH_LONG
        ).show()
    }
}
