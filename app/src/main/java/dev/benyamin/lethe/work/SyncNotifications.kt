package dev.benyamin.lethe.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.WorkManager
import dev.benyamin.lethe.MainActivity
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.SyncPhase
import dev.benyamin.lethe.data.sync.SyncProgress
import dev.benyamin.lethe.util.FileSize
import java.util.UUID

/** Foreground notification for a sync pass, with a cancel action. */
class SyncNotifications(private val context: Context, workId: UUID) {

    private val manager = context.getSystemService(NotificationManager::class.java)
    val notificationId = NOTIFICATION_ID
    private val cancelIntent: PendingIntent =
        WorkManager.getInstance(context).createCancelPendingIntent(workId)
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
            context.getString(R.string.sync_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.sync_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun foreground(progress: SyncProgress): Notification = build(progress)

    fun update(progress: SyncProgress) {
        manager.notify(notificationId, build(progress))
    }

    fun clear() {
        manager.cancel(notificationId)
    }

    private fun build(progress: SyncProgress): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sync)
            .setContentTitle(context.getString(R.string.sync_notification_title))
            .setContentText(context.getString(progress.phase.labelRes()))
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(R.drawable.ic_close, context.getString(R.string.transfer_cancel), cancelIntent)
        if (progress.bytesTotal > 0) {
            builder
                .setProgress(
                    100,
                    ((progress.bytesDone * 100) / progress.bytesTotal).toInt().coerceIn(0, 100),
                    false,
                )
                .setSubText(
                    context.getString(
                        R.string.transfer_progress,
                        FileSize.format(progress.bytesDone),
                        FileSize.format(progress.bytesTotal),
                    ),
                )
        } else {
            builder.setProgress(100, 0, true)
        }
        return builder.build()
    }

    private fun SyncPhase.labelRes(): Int = when (this) {
        SyncPhase.Idle, SyncPhase.Pulling -> R.string.sync_phase_pulling
        SyncPhase.Uploading -> R.string.sync_phase_uploading
        SyncPhase.Pushing -> R.string.sync_phase_pushing
        SyncPhase.Finished -> R.string.sync_phase_finishing
    }

    private companion object {
        const val CHANNEL_ID = "sync"
        const val NOTIFICATION_ID = 6_001
    }
}
