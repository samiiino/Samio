package com.samiiino.samio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Soft-card bottom sheet with everything you can do to one app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppOptionsSheet(
    app: LauncherApp,
    iconPack: String,
    iconShape: String,
    isFavorite: Boolean,
    hasCustomIcon: Boolean,
    isShortcut: Boolean,
    isLocked: Boolean,
    canUninstall: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    onHide: () -> Unit,
    onRename: () -> Unit,
    onChangeIcon: () -> Unit,
    onResetIcon: () -> Unit,
    onFolder: () -> Unit,
    onToggleLock: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppIcon(app = app, iconPack = iconPack, size = 48.dp, iconShape = iconShape)
                Column(Modifier.weight(1f)) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isShortcut) "Shortcut" else app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile("Open", true, onOpen, Modifier.weight(1f))
                QuickTile(if (isFavorite) "Unfavourite" else "Favourite", false, onFavorite, Modifier.weight(1f))
                QuickTile("Hide", false, onHide, Modifier.weight(1f))
            }

            SheetCard {
                SheetRow("Rename", "Change the name shown in Samio", onRename)
                SheetRow("Change icon", "Pick any image as this app's icon", onChangeIcon)
                if (hasCustomIcon) SheetRow("Reset icon", "Go back to the original icon", onResetIcon)
                SheetRow("Add to folder", "Group it with other apps", onFolder)
                SheetRow(
                    if (isLocked) "Remove lock" else "Lock app",
                    if (isLocked) "Stop asking for fingerprint, face or screen lock" else "Ask for fingerprint, face or screen lock before opening",
                    onToggleLock
                )
            }
            SheetCard {
                SheetRow("App info", "System settings for this app", onInfo)
                if (canUninstall) {
                    SheetRow(
                        if (isShortcut) "Remove shortcut" else "Uninstall",
                        if (isShortcut) "Delete it from Samio" else "Remove the app from this phone",
                        onUninstall,
                        destructive = true
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTile(label: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val container = if (primary) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    val content = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
            .background(container).clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(label, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun SheetCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(vertical = 4.dp)
    ) { content() }
}

@Composable
private fun SheetRow(title: String, description: String, onClick: () -> Unit, destructive: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
