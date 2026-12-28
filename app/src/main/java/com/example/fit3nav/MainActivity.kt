package com.example.fit3nav

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.fit3nav.notification.Fit3NotificationFormatter
import com.example.fit3nav.notification.Fit3NotificationHelper
import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.RouteProviderFactory
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import com.example.fit3nav.service.NavigationForegroundService
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var tvQuotaStatus: TextView
    private lateinit var tvEngineStatus: TextView
    private lateinit var tvPreviewTitle: TextView
    private lateinit var tvPreviewBody: TextView
    private lateinit var rgMode: RadioGroup
    private lateinit var etDestLat: TextInputEditText
    private lateinit var etDestLon: TextInputEditText

    private lateinit var notificationHelper: Fit3NotificationHelper

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val grantedLocation = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!grantedLocation) {
            Toast.makeText(this, "길안내를 위해 위치 권한이 필요합니다.", Toast.LENGTH_SHORT).show()
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == NavigationForegroundService.ACTION_STATUS_UPDATE) {
                val source = intent.getStringExtra(NavigationForegroundService.EXTRA_SOURCE)
                val title = intent.getStringExtra(NavigationForegroundService.EXTRA_PREVIEW_TITLE)
                val body = intent.getStringExtra(NavigationForegroundService.EXTRA_PREVIEW_BODY)

                if (!source.isNullOrBlank()) {
                    tvEngineStatus.text = "현재 사용 엔진: $source"
                }
                if (!title.isNullOrBlank()) tvPreviewTitle.text = title
                if (!body.isNullOrBlank()) tvPreviewBody.text = body
                refreshQuotaStatus()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        notificationHelper = Fit3NotificationHelper(this)
        notificationHelper.ensureChannels()

        tvQuotaStatus = findViewById(R.id.tvQuotaStatus)
        tvEngineStatus = findViewById(R.id.tvEngineStatus)
        tvPreviewTitle = findViewById(R.id.tvPreviewTitle)
        tvPreviewBody = findViewById(R.id.tvPreviewBody)
        rgMode = findViewById(R.id.rgMode)
        etDestLat = findViewById(R.id.etDestLat)
        etDestLon = findViewById(R.id.etDestLon)

        val btnStart: MaterialButton = findViewById(R.id.btnStart)
        val btnStop: MaterialButton = findViewById(R.id.btnStop)
        val btnTestAlert: MaterialButton = findViewById(R.id.btnTestAlert)

        rgMode.setOnCheckedChangeListener { _, _ -> refreshQuotaStatus() }

        btnStart.setOnClickListener { startNavigation() }
        btnStop.setOnClickListener {
            NavigationForegroundService.stop(this)
            Toast.makeText(this, "길안내를 종료했습니다.", Toast.LENGTH_SHORT).show()
        }
        btnTestAlert.setOnClickListener { sendTestTurnAlert() }

        requestRequiredPermissionsIfNeeded()
        refreshQuotaStatus()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(NavigationForegroundService.ACTION_STATUS_UPDATE)
        ContextCompat.registerReceiver(
            this,
            statusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        unregisterReceiver(statusReceiver)
        super.onStop()
    }

    private fun selectedMode(): TravelMode = when (rgMode.checkedRadioButtonId) {
        R.id.rbBike -> TravelMode.BIKE
        R.id.rbDrive -> TravelMode.DRIVE
        else -> TravelMode.WALK
    }

    private fun refreshQuotaStatus() {
        val mode = selectedMode()
        val quotaManager = RouteProviderFactory.createQuotaManager(this, mode)
        lifecycleScope.launch {
            val count = quotaManager.getTodayCount()
            val circuitOpen = quotaManager.isCircuitOpen()
            tvQuotaStatus.text = "$count / ${quotaManager.dailySoftLimit}건 (안전선)"

            val hasDomesticKey = when (mode) {
                TravelMode.DRIVE -> BuildConfig.KAKAO_REST_API_KEY.isNotBlank() ||
                    BuildConfig.TMAP_APP_KEY.isNotBlank()
                TravelMode.WALK -> BuildConfig.TMAP_APP_KEY.isNotBlank()
                TravelMode.BIKE -> false
            }

            tvEngineStatus.text = when {
                !hasDomesticKey -> "API 키 미설정 → OSRM 무료 폴백 엔진으로 동작"
                circuitOpen -> "서킷 브레이커 열림 (KST 자정까지 OSRM 폴백)"
                count >= quotaManager.dailySoftLimit -> "일일 안전선 도달 → OSRM 폴백 자동 전환"
                else -> "주력 국내 API 사용 가능 (${mode.labelKo})"
            }
        }
    }

    private fun startNavigation() {
        if (!hasLocationPermission()) {
            requestRequiredPermissionsIfNeeded()
            return
        }
        val lat = etDestLat.text?.toString()?.toDoubleOrNull()
        val lon = etDestLon.text?.toString()?.toDoubleOrNull()
        if (lat == null || lon == null) {
            Toast.makeText(this, "올바른 위도·경도를 입력하세요.", Toast.LENGTH_SHORT).show()
            return
        }

        val mode = selectedMode()
        NavigationForegroundService.start(this, LatLng(lat, lon), mode)
        Toast.makeText(this, "${mode.labelKo} 길안내를 시작합니다.", Toast.LENGTH_SHORT).show()
    }

    private fun sendTestTurnAlert() {
        val sampleStep = RouteStep(
            distanceMeters = 45,
            direction = TurnDirection.LEFT,
            roadName = "종로"
        )
        val preview = Fit3NotificationFormatter.format(
            nextStep = sampleStep,
            remainingDistanceMeters = 1420,
            remainingSeconds = 600L
        )
        tvPreviewTitle.text = preview.title
        tvPreviewBody.text = preview.body

        if (!notificationHelper.canPostNotifications()) {
            requestRequiredPermissionsIfNeeded()
            Toast.makeText(this, "알림 권한을 허용한 뒤 다시 테스트하세요.", Toast.LENGTH_SHORT).show()
            return
        }

        notificationHelper.notifyTurnAlert(preview)
        Toast.makeText(this, "핏3 테스트 진동 알림을 전송했습니다.", Toast.LENGTH_SHORT).show()
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requestRequiredPermissionsIfNeeded() {
        val permissions = buildList {
            if (!hasLocationPermission()) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        if (permissions.isNotEmpty()) {
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }
}
