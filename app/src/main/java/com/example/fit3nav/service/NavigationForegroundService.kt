package com.example.fit3nav.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import com.example.fit3nav.navigation.NavigationTracker
import com.example.fit3nav.notification.Fit3NotificationFormatter
import com.example.fit3nav.notification.Fit3NotificationHelper
import com.example.fit3nav.notification.Fit3NotificationText
import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.RouteProviderFactory
import com.example.fit3nav.route.TravelMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 화면이 꺼져도 GPS로 위치를 추적해 갤럭시 핏3에
 * 상시 상태(무음) + 회전 지점 접근 알림(진동)을 보내는 Foreground Service.
 */
class NavigationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationHelper: Fit3NotificationHelper
    private lateinit var locationManager: LocationManager

    private var tracker: NavigationTracker? = null
    private var activeSource: String = "초기화 중"
    private var destination: LatLng? = null
    private var travelMode: TravelMode = TravelMode.WALK
    private var routeLoaded: Boolean = false

    private val locationListener = LocationListener { location ->
        handleLocation(location)
    }

    override fun onCreate() {
        super.onCreate()
        notificationHelper = Fit3NotificationHelper(this)
        notificationHelper.ensureChannels()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopNavigation()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val destLat = intent.getDoubleExtra(EXTRA_DEST_LAT, Double.NaN)
                val destLon = intent.getDoubleExtra(EXTRA_DEST_LON, Double.NaN)
                val modeName = intent.getStringExtra(EXTRA_MODE) ?: TravelMode.WALK.name

                if (destLat.isNaN() || destLon.isNaN()) {
                    stopNavigation()
                    return START_NOT_STICKY
                }

                destination = LatLng(destLat, destLon)
                travelMode = TravelMode.entries.firstOrNull { it.name == modeName } ?: TravelMode.WALK
                routeLoaded = false
                tracker = null

                val initialText = Fit3NotificationText(
                    title = "↑ 경로 탐색 준비 중",
                    body = "${travelMode.labelKo} · GPS 위치를 확인하고 있습니다"
                )
                startForeground(
                    Fit3NotificationHelper.NOTIFICATION_ID_ONGOING,
                    notificationHelper.buildOngoingNotification(initialText)
                )

                startLocationUpdates()
                fetchRouteFromLastKnownLocation()
            }
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val minTimeMs = when (travelMode) {
            TravelMode.WALK -> 2000L
            TravelMode.BIKE -> 1500L
            TravelMode.DRIVE -> 1000L
        }
        val minDistanceM = when (travelMode) {
            TravelMode.WALK -> 3f
            TravelMode.BIKE -> 5f
            TravelMode.DRIVE -> 10f
        }

        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    minTimeMs,
                    minDistanceM,
                    locationListener
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    minTimeMs * 2,
                    minDistanceM * 2,
                    locationListener
                )
            }
        } catch (_: SecurityException) {
            notificationHelper.notifyOngoing(
                Fit3NotificationText(
                    title = "위치 권한 필요",
                    body = "앱에서 위치 권한을 허용한 뒤 다시 시작하세요."
                )
            )
            stopSelf()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchRouteFromLastKnownLocation() {
        val lastLocation = try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: SecurityException) {
            null
        }
        if (lastLocation != null) {
            handleLocation(lastLocation)
        }
    }

    private fun handleLocation(location: Location) {
        val current = LatLng(location.latitude, location.longitude)
        val dest = destination ?: return

        if (!routeLoaded) {
            routeLoaded = true
            fetchRoute(current, dest)
            return
        }

        val activeTracker = tracker ?: return
        val update = activeTracker.onLocationUpdate(current)
        val formatted = Fit3NotificationFormatter.format(
            nextStep = update.nextStep,
            remainingDistanceMeters = update.remainingDistanceMeters,
            remainingSeconds = update.remainingSeconds
        )

        // 상시 알림은 무음으로만 갱신
        notificationHelper.notifyOngoing(formatted, sourceLabel = activeSource)

        // 회전 지점 접근 시에만 진동 알림 발송 → 갤럭시 핏3 진동 미러링
        if (update.shouldVibrate) {
            notificationHelper.notifyTurnAlert(formatted)
        }

        if (update.arrived) {
            stopLocationUpdates()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun fetchRoute(origin: LatLng, dest: LatLng) {
        serviceScope.launch {
            val repository = RouteProviderFactory.createRepository(applicationContext, travelMode)
            val result = repository.fetchRoute(origin, dest, travelMode)
            result.onSuccess { route ->
                activeSource = route.source
                val newTracker = NavigationTracker(route, travelMode)
                tracker = newTracker

                val firstUpdate = newTracker.onLocationUpdate(origin)
                val formatted = Fit3NotificationFormatter.format(
                    nextStep = firstUpdate.nextStep,
                    remainingDistanceMeters = firstUpdate.remainingDistanceMeters,
                    remainingSeconds = firstUpdate.remainingSeconds
                )
                notificationHelper.notifyOngoing(formatted, sourceLabel = activeSource)

                // 경로 시작 직후 첫 회전이 이미 가깝거나 사용자에게 안내 시작을 알리는 단발 알림
                notificationHelper.notifyTurnAlert(formatted)

                broadcastStatus(
                    source = activeSource,
                    title = formatted.title,
                    body = formatted.body
                )
            }.onFailure { err ->
                routeLoaded = false
                notificationHelper.notifyOngoing(
                    Fit3NotificationText(
                        title = "경로 탐색 실패",
                        body = err.message ?: "네트워크 상태를 확인한 뒤 다시 시도하세요."
                    )
                )
            }
        }
    }

    private fun broadcastStatus(source: String, title: String, body: String) {
        sendBroadcast(
            Intent(ACTION_STATUS_UPDATE).apply {
                setPackage(packageName)
                putExtra(EXTRA_SOURCE, source)
                putExtra(EXTRA_PREVIEW_TITLE, title)
                putExtra(EXTRA_PREVIEW_BODY, body)
            }
        )
    }

    private fun stopLocationUpdates() {
        try {
            locationManager.removeUpdates(locationListener)
        } catch (_: SecurityException) {
            // ignore
        }
    }

    private fun stopNavigation() {
        stopLocationUpdates()
        notificationHelper.cancelAllNavNotifications()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopLocationUpdates()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.fit3nav.action.START"
        const val ACTION_STOP = "com.example.fit3nav.action.STOP"
        const val ACTION_STATUS_UPDATE = "com.example.fit3nav.action.STATUS_UPDATE"

        const val EXTRA_DEST_LAT = "extra_dest_lat"
        const val EXTRA_DEST_LON = "extra_dest_lon"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_PREVIEW_TITLE = "extra_preview_title"
        const val EXTRA_PREVIEW_BODY = "extra_preview_body"

        fun start(context: Context, destination: LatLng, mode: TravelMode) {
            val intent = Intent(context, NavigationForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DEST_LAT, destination.latitude)
                putExtra(EXTRA_DEST_LON, destination.longitude)
                putExtra(EXTRA_MODE, mode.name)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, NavigationForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
