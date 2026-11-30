package com.samiiino.samio

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private const val ONBOARDING_MAX_FAVORITES = 6
private const val ONBOARDING_LAST_PAGE = 4
internal const val ONBOARDING_PAGE_KEY = "onboarding_page"
internal const val ONBOARDING_FAVORITES_KEY = "onboarding_favorites"

private val onboardingAccentOptions = listOf(
    "default", "blue", "green", "purple", "pink", "red", "orange", "yellow"
)

@Composable
internal fun WelcomeOnboardingScreen(
    preferences: LauncherPreferences,
    onPreferencesChange: (LauncherPreferences) -> Unit,
    apps: List<LauncherApp>,
    favorites: Set<String>,
    onFinish: (selectedPackages: Set<String>) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Onboarding progress is persisted. Choosing Samio as the default Home app makes Android
    // relaunch the launcher (possibly as a fresh activity), which used to restart the setup.
    val progressStore = remember {
        context.getSharedPreferences(SAMIO_PREFERENCES_NAME, android.content.Context.MODE_PRIVATE)
    }
    var page by remember {
        mutableStateOf(progressStore.getInt(ONBOARDING_PAGE_KEY, 0).coerceIn(0, ONBOARDING_LAST_PAGE))
    }
    var selectedFavorites by remember {
        mutableStateOf(
            progressStore.getStringSet(ONBOARDING_FAVORITES_KEY, null)?.toSet() ?: favorites.toSet()
        )
    }
    LaunchedEffect(page) {
        progressStore.edit().putInt(ONBOARDING_PAGE_KEY, page).apply()
    }
    LaunchedEffect(selectedFavorites) {
        progressStore.edit().putStringSet(ONBOARDING_FAVORITES_KEY, selectedFavorites.toMutableSet()).apply()
    }
    var query by remember { mutableStateOf("") }
    var isDefaultHome by remember { mutableStateOf(onboardingIsDefaultHome(context)) }

    // Re-check after the user returns from Android's "default Home app" screen.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultHome = onboardingIsDefaultHome(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = page > 0) { page-- }

    val sortedApps = remember(apps) { apps.sortedBy { it.label.lowercase() } }
    val appsByPackage = remember(apps) { apps.associateBy { it.packageName } }
    val selectedLabels = selectedFavorites.mapNotNull { appsByPackage[it]?.label }

    fun toggleFavorite(packageName: String) {
        selectedFavorites = when {
            packageName in selectedFavorites -> selectedFavorites - packageName
            selectedFavorites.size < ONBOARDING_MAX_FAVORITES -> selectedFavorites + packageName
            else -> selectedFavorites
        }
    }

    fun openSystemSettings(action: String) {
        runCatching { context.startActivity(Intent(action)) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // Header: segmented progress + skip
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(ONBOARDING_LAST_PAGE + 1) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (index <= page) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            if (page < ONBOARDING_LAST_PAGE) {
                TextButton(onClick = { onFinish(emptySet()) }) { Text("Skip") }
            } else {
                Spacer(Modifier.width(48.dp))
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val forward = targetState > initialState
                    val direction = if (forward) 1 else -1
                    (slideInHorizontally(initialOffsetX = { it / 6 * direction }) + fadeIn())
                        .togetherWith(slideOutHorizontally(targetOffsetX = { -it / 6 * direction }) + fadeOut())
                },
                label = "samio-onboarding-pages"
            ) { currentPage ->
                when (currentPage) {
                    0 -> OnboardingScroll {
                        WelcomePage()
                    }

                    1 -> OnboardingScroll {
                        OnboardingTitle("Pick your look", "Changes apply instantly. You can adjust everything later in Settings.")
                        Spacer(Modifier.height(18.dp))
                        HomePreview(preferences, selectedLabels)
                        Spacer(Modifier.height(20.dp))

                        OnboardingLabel("THEME")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("system" to "System", "light" to "Light", "dark" to "Dark", "black" to "AMOLED")
                                .forEach { (value, label) ->
                                    FilterChip(
                                        selected = preferences.themeMode == value,
                                        onClick = { onPreferencesChange(preferences.copy(themeMode = value)) },
                                        label = { Text(label) }
                                    )
                                }
                        }
                        Spacer(Modifier.height(16.dp))

                        OnboardingLabel("ACCENT")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            onboardingAccentOptions.forEach { preset ->
                                AccentSwatch(
                                    preset = preset,
                                    selected = preferences.accentPreset == preset,
                                    onClick = { onPreferencesChange(preferences.copy(accentPreset = preset)) }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))

                        OnboardingLabel("TEXT SIZE")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("small" to "Small", "medium" to "Medium", "large" to "Large")
                                .forEach { (value, label) ->
                                    FilterChip(
                                        selected = preferences.fontSize == value,
                                        onClick = { onPreferencesChange(preferences.copy(fontSize = value)) },
                                        label = { Text(label) }
                                    )
                                }
                        }
                    }

                    2 -> OnboardingScroll {
                        OnboardingTitle("Shape your Home", "Show only what you actually check. Everything here is optional.")
                        Spacer(Modifier.height(18.dp))
                        HomePreview(preferences, selectedLabels)
                        Spacer(Modifier.height(16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            OnboardingToggle("Clock", "Large time display", preferences.showClock) {
                                onPreferencesChange(preferences.copy(showClock = it))
                            }
                            OnboardingToggle("Date", "Today's date under the clock", preferences.showDate) {
                                onPreferencesChange(preferences.copy(showDate = it))
                            }
                            OnboardingToggle("Weather", "Current temperature and conditions", preferences.showWeather) {
                                onPreferencesChange(preferences.copy(showWeather = it))
                            }
                            OnboardingToggle("Battery", "Charge level at a glance", preferences.showBattery) {
                                onPreferencesChange(preferences.copy(showBattery = it))
                            }
                        }
                        if (preferences.showWeather) {
                            Spacer(Modifier.height(14.dp))
                            OnboardingLabel("TEMPERATURE")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("C" to "Celsius (°C)", "F" to "Fahrenheit (°F)").forEach { (value, label) ->
                                    FilterChip(
                                        selected = preferences.weatherUnit == value,
                                        onClick = { onPreferencesChange(preferences.copy(weatherUnit = value)) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }

                    3 -> Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(8.dp))
                        OnboardingTitle(
                            "Choose your favourites",
                            "Up to six apps live on Home. Everything else is one swipe away in the drawer."
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = { Text("Search apps") },
                                shape = RoundedCornerShape(16.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "${selectedFavorites.size}/$ONBOARDING_MAX_FAVORITES",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val visibleApps = if (query.isBlank()) sortedApps
                        else sortedApps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(visibleApps, key = { it.packageName }) { app ->
                                val checked = app.packageName in selectedFavorites
                                val locked = !checked && selectedFavorites.size >= ONBOARDING_MAX_FAVORITES
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            else Color.Transparent
                                        )
                                        .clickable(enabled = !locked) { toggleFavorite(app.packageName) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIcon(app, "system", size = 34.dp)
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        app.label,
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (locked) 0.4f else 1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    if (checked) {
                                        val order = selectedFavorites.toList().indexOf(app.packageName) + 1
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "$order",
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                            if (apps.isEmpty()) {
                                item {
                                    Text(
                                        "Loading apps…",
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (visibleApps.isEmpty()) {
                                item {
                                    Text(
                                        "No apps match \"$query\".",
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    else -> OnboardingScroll {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "✓",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        OnboardingTitle("You're all set", "One last thing: make Samio your Home app so the Home button brings you here.")
                        Spacer(Modifier.height(20.dp))
                        HomePreview(preferences, selectedLabels)
                        Spacer(Modifier.height(20.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (isDefaultHome) "Samio is your default Home" else "Not your default Home yet",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        if (isDefaultHome) "Nothing more to do here."
                                        else "Takes a few seconds in Android settings.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (!isDefaultHome) {
                                OutlinedButton(
                                    onClick = { openSystemSettings(Settings.ACTION_HOME_SETTINGS) },
                                    modifier = Modifier.fillMaxWidth(),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                ) { Text("Set as default Home") }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "No account, ads, or analytics. Optional features ask for permission only when you use them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Footer navigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (page > 0) {
                TextButton(onClick = { page-- }) { Text("Back") }
            } else {
                Text(
                    "Takes about a minute",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    if (page < ONBOARDING_LAST_PAGE) page++ else onFinish(selectedFavorites)
                },
                shape = MaterialTheme.shapes.extraLarge,
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Text(
                    when (page) {
                        0 -> "Get started"
                        ONBOARDING_LAST_PAGE -> "Open Samio"
                        3 -> if (selectedFavorites.isEmpty()) "Skip for now" else "Continue"
                        else -> "Continue"
                    }
                )
            }
        }
    }
}

@Composable
private fun OnboardingScroll(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        content()
    }
}

@Composable
private fun OnboardingTitle(title: String, subtitle: String) {
    Text(
        title,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(6.dp))
    Text(
        subtitle,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        lineHeight = 21.sp
    )
}

@Composable
private fun OnboardingLabel(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp
    )
}

@Composable
private fun WelcomePage() {
    Spacer(Modifier.height(24.dp))
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_monochrome),
            contentDescription = "Samio logo",
            modifier = Modifier.size(80.dp),
            // The mask is white; tint it so it stays visible on the accent tile in every theme.
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onPrimary)
        )
    }
    Spacer(Modifier.height(28.dp))
    Text(
        "Welcome to Samio",
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(10.dp))
    Text(
        "A calmer Android Home. Less noise, more intention.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        lineHeight = 24.sp
    )
    Spacer(Modifier.height(32.dp))
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PrincipleRow("Minimal", "Text-first Home with up to six favourites.")
        PrincipleRow("Functional", "Books, Notes, Calendar, Calculator and Converter built in.")
        PrincipleRow("Personal", "Themes, colours, fonts and gestures that are yours.")
    }
}

@Composable
private fun PrincipleRow(title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OnboardingToggle(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AccentSwatch(preset: String, selected: Boolean, onClick: () -> Unit) {
    val color = accentColorForPreset(preset)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
            .padding(5.dp)
            .clip(CircleShape)
            .background(color ?: MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (color == null) {
            Text(
                "A",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** A small, live mock of the Home screen so each choice has an immediate visual result. */
@Composable
private fun HomePreview(preferences: LauncherPreferences, favouriteLabels: List<String>) {
    val shown = favouriteLabels.take(ONBOARDING_MAX_FAVORITES).ifEmpty {
        listOf("Phone", "Messages", "Camera", "Browser")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            .padding(20.dp)
    ) {
        if (preferences.showClock) {
            Text(
                "09:41",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
        }
        if (preferences.showDate) {
            Text(
                "Saturday, 28 November",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val info = buildList {
            if (preferences.showWeather) add(if (preferences.weatherUnit == "F") "64°F · Clear" else "18°C · Clear")
            if (preferences.showBattery) add("82%")
        }
        if (info.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                info.joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun onboardingIsDefaultHome(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(Context.ROLE_SERVICE) as RoleManager
        roleManager.isRoleHeld(RoleManager.ROLE_HOME)
    } else {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }
}.getOrDefault(false)
