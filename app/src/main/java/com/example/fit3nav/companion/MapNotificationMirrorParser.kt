package com.example.fit3nav.companion

import com.example.fit3nav.notification.Fit3NotificationText

/**
 * 네이버지도 · 카카오맵 · TMAP · 구글지도의 상단 길안내 알림을 감지하고
 * 갤럭시 핏3에서 읽기 좋은 2줄 텍스트로 정리하며 중복 진동을 방지합니다.
 */
class MapNotificationMirrorParser {

    private var lastSignature: String? = null
    private var lastAlertTimeMs: Long = 0L

    fun isSupportedMapApp(packageName: String?): Boolean {
        return packageName in SUPPORTED_PACKAGES
    }

    fun getAppLabel(packageName: String): String = when (packageName) {
        PKG_NAVER_MAP -> "네이버지도"
        PKG_KAKAO_MAP -> "카카오맵"
        PKG_KAKAO_NAVI -> "카카오내비"
        PKG_TMAP -> "TMAP"
        PKG_GOOGLE_MAPS -> "구글지도"
        else -> "지도"
    }

    fun parseToFit3Text(
        packageName: String,
        title: String?,
        body: String?,
        subText: String? = null
    ): Fit3NotificationText? {
        if (!isSupportedMapApp(packageName)) return null
        val cleanTitle = title?.trim().orEmpty()
        val cleanBody = body?.trim().orEmpty()
        if (cleanTitle.isEmpty() && cleanBody.isEmpty()) return null

        val combined = "$cleanTitle $cleanBody $subText"
        val symbol = detectDirectionSymbol(combined)
        val appLabel = getAppLabel(packageName)

        val formattedTitle = if (cleanTitle.isNotEmpty()) {
            if (startsWithDirectionSymbol(cleanTitle)) cleanTitle else "$symbol $cleanTitle"
        } else {
            "$symbol $cleanBody"
        }

        val formattedBody = when {
            cleanBody.isNotEmpty() && cleanTitle.isNotEmpty() -> "$cleanBody · $appLabel"
            !subText.isNullOrBlank() -> "$subText · $appLabel"
            else -> "$appLabel 연동 안내"
        }

        return Fit3NotificationText(
            title = formattedTitle,
            body = formattedBody
        )
    }

    /**
     * 같은 문구로 연속 갱신되거나 너무 짧은 간격(기본 4초)으로 반복되는 알림은
     * 핏3 진동이 울리지 않도록 필터링합니다.
     */
    fun shouldForwardAlert(
        text: Fit3NotificationText,
        nowMs: Long,
        minIntervalMs: Long = 4_000L
    ): Boolean {
        val signature = "${text.title}|${text.body}"
        if (signature == lastSignature) return false
        if (lastAlertTimeMs > 0L && (nowMs - lastAlertTimeMs) < minIntervalMs) return false

        lastSignature = signature
        lastAlertTimeMs = nowMs
        return true
    }

    fun reset() {
        lastSignature = null
        lastAlertTimeMs = 0L
    }

    private fun startsWithDirectionSymbol(text: String): Boolean {
        val first = text.firstOrNull() ?: return false
        return first in setOf('↑', '↰', '↱', '↖', '↗', '↺', '●', '←', '→')
    }

    private fun detectDirectionSymbol(text: String): String = when {
        "좌회전" in text || "왼쪽" in text -> "↰"
        "우회전" in text || "오른쪽" in text -> "↱"
        "유턴" in text -> "↺"
        "도착" in text -> "●"
        "직진" in text -> "↑"
        else -> "↑"
    }

    companion object {
        const val PKG_NAVER_MAP = "com.nhn.android.nmap"
        const val PKG_KAKAO_MAP = "net.daum.android.map"
        const val PKG_KAKAO_NAVI = "com.locnall.KimGiSa"
        const val PKG_TMAP = "com.skt.tmap.ku"
        const val PKG_GOOGLE_MAPS = "com.google.android.apps.maps"

        val SUPPORTED_PACKAGES = setOf(
            PKG_NAVER_MAP,
            PKG_KAKAO_MAP,
            PKG_KAKAO_NAVI,
            PKG_TMAP,
            PKG_GOOGLE_MAPS
        )
    }
}
