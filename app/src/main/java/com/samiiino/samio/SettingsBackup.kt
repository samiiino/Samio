package com.samiiino.samio

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val BACKUP_FORMAT = "samio-backup"
private const val BACKUP_VERSION = 1

// Cached or per-device values that should not travel with a backup.
private val backupExcludedKeys = setOf(
    "onboarding_page",
    "onboarding_favorites",
    "last_music_package",
    "cached_weather_info",
    "cached_weather_timestamp",
    "weather_last_failure_timestamp",
    "weather_consecutive_failures"
)

private fun serializePrefs(prefs: SharedPreferences, excluded: Set<String>): JSONObject {
    val values = JSONObject()
    prefs.all.forEach { (key, value) ->
        if (key in excluded || value == null) return@forEach
        val entry = JSONObject()
        when (value) {
            is Boolean -> entry.put("t", "b").put("v", value)
            is Int -> entry.put("t", "i").put("v", value)
            is Long -> entry.put("t", "l").put("v", value)
            is Float -> entry.put("t", "f").put("v", value.toDouble())
            is String -> entry.put("t", "s").put("v", value)
            is Set<*> -> {
                val array = JSONArray()
                value.forEach { array.put(it.toString()) }
                entry.put("t", "set").put("v", array)
            }
            else -> return@forEach
        }
        values.put(key, entry)
    }
    return values
}

private fun envelope(values: JSONObject): String = JSONObject()
    .put("format", BACKUP_FORMAT)
    .put("version", BACKUP_VERSION)
    .put("exportedAt", System.currentTimeMillis())
    .put("values", values)
    .toString(2)

/** Serialises every launcher setting (layout, favourites, folders, hidden apps, shortcuts, ...) to JSON. */
internal fun createSettingsBackup(context: Context): String {
    val prefs = context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    return envelope(serializePrefs(prefs, backupExcludedKeys))
}

private fun parseEnvelope(json: String): JSONObject {
    val root = runCatching { JSONObject(json) }
        .getOrElse { throw IllegalArgumentException("This file is not a Samio backup.") }
    if (root.optString("format") != BACKUP_FORMAT) {
        throw IllegalArgumentException("This file is not a Samio backup.")
    }
    if (root.optInt("version", 0) > BACKUP_VERSION) {
        throw IllegalArgumentException("This backup was made by a newer version of Samio.")
    }
    return root.optJSONObject("values") ?: throw IllegalArgumentException("The backup is empty.")
}

private fun applyPrefs(prefs: SharedPreferences, values: JSONObject, excluded: Set<String>): Int {
    val editor = prefs.edit()
    // Replace everything except per-device keys, so removed settings do not linger.
    prefs.all.keys.filter { it !in excluded }.forEach(editor::remove)
    var restored = 0
    values.keys().forEach { key ->
        if (key in excluded) return@forEach
        val entry = values.optJSONObject(key) ?: return@forEach
        when (entry.optString("t")) {
            "b" -> editor.putBoolean(key, entry.getBoolean("v"))
            "i" -> editor.putInt(key, entry.getInt("v"))
            "l" -> editor.putLong(key, entry.getLong("v"))
            "f" -> editor.putFloat(key, entry.getDouble("v").toFloat())
            "s" -> editor.putString(key, entry.getString("v"))
            "set" -> {
                val array = entry.getJSONArray("v")
                editor.putStringSet(key, (0 until array.length()).map { array.getString(it) }.toSet())
            }
            else -> return@forEach
        }
        restored++
    }
    // commit() so the data is on disk before the launcher restarts itself.
    if (!editor.commit()) throw IllegalStateException("Could not write the restored data.")
    return restored
}

// Extra stores that go into a full backup, next to the launcher settings.
private val extraPrefStores = listOf("samio_notes", "samio_local_tasks")
// Private folders (under filesDir) bundled into a full backup.
private val backupFileFolders = listOf("wallpapers", "fonts", "notes-import", "shortcut_icons", "custom_icons")
private const val MAX_BACKUP_FILE_BYTES = 40L * 1024 * 1024

/** Full backup: settings plus notes, tasks, the custom wallpaper, custom font and note images. */
internal fun writeFullBackup(context: Context, output: OutputStream) {
    ZipOutputStream(output.buffered()).use { zip ->
        fun text(name: String, content: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
        text("settings.json", createSettingsBackup(context))
        extraPrefStores.forEach { store ->
            val prefs = context.getSharedPreferences(store, Context.MODE_PRIVATE)
            text("prefs/$store.json", envelope(serializePrefs(prefs, emptySet())))
        }
        val root = context.filesDir
        backupFileFolders.forEach { folder ->
            File(root, folder).walkTopDown()
                .filter { it.isFile && it.length() in 1..MAX_BACKUP_FILE_BYTES && !it.name.endsWith(".tmp") }
                .forEach { file ->
                    zip.putNextEntry(ZipEntry("files/" + file.relativeTo(root).path.replace('\\', '/')))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }
}

/** Restores a backup made by [createSettingsBackup] (.json) or [writeFullBackup] (.zip). */
internal fun restoreBackup(context: Context, input: InputStream): Int {
    val stream = input.buffered()
    stream.mark(4)
    val isZip = stream.read() == 'P'.code && stream.read() == 'K'.code
    stream.reset()
    if (!isZip) {
        val text = stream.readBytes().toString(Charsets.UTF_8)
        return restoreSettingsBackup(context, text)
    }

    var settingsJson: String? = null
    val extraJson = HashMap<String, String>()
    val root = context.filesDir.canonicalFile
    ZipInputStream(stream).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.isDirectory) continue
            val name = entry.name
            when {
                name == "settings.json" -> settingsJson = zip.readBytes().toString(Charsets.UTF_8)
                name.startsWith("prefs/") && name.endsWith(".json") -> {
                    val store = name.removePrefix("prefs/").removeSuffix(".json")
                    if (store in extraPrefStores) extraJson[store] = zip.readBytes().toString(Charsets.UTF_8)
                }
                name.startsWith("files/") -> {
                    val relative = name.removePrefix("files/")
                    if (backupFileFolders.none { relative.startsWith("$it/") }) continue
                    val target = File(root, relative).canonicalFile
                    // Reject path tricks such as ../ in entry names.
                    if (!target.path.startsWith(root.path + File.separator)) continue
                    target.parentFile?.mkdirs()
                    var written = 0L
                    target.outputStream().use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            written += count
                            if (written > MAX_BACKUP_FILE_BYTES) throw IllegalArgumentException("The backup contains a file that is too large.")
                            out.write(buffer, 0, count)
                        }
                    }
                }
            }
        }
    }
    val settings = settingsJson ?: throw IllegalArgumentException("This file is not a Samio backup.")
    var restored = restoreSettingsBackup(context, settings)
    extraJson.forEach { (store, json) ->
        restored += applyPrefs(context.getSharedPreferences(store, Context.MODE_PRIVATE), parseEnvelope(json), emptySet())
    }
    fixRestoredWallpaperPath(context)
    if ("samio_local_tasks" in extraJson) rescheduleRestoredReminders(context)
    return restored
}

// The wallpaper is stored as an absolute file path, which can differ between devices.
private fun fixRestoredWallpaperPath(context: Context) {
    val prefs = context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getString("wallpaper_uri", null)?.takeIf { it.startsWith("file:") } ?: return
    val name = saved.substringAfterLast('/')
    val local = File(context.filesDir, "wallpapers/$name")
    prefs.edit().putString("wallpaper_uri", if (local.isFile) android.net.Uri.fromFile(local).toString() else "").commit()
}

private fun rescheduleRestoredReminders(context: Context) {
    val prefs = context.getSharedPreferences("samio_local_tasks", Context.MODE_PRIVATE)
    runCatching {
        val array = JSONArray(prefs.getString("tasks_json", "[]") ?: "[]")
        for (i in 0 until array.length()) {
            val task = array.optJSONObject(i) ?: continue
            if (task.optString("type") != "reminder" || task.optBoolean("completed")) continue
            val id = task.optString("id")
            if (id.isBlank()) continue
            val at = localTaskDateTimeToEpochMillis(task.optString("date"), task.optString("time"))
                ?: task.optLong("reminderAt")
            if (at > System.currentTimeMillis()) scheduleLocalReminder(context, id, task.optString("title"), at)
        }
    }
}

/** Returns the number of restored settings, or throws with a readable message for a bad file. */
internal fun restoreSettingsBackup(context: Context, json: String): Int {
    val values = parseEnvelope(json)
    val prefs = context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    return applyPrefs(prefs, values, backupExcludedKeys)
}
