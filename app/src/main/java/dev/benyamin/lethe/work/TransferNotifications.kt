package dev.benyamin.lethe.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.WorkManager
import dev.benyamin.lethe.R
import dev.benyamin.lethe.util.FileSize
import java.util.UUID

/** Progress notification for one blob transfer, with a cancel action. */
class TransferNotifications(
    private val context: Context,
    workId: UUID,
    hash: String,
) {

    private val manager = context.getSystemService(NotificationManager::class.java)
    val notificationId = NOTIFICATION_BASE + (hash.hashCode() and 0x7fffffff) % 1000
    private val cancelIntent: PendingIntent =
        WorkManager.getInstance(context).createCancelPendingIntent(workId)

    init {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.transfer_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.transfer_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun foreground(direction: String, done: Long, total: Long): Notification =
        build(direction, done, total, indeterminate = total <= 0)

    fun update(direction: String, done: Long, total: Long) {
        manager.notify(notificationId, build(direction, done, total, indeterminate = false))
    }

    fun clear() {
        manager.cancel(notificationId)
    }

    private fun build(
        direction: String,
        done: Long,
        total: Long,
        indeterminate: Boolean,
    ): Notification {
        val title = if (direction == TransferWorker.DIRECTION_UPLOAD) {
            context.getString(R.string.transfer_upload_title)
        } else {
            context.getString(R.string.transfer_download_title)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sync)
            .setContentTitle(title)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress(done, total), indeterminate)
            .addAction(R.drawable.ic_close, context.getString(R.string.transfer_cancel), cancelIntent)
        if (total > 0) {
            builder.setContentText(
                context.getString(
                    R.string.transfer_progress,
                    FileSize.format(done),
                    FileSize.format(total),
                ),
            )
        }
        return builder.build()
    }

    private fun progress(done: Long, total: Long): Int =
        if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 100)

    private companion object {
        const val CHANNEL_ID = "transfers"
        const val NOTIFICATION_BASE = 5_000
    }
}
