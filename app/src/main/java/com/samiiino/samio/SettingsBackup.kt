package com.samiiino.samio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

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

/** Serialises every launcher setting (layout, favourites, folders, hidden apps, shortcuts, ...) to JSON. */
internal fun createSettingsBackup(context: Context): String {
    val prefs = context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    val values = JSONObject()
    prefs.all.forEach { (key, value) ->
        if (key in backupExcludedKeys || value == null) return@forEach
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
    return JSONObject()
        .put("format", BACKUP_FORMAT)
        .put("version", BACKUP_VERSION)
        .put("exportedAt", System.currentTimeMillis())
        .put("values", values)
        .toString(2)
}

/** Returns the number of restored settings, or throws with a readable message for a bad file. */
internal fun restoreSettingsBackup(context: Context, json: String): Int {
    val root = runCatching { JSONObject(json) }
        .getOrElse { throw IllegalArgumentException("This file is not a Samio backup.") }
    if (root.optString("format") != BACKUP_FORMAT) {
        throw IllegalArgumentException("This file is not a Samio backup.")
    }
    if (root.optInt("version", 0) > BACKUP_VERSION) {
        throw IllegalArgumentException("This backup was made by a newer version of Samio.")
    }
    val values = root.optJSONObject("values")
        ?: throw IllegalArgumentException("The backup is empty.")

    val prefs = context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    val editor = prefs.edit()
    // Replace everything except per-device keys, so removed settings do not linger.
    prefs.all.keys.filter { it !in backupExcludedKeys }.forEach(editor::remove)

    var restored = 0
    values.keys().forEach { key ->
        if (key in backupExcludedKeys) return@forEach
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
    if (!editor.commit()) throw IllegalStateException("Could not write the restored settings.")
    return restored
}
