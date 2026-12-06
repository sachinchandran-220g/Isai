package com.greenman.isai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.IBinder

/** Keeps music playing with the screen off and shows the media notification. */
class PlayerService : Service(), Player.Listener {

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 7
        const val ACT_TOGGLE = "com.greenman.isai.TOGGLE"
        const val ACT_NEXT = "com.greenman.isai.NEXT"
        const val ACT_PREV = "com.greenman.isai.PREV"
        const val ACT_CLOSE = "com.greenman.isai.CLOSE"

        @Volatile var running = false
            private set

        fun ensureRunning(context: Context) {
            if (running) return
            try {
                context.startForegroundService(Intent(context, PlayerService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private var isForeground = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // headphones unplugged / Bluetooth disconnected
            Player.pause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        Player.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Now playing", NotificationManager.IMPORTANCE_LOW))
        Player.addListener(this)
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_CLOSE) {
            Player.pause()
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
            isForeground = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (Player.current != null) goForeground()
        when (intent?.action) {
            ACT_TOGGLE -> Player.toggle()
            ACT_NEXT -> Player.next()
            ACT_PREV -> Player.previous()
        }
        if (Player.current == null) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        Player.removeListener(this)
        try {
            unregisterReceiver(noisyReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onPlayerChanged() {
        if (Player.current == null) return
        if (Player.isPlaying) {
            goForeground()
        } else {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build())
            if (isForeground) {
                // let the user swipe the notification away while paused
                stopForeground(Service.STOP_FOREGROUND_DETACH)
                isForeground = false
            }
        }
    }

    private fun goForeground() {
        try {
            startForeground(NOTIF_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            isForeground = true
        } catch (_: Exception) {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build())
        }
    }

    private fun action(act: String, req: Int): PendingIntent =
        PendingIntent.getService(
            this, req, Intent(this, PlayerService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun build(): Notification {
        val song = Player.current
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val playing = Player.isPlaying
        val b = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(song?.title ?: "Isai")
            .setContentText(song?.artist ?: "")
            .setContentIntent(open)
            .setDeleteIntent(action(ACT_CLOSE, 4))
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous), "Previous", action(ACT_PREV, 1)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                    if (playing) "Pause" else "Play", action(ACT_TOGGLE, 2)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next), "Next", action(ACT_NEXT, 3)
                ).build()
            )
        val art = Player.currentArt
        if (art != null) b.setLargeIcon(art)
        val style = Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2)
        Player.session?.let { style.setMediaSession(it.sessionToken) }
        b.setStyle(style)
        return b.build()
    }
}
