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
import androidx.media3.common.PlaybackException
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode(val wireValue: String) {
    Off("off"),
    All("all"),
    One("one");

    fun next(): RepeatMode = when (this) {
        Off -> All
        All -> One
        One -> Off
    }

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

data class UnavailableTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val canDownload: Boolean = false,
)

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

internal fun shouldReprepareForNotification(
    connected: Boolean,
    playbackState: Int,
    mediaItemCount: Int,
    hasCurrentItem: Boolean,
    hasError: Boolean,
): Boolean = connected &&
    playbackState == Player.STATE_IDLE &&
    mediaItemCount > 0 &&
    hasCurrentItem &&
    !hasError

/**
 * The `moveMediaItem` steps that turn [current] into [target], or null when
 * the two lists are not the same queue.
 */
internal fun reorderSteps(current: List<String>, target: List<String>): List<Pair<Int, Int>>? {
    if (current.size != target.size || current.toSet() != target.toSet()) {
        return null
    }
    val order = current.toMutableList()
    val steps = mutableListOf<Pair<Int, Int>>()
    target.forEachIndexed { targetIndex, id ->
        val currentIndex = order.indexOf(id)
        if (currentIndex != targetIndex) {
            steps += currentIndex to targetIndex
            order.removeAt(currentIndex)
            order.add(targetIndex, id)
        }
    }
    return steps
}

internal fun needsPrepareBeforePlay(playbackState: Int): Boolean =
    playbackState == Player.STATE_IDLE

@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext context: Context,
    private val trackDao: TrackDao,
    private val queueRepository: QueueRepository,
    private val playerStateRepository: PlayerStateRepository,
    private val errorHandler: PlaybackErrorHandler,
    private val storage: LibraryStorage,
    private val clock: Clock,
    private val sessionToken: SessionToken,
) {

    private val application: Application? = context.applicationContext as? Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateFlow = MutableStateFlow(PlayerUiState())
    private val unavailableFlow = MutableStateFlow<UnavailableTrack?>(null)

    val unavailable: StateFlow<UnavailableTrack?> = unavailableFlow.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null
    private var pendingPlay: PendingPlay? = null
    private var restoreComplete = false
    private var playRequestInFlight = false
    private var lastPersistedAt = 0L
    private var suppressPersistence = false
    private var permissionRequested = false
    private var currentActivity: WeakReference<Activity>? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateState(player)
            persist(player, force = !player.isPlaying)
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerError()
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
                    scope.launch { maybeReprepareNotification() }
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
        scope.launch {
            errorHandler.events.collect { event ->
                when (event) {
                    is PlaybackEvent.Unavailable -> {
                        val track = trackDao.getById(event.trackId)?.toTrack()
                        unavailableFlow.value = UnavailableTrack(
                            trackId = event.trackId,
                            title = track?.title.orEmpty(),
                            artist = track?.artist.orEmpty(),
                            canDownload = track?.canExclude == true
                        )
                    }
                }
            }
        }
        connect()
    }

    fun state(): StateFlow<PlayerUiState> = stateFlow

    fun dismissUnavailable() {
        unavailableFlow.value = null
    }

    fun playTracks(
        trackIds: List<String>,
        startIndex: Int,
        shuffle: Boolean = stateFlow.value.shuffle,
    ) {
        if (trackIds.isEmpty()) {
            return
        }
        unavailableFlow.value = null

        scope.launch {
            playRequestInFlight = true
            try {
                val tracksById = trackDao.getByIds(trackIds.distinct()).associateBy { it.id }
                val tracks = trackIds.mapNotNull { id -> tracksById[id]?.toTrack() }
                if (tracks.isEmpty()) {
                    return@launch
                }

                val originalEntries = queueRepository.replace(tracks.map { track -> track.id })
                stateFlow.value = stateFlow.value.copy(shuffle = shuffle)
                val entries = if (shuffle) queueRepository.shuffle() else originalEntries

                val requestedStart = trackIds.getOrNull(startIndex) ?: trackIds.first()
                val resolvedStart = tracks
                    .indexOfFirst { track -> track.id == requestedStart }
                    .takeIf { it >= 0 }
                    ?: 0
                val startItemId = originalEntries.getOrNull(resolvedStart)?.item?.id
                val orderedStart = startItemId
                    ?.let { id -> entries.indexOfFirst { entry -> entry.item.id == id } }
                    ?.takeIf { it >= 0 }
                    ?: 0
                val mediaItems = entries.map { entry -> mediaItem(entry) }

                val connected = controller
                if (connected == null || !restoreComplete) {
                    pendingPlay = PendingPlay(
                        items = mediaItems,
                        startIndex = orderedStart,
                        shuffle = shuffle,
                        repeat = stateFlow.value.repeat,
                    )
                    return@launch
                }

                connected.setMediaItems(mediaItems, orderedStart, 0L)
                connected.repeatMode = stateFlow.value.repeat.toMedia3()
                connected.prepare()
                requestNotificationPermissionIfNeeded()
                connected.play()
            } finally {
                playRequestInFlight = false
            }
        }
    }

    /**
     * Media3 leaves the playlist and position intact when the player is idle,
     * so preparing again re-posts a dismissed notification without audio.
     */
    private fun maybeReprepareNotification() {
        val connected = controller ?: return
        val shouldPrepare = shouldReprepareForNotification(
            connected = true,
            playbackState = connected.playbackState,
            mediaItemCount = connected.mediaItemCount,
            hasCurrentItem = connected.currentMediaItem != null,
            hasError = connected.playerError != null,
        )
        if (shouldPrepare) {
            connected.prepare()
        }
    }

    fun togglePlayPause() {
        scope.launch {
            val connected = controller ?: return@launch
            if (connected.isPlaying) {
                connected.pause()
            } else {
                requestNotificationPermissionIfNeeded()
                if (needsPrepareBeforePlay(connected.playbackState)) {
                    connected.prepare()
                }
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
            val index = activeEntries()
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
            val entries = activeEntries()
            val index = entries.indexOfFirst { entry -> entry.item.id == itemId }
            if (index < 0) {
                return@launch
            }

            val connected = controller
            val snapshot = snapshot(connected)
            val removedEntry = entries[index]
            val removingCurrent = snapshot.queueItemId == itemId ||
                snapshot.queueItemId == removedEntry.track.id

            queueRepository.removeItem(itemId)
            if (connected == null) {
                return@launch
            }

            if (stateFlow.value.shuffle) {
                val remaining = activeEntries()
                val nextCurrentId = if (!removingCurrent) {
                    snapshot.queueItemId
                } else {
                    remaining.getOrNull(index)?.item?.id
                        ?: remaining.getOrNull(index - 1)?.item?.id
                }
                rebuild(
                    connected = connected,
                    entries = remaining,
                    currentItemId = nextCurrentId,
                    positionMs = if (removingCurrent) 0L else snapshot.positionMs,
                    playing = snapshot.playing,
                )
            } else if (index < connected.mediaItemCount) {
                connected.removeMediaItem(index)
                updateState(connected)
            }
        }
    }

    /** Reorders the queue; the change applies to playback immediately. */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        scope.launch {
            val connected = controller
            val moved = queueRepository.moveItem(
                fromIndex = fromIndex,
                toIndex = toIndex,
                shuffle = stateFlow.value.shuffle,
            )
            if (!moved || connected == null) {
                return@launch
            }
            if (
                fromIndex in 0 until connected.mediaItemCount &&
                toIndex in 0 until connected.mediaItemCount
            ) {
                // Moving the existing media item keeps the current track and
                // its position untouched, unlike rebuilding the item list.
                connected.moveMediaItem(fromIndex, toIndex)
                updateState(connected)
            }
        }
    }

    /** Stops playback and empties the queue, hiding the mini player. */
    fun clearQueue() {
        unavailableFlow.value = null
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
        if (stateFlow.value.shuffle == enabled) {
            return
        }
        stateFlow.value = stateFlow.value.copy(shuffle = enabled)
        scope.launch {
            val connected = controller
            val snapshot = snapshot(connected)
            val entries = if (enabled) {
                queueRepository.shuffle()
            } else {
                queueRepository.restoreOriginalOrder()
            }
            if (connected == null) {
                stateFlow.value.currentTrackId?.let { trackId ->
                    playerStateRepository.save(
                        currentItemId = trackId,
                        positionMs = stateFlow.value.positionMs,
                        shuffle = enabled,
                        repeat = stateFlow.value.repeat,
                    )
                }
                return@launch
            }

            if (!reorder(connected, entries)) {
                rebuild(
                    connected = connected,
                    entries = entries,
                    currentItemId = snapshot.queueItemId,
                    positionMs = snapshot.positionMs,
                    playing = snapshot.playing,
                )
            }
            persist(connected, force = true)
        }
    }

    fun cycleRepeat(): RepeatMode {
        val next = stateFlow.value.repeat.next()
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
            playPending(connected, pending)
        } else if (!playRequestInFlight) {
            restore(connected)
            val raced = pendingPlay
            pendingPlay = null
            if (raced != null) {
                playPending(connected, raced)
            }
        }
        restoreComplete = true
        updateState(connected)
    }

    private fun playPending(connected: MediaController, pending: PendingPlay) {
        stateFlow.value = stateFlow.value.copy(
            shuffle = pending.shuffle,
            repeat = pending.repeat,
        )
        connected.setMediaItems(pending.items, pending.startIndex, 0L)
        connected.repeatMode = pending.repeat.toMedia3()
        connected.prepare()
        requestNotificationPermissionIfNeeded()
        connected.play()
    }

    private suspend fun restore(connected: MediaController) {
        val saved = playerStateRepository.restore()
        val entries = if (saved?.shuffle == true) {
            queueRepository.playbackEntries()
        } else {
            queueRepository.entries()
        }
        if (entries.isEmpty()) {
            return
        }

        val startIndex = saved?.currentItemId
            ?.let { id ->
                entries.indexOfFirst { entry -> entry.item.id == id }
                    .takeIf { it >= 0 }
                    ?: entries.indexOfFirst { entry -> entry.track.id == id }
            }
            ?.takeIf { it >= 0 }
            ?: 0
        val shuffle = saved?.shuffle ?: false
        val repeat = saved?.repeat ?: RepeatMode.Off
        stateFlow.value = stateFlow.value.copy(shuffle = shuffle, repeat = repeat)

        suppressPersistence = true
        try {
            connected.setMediaItems(
                entries.map { entry -> mediaItem(entry) },
                startIndex,
                saved?.positionMs ?: 0L,
            )
            connected.repeatMode = repeat.toMedia3()
            connected.shuffleModeEnabled = false
            connected.prepare()
            connected.pause()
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
            shuffle = stateFlow.value.shuffle,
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

        val current = player.currentMediaItem
        val itemId = current?.mediaMetadata?.extras
            ?.getString(MediaItemMapper.EXTRA_QUEUE_ITEM_ID)
            ?: current?.mediaId
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val shuffle = stateFlow.value.shuffle
        val repeat = RepeatMode.fromMedia3(player.repeatMode)
        scope.launch {
            playerStateRepository.save(itemId, positionMs, shuffle, repeat)
        }
    }

    private suspend fun activeEntries(): List<QueueEntry> =
        if (stateFlow.value.shuffle) {
            queueRepository.playbackEntries()
        } else {
            queueRepository.entries()
        }

    private fun mediaItem(entry: QueueEntry): MediaItem =
        MediaItemMapper.toMediaItem(entry.track, storage.artworkDir, entry.item.id)

    private fun snapshot(connected: MediaController?): PlaybackSnapshot {
        val current = connected?.currentMediaItem
        return PlaybackSnapshot(
            queueItemId = current?.mediaMetadata?.extras
                ?.getString(MediaItemMapper.EXTRA_QUEUE_ITEM_ID)
                ?: current?.mediaId,
            positionMs = connected?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            playing = connected?.isPlaying == true,
        )
    }

    /**
     * Reorders the live player to [entries] with `moveMediaItem`, which keeps
     * the current track and position playing. Returns false when the player
     * holds a different queue, so the caller can rebuild it instead.
     */
    private fun reorder(connected: MediaController, entries: List<QueueEntry>): Boolean {
        val current = (0 until connected.mediaItemCount).map { index ->
            connected.getMediaItemAt(index).mediaMetadata.extras
                ?.getString(MediaItemMapper.EXTRA_QUEUE_ITEM_ID)
                ?: return false
        }
        val steps = reorderSteps(current, entries.map { entry -> entry.item.id })
            ?: return false
        steps.forEach { (from, to) -> connected.moveMediaItem(from, to) }
        return true
    }

    /**
     * Rebuilds the player's media items from [entries], keeping the current
     * queue item and playback position. Used when the physical order cannot
     * be reached with `moveMediaItem`.
     */
    private fun rebuild(
        connected: MediaController,
        entries: List<QueueEntry>,
        currentItemId: String?,
        positionMs: Long,
        playing: Boolean,
    ) {
        if (entries.isEmpty()) {
            connected.stop()
            connected.clearMediaItems()
            updateState(connected)
            return
        }

        val startIndex = currentItemId
            ?.let { id ->
                entries.indexOfFirst { entry -> entry.item.id == id }
                    .takeIf { it >= 0 }
                    ?: entries.indexOfFirst { entry -> entry.track.id == id }
            }
            ?.takeIf { it >= 0 }
            ?: 0

        suppressPersistence = true
        try {
            connected.setMediaItems(
                entries.map { entry -> mediaItem(entry) },
                startIndex,
                positionMs,
            )
            connected.repeatMode = stateFlow.value.repeat.toMedia3()
            connected.shuffleModeEnabled = false
            connected.prepare()
            if (playing) {
                connected.play()
            } else {
                connected.pause()
            }
        } finally {
            suppressPersistence = false
        }
        updateState(connected)
    }

    private fun handlePlayerError() {
        val connected = controller ?: return
        val trackId = connected.currentMediaItem?.mediaId ?: return
        val currentIndex = connected.currentMediaItemIndex
        val itemCount = connected.mediaItemCount
        val wasPlaying = connected.playWhenReady

        scope.launch {
            if (controller !== connected) {
                return@launch
            }
            val failure = runCatching {
                trackDao.getById(trackId)
                    ?.toTrack()
                    ?.let { track -> errorHandler.classifyFailure(track) }
            }.getOrNull() ?: PlaybackFailure.Corrupt(trackId)
            when (val recovery = errorHandler.handle(failure, currentIndex, itemCount)) {
                is PlaybackRecovery.SkipTo -> {
                    connected.seekToDefaultPosition(recovery.index)
                    connected.prepare()
                    if (wasPlaying) {
                        connected.play()
                    }
                }
                PlaybackRecovery.Stop -> connected.pause()
            }
            updateState(connected)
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
        val shuffle: Boolean,
        val repeat: RepeatMode,
    )

    private data class PlaybackSnapshot(
        val queueItemId: String?,
        val positionMs: Long,
        val playing: Boolean,
    )

    private companion object {
        const val POSITION_PERSIST_INTERVAL_MS = 2_000L
        const val NOTIFICATION_PERMISSION_REQUEST = 1_001
    }
}
