package com.samiiino.samio

import androidx.compose.ui.res.painterResource
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun AppsScreen(
    apps: List<LauncherApp>,
    favorites: Set<String>,
    query: String,
    onQueryChange: (String) -> Unit,
    preferences: LauncherPreferences,
    isDark: Boolean,
    isActive: Boolean,
    fontFamily: FontFamily,
    onLaunch: (LauncherApp) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleHidden: (String) -> Unit,
    onRenameApp: (String, String) -> Unit,
    onPreferencesChange: (LauncherPreferences) -> Unit,
    onOpenSettings: () -> Unit
) {
    val background = if (preferences.wallpaperMode == "image") {
        MaterialTheme.colorScheme.background.copy(
            alpha = preferences.appDrawerWallpaperTransparency.coerceIn(0, 100) / 100f
        )
    } else MaterialTheme.colorScheme.background
    val mainText = MaterialTheme.colorScheme.onBackground
    val secondary = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f)
    val searching = query.isNotBlank()
    // Drawer layout and app-name style. Size preferences of 0 use the layout's default,
    // so the original text list looks exactly as before until the user changes something.
    val layout = preferences.drawerLayout
    val gridLayout = drawerIsGrid(layout)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val wideScreen = screenWidthDp >= WIDE_SCREEN_MIN_WIDTH_DP
    val iconSizeDp = drawerIconSizeDp(layout, preferences.drawerIconSize)
    val labelSizeSp = drawerLabelSizeSp(layout, preferences.drawerLabelSize)
    // Folder and settings rows stay list-style even in grid layouts, so keep them readable.
    val rowLabelSizeSp = if (gridLayout) 18 else labelSizeSp
    val nameColor = labelTextColor(preferences.labelColor, mainText)
    val nameWeight = labelFontWeight(preferences.labelWeight)
    val columns = drawerColumnCount(
        layout, preferences.drawerColumns, iconSizeDp, drawerAvailableWidthDp(screenWidthDp)
    )
    // Keep Samio's own tools in a dedicated section so they cannot get lost
    // among installed apps or be affected by the system-app visibility preference.
    val builtInOrder = remember {
        mapOf(
            "internal:calculator" to 0,
            "internal:notes" to 1,
            "internal:calendar" to 2,
            "internal:books" to 3,
            "internal:converter" to 4
        )
    }
    val normalizedQuery = query.trim()
    // Sort the source lists only when their contents change. Previously every
    // keystroke repeated O(n log n) sorting before the filtered rows were shown.
    val sortedBuiltIns = remember(apps, builtInOrder) {
        apps.asSequence()
            .filter { it.packageName.startsWith("internal:") }
            .sortedWith(
                compareBy<LauncherApp> { builtInOrder[it.packageName] ?: Int.MAX_VALUE }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
            )
            .toList()
    }
    // LauncherRoot supplies this list already sorted off the UI thread.
    // Only separate built-in entries here; do not sort the installed apps again.
    val sortedInstalledApps = remember(apps) {
        apps.filterNot { it.packageName.startsWith("internal:") }
    }
    val filteredBuiltIns = remember(sortedBuiltIns, normalizedQuery, preferences.showBuiltInApps) {
        if (!preferences.showBuiltInApps) emptyList() else sortedBuiltIns.filter {
            it.label.contains(normalizedQuery, ignoreCase = true)
        }
    }
    val showSettingsEntry = "Samio Settings".contains(normalizedQuery, ignoreCase = true)
    val filtered = remember(sortedInstalledApps, normalizedQuery) {
        sortedInstalledApps.filter {
            it.label.contains(normalizedQuery, ignoreCase = true)
        }
    }
    // Folders participate in app-drawer search by their names, just like apps.
    // Keep the sorted source cached; typing only filters this stable ordering.
    val sortedFolders = remember(preferences.appFolders) {
        preferences.appFolders.sortedBy { it.lowercase(Locale.getDefault()) }
    }
    val filteredFolders = remember(sortedFolders, normalizedQuery) {
        sortedFolders.filter { it.contains(normalizedQuery, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    val searchColor = if (searchFocused || query.isNotEmpty()) mainText else secondary.copy(alpha = 0.65f)
    val allAlphabetLetters = remember { listOf("#") + ('A'..'Z').map(Char::toString) }
    val view = androidx.compose.ui.platform.LocalView.current
    var scrubberProgress by remember { mutableStateOf<Float?>(null) }
    var scrubberScrollJob by remember { mutableStateOf<Job?>(null) }
    val firstIndexByLetter = remember(filtered, filteredBuiltIns, filteredFolders, preferences.showBuiltInApps, searching, columns) {
        val result = linkedMapOf<String, Int>()
        // A dedicated top marker returns to the start of the list, including
        // Built-in Tools and folders before the installed apps.
        result["↑"] = 0
        // Built-in tools occupy one horizontal row in the first list item.
        val installedAppsOffset = (if (filteredBuiltIns.isNotEmpty() || (preferences.showBuiltInApps && !searching)) 1 else 0) +
            filteredFolders.size
        filtered.forEachIndexed { index, app ->
            val letter = app.label.firstOrNull()?.uppercaseChar()?.toString()
                ?.takeIf { it in allAlphabetLetters } ?: "#"
            // With several columns, several apps share one LazyColumn row.
            if (letter !in result) result[letter] = installedAppsOffset + index / columns
        }
        result
    }
    val alphabetLetters = remember(firstIndexByLetter) {
        listOf("↑") + allAlphabetLetters.filter { it in firstIndexByLetter }
    }
    val scrollToLetter: (String, Boolean) -> Unit = { letter, animated ->
        firstIndexByLetter[letter]?.let { index ->
            // Cancel the previous request so rapid scrubbing cannot queue competing scrolls.
            scrubberScrollJob?.cancel()
            scrubberScrollJob = scope.launch {
                if (animated) {
                    listState.animateScrollToItem(index)
                } else {
                    listState.scrollToItem(index)
                }
            }
        }
    }
    BackHandler(enabled = searchFocused || searching) {
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        searchFocused = false
        if (query.isNotEmpty()) onQueryChange("")
    }
    LaunchedEffect(query, filtered) {
        if (searching) listState.scrollToItem(0)
    }
    LaunchedEffect(isActive, searching) {
        if (!isActive || searching) {
            scrubberScrollJob?.cancel()
            scrubberProgress = null
        }
    }
    var selectedApp by remember { mutableStateOf<LauncherApp?>(null) }
    var renamingApp by remember { mutableStateOf<LauncherApp?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectedFolderApp by remember { mutableStateOf<LauncherApp?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val installedRows = remember(filtered, columns) {
        if (columns > 1) filtered.chunked(columns) else emptyList()
    }
    // The per-app menu is one bottom sheet shown below, so rows no longer host their own popup.
    val appMenu: @Composable (LauncherApp) -> Unit = { _ -> }
    var customIconTarget by remember { mutableStateOf<LauncherApp?>(null) }
    val iconPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        val target = customIconTarget
        customIconTarget = null
        if (uri != null && target != null) {
            val ok = CustomIcons.save(context, target.packageName, uri)
            android.widget.Toast.makeText(
                context,
                if (ok) "Icon changed." else "Could not use that image.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    selectedApp?.let { app ->
        AppOptionsSheet(
            app = app,
            iconPack = preferences.iconPack,
            iconShape = preferences.iconShape,
            isFavorite = app.packageName in favorites,
            hasCustomIcon = CustomIcons.has(context, app.packageName),
            isShortcut = app.packageName.startsWith(SHORTCUT_PREFIX),
            isLocked = isAppLocked(context, app.packageName),
            canUninstall = !app.isSystem,
            onDismiss = { selectedApp = null },
            onOpen = { selectedApp = null; onLaunch(app) },
            onFavorite = { selectedApp = null; onToggleFavorite(app.packageName) },
            onHide = { selectedApp = null; onToggleHidden(app.packageName) },
            onRename = { renameValue = app.label; renamingApp = app; selectedApp = null },
            onChangeIcon = { customIconTarget = app; selectedApp = null; iconPicker.launch("image/*") },
            onResetIcon = {
                selectedApp = null
                CustomIcons.remove(context, app.packageName)
            },
            onFolder = { selectedFolderApp = app; selectedApp = null },
            onToggleLock = { selectedApp = null; toggleAppLock(context, app.packageName, app.label) },
            onInfo = { selectedApp = null; openApplicationInfo(context, app) },
            onUninstall = { selectedApp = null; requestUninstall(context, app) }
        )
    }
    LaunchedEffect(isActive, preferences.autoLaunchKeyboard, preferences.showSearchBar) {
        if (isActive && preferences.autoLaunchKeyboard && preferences.showSearchBar) {
            delay(180L)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(
                start = if (wideScreen) 32.dp else 16.dp,
                end = if (wideScreen) 28.dp else 14.dp,
                top = 4.dp,
                bottom = 8.dp
            )
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(
                    end = if (preferences.showAlphabetIndex && !searching) 15.dp else 0.dp
                ),
                contentPadding = PaddingValues(bottom = 16.dp, top = 2.dp),
                verticalArrangement = if (searching) Arrangement.Bottom else Arrangement.Top
            ) {
                if (
                    filtered.isEmpty() && filteredBuiltIns.isEmpty() &&
                    (apps.isEmpty() || !showSettingsEntry)
                ) {
                    item(key = "empty-app-list") {
                        Text(
                            if (apps.isEmpty()) "Loading apps…" else "No matching apps. Try another name.",
                            color = secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    }
                }
                if (filteredBuiltIns.isNotEmpty() || (preferences.showBuiltInApps && !searching)) {
                    item(key = "built-in-apps-row") {
                        Row(
                            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            // Align each item's fixed 36.dp icon area to the same top edge.
                            // Keep built-in icons aligned to the same top edge.
                            verticalAlignment = Alignment.Top
                        ) {
                            filteredBuiltIns.forEach { app ->
                                val toolIcon = when (app.packageName) {
                                    "internal:calculator" -> R.drawable.ic_symbol_calculate
                                    "internal:calendar" -> R.drawable.ic_symbol_calendar_month
                                    "internal:converter" -> R.drawable.ic_symbol_swap_horiz
                                    "internal:books" -> R.drawable.ic_symbol_menu_book
                                    else -> R.drawable.ic_symbol_description
                                }
                                Column(
                                    modifier = Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(LauncherShapeTokens.medium))
                                        .clickable { onLaunch(app) }.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(36.dp).clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(toolIcon),
                                            contentDescription = app.label,
                                            // Keep built-in tool glyphs visibly distinct from their neutral icon circles
                                            // even if a device's dynamic theme supplies unexpected icon colors.
                                            tint = if (isDark) {
                                                androidx.compose.ui.graphics.Color(0xFFD9D9D9)
                                            } else {
                                                androidx.compose.ui.graphics.Color(0xFF222222)
                                            },
                                            modifier = Modifier.size(LauncherIconTokens.compactSmall)
                                        )
                                    }
                                    Text(
                                        app.label,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontFamily = fontFamily,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                if (filteredFolders.isNotEmpty()) {
                    items(filteredFolders, key = { "folder-$it" }) { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(LauncherShapeTokens.medium)).clickable { selectedFolder = folder }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_symbol_folder),
                                contentDescription = null,
                                tint = mainText,
                                modifier = Modifier.size(LauncherIconTokens.compactSmall)
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                folder,
                                color = nameColor,
                                fontSize = rowLabelSizeSp.sp,
                                lineHeight = (rowLabelSizeSp * 1.28f).sp,
                                fontWeight = nameWeight,
                                fontFamily = fontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (columns <= 1) {
                    items(filtered, key = { it.packageName }) { app ->
                        DrawerAppItem(
                            app = app,
                            layout = layout,
                            showListIcon = preferences.showAppIcons,
                            iconPack = preferences.iconPack,
                            iconShape = preferences.iconShape,
                            iconSize = iconSizeDp.dp,
                            labelSizeSp = labelSizeSp,
                            labelWeight = nameWeight,
                            labelColor = nameColor,
                            fontFamily = fontFamily,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onLaunch(app) },
                            onLongClick = { if (!app.packageName.startsWith("internal:")) selectedApp = app },
                            menu = { appMenu(app) }
                        )
                    }
                } else {
                    items(installedRows, key = { rowApps -> rowApps.first().packageName }) { rowApps ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            rowApps.forEach { app ->
                                DrawerAppItem(
                                    app = app,
                                    layout = layout,
                                    showListIcon = preferences.showAppIcons,
                                    iconPack = preferences.iconPack,
                                    iconShape = preferences.iconShape,
                                    iconSize = iconSizeDp.dp,
                                    labelSizeSp = labelSizeSp,
                                    labelWeight = nameWeight,
                                    labelColor = nameColor,
                                    fontFamily = fontFamily,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onLaunch(app) },
                                    onLongClick = { if (!app.packageName.startsWith("internal:")) selectedApp = app },
                                    menu = { appMenu(app) }
                                )
                            }
                            // Keep the last row's cells the same width as the rows above it.
                            repeat(columns - rowApps.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (showSettingsEntry) {
                    item(key = "samio-settings-entry") {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(LauncherShapeTokens.medium))
                                .clickable(onClick = onOpenSettings)
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (preferences.showAppIcons) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_symbol_settings),
                                    contentDescription = null,
                                    tint = mainText,
                                    modifier = Modifier.size(LauncherIconTokens.compactSmall)
                                )
                                Spacer(Modifier.width(9.dp))
                            }
                            Text(
                                "Samio Settings",
                                color = nameColor,
                                fontSize = rowLabelSizeSp.sp,
                                lineHeight = (rowLabelSizeSp * 1.28f).sp,
                                fontWeight = nameWeight,
                                fontFamily = fontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                                    .padding(start = if (preferences.showAppIcons) 0.dp else 20.dp)
                            )
                        }
                    }
                }

            }
            if (
                preferences.showAlphabetIndex && !searching &&
                (filtered.isNotEmpty() || filteredBuiltIns.isNotEmpty() || filteredFolders.isNotEmpty())
            ) {
                BoxWithConstraints(
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(bottom = 48.dp)
                        .fillMaxHeight(0.68f)
                        .width(116.dp)
                ) {
                    // One mapping for touch, highlight and bubble: the letter slot under the finger.
                    val activeIndex = scrubberProgress?.let {
                        (it * alphabetLetters.size).toInt().coerceIn(0, alphabetLetters.lastIndex)
                    }
                    val animatedProgress by animateFloatAsState(
                        targetValue = activeIndex?.let { (it + 0.5f) / alphabetLetters.size } ?: 0f,
                        animationSpec = if (preferences.lowEndMode) snap() else spring(dampingRatio = 0.72f, stiffness = 520f),
                        label = "alphabet-scrubber-progress"
                    )
                    val maxBellOffset = 78.dp

                    // Bell-curve wave: the selected letter travels furthest to the left,
                    // while neighbouring letters fan out by a Gaussian falloff.
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.End
                    ) {
                        alphabetLetters.forEachIndexed { index, letter ->
                            val distance = activeIndex?.let { abs(it - index) }
                            val bellCurve = distance?.let {
                                exp(-(it * it).toDouble() / 5.0).toFloat()
                            } ?: 0f
                            val targetOffset = if (scrubberProgress != null) {
                                maxBellOffset * bellCurve
                            } else {
                                0.dp
                            }
                            val animatedOffset by animateDpAsState(
                                targetValue = targetOffset,
                                animationSpec = if (preferences.lowEndMode) snap() else spring(dampingRatio = 0.68f, stiffness = 560f),
                                label = "alphabet-bell-curve-offset"
                            )
                            val isActiveLetter = activeIndex == index
                            Box(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Box(
                                    modifier = Modifier.width(24.dp).fillMaxHeight()
                                        .offset(x = -animatedOffset)
                                        .clickable(enabled = letter in firstIndexByLetter) {
                                            scrollToLetter(letter, true)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        letter,
                                        color = if (isActiveLetter) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            secondary.copy(alpha = 0.70f)
                                        },
                                        fontSize = 11.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = if (isActiveLetter) {
                                            androidx.compose.ui.text.font.FontWeight.Bold
                                        } else {
                                            androidx.compose.ui.text.font.FontWeight.Normal
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Keep the touch target narrow so app names remain tappable while
                    // the visual bell-curve animation can expand horizontally to the left.
                    Box(
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .width(34.dp)
                            .fillMaxHeight()
                            .pointerInput(alphabetLetters, firstIndexByLetter) {
                                fun letterAt(y: Float): String {
                                    val height = size.height.coerceAtLeast(1)
                                    val index = ((y / height) * alphabetLetters.size)
                                        .toInt().coerceIn(0, alphabetLetters.lastIndex)
                                    return alphabetLetters[index]
                                }
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        pass = PointerEventPass.Initial,
                                        requireUnconsumed = false
                                    )
                                    var lastLetter = letterAt(down.position.y)
                                    scrubberProgress = (down.position.y / size.height.coerceAtLeast(1))
                                        .coerceIn(0f, 1f)
                                    scrollToLetter(lastLetter, false)
                                    var pointerDown = true
                                    while (pointerDown) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: break
                                        if (!change.pressed) {
                                            pointerDown = false
                                        } else {
                                            val progress = (change.position.y / size.height.coerceAtLeast(1))
                                                .coerceIn(0f, 1f)
                                            scrubberProgress = progress
                                            val nextLetter = letterAt(change.position.y)
                                            if (nextLetter != lastLetter) {
                                                lastLetter = nextLetter
                                                if (!preferences.lowEndMode) {
                                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                                }
                                                scrollToLetter(nextLetter, false)
                                            }
                                            change.consume()
                                        }
                                    }
                                    scrubberProgress = null
                                }
                            }
                    )

                    val popupHorizontalOffset = if (scrubberProgress != null) maxBellOffset else 0.dp
                    androidx.compose.animation.AnimatedVisibility(
                        visible = scrubberProgress != null,
                        modifier = Modifier.align(Alignment.TopStart).offset(
                            x = maxWidth - 80.dp - popupHorizontalOffset,
                            y = (maxHeight * animatedProgress - 25.dp)
                                .coerceIn(0.dp, (maxHeight - 50.dp).coerceAtLeast(0.dp))
                        ),
                        enter = androidx.compose.animation.fadeIn() +
                            androidx.compose.animation.scaleIn(initialScale = 0.68f),
                        exit = androidx.compose.animation.fadeOut() +
                            androidx.compose.animation.scaleOut(targetScale = 0.68f)
                    ) {
                        Box(
                            modifier = Modifier.size(50.dp)
                                .shadow(7.dp, CircleShape)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                activeIndex?.let { alphabetLetters[it] } ?: "",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 21.sp,
                                lineHeight = 23.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
        if (preferences.showSearchBar) {
            Spacer(Modifier.height(2.dp))
            BuiltInToolSearchField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp)
                    .fillMaxWidth().padding(horizontal = 24.dp),
                pill = true,
                placeholder = "Search apps",
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_symbol_search),
                        contentDescription = "Search apps",
                        tint = searchColor,
                        modifier = Modifier.size(LauncherIconTokens.compact)
                    )
                },
                textColor = mainText,
                placeholderColor = searchColor,
                pillBorderColor = if (searchFocused || query.isNotEmpty()) {
                    mainText.copy(alpha = 0.62f)
                } else {
                    secondary.copy(alpha = 0.38f)
                },
                fieldModifier = Modifier
                    .focusRequester(focusRequester)
                    .onFocusChanged { searchFocused = it.isFocused },
                fontFamily = fontFamily,
                fontSize = 15.sp
            )
        }
    }
    selectedFolder?.let { folder ->
        val folderApps = remember(apps, preferences.folderAssignments, folder) {
            val assignedPackages = assignedPackagesForFolder(preferences.folderAssignments, folder)
            apps.filter { app ->
                !app.packageName.startsWith("internal:") && app.packageName in assignedPackages
            }.sortedBy { it.label.lowercase(Locale.getDefault()) }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedFolder = null }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(folder, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${folderApps.size} apps",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (folderApps.isEmpty()) {
                    Text(
                        "This folder is empty.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
                folderApps.forEach { folderApp ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(LauncherShapeTokens.large))
                            .clickable {
                                selectedFolder = null
                                onLaunch(folderApp)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (preferences.showAppIcons) {
                            AppIcon(folderApp, preferences.iconPack, size = 20.dp, iconShape = preferences.iconShape)
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(
                            folderApp.label,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

    }

    renamingApp?.let { app ->
        AlertDialog(
            onDismissRequest = { renamingApp = null },
            title = { Text("Rename app") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text("App name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newName = renameValue.trim()
                    if (newName.isNotEmpty()) onRenameApp(app.packageName, newName)
                    renamingApp = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingApp = null }) { Text("Cancel") }
            }
        )
    }

    selectedFolderApp?.let { app ->
        var newFolderName by remember(app.packageName) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { selectedFolderApp = null },
            title = { Text("Add to folder") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (preferences.appFolders.isEmpty()) {
                        Text("No folders yet. Create one below.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        sortedFolders.forEach { folder ->
                            TextButton(
                                onClick = {
                                    val assignment = app.packageName + "\t" + folder
                                    onPreferencesChange(preferences.copy(folderAssignments = preferences.folderAssignments + assignment))
                                    selectedFolderApp = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(painterResource(R.drawable.ic_symbol_folder), contentDescription = null, modifier = Modifier.size(LauncherIconTokens.compactSmall))
                                Spacer(Modifier.width(10.dp))
                                Text(folder, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New folder") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val folder = newFolderName.trim()
                    if (folder.isNotEmpty()) {
                        onPreferencesChange(
                            preferences.copy(
                                appFolders = preferences.appFolders + folder,
                                folderAssignments = preferences.folderAssignments + (app.packageName + "\t" + folder)
                            )
                        )
                        selectedFolderApp = null
                    }
                }) { Text("Create and add") }
            },
            dismissButton = {
                TextButton(onClick = { selectedFolderApp = null }) { Text("Cancel") }
            }
        )
    }
}

/**
 * One installed app in the drawer. "list" and "multi_list" put the name beside the icon;
 * "grid" puts it under the icon; "icons_only" shows just the icon.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerAppItem(
    app: LauncherApp,
    layout: String,
    showListIcon: Boolean,
    iconPack: String,
    iconShape: String,
    iconSize: Dp,
    labelSizeSp: Int,
    labelWeight: FontWeight,
    labelColor: Color,
    fontFamily: FontFamily,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    menu: @Composable () -> Unit,
    softCard: Boolean = false
) {
    Box(modifier = modifier) {
        if (drawerIsGrid(layout)) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(LauncherShapeTokens.medium))
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .then(
                        if (layout == "icons_only") {
                            Modifier.semantics(mergeDescendants = true) { contentDescription = app.label }
                        } else Modifier
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Grid layouts always show icons; the "Show app icons" setting only affects list layouts.
                AppIcon(app, iconPack, size = iconSize, iconShape = iconShape)
                if (layout == "grid") {
                    Text(
                        app.label,
                        color = labelColor,
                        fontSize = labelSizeSp.sp,
                        lineHeight = (labelSizeSp * 1.2f).sp,
                        fontWeight = labelWeight,
                        fontFamily = fontFamily,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .then(if (softCard) Modifier.padding(vertical = 2.dp) else Modifier)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(LauncherShapeTokens.large))
                    .then(
                        if (softCard) Modifier.background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                        ) else Modifier
                    )
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = if (softCard) 14.dp else 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showListIcon) {
                    AppIcon(app, iconPack, size = iconSize, iconShape = iconShape)
                    Spacer(Modifier.width(9.dp))
                }
                Text(
                    app.label,
                    color = labelColor,
                    fontSize = labelSizeSp.sp,
                    lineHeight = (labelSizeSp * 1.28f).sp,
                    fontWeight = labelWeight,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(
                        start = when {
                            showListIcon -> 0.dp
                            layout == "multi_list" -> 4.dp
                            else -> 20.dp
                        }
                    )
                )
            }
        }
        menu()
    }
}

internal fun openApplicationInfo(context: Context, app: LauncherApp) {
    if (app.packageName.startsWith(SHORTCUT_PREFIX)) {
        val source = app.packageName.removePrefix(SHORTCUT_PREFIX).substringBefore('/')
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$source"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    }
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${app.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

internal fun requestUninstall(context: Context, app: LauncherApp) {
    if (app.packageName.startsWith(SHORTCUT_PREFIX)) {
        ShortcutStore.remove(context, app.packageName)
        android.widget.Toast.makeText(context, "Shortcut removed.", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    if (app.isSystem) return
    val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
