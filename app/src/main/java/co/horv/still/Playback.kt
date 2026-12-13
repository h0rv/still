package co.horv.still

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

import android.service.notification.StatusBarNotification
import java.lang.ref.WeakReference

// Retain only the package names explicitly selected for dots. Never read extras.
class MediaAccess : NotificationListenerService() {
    companion object {
        private var listener = WeakReference<MediaAccess>(null)
        private var selected = emptySet<String>()
        var pending by mutableStateOf(emptySet<String>())
            private set

        fun watch(packages: Set<String>) {
            selected = packages
            pending = emptySet()
            listener.get()?.refresh()
        }
    }
    override fun onListenerConnected() { listener = WeakReference(this); refresh() }
    override fun onListenerDisconnected() { listener.clear(); pending = emptySet() }
    override fun onNotificationPosted(sbn: StatusBarNotification) { if (sbn.packageName in selected) refresh() }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { if (sbn.packageName in selected) refresh() }
    private fun refresh() {
        if (selected.isEmpty()) return
        pending = try {
            activeNotifications.orEmpty().filter { it.user == android.os.Process.myUserHandle() && it.isClearable && !it.isOngoing && it.packageName in selected }
                .mapTo(mutableSetOf()) { it.packageName }
        } catch (_: SecurityException) { emptySet() }
    }
}

fun Context.hasMediaAccess() = getSystemService(NotificationManager::class.java)
    .isNotificationListenerAccessGranted(ComponentName(this, MediaAccess::class.java))

data class Track(val controller: MediaController, val title: String, val subtitle: String, val playing: Boolean)

@Composable
fun currentTrack(): Track? {
    val context = LocalContext.current
    var track by remember { mutableStateOf<Track?>(null) }
    DisposableEffect(context) {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        val component = ComponentName(context, MediaAccess::class.java)
        var controllers = emptyList<MediaController>()
        fun refresh() {
            val current = controllers.filter {
                it.playbackState?.state in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_PAUSED)
            }.maxWithOrNull(compareBy({ it.playbackState?.state == PlaybackState.STATE_PLAYING },
                { it.playbackState?.lastPositionUpdateTime ?: 0L }))
            track = current?.let {
                val description = it.metadata?.description
                Track(it, description?.title?.toString() ?: it.packageName,
                    description?.subtitle?.toString().orEmpty(), it.playbackState?.state == PlaybackState.STATE_PLAYING)
            }
        }
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: android.media.MediaMetadata?) = refresh()
            override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        }
        fun replace(sessions: List<MediaController>) {
            controllers.forEach { it.unregisterCallback(callback) }
            controllers = sessions
            controllers.forEach { it.registerCallback(callback) }
            refresh()
        }
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { replace(it.orEmpty()) }
        try {
            manager.addOnActiveSessionsChangedListener(listener, component)
            replace(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            replace(emptyList())
        }
        onDispose {
            manager.removeOnActiveSessionsChangedListener(listener)
            controllers.forEach { it.unregisterCallback(callback) }
        }
    }
    return track
}
