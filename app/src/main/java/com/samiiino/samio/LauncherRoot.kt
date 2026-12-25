package com.samiiino.samio

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.graphics.Bitmap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val MAX_PINNED_APPS = 6

private suspend fun loadSortedLauncherApps(
    context: Context,
    appNameOverrides: Map<String, String>
): List<LauncherApp> {
    val discoveredApps = withContext(Dispatchers.IO) {
        loadLauncherApps(context)
    }
    return withContext(Dispatchers.Default) {
        discoveredApps.map { app ->
            appNameOverrides[app.packageName]?.let { app.copy(label = it) } ?: app
        }.sortedBy { it.label.lowercase() }
    }
}


@Composable
internal fun SamioRoot() {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val baseDensity = LocalDensity.current
    val prefsStore = remember {
        context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
    var preferences by remember { mutableStateOf(LauncherPreferences.load(prefsStore)) }
    PerformanceMode.lowEnd = preferences.lowEndMode

    DisposableEffect(prefsStore) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "show_widget_page") {
                preferences = LauncherPreferences.load(prefsStore)
            }
        }
        prefsStore.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefsStore.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    var favorites by remember {
        mutableStateOf(
            prefsStore.getStringSet("favorite_packages", emptySet())
                .orEmpty()
                .sorted()
                .take(MAX_PINNED_APPS)
                .toSet()
        )
    }
    LaunchedEffect(Unit) {
        val savedFavorites = prefsStore.getStringSet("favorite_packages", emptySet()).orEmpty()
        if (savedFavorites.size > MAX_PINNED_APPS) {
            prefsStore.edit().putStringSet("favorite_packages", favorites.toMutableSet()).apply()
        }
    }
    var appNameOverrides by remember { mutableStateOf(readAppNameOverrides(prefsStore)) }
    val initialWeatherCache = remember { loadWeatherCache(context, preferences.weatherUnit) }
    var solarWeather by remember { mutableStateOf<WeatherInfo?>(initialWeatherCache) }
    var weatherForScreen by remember { mutableStateOf<WeatherInfo?>(initialWeatherCache) }
    var homeItemOrder by remember { mutableStateOf(readHomeItemOrder(prefsStore, favorites)) }
    var hiddenApps by remember {
        mutableStateOf(prefsStore.getStringSet("hidden_packages", emptySet())?.toSet().orEmpty())
    }
    var apps by remember { mutableStateOf<List<LauncherApp>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var screen by remember {
        mutableStateOf(
            if (prefsStore.getBoolean("onboarding_completed", false)) {
                LauncherScreen.HOME
            } else {
                LauncherScreen.ONBOARDING
            }
        )
    }
    var settingsOpenedFromApps by remember { mutableStateOf(false) }
    var settingsOpenedFromWidget by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { if (preferences.showWidgetPage) 3 else 2 }
    )
    val scope = rememberCoroutineScope()
    val homeBackBounce = remember { Animatable(0f) }
    var iconPacks by remember { mutableStateOf<List<IconPackInfo>>(emptyList()) }
    var launcherStarted by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> launcherStarted = true
                Lifecycle.Event.ON_STOP -> launcherStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(context) {
        iconPacks = withContext(Dispatchers.IO) { findIconPacks(context) }
    }

    fun updatePreferences(next: LauncherPreferences) {
        val notificationDotSettingsChanged =
            preferences.notificationDotsEnabled != next.notificationDotsEnabled ||
                preferences.notificationDotPackages != next.notificationDotPackages
        preferences = next
        next.save(prefsStore)
        if (notificationDotSettingsChanged) NotificationDotState.refresh()
    }

    // Wallpaper cropping: the picked image is cropped to screen shape before it is applied.
    var pendingWallpaperCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingWallpaperCropIsNewImage by remember { mutableStateOf(false) }
    var wallpaperCropSaving by remember { mutableStateOf(false) }

    fun commitWallpaper(newUri: Uri) {
        val previousUri = preferences.wallpaperUri?.let(Uri::parse)
        updatePreferences(
            preferences.copy(wallpaperMode = "image", wallpaperUri = newUri.toString())
        )
        deleteOldInternalWallpapers(context, newUri)
        if (previousUri != null && previousUri.scheme == "content") {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    previousUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    fun cancelWallpaperCrop() {
        val source = pendingWallpaperCropUri
        val wasNewImage = pendingWallpaperCropIsNewImage
        pendingWallpaperCropUri = null
        wallpaperCropSaving = false
        // A freshly picked image that was never applied is just a leftover temp copy.
        if (wasNewImage && source != null && source.scheme == "file") {
            scope.launch(Dispatchers.IO) {
                runCatching { source.path?.let { java.io.File(it).delete() } }
            }
        }
    }

    fun finishWallpaperCrop(cropRect: WallpaperCropRect) {
        val source = pendingWallpaperCropUri ?: return
        val wasNewImage = pendingWallpaperCropIsNewImage
        wallpaperCropSaving = true
        scope.launch {
            var cropFailure: Throwable? = null
            val cropped = withContext(Dispatchers.IO) {
                runCatching { cropWallpaperToInternalStorage(context, source, cropRect) }
                    .onFailure { cropFailure = it }
                    .getOrNull()
            }
            wallpaperCropSaving = false
            pendingWallpaperCropUri = null
            if (cropped != null) {
                commitWallpaper(cropped)
            } else {
                android.widget.Toast.makeText(
                    context,
                    (if (wasNewImage) "Couldn't crop this image (" else "Couldn't crop the wallpaper (") +
                        (cropFailure?.message ?: cropFailure?.javaClass?.simpleName ?: "unknown error") +
                        if (wasNewImage) "). Using it uncropped." else "). It was left unchanged.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                if (wasNewImage) commitWallpaper(source)
            }
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val internalUri = withContext(Dispatchers.IO) {
                    copyWallpaperToInternalStorage(context, uri)
                }
                if (internalUri == null) {
                    android.widget.Toast.makeText(
                        context,
                        "Wallpaper couldn't be read. Choose a valid image no larger than 10 MB.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                // Let the user crop it before it becomes the wallpaper.
                pendingWallpaperCropIsNewImage = true
                pendingWallpaperCropUri = internalUri
            }
        }
    }

    val customFontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val selectedFontName = withContext(Dispatchers.IO) {
                    runCatching { importUserCustomFont(context, uri) }.getOrNull()
                }
                if (selectedFontName == null) {
                    android.widget.Toast.makeText(
                        context,
                        "Invalid font. Choose a valid .ttf or .otf file up to 5 MB.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } else {
                    updatePreferences(
                        preferences.copy(fontMode = "custom", customFontName = selectedFontName)
                    )
                }
            }
        }
    }

    fun syncAvailableFavorites(availableApps: List<LauncherApp>) {
        val availablePackages = availableApps.map { it.packageName }.toSet()
        val validFavorites = favorites.intersect(availablePackages)
        if (validFavorites != favorites) {
            favorites = validFavorites
            prefsStore.edit()
                .putStringSet("favorite_packages", validFavorites.toMutableSet())
                .apply()
        }
    }

    // Keep long-lived package receiver callbacks in sync with the latest Compose state.
    val latestApps = rememberUpdatedState(apps)
    val latestSyncAvailableFavorites = rememberUpdatedState<(List<LauncherApp>) -> Unit>(::syncAvailableFavorites)

    fun toggleFavorite(packageName: String) {
        if (packageName !in favorites && favorites.size >= MAX_PINNED_APPS) {
            android.widget.Toast.makeText(
                context,
                "You can pin up to 6 apps.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        val next = if (packageName in favorites) favorites - packageName else favorites + packageName
        favorites = next
        homeItemOrder = if (packageName in next) {
            (homeItemOrder + packageName).distinct()
        } else {
            homeItemOrder.filterNot { it == packageName }
        }
        prefsStore.edit().putStringSet("favorite_packages", next.toMutableSet()).apply()
        saveHomeItemOrder(prefsStore, homeItemOrder)
    }

    fun finishOnboarding(selectedPackages: Set<String>) {
        scope.launch {
            val allApps = if (apps.isNotEmpty()) {
                apps
            } else {
                loadSortedLauncherApps(context, appNameOverrides).also { apps = it }
            }
            val orderedAvailable = prioritizeNonSystemApps(allApps).distinctBy { it.packageName }
            val selected = orderedAvailable.filter { it.packageName in selectedPackages }
                .take(MAX_PINNED_APPS)
                .map { it.packageName }
            val selectedSet = selected.toSet()
            favorites = selectedSet
            val allAppPackages = allApps.map { it.packageName }.toSet()
            homeItemOrder = (homeItemOrder.filterNot { it in allAppPackages } + selected).distinct()
            saveHomeItemOrder(prefsStore, homeItemOrder)
            prefsStore.edit()
                .putStringSet("favorite_packages", selectedSet.toMutableSet())
                .putBoolean("onboarding_completed", true)
                .remove(ONBOARDING_PAGE_KEY)
                .remove(ONBOARDING_FAVORITES_KEY)
                .apply()
            screen = LauncherScreen.HOME
        }
    }

    fun moveHomeItem(sourceId: String, targetId: String) {
        if (sourceId == targetId) return
        val order = (homeItemOrder + favorites).distinct().toMutableList()
        val sourceIndex = order.indexOf(sourceId)
        val targetIndex = order.indexOf(targetId)
        if (sourceIndex < 0 || targetIndex < 0) return
        val moving = order[sourceIndex]
        order[sourceIndex] = order[targetIndex]
        order[targetIndex] = moving
        homeItemOrder = order
        saveHomeItemOrder(prefsStore, order)
    }

    fun renameApp(packageName: String, requestedName: String) {
        val newName = requestedName.trim().take(60)
        if (newName.isBlank()) return
        appNameOverrides = appNameOverrides + (packageName to newName)
        prefsStore.edit().putString("renamed_app_labels_json", JSONObject(appNameOverrides).toString()).apply()
        apps = apps.map { if (it.packageName == packageName) it.copy(label = newName) else it }
    }


    fun toggleHidden(packageName: String) {
        val next = if (packageName in hiddenApps) hiddenApps - packageName else hiddenApps + packageName
        hiddenApps = next
        prefsStore.edit().putStringSet("hidden_packages", next.toMutableSet()).apply()
    }

    val adminComponent = remember { ComponentName(context, SamioAdminReceiver::class.java) }
    val devicePolicyManager = remember {
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    }
    val adminRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val active = runCatching { devicePolicyManager.isAdminActive(adminComponent) }.getOrDefault(false)
        updatePreferences(preferences.copy(doubleTapToLock = active))
    }

    fun changeDoubleTapLock(enabled: Boolean) {
        if (!enabled) {
            // Disabling the gesture should not revoke device-admin access automatically.
            updatePreferences(preferences.copy(doubleTapToLock = false))
            return
        }
        if (devicePolicyManager.isAdminActive(adminComponent)) {
            updatePreferences(preferences.copy(doubleTapToLock = true))
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Allow samio to lock the screen when you double-tap an empty area of Home."
                )
            adminRequest.launch(intent)
        }
    }

    // Reload the list when the user pins or removes a shortcut (for example from a browser).
    LaunchedEffect(ShortcutStore.revision) {
        val loadedApps = loadSortedLauncherApps(context, appNameOverrides)
        apps = loadedApps
        syncAvailableFavorites(loadedApps)
    }

    DisposableEffect(context, appNameOverrides) {
        // Refresh only when the installed launcher-app set changes. Re-scanning all
        // launcher activities on every ON_RESUME caused unnecessary work on app return.
        var refreshJob: Job? = null
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val packageReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                val changedPackage = intent?.data?.schemeSpecificPart
                val action = intent?.action
                val isKnownIconPack = changedPackage != null &&
                    iconPacks.any { it.packageName == changedPackage }
                val shouldRefreshIconPacks =
                    action == Intent.ACTION_PACKAGE_ADDED ||
                        (
                            isKnownIconPack &&
                                (action == Intent.ACTION_PACKAGE_CHANGED ||
                                    action == Intent.ACTION_PACKAGE_REPLACED)
                            )

                invalidateLauncherPackageVersionCache(changedPackage)
                invalidateAppIconCaches(changedPackage)

                // Removing an icon pack only requires dropping that entry. A regular
                // app uninstall must not trigger a full icon-pack discovery scan.
                if (action == Intent.ACTION_PACKAGE_REMOVED && isKnownIconPack) {
                    iconPacks = iconPacks.filterNot { it.packageName == changedPackage }
                    invalidateIconPackDetectionCache()
                } else if (shouldRefreshIconPacks) {
                    invalidateIconPackDetectionCache()
                }

                refreshJob?.cancel()
                refreshJob = scope.launch {
                    // Package installs can emit multiple related broadcasts in quick succession.
                    delay(150L)
                    val refreshed = loadSortedLauncherApps(context, appNameOverrides)
                    // Remove stale favourites for apps that are no longer launchable.
                    latestSyncAvailableFavorites.value(refreshed)
                    // Read the current list, not the list captured when the receiver was registered.
                    if (latestApps.value != refreshed) apps = refreshed
                    if (shouldRefreshIconPacks) {
                        iconPacks = withContext(Dispatchers.IO) { findIconPacks(context) }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            packageReceiver,
            packageFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            refreshJob?.cancel()
            context.unregisterReceiver(packageReceiver)
        }
    }

    val homePageIndex = if (preferences.showWidgetPage) 1 else 0
    val appsPageIndex = if (preferences.showWidgetPage) 2 else 1

    LaunchedEffect(pagerState.settledPage, preferences.showWidgetPage, screen) {
        if (screen == LauncherScreen.HOME || screen == LauncherScreen.APPS ||
            screen == LauncherScreen.WIDGET
        ) {
            when {
                preferences.showWidgetPage && pagerState.settledPage == 0 ->
                    screen = LauncherScreen.WIDGET
                pagerState.settledPage == homePageIndex ->
                    screen = LauncherScreen.HOME
                pagerState.settledPage == appsPageIndex ->
                    screen = LauncherScreen.APPS
            }
        }
    }
    LaunchedEffect(screen, preferences.showWidgetPage) {
        val wantedPage = when (screen) {
            LauncherScreen.WIDGET -> if (preferences.showWidgetPage) 0 else homePageIndex
            LauncherScreen.HOME -> homePageIndex
            LauncherScreen.APPS -> appsPageIndex
            else -> null
        }
        if (wantedPage != null && pagerState.currentPage != wantedPage) {
            pagerState.animateScrollToPage(wantedPage)
        }
    }

    // The Home button always returns to the Home page, like a normal launcher. Setup is the
    // exception: choosing the default Home app sends this same intent mid-flow.
    val homeIntentTick = HomeIntentSignal.tick.value
    var handledHomeTick by remember { mutableStateOf(homeIntentTick) }
    LaunchedEffect(homeIntentTick) {
        if (homeIntentTick != handledHomeTick) {
            handledHomeTick = homeIntentTick
            if (screen != LauncherScreen.ONBOARDING) {
                settingsOpenedFromApps = false
                settingsOpenedFromWidget = false
                screen = LauncherScreen.HOME
                if (pagerState.currentPage != homePageIndex) pagerState.scrollToPage(homePageIndex)
            }
        }
    }

    BackHandler(
        enabled = screen == LauncherScreen.SETTINGS || screen == LauncherScreen.WEATHER ||
            screen == LauncherScreen.APPS || screen == LauncherScreen.WIDGET
    ) {
        when (screen) {
            LauncherScreen.SETTINGS -> screen = when {
                settingsOpenedFromApps -> LauncherScreen.APPS
                settingsOpenedFromWidget && preferences.showWidgetPage -> LauncherScreen.WIDGET
                else -> LauncherScreen.HOME
            }
            LauncherScreen.WEATHER -> screen = LauncherScreen.HOME
            LauncherScreen.APPS -> scope.launch { pagerState.animateScrollToPage(homePageIndex) }
            LauncherScreen.WIDGET -> screen = LauncherScreen.HOME
            else -> Unit
        }
    }
    BackHandler(enabled = screen == LauncherScreen.ONBOARDING) { }
    BackHandler(enabled = screen == LauncherScreen.HOME && pagerState.settledPage == homePageIndex) {
        scope.launch {
            homeBackBounce.snapTo(0f)
            homeBackBounce.animateTo(6f, animationSpec = tween(durationMillis = 70))
            homeBackBounce.animateTo(-3f, animationSpec = tween(durationMillis = 100))
            homeBackBounce.animateTo(0f, animationSpec = tween(durationMillis = 100))
        }
    }

    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDark = when (preferences.themeMode) {
        "light" -> false
        "dark", "black" -> true
        else -> systemDark
    }
    val visibleApps = remember(apps, preferences.hideSystemApps, hiddenApps) {
        apps.filter { (!preferences.hideSystemApps || !it.isSystem) && it.packageName !in hiddenApps }
    }
    val drawerApps = remember(visibleApps) {
        visibleApps + listOf(
            LauncherApp("internal:calculator", "", "Calc", true),
            LauncherApp("internal:calendar", "", "Cal", true),
            LauncherApp("internal:converter", "", "Conv", true),
            LauncherApp("internal:notes", "", "Notes", true),
            LauncherApp("internal:books", "", "Reader", true)
        )
    }
    val wallpaperImage = produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = preferences.wallpaperUri,
        key2 = launcherStarted
    ) {
        // Keep the last decoded bitmap visible while a lifecycle restart reloads the same URI.
        val savedUri = preferences.wallpaperUri?.let(Uri::parse)
        if (!launcherStarted || savedUri == null) return@produceState

        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeWallpaperForScreen(context, savedUri) }.getOrNull()
        }
        value = decoded

        if (decoded == null && preferences.wallpaperUri == savedUri.toString()) {
            // A failed legacy/provider URI must not leave the launcher stuck on a blank image.
            updatePreferences(
                LauncherPreferences.load(prefsStore).copy(wallpaperMode = "default", wallpaperUri = null)
            )
            if (savedUri.scheme == "content") {
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        savedUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            android.widget.Toast.makeText(
                context,
                "Wallpaper couldn't be loaded. The default background has been restored.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        } else if (
            decoded != null &&
            savedUri.scheme != "file" &&
            preferences.wallpaperUri == savedUri.toString()
        ) {
            // Migrate wallpapers selected by older app versions to private storage.
            val internalUri = withContext(Dispatchers.IO) {
                copyWallpaperToInternalStorage(context, savedUri)
            }
            if (internalUri != null && preferences.wallpaperUri == savedUri.toString()) {
                updatePreferences(
                    LauncherPreferences.load(prefsStore).copy(
                        wallpaperMode = "image",
                        wallpaperUri = internalUri.toString()
                    )
                )
                deleteOldInternalWallpapers(context, internalUri)
                if (savedUri.scheme == "content") {
                    runCatching {
                        context.contentResolver.releasePersistableUriPermission(
                            savedUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
            } else if (preferences.wallpaperUri == savedUri.toString()) {
                // Do not keep a provider-only URI that could fail again after reboot.
                updatePreferences(
                    LauncherPreferences.load(prefsStore).copy(
                        wallpaperMode = "default",
                        wallpaperUri = null
                    )
                )
                android.widget.Toast.makeText(
                    context,
                    "Wallpaper couldn't be saved for reliable loading. The default background has been restored.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val wallpaperIsLight = remember(wallpaperImage.value, preferences.wallpaperMode) {
        if (preferences.wallpaperMode == "image") {
            wallpaperImage.value?.let(::wallpaperAverageIsLight)
        } else null
    }

    LaunchedEffect(preferences.hideStatusBar) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (preferences.hideStatusBar) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
        controller.show(WindowInsetsCompat.Type.navigationBars())
    }

    // Pixel sampling is bounded, but still avoid repeating it on unrelated recompositions.
    val systemBarIconAppearance = remember(
        wallpaperImage.value,
        preferences.wallpaperMode,
        isDark
    ) {
        val image = if (preferences.wallpaperMode == "image") wallpaperImage.value else null
        val darkStatusIcons = image?.let { wallpaperEdgeUsesDarkIcons(it, topEdge = true) } ?: !isDark
        val darkNavigationIcons = image?.let { wallpaperEdgeUsesDarkIcons(it, topEdge = false) } ?: !isDark
        darkStatusIcons to darkNavigationIcons
    }

    SideEffect {
        val activity = context as? Activity
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = systemBarIconAppearance.first
            controller.isAppearanceLightNavigationBars = systemBarIconAppearance.second
        }
    }

    SamioTheme(
        preferences = preferences,
        isDark = isDark,
        baseDensity = baseDensity
    ) { fontFamily ->
        // Smooth, cheap transitions between Home, Settings, Weather and Setup. Home/Apps/Widget
        // share one group because the pager already animates between them.
        val screenGroup = when (screen) {
            LauncherScreen.ONBOARDING -> 0
            LauncherScreen.SETTINGS -> 1
            LauncherScreen.WEATHER -> 2
            else -> 3
        }
        val fastTransitions = preferences.lowEndMode
        AnimatedContent(
            targetState = screenGroup,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val opening = targetState != 3 && initialState == 3
                val enterMs = if (fastTransitions) 170 else 280
                val exitMs = if (fastTransitions) 110 else 180
                val shift = if (opening) 14 else -14
                (fadeIn(tween(enterMs)) + slideInHorizontally(tween(enterMs)) { it / shift })
                    .togetherWith(fadeOut(tween(exitMs)))
            },
            label = "samio-screens"
        ) { group ->
        if (group == 0) {
            WelcomeOnboardingScreen(
                preferences = preferences,
                onPreferencesChange = ::updatePreferences,
                apps = apps,
                favorites = favorites,
                onFinish = ::finishOnboarding
            )
        } else if (group == 1) {
            SettingsScreen(
                preferences = preferences,
                apps = apps,
                favorites = favorites,
                hiddenApps = hiddenApps,
                iconPacks = iconPacks,
                onPreferencesChange = ::updatePreferences,
                onChooseCustomFont = { customFontPicker.launch(arrayOf("*/*")) },
                onChooseWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                onCropWallpaper = {
                    preferences.wallpaperUri?.let { current ->
                        pendingWallpaperCropIsNewImage = false
                        pendingWallpaperCropUri = Uri.parse(current)
                    }
                },
                onApplyWallpaperToSystem = { target, onResult ->
                    val selectedWallpaper = preferences.wallpaperUri?.let(Uri::parse)
                    val isSolidWallpaper = preferences.wallpaperMode != "image"
                    if (!isSolidWallpaper && selectedWallpaper == null) {
                        onResult("failure")
                    } else {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val solidWallpaperBytes = if (isSolidWallpaper) {
                                        // Default wallpaper mirrors Samio's neutral theme background.
                                        // Dynamic Color and accent presets never tint this solid wallpaper.
                                        val color = when {
                                            preferences.wallpaperMode == "default" && preferences.themeMode == "black" ->
                                                android.graphics.Color.BLACK
                                            preferences.wallpaperMode == "default" && isDark ->
                                                android.graphics.Color.rgb(17, 17, 17)
                                            preferences.wallpaperMode == "default" ->
                                                android.graphics.Color.rgb(242, 242, 242)
                                            else -> android.graphics.Color.parseColor(preferences.wallpaperColor)
                                        }
                                        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                                        bitmap.eraseColor(color)
                                        ByteArrayOutputStream().use { output ->
                                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                                            bitmap.recycle()
                                            output.toByteArray()
                                        }
                                    } else null

                                    val wallpaperManager = WallpaperManager.getInstance(context)
                                    fun applyToScreen(flag: Int): Boolean = runCatching {
                                        val stream = if (solidWallpaperBytes != null) {
                                            ByteArrayInputStream(solidWallpaperBytes)
                                        } else {
                                            val wallpaperUri = selectedWallpaper
                                                ?: error("No wallpaper was selected.")
                                            context.contentResolver.openInputStream(wallpaperUri)
                                                ?: error("Unable to open the selected wallpaper.")
                                        }
                                        stream.use {
                                            wallpaperManager.setStream(it, null, true, flag)
                                        }
                                        true
                                    }.getOrDefault(false)

                                    when (target) {
                                        "home" -> if (applyToScreen(WallpaperManager.FLAG_SYSTEM)) "success" else "failure"
                                        "lock" -> if (applyToScreen(WallpaperManager.FLAG_LOCK)) "success" else "failure"
                                        else -> {
                                            // Apply separately so a failure on one screen does not hide
                                            // a successful update on the other screen.
                                            val homeApplied = applyToScreen(WallpaperManager.FLAG_SYSTEM)
                                            val lockApplied = applyToScreen(WallpaperManager.FLAG_LOCK)
                                            when {
                                                homeApplied && lockApplied -> "success"
                                                homeApplied -> "home_success_lock_failure"
                                                lockApplied -> "home_failure_lock_success"
                                                else -> "failure"
                                            }
                                        }
                                    }
                                }.getOrDefault("failure")
                            }
                            onResult(result)
                        }
                    }
                },
                onDoubleTapLockChange = ::changeDoubleTapLock,
                onToggleFavorite = ::toggleFavorite,
                onToggleHidden = ::toggleHidden,
                onOpenWidgetPage = {
                    if (!preferences.showWidgetPage) {
                        updatePreferences(preferences.copy(showWidgetPage = true))
                    }
                    settingsOpenedFromApps = false
                    settingsOpenedFromWidget = false
                    screen = LauncherScreen.WIDGET
                },
                onBack = { screen = when {
                    settingsOpenedFromApps -> LauncherScreen.APPS
                    settingsOpenedFromWidget && preferences.showWidgetPage -> LauncherScreen.WIDGET
                    else -> LauncherScreen.HOME
                } },
                onRestartLauncher = { (context as? Activity)?.recreate() }
            )
        } else if (group == 2) {
            WeatherScreen(
                weatherUnit = preferences.weatherUnit,
                cachedWeather = weatherForScreen ?: solarWeather,
                onWeatherChange = { updated ->
                    if (updated != null) {
                        val normalized = convertWeatherUnit(updated, preferences.weatherUnit)
                        solarWeather = normalized
                        weatherForScreen = normalized
                        saveWeatherCache(context, normalized)
                    }
                },
                onBack = { screen = LauncherScreen.HOME }
            )
        } else {
            val notificationsGestureEnabled =
                screen == LauncherScreen.HOME && pagerState.currentPage == homePageIndex && preferences.swipeDownNotifications
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(
                        if (preferences.wallpaperMode == "image" && wallpaperImage.value != null) Color.Transparent
                        else MaterialTheme.colorScheme.background
                    )
                    .pointerInput(notificationsGestureEnabled) {
                        if (!notificationsGestureEnabled) return@pointerInput
                        val triggerDistance = 100.dp.toPx()
                        val horizontalSlop = 24.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                pass = PointerEventPass.Initial,
                                requireUnconsumed = false
                            )
                            var totalX = 0f
                            var totalY = 0f
                            var horizontalGesture = false
                            var triggered = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break

                                val delta = change.positionChangeIgnoreConsumed()
                                totalX += delta.x
                                totalY += delta.y

                                if (
                                    kotlin.math.abs(totalX) > horizontalSlop &&
                                    kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.15f
                                ) {
                                    horizontalGesture = true
                                }

                                if (!horizontalGesture && !triggered && totalY >= triggerDistance) {
                                    triggered = true
                                    expandNotificationPanel(context)
                                }
                                if (triggered) change.consume()
                            }
                        }
                    }
            ) {
                if (preferences.wallpaperMode == "image") {
                    wallpaperImage.value?.let { bitmap ->
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    wallpaperIsLight?.let { isLight ->
                        Box(
                            Modifier.fillMaxSize().background(
                                if (isLight) Color.White.copy(alpha = 0.14f)
                                else Color.Black.copy(alpha = 0.18f)
                            )
                        )
                    }
                    if (preferences.homeWallpaperDim > 0) {
                        Box(
                            Modifier.fillMaxSize().background(
                                Color.Black.copy(alpha = preferences.homeWallpaperDim.coerceIn(0, 100) / 100f)
                            )
                        )
                    }
                }
                val wallpaperForeground = when (wallpaperIsLight) {
                    true -> Color(0xFF111111)
                    false -> Color(0xFFF2F2F2)
                    null -> null
                }
                val pageColorScheme = wallpaperForeground?.let { foreground ->
                    MaterialTheme.colorScheme.copy(
                        onBackground = foreground,
                        onSurface = foreground,
                        onSurfaceVariant = foreground.copy(alpha = 0.78f)
                    )
                } ?: MaterialTheme.colorScheme
                MaterialTheme(colorScheme = pageColorScheme) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize().offset(x = homeBackBounce.value.dp),
                    beyondViewportPageCount = 1,
                    pageSpacing = 0.dp
                ) { page ->
                    if (preferences.showWidgetPage && page == 0) {
                    WidgetPage(
                        onOpenSettings = {
                            settingsOpenedFromApps = false
                            settingsOpenedFromWidget = true
                            screen = LauncherScreen.SETTINGS
                        }
                    )
                } else if (page == homePageIndex) {
                        HomeScreen(
                            apps = visibleApps,
                            favorites = favorites,
                                        preferences = preferences,
                            cachedWeather = solarWeather,
                            isActive = page == pagerState.currentPage,
                            isDark = isDark,
                            fontFamily = fontFamily,
                            onLaunch = { launchApp(context, it) },
                            onOpenWeather = { cached -> weatherForScreen = cached ?: solarWeather; screen = LauncherScreen.WEATHER },
                            onOpenSettings = { settingsOpenedFromApps = false; settingsOpenedFromWidget = false; screen = LauncherScreen.SETTINGS },
                            onDoubleTapToLock = { lockDevice(context, adminComponent, devicePolicyManager) },
                            homeItemOrder = homeItemOrder,
                            onMoveHomeItem = ::moveHomeItem,
                            onToggleFavorite = ::toggleFavorite,
                            onRenameApp = ::renameApp,
                            onSolarInfoChange = { updated ->
                                if (updated != null) {
                                    val normalized = convertWeatherUnit(updated, preferences.weatherUnit)
                                    solarWeather = normalized
                                    saveWeatherCache(context, normalized)
                                }
                            }
                        )
                    } else {
                        AppsScreen(
                            apps = drawerApps,
                            favorites = favorites,
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            preferences = preferences,
                            isDark = isDark,
                            isActive = page == pagerState.currentPage,
                            fontFamily = fontFamily,
                            onLaunch = { app ->
                                when (app.packageName) {
                                    "internal:notes" -> launchBuiltInTool(context, BuiltInTool.NOTES)
                                    "internal:calculator" -> launchBuiltInTool(context, BuiltInTool.CALCULATOR)
                                    "internal:calendar" -> launchBuiltInTool(context, BuiltInTool.CALENDAR)
                                    "internal:converter" -> launchBuiltInTool(context, BuiltInTool.UNIT_CONVERTER)
                                    "internal:books" -> launchBuiltInTool(context, BuiltInTool.BOOKS)
                                    else -> launchApp(context, app)
                                }
                            },
                            onToggleFavorite = ::toggleFavorite,
                            onToggleHidden = ::toggleHidden,
                            onRenameApp = ::renameApp,
                            onPreferencesChange = ::updatePreferences,
                            onOpenSettings = { settingsOpenedFromApps = true; settingsOpenedFromWidget = false; screen = LauncherScreen.SETTINGS }
                        )
                    }
                }
                if (
                    (screen == LauncherScreen.HOME || screen == LauncherScreen.WIDGET) &&
                    preferences.showWidgetPage &&
                    pagerState.targetPage != appsPageIndex
                ) {
                    val indicatorPages = if (preferences.showWidgetPage) {
                        listOf(0, homePageIndex)
                    } else {
                        listOf(homePageIndex)
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 22.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        indicatorPages.forEach { pageIndex ->
                            val selected = pagerState.currentPage == pageIndex
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(width = if (selected) 18.dp else 6.dp, height = 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.onBackground
                                        else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }
                }
                }
            }
        }
        }
        pendingWallpaperCropUri?.let { cropSource ->
            WallpaperCropScreen(
                sourceUri = cropSource,
                isSaving = wallpaperCropSaving,
                onCancel = ::cancelWallpaperCrop,
                onConfirm = ::finishWallpaperCrop
            )
        }
    }
}
