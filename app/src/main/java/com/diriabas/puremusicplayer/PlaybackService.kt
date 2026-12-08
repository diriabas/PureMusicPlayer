package com.diriabas.puremusicplayer

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val ACTION_UPDATE_EQUALIZER =
            "com.diriabas.puremusicplayer.UPDATE_EQUALIZER"
        const val EXTRA_EQ_ENABLED = "eq_enabled"
        const val EXTRA_EQ_LEVELS = "eq_levels"
        const val EXTRA_BASS_STRENGTH = "bass_strength"
        const val EXTRA_VIRTUALIZER_STRENGTH = "virtualizer_strength"
        const val ACTION_START_SLEEP_TIMER = "com.diriabas.puremusicplayer.START_SLEEP_TIMER"
        const val ACTION_CANCEL_SLEEP_TIMER = "com.diriabas.puremusicplayer.CANCEL_SLEEP_TIMER"
        const val EXTRA_SLEEP_TIMER_MINUTES = "sleep_timer_minutes"
    }

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var noisyReceiverRegistered = false

    // Explicitly pause playback whenever Android reports that the audio route
    // is about to become noisy (wired headset unplugged / Bluetooth route lost).
    // Playback remains paused and will not resume through the phone speaker.
    private val audioBecomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                exoPlayer?.pause()
            }
        }
    }

    private val softwareEqualizer = SoftwareEqualizerAudioProcessor()
    private val sleepTimerHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var sleepTimerRunnable: Runnable? = null
    private var sleepTimerOriginalVolume = 1f

    // Persist playback independently of the Activity: Android may keep this
    // service alive after the app screen is dismissed, or kill the process later.
    private val playbackStateHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val playbackStateSaver = object : Runnable {
        override fun run() {
            savePlaybackState()
            playbackStateHandler.postDelayed(this, 1_000L)
        }
    }

    private fun savePlaybackState() {
        val player = exoPlayer ?: return
        val queueIds = (0 until player.mediaItemCount).mapNotNull { index ->
            player.getMediaItemAt(index).mediaId.toLongOrNull()
        }
        val currentIndex = player.currentMediaItemIndex
        if (queueIds.isEmpty() || currentIndex !in queueIds.indices) return

        val currentTrackId = queueIds[currentIndex]
        getSharedPreferences("pure_music_player", MODE_PRIVATE).edit()
            .putString("last_queue_ids", queueIds.joinToString(","))
            .putInt("last_queue_index", currentIndex)
            .putLong("last_track_id", currentTrackId)
            .putLong("last_position_ms", player.currentPosition.coerceAtLeast(0L))
            .putBoolean("was_playing", player.isPlaying)
            .apply()
    }

    override fun onCreate() {
        super.onCreate()

        val preferences = getSharedPreferences("pure_music_player", MODE_PRIVATE)
        val initialLevels = preferences.getString("eq_levels", null)
            ?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 10 }
            ?.toIntArray() ?: IntArray(10)
        softwareEqualizer.updateSettings(
            preferences.getBoolean("eq_enabled", true),
            initialLevels,
            preferences.getInt("eq_bass", 0),
            preferences.getInt("eq_virtualizer", 0)
        )

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink? {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setAudioProcessors(arrayOf(softwareEqualizer))
                    .build()
            }
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        // Let Media3 manage audio focus: pause for calls/other interruptions and
        // resume automatically when focus is granted again if playback was active.
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .build()
        // Pause playback when wired or Bluetooth headphones are disconnected,
        // instead of unexpectedly routing music to the device speaker.
        player.setHandleAudioBecomingNoisy(true)
        exoPlayer = player

        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                audioBecomingNoisyReceiver,
                noisyFilter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(audioBecomingNoisyReceiver, noisyFilter)
        }
        noisyReceiverRegistered = true

        val activityIntent = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val defaultProvider =
            DefaultMediaNotificationProvider(this)

        setMediaNotificationProvider(
            object : MediaNotification.Provider {

                override fun createNotification(
                    mediaSession: MediaSession,
                    mediaButtonPreferences: ImmutableList<CommandButton>,
                    actionFactory: MediaNotification.ActionFactory,
                    onNotificationChangedCallback:
                        MediaNotification.Provider.Callback
                ): MediaNotification {

                    val original = defaultProvider.createNotification(
                        mediaSession,
                        mediaButtonPreferences,
                        actionFactory,
                        onNotificationChangedCallback
                    )

                    val notificationBuilder = Notification.Builder.recoverBuilder(
                        this@PlaybackService,
                        original.notification
                    )

                    // Keep the Media3 media style and playback actions.
                    notificationBuilder.setVisibility(Notification.VISIBILITY_PUBLIC)
                    notificationBuilder.setCategory(Notification.CATEGORY_TRANSPORT)
                    notificationBuilder.setOngoing(true)

                    // Explicit nullable type selects the Bitmap overload and removes album artwork.
                    notificationBuilder.setLargeIcon(null as android.graphics.Bitmap?)

                    // Monochrome notification glyph; resource lives in res/drawable-nodpi.
                    notificationBuilder.setSmallIcon(R.drawable.ic_notification_note)

                    val modifiedNotification = notificationBuilder.build()

                    return MediaNotification(
                        original.notificationId,
                        modifiedNotification
                    )
                }

                override fun handleCustomCommand(
                    session: MediaSession,
                    action: String,
                    extras: Bundle
                ): Boolean {
                    return defaultProvider.handleCustomCommand(
                        session,
                        action,
                        extras
                    )
                }
            }
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()

        savePlaybackState()
        playbackStateHandler.post(playbackStateSaver)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {
            ACTION_START_SLEEP_TIMER -> {
                val minutes = intent.getIntExtra(EXTRA_SLEEP_TIMER_MINUTES, 0)
                startSleepTimer(minutes)
            }
            ACTION_CANCEL_SLEEP_TIMER -> cancelSleepTimer()
            ACTION_UPDATE_EQUALIZER -> {
            val enabled = intent.getBooleanExtra(EXTRA_EQ_ENABLED, true)
            val levels = intent.getIntArrayExtra(EXTRA_EQ_LEVELS)
                ?: IntArray(10)
            val bass = intent.getIntExtra(EXTRA_BASS_STRENGTH, 0)
            val virtual = intent.getIntExtra(EXTRA_VIRTUALIZER_STRENGTH, 0)

            applyAudioSettings(enabled, levels, bass, virtual)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }


    private fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        val player = exoPlayer ?: return
        sleepTimerOriginalVolume = player.volume
        val totalMs = minutes * 60_000L
        val fadeMs = 30_000L.coerceAtMost(totalMs)
        val stopAt = android.os.SystemClock.elapsedRealtime() + totalMs
        val tick = object : Runnable {
            override fun run() {
                val remaining = (stopAt - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                if (remaining <= 0L) {
                    player.pause()
                    player.volume = sleepTimerOriginalVolume
                    sleepTimerRunnable = null
                    return
                }
                if (remaining <= fadeMs) {
                    player.volume = sleepTimerOriginalVolume * (remaining.toFloat() / fadeMs.toFloat())
                }
                sleepTimerHandler.postDelayed(this, 1_000L)
            }
        }
        sleepTimerRunnable = tick
        sleepTimerHandler.post(tick)
    }

    private fun cancelSleepTimer() {
        sleepTimerRunnable?.let { sleepTimerHandler.removeCallbacks(it) }
        sleepTimerRunnable = null
        exoPlayer?.volume = sleepTimerOriginalVolume
    }

    private fun applyAudioSettings(
        enabled: Boolean,
        levels: IntArray,
        bass: Int,
        virtual: Int
    ) {
        softwareEqualizer.updateSettings(enabled, levels, bass, virtual)
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePlaybackState()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        savePlaybackState()
        playbackStateHandler.removeCallbacksAndMessages(null)
        cancelSleepTimer()
        sleepTimerHandler.removeCallbacksAndMessages(null)
        if (noisyReceiverRegistered) {
            unregisterReceiver(audioBecomingNoisyReceiver)
            noisyReceiverRegistered = false
        }
        mediaSession?.release()
        mediaSession = null

        exoPlayer?.release()
        exoPlayer = null

        super.onDestroy()
    }
}
