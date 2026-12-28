package com.example.fit3nav

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.fit3nav.companion.MapNotificationMirrorParser
import com.example.fit3nav.companion.MapNotificationMirrorService
import com.example.fit3nav.companion.MapShareParser
import com.example.fit3nav.notification.Fit3NotificationFormatter
import com.example.fit3nav.notification.Fit3NotificationHelper
import com.example.fit3nav.route.LatLng
import com.example.fit3nav.route.RouteProviderFactory
import com.example.fit3nav.route.RouteStep
import com.example.fit3nav.route.TravelMode
import com.example.fit3nav.route.TurnDirection
import com.example.fit3nav.search.PlaceSearchClient
import com.example.fit3nav.search.PlaceSearchResult
import com.example.fit3nav.service.NavigationForegroundService
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var tvQuotaStatus: TextView
    private lateinit var tvEngineStatus: TextView
    private lateinit var tvMirrorStatus: TextView
    private lateinit var tvSelectedDestination: TextView
    private lateinit var tvPreviewTitle: TextView
    private lateinit var tvPreviewBody: TextView
    private lateinit var rgMode: RadioGroup
    private lateinit var etSearchQuery: TextInputEditText
    private lateinit var containerSearchResults: LinearLayout

    private lateinit var notificationHelper: Fit3NotificationHelper
    private val placeSearchClient = PlaceSearchClient()

    private var selectedDestination: LatLng = LatLng(37.5704, 126.9922)
    private var selectedDestinationLabel: String = "종로3가 인근"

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
        tvMirrorStatus = findViewById(R.id.tvMirrorStatus)
        tvSelectedDestination = findViewById(R.id.tvSelectedDestination)
        tvPreviewTitle = findViewById(R.id.tvPreviewTitle)
        tvPreviewBody = findViewById(R.id.tvPreviewBody)
        rgMode = findViewById(R.id.rgMode)
        etSearchQuery = findViewById(R.id.etSearchQuery)
        containerSearchResults = findViewById(R.id.containerSearchResults)

        val btnEnableMirror: MaterialButton = findViewById(R.id.btnEnableMirror)
        val btnOpenNaverMap: MaterialButton = findViewById(R.id.btnOpenNaverMap)
        val btnSearchPlace: MaterialButton = findViewById(R.id.btnSearchPlace)
        val btnStart: MaterialButton = findViewById(R.id.btnStart)
        val btnStop: MaterialButton = findViewById(R.id.btnStop)
        val btnTestAlert: MaterialButton = findViewById(R.id.btnTestAlert)

        btnEnableMirror.setOnClickListener {
            MapNotificationMirrorService.setMirrorEnabled(this, true)
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        btnOpenNaverMap.setOnClickListener { openNaverMapOrFallback() }

        btnSearchPlace.setOnClickListener { performPlaceSearch() }
        etSearchQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performPlaceSearch()
                true
            } else {
                false
            }
        }

        rgMode.setOnCheckedChangeListener { _, _ -> refreshQuotaStatus() }
        btnStart.setOnClickListener { startNavigation() }
        btnStop.setOnClickListener {
            NavigationForegroundService.stop(this)
            Toast.makeText(this, "길안내를 종료했습니다.", Toast.LENGTH_SHORT).show()
        }
        btnTestAlert.setOnClickListener { sendTestTurnAlert() }

        requestRequiredPermissionsIfNeeded()
        handleIncomingMapIntent(intent)
        refreshDestinationLabel()
        refreshQuotaStatus()
        refreshMirrorStatus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingMapIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshMirrorStatus()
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

    private fun handleIncomingMapIntent(intent: Intent?) {
        if (intent == null) return
        val raw = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return

        val parsed = MapShareParser.parseDestination(raw)
        if (parsed != null) {
            selectedDestination = parsed
            selectedDestinationLabel = "지도에서 공유된 위치"
            refreshDestinationLabel()
            Toast.makeText(this, "공유된 목적지를 불러왔습니다. 길안내 시작을 누르세요!", Toast.LENGTH_SHORT).show()
        } else {
            val cleanedQuery = raw.lineSequence().firstOrNull()?.take(40).orEmpty()
            if (cleanedQuery.isNotBlank()) {
                etSearchQuery.setText(cleanedQuery)
                performPlaceSearch()
            }
        }
    }

    private fun performPlaceSearch() {
        val query = etSearchQuery.text?.toString()?.trim().orEmpty()
        if (query.isEmpty()) {
            Toast.makeText(this, "장소 이름이나 주소를 입력하세요.", Toast.LENGTH_SHORT).show()
            return
        }

        // 혹시 사용자가 "37.57, 126.99" 처럼 좌표를 붙여넣어도 바로 인식
        MapShareParser.parseDestination(query)?.let { coords ->
            selectedDestination = coords
            selectedDestinationLabel = "입력한 좌표"
            containerSearchResults.removeAllViews()
            refreshDestinationLabel()
            Toast.makeText(this, "좌표 목적지를 설정했습니다.", Toast.LENGTH_SHORT).show()
            return
        }

        containerSearchResults.removeAllViews()
        val loadingView = TextView(this).apply {
            text = "검색 중..."
            textSize = 12f
            setPadding(8, 12, 8, 12)
        }
        containerSearchResults.addView(loadingView)

        lifecycleScope.launch {
            val result = placeSearchClient.search(query)
            containerSearchResults.removeAllViews()

            result.onSuccess { items ->
                if (items.isEmpty()) {
                    val emptyView = TextView(this@MainActivity).apply {
                        text = "검색 결과가 없습니다. 다른 키워드(예: 강남역, 경복궁)로 검색해 보세요."
                        textSize = 12f
                        setPadding(8, 12, 8, 12)
                    }
                    containerSearchResults.addView(emptyView)
                    return@onSuccess
                }
                items.forEach { place -> addSearchResultButton(place) }
            }.onFailure { err ->
                val errorView = TextView(this@MainActivity).apply {
                    text = "검색 실패: ${err.message ?: "네트워크 오류"}"
                    textSize = 12f
                    setPadding(8, 12, 8, 12)
                }
                containerSearchResults.addView(errorView)
            }
        }
    }

    private fun addSearchResultButton(place: PlaceSearchResult) {
        val btn = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6
            }
            text = "${place.name}\n${place.address.take(55)}"
            isAllCaps = false
            textAlignment = TextView.TEXT_ALIGNMENT_TEXT_START
            textSize = 12f
            setOnClickListener {
                selectedDestination = place.location
                selectedDestinationLabel = place.name
                containerSearchResults.removeAllViews()
                refreshDestinationLabel()
                Toast.makeText(this@MainActivity, "${place.name} 선택됨", Toast.LENGTH_SHORT).show()
            }
        }
        containerSearchResults.addView(btn)
    }

    private fun refreshDestinationLabel() {
        val latText = String.format("%.4f", selectedDestination.latitude)
        val lonText = String.format("%.4f", selectedDestination.longitude)
        tvSelectedDestination.text = "선택된 목적지: $selectedDestinationLabel ($latText, $lonText)"
    }

    private fun openNaverMapOrFallback() {
        val launchIntent = packageManager.getLaunchIntentForPackage(MapNotificationMirrorParser.PKG_NAVER_MAP)
            ?: packageManager.getLaunchIntentForPackage(MapNotificationMirrorParser.PKG_KAKAO_MAP)
            ?: packageManager.getLaunchIntentForPackage(MapNotificationMirrorParser.PKG_TMAP)

        if (launchIntent != null) {
            startActivity(launchIntent)
        } else {
            Toast.makeText(this, "설치된 네이버지도/카카오맵/TMAP 앱을 찾지 못했습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        val expected = ComponentName(this, MapNotificationMirrorService::class.java).flattenToString()
        return enabled.contains(expected)
    }

    private fun refreshMirrorStatus() {
        val allowed = isNotificationListenerEnabled()
        tvMirrorStatus.text = if (allowed) {
            "연동 켜짐: 네이버지도·카카오맵·TMAP·구글지도 길안내 알림을 핏3 2줄 알림으로 자동 전달합니다."
        } else {
            "연동 꺼짐: 「지도 알림 연동 켜기」를 눌러 알림 접근을 허용하면 네이버지도 길안내가 핏3로 자동 연결됩니다."
        }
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
        val mode = selectedMode()
        NavigationForegroundService.start(this, selectedDestination, mode)
        Toast.makeText(
            this,
            "$selectedDestinationLabel (${mode.labelKo}) 길안내를 시작합니다.",
            Toast.LENGTH_SHORT
        ).show()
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
