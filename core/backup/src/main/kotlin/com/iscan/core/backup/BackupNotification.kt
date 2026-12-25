package com.iscan.core.backup

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo

private const val CHANNEL = "backup"
private const val NOTIFICATION_ID = 1

/**
 * What Android asks for in exchange for more than ten minutes of work.
 *
 * The permission to show it is not requested: without it, the work goes on just the same.
 */
internal fun Context.backupForeground(isSaving: Boolean): ForegroundInfo {
    val channel =
        NotificationChannelCompat
            .Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.backup_channel))
            .build()
    NotificationManagerCompat.from(this).createNotificationChannel(channel)
    // Older versions of Android do not know the types.
    val type =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    return ForegroundInfo(NOTIFICATION_ID, notification(isSaving), type)
}

private fun Context.notification(isSaving: Boolean): Notification {
    val launcher = packageManager.getLaunchIntentForPackage(packageName)
    return NotificationCompat
        .Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.backup_notification)
        .setContentTitle(getString(if (isSaving) R.string.backup_saving else R.string.backup_checking))
        .setContentIntent(launcher?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) })
        .setOngoing(true)
        .build()
}
