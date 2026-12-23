package com.reelguard.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.reelguard.app.MainActivity
import com.reelguard.app.R
import com.reelguard.app.tracking.TrackingNotifier
import com.reelguard.app.tracking.WarningModel
import com.reelguard.app.ui.format.watchedAndLeft
import com.reelguard.core.tracking.WarningLevel

private const val CHANNEL_WARNINGS = "warnings"
private const val CHANNEL_PROTECTION = "protection"
private const val ID_WARNING = 1
private const val ID_PROTECTION = 2
private const val ID_DETECTION = 3

class Notifier(private val context: Context) : TrackingNotifier {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_WARNINGS,
                context.getString(R.string.channel_warnings),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PROTECTION,
                context.getString(R.string.channel_protection),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    override fun warning(model: WarningModel) {
        val title = context.getString(
            if (model.level == WarningLevel.FINAL) R.string.warning_final_title else R.string.warning_first_title,
        )
        post(ID_WARNING, CHANNEL_WARNINGS, title, context.watchedAndLeft(model))
    }

    fun protectionOff() = post(
        ID_PROTECTION,
        CHANNEL_PROTECTION,
        context.getString(R.string.notification_protection_off_title),
        context.getString(R.string.notification_protection_off_body),
    )

    fun clearProtectionOff() = manager.cancel(ID_PROTECTION)

    override fun detectionProblem() = post(
        ID_DETECTION,
        CHANNEL_PROTECTION,
        context.getString(R.string.notification_detection_title),
        context.getString(R.string.notification_detection_body),
    )

    override fun clearDetectionProblem() = manager.cancel(ID_DETECTION)

    private fun post(id: Int, channel: String, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_reelguard)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify(id, notification)
    }
}
