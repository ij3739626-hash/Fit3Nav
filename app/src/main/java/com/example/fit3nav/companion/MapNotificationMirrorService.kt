package com.example.fit3nav.companion

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.fit3nav.notification.Fit3NotificationHelper

/**
 * 네이버지도 · 카카오맵 · TMAP · 구글지도에서 길안내를 켜면
 * 해당 알림을 감지해 갤럭시 핏3용 2줄 알림으로 자동 미러링하는 서비스.
 */
class MapNotificationMirrorService : NotificationListenerService() {

    private val parser = MapNotificationMirrorParser()
    private lateinit var notificationHelper: Fit3NotificationHelper

    override fun onCreate() {
        super.onCreate()
        notificationHelper = Fit3NotificationHelper(this)
        notificationHelper.ensureChannels()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusNotification = sbn ?: return
        val pkg = statusNotification.packageName ?: return

        // 자기 자신의 알림 무한 루프 방지
        if (pkg == packageName) return
        if (!isMirrorEnabled(this)) return
        if (!parser.isSupportedMapApp(pkg)) return

        val extras = statusNotification.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        val fit3Text = parser.parseToFit3Text(
            packageName = pkg,
            title = title,
            body = body,
            subText = subText
        ) ?: return

        val nowMs = System.currentTimeMillis()
        if (parser.shouldForwardAlert(fit3Text, nowMs)) {
            notificationHelper.notifyOngoing(fit3Text, sourceLabel = parser.getAppLabel(pkg))
            notificationHelper.notifyTurnAlert(fit3Text)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (parser.isSupportedMapApp(pkg)) {
            parser.reset()
        }
    }

    companion object {
        private const val PREFS_NAME = "fit3nav_companion_prefs"
        private const val KEY_MIRROR_ENABLED = "map_mirror_enabled"

        fun isMirrorEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MIRROR_ENABLED, true)
        }

        fun setMirrorEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MIRROR_ENABLED, enabled)
                .apply()
        }
    }
}
