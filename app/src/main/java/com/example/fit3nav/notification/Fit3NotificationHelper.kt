package com.example.fit3nav.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.fit3nav.MainActivity
import com.example.fit3nav.R
import com.example.fit3nav.service.NavigationForegroundService

/**
 * 갤럭시 핏3(Galaxy Wearable 미러링) 최적화 알림 헬퍼.
 * - nav_ongoing_silent: 무음 상시 상태 갱신 (연속 진동 방지)
 * - nav_turn_alert: 회전 지점 접근 시에만 진동이 울리는 단발성 알림
 */
class Fit3NotificationHelper(private val context: Context) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING_SILENT,
            context.getString(R.string.channel_ongoing_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_ongoing_desc)
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
        }

        val turnAlertChannel = NotificationChannel(
            CHANNEL_TURN_ALERT,
            context.getString(R.string.channel_turn_alert_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_turn_alert_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 120L, 180L)
            setShowBadge(false)
        }

        notificationManager.createNotificationChannel(ongoingChannel)
        notificationManager.createNotificationChannel(turnAlertChannel)
    }

    fun buildOngoingNotification(
        text: Fit3NotificationText,
        sourceLabel: String? = null
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, NavigationForegroundService::class.java).apply {
                action = NavigationForegroundService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_SILENT)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "종료", stopIntent)

        if (!sourceLabel.isNullOrBlank()) {
            builder.setSubText(sourceLabel)
        }

        return builder.build()
    }

    fun notifyOngoing(text: Fit3NotificationText, sourceLabel: String? = null) {
        ensureChannels()
        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(text, sourceLabel))
    }

    /**
     * 회전 지점 접근 시에만 호출합니다.
     * Galaxy Wearable 알림 미러링이 이 알림을 받아 핏3에 진동과 함께 2줄 길안내를 띄웁니다.
     */
    fun notifyTurnAlert(text: Fit3NotificationText) {
        ensureChannels()
        val notification = NotificationCompat.Builder(context, CHANNEL_TURN_ALERT)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0L, 180L, 120L, 180L))
            .build()

        notificationManager.notify(NOTIFICATION_ID_TURN_ALERT, notification)
    }

    fun cancelAllNavNotifications() {
        notificationManager.cancel(NOTIFICATION_ID_TURN_ALERT)
        notificationManager.cancel(NOTIFICATION_ID_ONGOING)
    }

    fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationManager.areNotificationsEnabled()
        } else {
            true
        }
    }

    companion object {
        const val CHANNEL_ONGOING_SILENT = "nav_ongoing_silent"
        const val CHANNEL_TURN_ALERT = "nav_turn_alert"
        const val NOTIFICATION_ID_ONGOING = 1001
        const val NOTIFICATION_ID_TURN_ALERT = 1002
    }
}
