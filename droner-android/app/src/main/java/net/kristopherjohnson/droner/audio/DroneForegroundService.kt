package net.kristopherjohnson.droner.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import net.kristopherjohnson.droner.DronerApplication
import net.kristopherjohnson.droner.MainActivity
import net.kristopherjohnson.droner.R
import net.kristopherjohnson.droner.model.MusicalPitch

/**
 * Foreground media playback service that keeps the cello drone running reliably
 * while the user switches apps or turns off the screen.
 */
class DroneForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DronerApplication
        when (intent?.action) {
            ACTION_STOP_PLAYBACK -> {
                app.droneEngine.stop()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_NOTIFICATION -> {
                val pitch = app.droneEngine.uiState.value.pitch
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildNotification(pitch))
                return START_STICKY
            }
            else -> {
                val pitch = app.droneEngine.uiState.value.pitch
                val notification = buildNotification(pitch)
                val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as DronerApplication
        app.droneEngine.saveStateSync()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val app = application as DronerApplication
        app.droneEngine.saveStateSync()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(pitch: MusicalPitch): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, DroneForegroundService::class.java).apply {
            action = ACTION_STOP_PLAYBACK
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_drone_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Cello drone · ${pitch.displayName} (${pitch.formattedFrequency})")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                getString(R.string.notification_action_stop),
                stopPendingIntent
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "droner_playback"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "net.kristopherjohnson.droner.action.START"
        private const val ACTION_STOP_PLAYBACK = "net.kristopherjohnson.droner.action.STOP_PLAYBACK"
        private const val ACTION_UPDATE_NOTIFICATION = "net.kristopherjohnson.droner.action.UPDATE_NOTIFICATION"

        fun start(context: Context) {
            val intent = Intent(context, DroneForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateNotification(context: Context, pitch: MusicalPitch) {
            val intent = Intent(context, DroneForegroundService::class.java).apply {
                action = ACTION_UPDATE_NOTIFICATION
            }
            try {
                context.startService(intent)
            } catch (_: IllegalStateException) {
                // Background start restriction if service already stopped
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DroneForegroundService::class.java)
            context.stopService(intent)
        }
    }
}
