package com.diriabas.puremusicplayer

import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * Watches Android media sessions so the player can resume after another
 * media app has finished. Requires the user to enable notification access.
 */
class ExternalMediaSessionListener : NotificationListenerService() {

    private lateinit var sessionManager: MediaSessionManager
    private val controllers = mutableMapOf<MediaController, MediaController.Callback>()

    private val sessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { sessions ->
            updateControllers(sessions.orEmpty())
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessionManager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
        try {
            sessionManager.addOnActiveSessionsChangedListener(
                sessionsChanged,
                ComponentName(this, ExternalMediaSessionListener::class.java)
            )
            updateControllers(
                sessionManager.getActiveSessions(
                    ComponentName(this, ExternalMediaSessionListener::class.java)
                )
            )
        } catch (error: SecurityException) {
            Log.e(TAG, "Notification access is not available for media sessions", error)
        }
    }

    private fun updateControllers(sessions: List<MediaController>) {
        val current = sessions.toSet()
        controllers.keys.filter { it !in current }.forEach { controller ->
            controllers.remove(controller)?.let(controller::unregisterCallback)
        }
        sessions.forEach { controller ->
            if (controller.packageName != packageName && controller !in controllers) {
                val callback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) {
                        evaluateExternalPlayback()
                    }

                    override fun onSessionDestroyed() {
                        evaluateExternalPlayback()
                    }
                }
                controllers[controller] = callback
                try {
                    controller.registerCallback(callback)
                } catch (error: Exception) {
                    controllers.remove(controller)
                    Log.w(TAG, "Could not observe media session", error)
                }
            }
        }
        evaluateExternalPlayback()
    }

    private fun evaluateExternalPlayback() {
        val externalIsPlaying = controllers.keys.any { controller ->
            controller.packageName != packageName &&
                controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
        }
        val action = if (externalIsPlaying) {
            PlaybackService.ACTION_EXTERNAL_MEDIA_STARTED
        } else {
            PlaybackService.ACTION_EXTERNAL_MEDIA_STOPPED
        }
        startService(android.content.Intent(this, PlaybackService::class.java).setAction(action))
    }

    override fun onListenerDisconnected() {
        if (::sessionManager.isInitialized) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsChanged)
            } catch (_: Exception) {
            }
        }
        controllers.forEach { (controller, callback) ->
            try {
                controller.unregisterCallback(callback)
            } catch (_: Exception) {
            }
        }
        controllers.clear()
        super.onListenerDisconnected()
    }

    companion object {
        private const val TAG = "ExternalMediaSessions"
    }
}
