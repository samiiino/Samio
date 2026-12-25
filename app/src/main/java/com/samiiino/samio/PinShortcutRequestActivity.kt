package com.samiiino.samio

import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton

/** Receives "Add to Home screen" requests for shortcuts from browsers and other apps. */
class PinShortcutRequestActivity : ComponentActivity() {
    private var request: LauncherApps.PinItemRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launcherApps = getSystemService(LauncherApps::class.java)
        val pinRequest = runCatching { launcherApps.getPinItemRequest(intent) }.getOrNull()
        val info = pinRequest?.shortcutInfo
        if (pinRequest == null ||
            pinRequest.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT ||
            info == null
        ) {
            finish()
            return
        }
        request = pinRequest
        val label = (info.longLabel ?: info.shortLabel)?.toString().orEmpty().ifBlank { info.id }

        setContent {
            MaterialTheme {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("Add shortcut?") },
                    text = { Text("Add \"$label\" to Samio? It appears in your app list, and you can pin it to Home like any app.") },
                    confirmButton = {
                        TextButton(onClick = { accept(label) }) { Text("Add") }
                    },
                    dismissButton = {
                        TextButton(onClick = { finish() }) { Text("Cancel") }
                    }
                )
            }
        }
    }

    private fun accept(label: String) {
        val pinRequest = request ?: return finish()
        val info = pinRequest.shortcutInfo ?: return finish()
        val launcherApps = getSystemService(LauncherApps::class.java)
        val icon = runCatching {
            launcherApps.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)
        }.getOrNull()

        val accepted = runCatching { pinRequest.accept() }.getOrDefault(false)
        if (accepted) {
            ShortcutStore.add(this, PinnedShortcut(info.`package`, info.id, label), icon)
            Toast.makeText(this, "Shortcut added to Samio.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Android did not accept this shortcut.", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
