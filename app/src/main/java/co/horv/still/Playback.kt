package co.horv.still

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Process
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.lang.ref.WeakReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Retain only the package names explicitly selected for dots. Never read extras.
class MediaAccess : NotificationListenerService() {
    companion object {
        internal var connection by mutableStateOf<WeakReference<MediaAccess>?>(null)
            private set
        private var selected = emptySet<String>()
        var pending by mutableStateOf(emptySet<String>())
            private set

        fun watch(packages: Set<String>) {
            selected = packages.toSet()
            pending = emptySet()
            connection?.get()?.refresh()
        }
    }

    override fun onListenerConnected() {
        connection = WeakReference(this)
        refresh()
    }

    override fun onListenerDisconnected() = disconnect()

    private fun disconnect() {
        if (connection?.get() !== this) return
        connection = null
        pending = emptySet()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName in selected) refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName in selected) refresh()
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) = refresh()

    private fun refresh() {
        if (connection?.get() !== this || selected.isEmpty()) return
        if (!hasMediaAccess()) return disconnect()
        pending = try {
            val rankings = currentRanking
            val ranking = Ranking()
            val user = Process.myUserHandle()
            activeNotifications.orEmpty().asSequence().filter {
                it.packageName in selected && it.user == user && it.isClearable && !it.isOngoing &&
                    rankings.getRanking(it.key, ranking) && ranking.canShowBadge()
            }.mapTo(mutableSetOf()) { it.packageName }
        } catch (_: SecurityException) {
            return disconnect()
        }
    }
}

fun Context.hasMediaAccess() = try {
    getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, MediaAccess::class.java))
} catch (_: SecurityException) {
    false
}

data class Track(val controller: MediaController, val metadata: MediaMetadata?, val state: PlaybackState) {
    val playing get() = state.state == PlaybackState.STATE_PLAYING
    val duration get() = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L

    fun position(): Long {
        val updated = state.lastPositionUpdateTime
        val elapsed = if (playing && updated > 0) (SystemClock.elapsedRealtime() - updated).coerceAtLeast(0) else 0L
        return (state.position + elapsed * state.playbackSpeed.toDouble()).toLong().coerceIn(0, duration)
    }
}

private class Session(
    val controller: MediaController,
    private val changed: () -> Unit,
    private val destroyed: () -> Unit
) : MediaController.Callback() {
    var metadata: MediaMetadata? = null
    var state: PlaybackState? = null
    private var receivedMetadata = false
    private var receivedState = false

    suspend fun load() {
        val (initialMetadata, initialState) = try {
            withContext(Dispatchers.IO) { controller.metadata to controller.playbackState }
        } catch (_: SecurityException) {
            return destroyed()
        }
        // A callback may already have delivered a newer value during the binder calls.
        if (!receivedMetadata) metadata = initialMetadata
        if (!receivedState) state = initialState
        changed()
    }

    override fun onMetadataChanged(metadata: MediaMetadata?) {
        receivedMetadata = true
        this.metadata = metadata
        changed()
    }

    override fun onPlaybackStateChanged(state: PlaybackState?) {
        receivedState = true
        this.state = state
        changed()
    }

    override fun onSessionDestroyed() = destroyed()
    fun close() = controller.unregisterCallback(this)
}

@Composable
fun currentTrack(): Track? {
    val context = LocalContext.current.applicationContext
    val connection = MediaAccess.connection ?: return null
    var track by remember(context, connection) { mutableStateOf<Track?>(null) }
    LifecycleResumeEffect(context, connection) {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        val component = ComponentName(context, MediaAccess::class.java)
        val sessions = mutableMapOf<MediaSession.Token, Session>()
        val scope = MainScope()
        var disposed = false

        fun refresh() {
            if (disposed || connection !== MediaAccess.connection) return
            track = sessions.values.mapNotNull { session ->
                val state = session.state ?: return@mapNotNull null
                if (state.state == PlaybackState.STATE_PLAYING || state.state == PlaybackState.STATE_PAUSED)
                    Track(session.controller, session.metadata, state) else null
            }.maxWithOrNull(compareBy({ it.playing }, { it.state.lastPositionUpdateTime }))
        }

        fun replace(active: List<MediaController>) {
            if (disposed || connection !== MediaAccess.connection) return
            val controllers = active.associateBy { it.sessionToken }
            for (token in sessions.keys - controllers.keys) sessions.remove(token)?.close()
            for ((token, controller) in controllers) {
                if (token in sessions) continue
                val session = Session(controller, ::refresh) {
                    if (sessions[token]?.controller === controller) {
                        sessions.remove(token)?.close()
                        refresh()
                    }
                }
                sessions[token] = session
                controller.registerCallback(session)
                scope.launch { session.load() }
            }
            refresh()
        }

        var receivedSessions = false
        val listener = MediaSessionManager.OnActiveSessionsChangedListener {
            receivedSessions = true
            replace(it.orEmpty())
        }
        fun stop() {
            if (disposed) return
            disposed = true
            scope.cancel()
            sessions.values.forEach { it.close() }
            sessions.clear()
            track = null
            manager.removeOnActiveSessionsChangedListener(listener)
        }

        try {
            manager.addOnActiveSessionsChangedListener(listener, component)
            scope.launch {
                try {
                    val initial = withContext(Dispatchers.IO) { manager.getActiveSessions(component) }
                    if (!receivedSessions) replace(initial)
                } catch (_: SecurityException) {
                    stop()
                }
            }
        } catch (_: SecurityException) {
            stop()
        }
        onPauseOrDispose { stop() }
    }
    return track
}
