package dev.benyamin.lethe.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.benyamin.lethe.MainActivity
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.download.DownloadItemStatus

/** Foreground progress notification for the download queue, with Cancel all. */
class DownloadNotifications(context: Context) {

    private val context = context.applicationContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    val notificationId = NOTIFICATION_ID
    private val cancelIntent: PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, DownloadCancelReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    private val openIntent: PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    init {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.download_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.download_notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun foreground(items: List<DownloadItemEntity>): Notification = build(items)

    fun update(items: List<DownloadItemEntity>) {
        manager.notify(notificationId, build(items))
    }

    fun clear() {
        manager.cancel(notificationId)
    }

    private fun build(items: List<DownloadItemEntity>): Notification {
        val active = items.filter { item -> item.status in ACTIVE_STATUSES }
        val queued = items.count { item -> item.status == DownloadItemStatus.Queued.wireName }
        val progress = if (active.isEmpty()) {
            0
        } else {
            active.sumOf { item -> item.progress.coerceIn(0, 100) } / active.size
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.download_notification_title))
            .setContentText(
                context.getString(
                    R.string.download_notification_progress,
                    active.count { item -> item.status != DownloadItemStatus.Queued.wireName },
                    queued,
                ),
            )
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress, active.isEmpty())
            .addAction(
                R.drawable.ic_close,
                context.getString(R.string.transfer_cancel),
                cancelIntent,
            )
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 6_002
        val ACTIVE_STATUSES = setOf(
            DownloadItemStatus.Downloading.wireName,
            DownloadItemStatus.Converting.wireName,
            DownloadItemStatus.Importing.wireName,
        )
    }
}
