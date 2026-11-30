package com.samiiino.samio

import androidx.compose.ui.res.painterResource
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.browse.MediaBrowser
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** True when Samio may read active media sessions (needed for track info, cover art and controls). */
private fun hasMediaAccess(context: Context): Boolean =
    runCatching {
        androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }.getOrDefault(false)

/**
 * Sends a media key to whichever player is current. Works without notification access and
 * without opening the music app, so the buttons still do something before access is granted.
 */
private fun sendMediaKey(context: Context, keyCode: Int) {
    runCatching {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }
}

private fun directTransport(controller: MediaController, keyCode: Int) {
    val controls = controller.transportControls
    when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> controls.play()
        KeyEvent.KEYCODE_MEDIA_PAUSE -> controls.pause()
        KeyEvent.KEYCODE_MEDIA_NEXT -> controls.skipToNext()
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> controls.skipToPrevious()
    }
}

/** Some players ignore transport calls but still honour media-button events. */
private fun sendMediaButton(controller: MediaController, keyCode: Int): Boolean = runCatching {
    val now = SystemClock.uptimeMillis()
    val down = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
    val up = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    down || up
}.getOrDefault(false)

/**
 * Starts a player that has no live media session by connecting to its media browser service,
 * which is how Android Auto and Bluetooth devices start playback without opening the app.
 */
private fun playViaBrowserService(context: Context, packageName: String, keyCode: Int) {
    runCatching {
        val service = context.packageManager.queryIntentServices(
            Intent("android.media.browse.MediaBrowserService").setPackage(packageName), 0
        ).firstOrNull()?.serviceInfo ?: return
        val holder = arrayOfNulls<MediaBrowser>(1)
        val callback = object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                val browser = holder[0] ?: return
                runCatching { directTransport(MediaController(context, browser.sessionToken), keyCode) }
                Handler(Looper.getMainLooper()).postDelayed({ runCatching { browser.disconnect() } }, 4000)
            }

            override fun onConnectionFailed() {
                holder[0]?.let { runCatching { it.disconnect() } }
            }
        }
        val browser = MediaBrowser(context, ComponentName(service.packageName, service.name), callback, null)
        holder[0] = browser
        browser.connect()
    }
}

/** Decodes a small, square-friendly cover thumbnail. Never keeps full-size art in memory. */
private fun loadCover(context: Context, metadata: MediaMetadata): ImageBitmap? {
    val edge = if (PerformanceMode.lowEnd) 128 else 192
    val raw = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    if (raw != null && !raw.isRecycled) {
        val longest = maxOf(raw.width, raw.height)
        if (longest <= edge) return raw.asImageBitmap()
        val scale = edge.toFloat() / longest
        return runCatching {
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            ).asImageBitmap()
        }.getOrNull()
    }
    val uriText = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
        ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
        ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        ?: return null
    val uri = runCatching { Uri.parse(uriText) }.getOrNull() ?: return null
    if (uri.scheme != "content" && uri.scheme != "file") return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edge) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.asImageBitmap()
    }.getOrNull()
}

@Composable
private fun rememberCoverArt(metadata: MediaMetadata?): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    // Key on the track and the art identity so repeated metadata updates do not reload the cover.
    val signature = metadata?.let {
        listOf(
            it.getString(MediaMetadata.METADATA_KEY_TITLE),
            it.getString(MediaMetadata.METADATA_KEY_ALBUM),
            it.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
            it.getString(MediaMetadata.METADATA_KEY_ART_URI),
            it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)?.let(System::identityHashCode),
            it.getBitmap(MediaMetadata.METADATA_KEY_ART)?.let(System::identityHashCode),
            it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)?.let(System::identityHashCode)
        ).joinToString("|")
    }
    return produceState<ImageBitmap?>(initialValue = null, signature) {
        value = if (metadata == null) null else withContext(Dispatchers.Default) { loadCover(context, metadata) }
    }.value
}

@Composable
internal fun MusicPlayerWidget(
    modifier: Modifier = Modifier,
    onOpenMusicApp: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val component = remember(context) {
        ComponentName(context, SamioNotificationListener::class.java)
    }
    val manager = remember(context) {
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val controllerState = remember { mutableStateOf<MediaController?>(null) }
    val metadataState = remember { mutableStateOf<MediaMetadata?>(null) }
    val playbackState = remember { mutableStateOf<PlaybackState?>(null) }
    var accessGranted by remember { mutableStateOf(hasMediaAccess(context)) }
    val scope = rememberCoroutineScope()
    val musicPrefs = remember {
        context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
    var lastPackage by remember { mutableStateOf(musicPrefs.getString("last_music_package", null)) }
    val callback = remember {
        object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                metadataState.value = metadata
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                playbackState.value = state
            }

            override fun onSessionDestroyed() {
                metadataState.value = null
                playbackState.value = null
                controllerState.value = null
            }
        }
    }

    DisposableEffect(lifecycleOwner, manager, component) {
        var listening = false

        fun useSessions(sessions: List<MediaController>?) {
            val candidates = sessions.orEmpty()
            val next = candidates.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING && it.metadata != null
            } ?: candidates.firstOrNull { it.metadata != null }
            val old = controllerState.value
            if (old?.sessionToken != next?.sessionToken) {
                old?.unregisterCallback(callback)
                controllerState.value = next
                next?.registerCallback(callback, handler)
            }
            metadataState.value = next?.metadata
            playbackState.value = next?.playbackState
            next?.packageName?.let { pkg ->
                if (pkg != lastPackage) {
                    lastPackage = pkg
                    musicPrefs.edit().putString("last_music_package", pkg).apply()
                }
            }
        }

        val listener = MediaSessionManager.OnActiveSessionsChangedListener { sessions ->
            useSessions(sessions)
        }

        fun stopListening() {
            if (listening) {
                runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
                listening = false
            }
            controllerState.value?.unregisterCallback(callback)
            controllerState.value = null
            metadataState.value = null
            playbackState.value = null
        }

        fun refreshSessions() {
            accessGranted = hasMediaAccess(context)
            if (!accessGranted) {
                useSessions(emptyList())
                return
            }
            try {
                val sessions = manager.getActiveSessions(component)
                if (!listening) {
                    manager.addOnActiveSessionsChangedListener(listener, component, handler)
                    listening = true
                }
                useSessions(sessions)
            } catch (_: SecurityException) {
                useSessions(emptyList())
            } catch (_: RuntimeException) {
                useSessions(emptyList())
            }
        }

        // Only listen while the launcher is on screen; stop when it is not, to save battery and memory.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> refreshSessions()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopListening()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            refreshSessions()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListening()
        }
    }

    val controller = controllerState.value
    val metadata = metadataState.value
    val playback = playbackState.value
    val playing = playback?.state == PlaybackState.STATE_PLAYING
    val foreground = MaterialTheme.colorScheme.onBackground
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val cover = rememberCoverArt(metadata)
    val title = metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        ?: metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?: "Nothing playing"
    val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        ?: if (metadata == null) {
            if (accessGranted) "Play something to control it here" else "Tap to allow track info and cover"
        } else "Unknown artist"
    val needsAccess = metadata == null && !accessGranted

    fun openPlayerApp() {
        val openedActivePlayer = controller?.packageName?.let { packageName ->
            val launchIntent = runCatching {
                context.packageManager.getLaunchIntentForPackage(packageName)
            }.getOrNull()
            launchIntent?.let { intent ->
                runCatching {
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
            } ?: false
        } ?: false
        if (!openedActivePlayer) onOpenMusicApp()
    }

    fun requestAccess() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun snapshot(): String =
        "${playbackState.value?.state}|${metadataState.value?.getString(MediaMetadata.METADATA_KEY_TITLE)}"

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // Controls the active session directly. If the player does not react, retry through
    // media-button events and then system media keys. With no session at all, try to start the
    // last-used player in the background instead of opening its app.
    fun transport(keyCode: Int) {
        val active = controller
        if (active == null) {
            sendMediaKey(context, keyCode)
            lastPackage?.let { playViaBrowserService(context, it, keyCode) }
            scope.launch {
                delay(1600)
                if (controllerState.value == null) {
                    toast(
                        if (accessGranted) "Nothing started. Tap the song name to open your music app."
                        else "Turn on notification access so Samio can control playback."
                    )
                }
            }
            return
        }
        val before = snapshot()
        runCatching { directTransport(active, keyCode) }
        scope.launch {
            delay(900)
            if (snapshot() != before) return@launch
            sendMediaButton(active, keyCode)
            delay(900)
            if (snapshot() != before) return@launch
            sendMediaKey(context, keyCode)
            delay(900)
            if (snapshot() == before) toast("This player didn't respond. Tap the song name to open it.")
        }
    }

    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(secondary.copy(alpha = 0.14f))
                .clickable { if (needsAccess) requestAccess() else openPlayerApp() },
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = "Album cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("♪", color = secondary, fontSize = 20.sp, lineHeight = 24.sp)
            }
        }

        Column(
            modifier = Modifier.weight(1f).clickable { if (needsAccess) requestAccess() else openPlayerApp() },
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                color = foreground,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                artist,
                color = secondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            MusicControlButton(R.drawable.ic_symbol_skip_previous, "Previous", foreground) {
                transport(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            MusicControlButton(
                if (playing) R.drawable.ic_symbol_pause else R.drawable.ic_symbol_play_arrow,
                if (playing) "Pause" else "Play",
                foreground
            ) {
                transport(if (playing) KeyEvent.KEYCODE_MEDIA_PAUSE else KeyEvent.KEYCODE_MEDIA_PLAY)
            }
            MusicControlButton(R.drawable.ic_symbol_skip_next, "Next", foreground) {
                transport(KeyEvent.KEYCODE_MEDIA_NEXT)
            }
        }
    }
}

@Composable
private fun MusicControlButton(icon: Int, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(LauncherIconTokens.compact)
        )
    }
}

internal object NotificationDotState {
    var notificationCounts by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    val activePackages: Set<String>
        get() = notificationCounts.keys

    @Volatile
    private var listener: SamioNotificationListener? = null

    fun attach(service: SamioNotificationListener) {
        listener = service
        service.refreshDotPackages(reloadActiveNotifications = true)
    }

    fun detach(service: SamioNotificationListener) {
        if (listener === service) {
            listener = null
            notificationCounts = emptyMap()
        }
    }

    fun refresh() {
        listener?.refreshDotPackages(reloadActiveNotifications = true)
    }

    fun countFor(packageName: String): Int = notificationCounts[packageName] ?: 0

    internal fun update(counts: Map<String, Int>) {
        notificationCounts = counts
    }
}

private data class TrackedDotNotification(
    val packageName: String,
    val ongoing: Boolean
)

private fun StatusBarNotification.toTrackedDotNotification(): TrackedDotNotification =
    TrackedDotNotification(
        packageName = packageName,
        ongoing = isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
    )

internal class SamioNotificationListener : android.service.notification.NotificationListenerService() {
    private val trackedNotifications = linkedMapOf<String, TrackedDotNotification>()
    private val dotRefreshHandler = Handler(Looper.getMainLooper())
    private val dotRefreshLock = Any()
    private var dotRefreshPending = false

    private val dotRefreshRunnable = Runnable {
        synchronized(dotRefreshLock) {
            dotRefreshPending = false
        }
        refreshDotPackages()
    }

    /**
     * Coalesces notification bursts into at most one dot-count recalculation per
     * 300 ms window, while keeping the latest tracked notification state.
     */
    private fun scheduleDotRefresh() {
        synchronized(dotRefreshLock) {
            if (dotRefreshPending) return
            dotRefreshPending = true
            dotRefreshHandler.postDelayed(dotRefreshRunnable, DOT_REFRESH_COALESCE_MS)
        }
    }

    private fun cancelScheduledDotRefresh() {
        synchronized(dotRefreshLock) {
            dotRefreshHandler.removeCallbacks(dotRefreshRunnable)
            dotRefreshPending = false
        }
    }

    private companion object {
        const val DOT_REFRESH_COALESCE_MS = 300L
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationDotState.attach(this)
    }

    private fun areNotificationDotsEnabled(): Boolean =
        getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean("notification_dots_enabled", false)

    private fun clearTrackedDotNotifications() {
        synchronized(trackedNotifications) { trackedNotifications.clear() }
        cancelScheduledDotRefresh()
        NotificationDotState.update(emptyMap())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!areNotificationDotsEnabled()) {
            clearTrackedDotNotifications()
            return
        }
        synchronized(trackedNotifications) {
            trackedNotifications[sbn.key] = sbn.toTrackedDotNotification()
        }
        scheduleDotRefresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!areNotificationDotsEnabled()) {
            clearTrackedDotNotifications()
            return
        }
        synchronized(trackedNotifications) {
            trackedNotifications.remove(sbn.key)
        }
        scheduleDotRefresh()
    }

    override fun onListenerDisconnected() {
        cancelScheduledDotRefresh()
        synchronized(trackedNotifications) { trackedNotifications.clear() }
        NotificationDotState.detach(this)
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        cancelScheduledDotRefresh()
        synchronized(trackedNotifications) { trackedNotifications.clear() }
        NotificationDotState.detach(this)
        super.onDestroy()
    }

    internal fun refreshDotPackages(reloadActiveNotifications: Boolean = false) {
        val prefs = getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("notification_dots_enabled", false)) {
            clearTrackedDotNotifications()
            return
        }

        if (reloadActiveNotifications) {
            val current = runCatching { activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
            synchronized(trackedNotifications) {
                trackedNotifications.clear()
                current.forEach { sbn ->
                    trackedNotifications[sbn.key] = sbn.toTrackedDotNotification()
                }
            }
        }

        val selectedPackages = prefs.getStringSet("notification_dot_packages", emptySet()).orEmpty()
        if (selectedPackages.isEmpty()) {
            NotificationDotState.update(emptyMap())
            return
        }

        val activeCounts = synchronized(trackedNotifications) {
            trackedNotifications.values.asSequence()
                .filterNot { it.ongoing }
                .map { it.packageName }
                .filter { it in selectedPackages }
                .groupingBy { it }
                .eachCount()
        }
        NotificationDotState.update(activeCounts)
    }
}
