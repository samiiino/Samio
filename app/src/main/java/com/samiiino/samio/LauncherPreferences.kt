package com.samiiino.samio

import android.content.SharedPreferences

internal const val SAMIO_PREFERENCES_NAME = "samio_preferences"
internal const val CLOCK_SIZE_MIN = 24
internal const val CLOCK_SIZE_MAX = 88
internal const val CLOCK_SIZE_DEFAULT = 40

internal data class LauncherPreferences(
    val themeMode: String = "system",
    val wallpaperMode: String = "default",
    val wallpaperColor: String = "#202124",
    val accentPreset: String = "default",
    val dynamicColor: Boolean = false,
    val wallpaperUri: String? = null,
    val wallpaperTarget: String = "both",
    val appDrawerWallpaperTransparency: Int = 0,
    val homeWallpaperDim: Int = 0,
    val fontMode: String = "system",
    val customFontName: String? = null,
    val fontSize: String = "medium",
    val iconPack: String = "system",
    val iconShape: String = "original",
    val showAppIcons: Boolean = false,
    val showBuiltInApps: Boolean = true,
    val hideStatusBar: Boolean = false,
    val showSearchBar: Boolean = true,
    val showAlphabetIndex: Boolean = true,
    val autoLaunchKeyboard: Boolean = false,
    val showBattery: Boolean = true,
    val showNetworkInfo: Boolean = true,
    val showDayProgress: Boolean = true,
    val showYearProgress: Boolean = true,
    val showClock: Boolean = true,
    val showDate: Boolean = true,
    val showWeather: Boolean = true,
    val weatherUnit: String = "C",
    val timeFormat: String = "system",
    val clockStyle: String = "dot_matrix",
    // Clock customisation. clockSize is in sp; 0 keeps the original size.
    val clockSize: Int = 0,
    val clockWeight: String = "light",
    val clockAlign: String = "start",
    val clockAccent: Boolean = false,
    val softCards: Boolean = false,
    val favoritesStyle: String = "dock",
    val clockCard: Boolean = false,
    val showSettingsButton: Boolean = true,
    val showMusic: Boolean = true,
    val hideSystemApps: Boolean = false,
    val doubleTapToLock: Boolean = false,
    val longPressHomeOpensSettings: Boolean = true,
    val swipeDownNotifications: Boolean = true,
    val showCalendarShortcut: Boolean = true,
    val showWidgetPage: Boolean = false,
    val notificationDotsEnabled: Boolean = false,
    val notificationDotColor: String = "default",
    val notificationDotPackages: Set<String> = emptySet(),
    val appFolders: Set<String> = emptySet(),
    val folderAssignments: Set<String> = emptySet(),
    // App drawer layout and app-name styling. Size values of 0 mean "layout default".
    val drawerLayout: String = "list",
    val drawerColumns: Int = 0,
    val drawerIconSize: Int = 0,
    val drawerLabelSize: Int = 0,
    val labelWeight: String = "normal",
    val labelColor: String = "default",
    val homeIconSize: Int = 0,
    val homeLabelSize: Int = 0,
    // Cheaper rendering for low-end phones: fewer animations, smaller caches.
    val lowEndMode: Boolean = true
) {
    fun save(p: SharedPreferences) {
        if (this == load(p)) return
        p.edit()
            .putString("theme_mode", themeMode)
            .putString("wallpaper_mode", wallpaperMode)
            .putString("wallpaper_color", wallpaperColor)
            .putString("accent_preset", accentPreset)
            .putBoolean("dynamic_color", dynamicColor)
            .putString("wallpaper_uri", wallpaperUri)
            .putString("wallpaper_target", wallpaperTarget)
            .putInt("app_drawer_wallpaper_transparency", appDrawerWallpaperTransparency.coerceIn(0, 100))
            .putInt("home_wallpaper_dim", homeWallpaperDim.coerceIn(0, 100))
            .putString("font_mode", fontMode)
            .putString("custom_font_name", customFontName)
            .putString("font_size", fontSize)
            .putString("icon_pack", iconPack)
            .putString("icon_shape", iconShape)
            .putBoolean("show_app_icons", showAppIcons)
            .putBoolean("show_built_in_apps", showBuiltInApps)
            .putBoolean("hide_status_bar", hideStatusBar)
            .putBoolean("show_search_bar", showSearchBar)
            .putBoolean("show_alphabet_index", showAlphabetIndex)
            .putBoolean("auto_launch_keyboard", autoLaunchKeyboard)
            .putBoolean("show_battery", showBattery)
            .putBoolean("show_network_info", showNetworkInfo)
            .putBoolean("show_day_progress", showDayProgress)
            .putBoolean("show_year_progress", showYearProgress)
            .putBoolean("show_clock", showClock)
            .putBoolean("show_date", showDate)
            .putBoolean("show_weather", showWeather)
            .putString("weather_unit", weatherUnit)
            .putString("time_format", timeFormat)
            .putString("clock_style", normalizeClockStyle(clockStyle))
            .putInt("clock_size", normalizeClockSize(clockSize))
            .putString("clock_weight", normalizeClockWeight(clockWeight))
            .putString("clock_align", normalizeClockAlign(clockAlign))
            .putBoolean("clock_accent", clockAccent)
            .putBoolean("home_cards", softCards)
            .putString("favorites_style", favoritesStyle)
            .putBoolean("clock_card", clockCard)
            .putBoolean("show_settings_button", showSettingsButton)
            .putBoolean("show_music", showMusic)
            .putBoolean("hide_system_apps", hideSystemApps)
            .putBoolean("double_tap_to_lock", doubleTapToLock)
            .putBoolean("long_press_home_opens_settings", longPressHomeOpensSettings)
            .putBoolean("swipe_down_notifications", swipeDownNotifications)
            .putBoolean("show_calendar_shortcut", showCalendarShortcut)
            .putBoolean("show_widget_page", showWidgetPage)
            .putBoolean("notification_dots_enabled", notificationDotsEnabled)
            .putString("notification_dot_color", notificationDotColor)
            .putStringSet("notification_dot_packages", notificationDotPackages.toMutableSet())
            .putStringSet("app_folders", appFolders.toMutableSet())
            .putStringSet("folder_assignments", folderAssignments.toMutableSet())
            .putString("drawer_layout", normalizeDrawerLayout(drawerLayout))
            .putInt("drawer_columns", normalizeDrawerColumns(drawerColumns))
            .putInt("drawer_icon_size", normalizeDrawerIconSize(drawerIconSize))
            .putInt("drawer_label_size", normalizeDrawerLabelSize(drawerLabelSize))
            .putString("label_weight", normalizeLabelWeight(labelWeight))
            .putString("label_color", normalizeLabelColor(labelColor))
            .putInt("home_icon_size", normalizeHomeIconSize(homeIconSize))
            .putInt("home_label_size", normalizeHomeLabelSize(homeLabelSize))
            .putBoolean("low_end_mode", lowEndMode)
            .apply()
    }

    companion object {
        private fun normalizeThemeMode(value: String): String = when (value) {
            "light", "pale-silver", "middle-blue", "parchment", "blue-radiance" -> "light"
            "system", "sun" -> "system"
            "dark" -> "dark"
            "black" -> "black"
            else -> "system"
        }

        private fun normalizeClockStyle(value: String): String = when (value) {
            "default", "compact", "date_focus", "split", "editorial", "digital", "vertical_stack", "binary_dot_minimal", "dual_bar", "text_clock",
            "bold_block", "serif", "terminal", "analog", "week_dots", "stack" -> value
            else -> "dot_matrix"
        }

        private fun normalizeClockSize(value: Int): Int =
            if (value <= 0) 0 else value.coerceIn(CLOCK_SIZE_MIN, CLOCK_SIZE_MAX)

        private fun normalizeClockWeight(value: String): String = when (value) {
            "thin", "light", "normal", "medium", "bold" -> value
            else -> "light"
        }

        private fun normalizeClockAlign(value: String): String = when (value) {
            "start", "center", "end" -> value
            else -> "start"
        }

        private fun normalizeFontMode(value: String): String = when (value) {
            "system", "custom", "syne", "bricolage_grotesque", "doto", "geist_mono" -> value
            "overpass_mono" -> "geist_mono"
            "samio", "mono" -> "samio"
            else -> "system"
        }

        fun load(p: SharedPreferences): LauncherPreferences {
            // One-time switch to the bold stacked clock introduced with the Home redesign.
            if (!p.getBoolean("design_v2_applied", false)) {
                p.edit().putString("clock_style", "stack").putBoolean("design_v2_applied", true).apply()
            }
            if (p.getInt("theme_mode_version", 0) < 1) {
                val previousTheme = p.getString("theme_mode", "system") ?: "system"
                p.edit()
                    .putString("theme_mode", if (previousTheme == "dark") "black" else previousTheme)
                    .putInt("theme_mode_version", 1)
                    .apply()
            }

            if (p.getInt("icon_pack_migration_version", 0) < 1) {
                val savedIconPack = p.getString("icon_pack", "system") ?: "system"
                p.edit()
                    .putString("icon_pack", if (savedIconPack.startsWith("builtin:")) "system" else savedIconPack)
                    .putInt("icon_pack_migration_version", 1)
                    .apply()
            }

            if (p.getInt("music_default_migration_version", 0) < 1) {
                p.edit()
                    .putBoolean("show_music", true)
                    .putInt("music_default_migration_version", 1)
                    .apply()
            }

            // Default to both day and year progress after merging the old pin option.
            if (p.getInt("home_layout_version", 0) < 2) {
                p.edit()
                    .putBoolean("show_year_progress", true)
                    .remove("pin_year_progress")
                    .putInt("home_layout_version", 2)
                    .apply()
            }
            return LauncherPreferences(
                themeMode = normalizeThemeMode(p.getString("theme_mode", "system") ?: "system"),
                wallpaperMode = normalizeWallpaperMode(p.getString("wallpaper_mode", "default") ?: "default"),
                wallpaperColor = normalizeWallpaperColor(p.getString("wallpaper_color", "#202124") ?: "#202124"),
                accentPreset = normalizeAccentPreset(p.getString("accent_preset", "default") ?: "default"),
                dynamicColor = p.getBoolean("dynamic_color", false),
                wallpaperUri = p.getString("wallpaper_uri", null)?.take(2048),
                wallpaperTarget = normalizeWallpaperTarget(p.getString("wallpaper_target", "both") ?: "both"),
                appDrawerWallpaperTransparency = p.getInt("app_drawer_wallpaper_transparency", 0).coerceIn(0, 100),
                homeWallpaperDim = p.getInt("home_wallpaper_dim", 0).coerceIn(0, 100),
                fontMode = normalizeFontMode(p.getString("font_mode", "system") ?: "system"),
                customFontName = p.getString("custom_font_name", null)?.take(80),
                fontSize = normalizeFontSize(p.getString("font_size", "medium") ?: "medium"),
                iconPack = p.getString("icon_pack", "system") ?: "system",
                iconShape = normalizeIconShape(p.getString("icon_shape", "original") ?: "original"),
                showAppIcons = p.getBoolean("show_app_icons", false),
                showBuiltInApps = p.getBoolean("show_built_in_apps", true),
                hideStatusBar = p.getBoolean("hide_status_bar", false),
                showSearchBar = p.getBoolean("show_search_bar", true),
                showAlphabetIndex = p.getBoolean("show_alphabet_index", true),
                autoLaunchKeyboard = p.getBoolean("auto_launch_keyboard", false),
                showBattery = p.getBoolean("show_battery", true),
                showNetworkInfo = p.getBoolean("show_network_info", true),
                showDayProgress = p.getBoolean("show_day_progress", true),
                showYearProgress = p.getBoolean("show_year_progress", true),
                showClock = p.getBoolean("show_clock", true),
                showDate = p.getBoolean("show_date", true),
                showWeather = p.getBoolean("show_weather", true),
                weatherUnit = normalizeWeatherUnit(p.getString("weather_unit", "C") ?: "C"),
                timeFormat = normalizeTimeFormat(p.getString("time_format", "system") ?: "system"),
                clockStyle = normalizeClockStyle(p.getString("clock_style", "dot_matrix") ?: "dot_matrix"),
                clockSize = normalizeClockSize(p.getInt("clock_size", 0)),
                clockWeight = normalizeClockWeight(p.getString("clock_weight", "light") ?: "light"),
                clockAlign = normalizeClockAlign(p.getString("clock_align", "start") ?: "start"),
                clockAccent = p.getBoolean("clock_accent", false),
                softCards = p.getBoolean("home_cards", false),
                favoritesStyle = if (p.getString("favorites_style", "dock") == "list") "list" else "dock",
                clockCard = p.getBoolean("clock_card", false),
                showSettingsButton = p.getBoolean("show_settings_button", true),
                showMusic = p.getBoolean("show_music", true),
                hideSystemApps = p.getBoolean("hide_system_apps", false),
                doubleTapToLock = p.getBoolean("double_tap_to_lock", false),
                longPressHomeOpensSettings = p.getBoolean("long_press_home_opens_settings", true),
                swipeDownNotifications = p.getBoolean("swipe_down_notifications", true),
                showCalendarShortcut = p.getBoolean("show_calendar_shortcut", true),
                showWidgetPage = p.getBoolean("show_widget_page", false),
                notificationDotsEnabled = p.getBoolean("notification_dots_enabled", false),
                notificationDotColor = normalizeNotificationDotColor(
                    p.getString("notification_dot_color", "default") ?: "default"
                ),
                notificationDotPackages = p.getStringSet("notification_dot_packages", emptySet()).orEmpty().toSet(),
                appFolders = p.getStringSet("app_folders", emptySet()).orEmpty().toSet(),
                folderAssignments = p.getStringSet("folder_assignments", emptySet()).orEmpty().toSet(),
                drawerLayout = normalizeDrawerLayout(p.getString("drawer_layout", "list") ?: "list"),
                drawerColumns = normalizeDrawerColumns(p.getInt("drawer_columns", 0)),
                drawerIconSize = normalizeDrawerIconSize(p.getInt("drawer_icon_size", 0)),
                drawerLabelSize = normalizeDrawerLabelSize(p.getInt("drawer_label_size", 0)),
                labelWeight = normalizeLabelWeight(p.getString("label_weight", "normal") ?: "normal"),
                labelColor = normalizeLabelColor(p.getString("label_color", "default") ?: "default"),
                homeIconSize = normalizeHomeIconSize(p.getInt("home_icon_size", 0)),
                homeLabelSize = normalizeHomeLabelSize(p.getInt("home_label_size", 0)),
                lowEndMode = p.getBoolean("low_end_mode", true)
            )
        }
    }
}
