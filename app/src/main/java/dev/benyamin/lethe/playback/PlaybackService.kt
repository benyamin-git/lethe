package dev.benyamin.lethe.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.AndroidEntryPoint
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.logging.DebugLogStore
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.data.stats.PlaybackStatsObserver
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var debugLogStore: DebugLogStore

    @Inject
    lateinit var statsObserver: PlaybackStatsObserver

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var receiverRegistered = false

    @Volatile
    private var pauseOnBecomingNoisy = true

    private val noisyAudioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            val isNoisyAudio = action == AudioManager.ACTION_AUDIO_BECOMING_NOISY ||
                (BuildConfig.DEBUG && action == NOISY_AUDIO_TEST_ACTION)
            if (isNoisyAudio && pauseOnBecomingNoisy) {
                mediaSession?.player?.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .build()

        statsObserver.attach(player, serviceScope)
        mediaSession = MediaSession.Builder(this, player).build()

        ContextCompat.registerReceiver(
            this,
            noisyAudioReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY).apply {
                if (BuildConfig.DEBUG) {
                    addAction(NOISY_AUDIO_TEST_ACTION)
                }
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true

        serviceScope.launch {
            settingsRepository.playback
                .map { settings -> settings.pauseOnHeadphoneDisconnect }
                .distinctUntilChanged()
                .collect { enabled ->
                    pauseOnBecomingNoisy = enabled
                    NoisyAudioTestProbe.pauseEnabled = enabled
                }
        }

        debugLogStore.log("playback:service-created")
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaSession? = mediaSession

    override fun onDestroy() {
        statsObserver.detach()
        if (receiverRegistered) {
            runCatching { unregisterReceiver(noisyAudioReceiver) }
            receiverRegistered = false
        }
        serviceScope.cancel()

        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        debugLogStore.log("playback:service-destroyed")
        super.onDestroy()
    }
}

/**
 * Debug-only action used by instrumented tests: the real
 * [AudioManager.ACTION_AUDIO_BECOMING_NOISY] broadcast is protected and cannot
 * be sent by the app under test.
 */
const val NOISY_AUDIO_TEST_ACTION = "dev.benyamin.lethe.debug.AUDIO_BECOMING_NOISY"

internal object NoisyAudioTestProbe {
    @Volatile
    var pauseEnabled: Boolean? = null
}
