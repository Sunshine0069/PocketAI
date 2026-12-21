package com.example.pocketai.data.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.pocketai.MainActivity
import com.example.pocketai.R

internal class WakeNotifications(private val context: Context) {
    private val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))

    fun prepare() {
        manager.createNotificationChannels(listOf(
            NotificationChannel(STATUS, context.getString(R.string.wake_channel_service), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(INVITE, context.getString(R.string.wake_channel_invitation), NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    fun available(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled() &&
            listOf(STATUS, INVITE).all { (manager.getNotificationChannel(it)?.importance ?: 0) > 0 }

    fun ongoing(listening: Boolean, entry: PendingIntent? = null): Notification {
        val stop = PendingIntent.getService(context, 1,
            Intent(context, BackgroundWakeService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val title = when {
            entry != null -> R.string.wake_invite_title
            listening -> R.string.wake_service_listening
            else -> R.string.wake_service_waiting
        }
        val body = when {
            entry != null -> R.string.wake_invite_text
            listening -> R.string.wake_service_listening_info
            else -> R.string.wake_service_waiting_info
        }
        return Notification.Builder(context, STATUS)
            .setSmallIcon(R.drawable.ic_wake_mic)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(body))
            .setOngoing(true)
            .setDeleteIntent(stop)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(entry ?: PendingIntent.getActivity(context, 0, mainIntent(), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, context.getString(R.string.wake_background_stop), stop).build())
            .build()
    }

    fun invite(token: String, showOnLockScreen: Boolean = false): PendingIntent {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException()
        }
        val entry = PendingIntent.getActivity(context, 2, mainIntent().putExtra(EXTRA_INVITE, token),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT)
        manager.notify(INVITE_ID, Notification.Builder(context, INVITE)
            .setSmallIcon(R.drawable.ic_wake_mic)
            .setContentTitle(context.getString(R.string.wake_invite_title))
            .setContentText(context.getString(R.string.wake_invite_text))
            .setContentIntent(entry)
            .setVisibility(if (showOnLockScreen) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_SECRET)
            .apply {
                if (showOnLockScreen) {
                    setPublicVersion(Notification.Builder(context, INVITE)
                        .setSmallIcon(R.drawable.ic_wake_mic)
                        .setContentTitle(context.getString(R.string.wake_lock_invitation))
                        .setContentIntent(entry)
                        .build())
                }
            }
            .setTimeoutAfter(INVITATION_MS)
            .setAutoCancel(true)
            .build())
        return entry
    }

    fun dismiss() = manager.cancel(INVITE_ID)

    private fun mainIntent() = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    companion object {
        const val STATUS_ID = 14201
        const val STOP = "com.example.pocketai.STOP_BACKGROUND_WAKE"
        const val EXTRA_INVITE = "com.example.pocketai.WAKE_INVITATION"
        private const val INVITE_ID = 14202
        private const val STATUS = "wake_status"
        private const val INVITE = "wake_invitation"
    }
}
