package dev.benyamin.lethe.playback

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode(val wireValue: String) {
    Off("off"),
    All("all"),
    One("one");

    fun toMedia3(): Int = when (this) {
        Off -> Player.REPEAT_MODE_OFF
        All -> Player.REPEAT_MODE_ALL
        One -> Player.REPEAT_MODE_ONE
    }

    companion object {

        fun fromMedia3(mode: Int): RepeatMode = when (mode) {
            Player.REPEAT_MODE_ALL -> All
            Player.REPEAT_MODE_ONE -> One
            else -> Off
        }

        fun fromWire(value: String?): RepeatMode =
            entries.firstOrNull { it.wireValue == value } ?: Off
    }
}

data class PlayerUiState(
    val currentTrackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkHash: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
)

@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext context: Context,
    private val trackDao: TrackDao,
    private val queueRepository: QueueRepository,
    private val playerStateRepository: PlayerStateRepository,
    private val storage: LibraryStorage,
    private val clock: Clock,
    private val sessionToken: SessionToken,
) {

    private val application: Application? = context.applicationContext as? Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateFlow = kotlinx.coroutines.flow.MutableStateFlow(PlayerUiState())

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null
    private var pendingPlay: PendingPlay? = null
    private var lastPersistedAt = 0L
    private var suppressPersistence = false
    private var permissionRequested = false
    private var currentActivity: WeakReference<Activity>? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateState(player)
            persist(player, force = !player.isPlaying)
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (this@PlaybackController.controller === controller) {
                this@PlaybackController.controller = null
            }
        }
    }

    init {
        application?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    currentActivity = WeakReference(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (currentActivity?.get() === activity) {
                        currentActivity = null
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (currentActivity?.get() === activity) {
                        currentActivity = null
                    }
                }
            },
        )
        connect()
    }

    fun state(): kotlinx.coroutines.flow.StateFlow<PlayerUiState> = stateFlow

    fun playTracks(trackIds: List<String>, startIndex: Int) {
        if (trackIds.isEmpty()) {
            return
        }

        scope.launch {
            val tracksById = trackDao.getByIds(trackIds.distinct()).associateBy { it.id }
            val tracks = trackIds.mapNotNull { id -> tracksById[id]?.toTrack() }
            if (tracks.isEmpty()) {
                return@launch
            }

            val requestedStart = trackIds.getOrNull(startIndex) ?: trackIds.first()
            val resolvedStart = tracks
                .indexOfFirst { track -> track.id == requestedStart }
                .takeIf { it >= 0 }
                ?: 0

            queueRepository.replace(tracks.map { track -> track.id })
            val mediaItems = tracks.map { track ->
                MediaItemMapper.toMediaItem(track, storage.artworkDir)
            }

            val connected = controller
            if (connected == null) {
                pendingPlay = PendingPlay(mediaItems, resolvedStart)
                return@launch
            }

            connected.setMediaItems(mediaItems, resolvedStart, 0L)
            connected.prepare()
            requestNotificationPermissionIfNeeded()
            connected.play()
        }
    }

    fun togglePlayPause() {
        scope.launch {
            val connected = controller ?: return@launch
            if (connected.isPlaying) {
                connected.pause()
            } else {
                requestNotificationPermissionIfNeeded()
                connected.play()
            }
        }
    }

    fun next() {
        scope.launch {
            controller?.seekToNext()
        }
    }

    fun previous() {
        scope.launch {
            controller?.seekToPrevious()
        }
    }

    fun seekTo(positionMs: Long) {
        scope.launch {
            val connected = controller ?: return@launch
            connected.seekTo(positionMs.coerceAtLeast(0L))
            updateState(connected)
        }
    }

    fun playQueueItem(itemId: String) {
        scope.launch {
            val index = queueRepository.entries()
                .indexOfFirst { entry -> entry.item.id == itemId }
            if (index < 0) {
                return@launch
            }
            val connected = controller ?: return@launch
            if (index >= connected.mediaItemCount) {
                return@launch
            }
            connected.seekToDefaultPosition(index)
            connected.prepare()
            connected.play()
        }
    }

    /** Removes one entry from the queue and keeps the player in sync. */
    fun removeQueueItem(itemId: String) {
        scope.launch {
            val index = queueRepository.entries()
                .indexOfFirst { entry -> entry.item.id == itemId }
            if (index < 0) {
                return@launch
            }

            queueRepository.removeItem(itemId)
            val connected = controller ?: return@launch
            if (index < connected.mediaItemCount) {
                connected.removeMediaItem(index)
                updateState(connected)
            }
        }
    }

    /** Reorders the queue; the change applies to playback immediately. */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        scope.launch {
            queueRepository.moveItem(fromIndex, toIndex)
            val connected = controller ?: return@launch
            if (
                fromIndex in 0 until connected.mediaItemCount &&
                toIndex in 0 until connected.mediaItemCount
            ) {
                connected.moveMediaItem(fromIndex, toIndex)
                updateState(connected)
            }
        }
    }

    /** Stops playback and empties the queue, hiding the mini player. */
    fun clearQueue() {
        scope.launch {
            queueRepository.clear()
            val connected = controller
            if (connected != null) {
                connected.stop()
                connected.clearMediaItems()
                updateState(connected)
            }
            stateFlow.value = stateFlow.value.copy(
                currentTrackId = null,
                title = "",
                artist = "",
                artworkHash = null,
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
            )
        }
    }

    fun setShuffle(enabled: Boolean) {
        stateFlow.value = stateFlow.value.copy(shuffle = enabled)
        scope.launch {
            controller?.shuffleModeEnabled = enabled
        }
    }

    fun cycleRepeat(): RepeatMode {
        val next = when (stateFlow.value.repeat) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
        stateFlow.value = stateFlow.value.copy(repeat = next)
        scope.launch {
            controller?.repeatMode = next.toMedia3()
        }
        return next
    }

    fun release() {
        tickerJob?.cancel()
        val future = controllerFuture
        controllerFuture = null
        controller = null
        if (future != null) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                MediaController.releaseFuture(future)
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    MediaController.releaseFuture(future)
                }
            }
        }
        scope.cancel()
    }

    private fun connect() {
        val app = application ?: return
        val future = MediaController.Builder(app, sessionToken)
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                    ?: return@addListener
                controller = connected
                connected.addListener(playerListener)
                scope.launch { onConnected(connected) }
                startTicker()
            },
            ContextCompat.getMainExecutor(app),
        )
    }

    private suspend fun onConnected(connected: MediaController) {
        val pending = pendingPlay
        pendingPlay = null
        if (pending != null) {
            connected.setMediaItems(pending.items, pending.startIndex, 0L)
            connected.prepare()
            requestNotificationPermissionIfNeeded()
            connected.play()
        } else {
            restore(connected)
        }
        updateState(connected)
    }

    private suspend fun restore(connected: MediaController) {
        val entries = queueRepository.entries()
        if (entries.isEmpty()) {
            return
        }

        val saved = playerStateRepository.restore()
        val startIndex = saved?.currentItemId
            ?.let { id -> entries.indexOfFirst { it.track.id == id } }
            ?.takeIf { it >= 0 }
            ?: 0

        suppressPersistence = true
        try {
            connected.setMediaItems(
                entries.map { entry ->
                    MediaItemMapper.toMediaItem(entry.track, storage.artworkDir)
                },
                startIndex,
                saved?.positionMs ?: 0L,
            )
            connected.repeatMode = (saved?.repeat ?: RepeatMode.Off).toMedia3()
            connected.shuffleModeEnabled = saved?.shuffle ?: false
            connected.prepare()
        } finally {
            suppressPersistence = false
        }
    }

    private fun startTicker() {
        if (tickerJob != null) {
            return
        }
        tickerJob = scope.launch {
            while (isActive) {
                controller?.let { connected ->
                    if (connected.isPlaying) {
                        updateState(connected)
                        persist(connected, force = false)
                    }
                }
                delay(500)
            }
        }
    }

    private fun updateState(player: Player) {
        val mediaItem = player.currentMediaItem
        val metadata = mediaItem?.mediaMetadata
        val duration = player.duration
            .takeIf { it != C.TIME_UNSET && it > 0 }
            ?: metadata?.durationMs?.takeIf { it > 0 }
            ?: 0L

        stateFlow.value = PlayerUiState(
            currentTrackId = mediaItem?.mediaId,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            artworkHash = metadata?.extras?.getString(MediaItemMapper.EXTRA_ARTWORK_HASH),
            isPlaying = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            shuffle = player.shuffleModeEnabled,
            repeat = RepeatMode.fromMedia3(player.repeatMode),
        )
    }

    private fun persist(player: Player, force: Boolean) {
        if (suppressPersistence) {
            return
        }

        val now = clock.now()
        if (!force && now - lastPersistedAt < POSITION_PERSIST_INTERVAL_MS) {
            return
        }
        lastPersistedAt = now

        val itemId = player.currentMediaItem?.mediaId
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val shuffle = player.shuffleModeEnabled
        val repeat = RepeatMode.fromMedia3(player.repeatMode)
        scope.launch {
            playerStateRepository.save(itemId, positionMs, shuffle, repeat)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || permissionRequested) {
            return
        }
        val activity = currentActivity?.get() ?: return
        if (
            ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        permissionRequested = true
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            NOTIFICATION_PERMISSION_REQUEST,
        )
    }

    private data class PendingPlay(
        val items: List<MediaItem>,
        val startIndex: Int,
    )

    private companion object {
        const val POSITION_PERSIST_INTERVAL_MS = 2_000L
        const val NOTIFICATION_PERMISSION_REQUEST = 1_001
    }
}
