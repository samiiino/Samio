package com.samiiino.samio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Row of favourite app icons pinned to the bottom of Home. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeDock(
    apps: List<LauncherApp>,
    preferences: LauncherPreferences,
    onLaunch: (LauncherApp) -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (apps.isEmpty()) return
    val context = LocalContext.current
    var menuFor by remember { mutableStateOf<String?>(null) }
    Row(
        modifier = modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        apps.forEach { app ->
            Box {
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(18.dp))
                        .combinedClickable(
                            onClick = { onLaunch(app) },
                            onLongClick = { menuFor = app.packageName }
                        )
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AppIcon(app, preferences.iconPack, size = 52.dp, iconShape = preferences.iconShape)
                }
                DropdownMenu(expanded = menuFor == app.packageName, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(text = { Text(app.label) }, enabled = false, onClick = {})
                    DropdownMenuItem(
                        text = { Text("Remove from favourites") },
                        onClick = { menuFor = null; onToggleFavorite(app.packageName) }
                    )
                    DropdownMenuItem(
                        text = { Text("App info") },
                        onClick = { menuFor = null; openApplicationInfo(context, app) }
                    )
                }
            }
        }
    }
}
