# Fit3Nav — 갤럭시 핏3 무료 턴바이턴 길안내 알림 앱

## 프로젝트 목표

갤럭시 핏3에서 **완전 무료(0원)**로 내비게이션처럼 세부 길안내 알림을 받는 안드로이드 앱입니다.

- **사용 환경 및 방식**: 서드파티 앱 직접 설치가 안 되는 갤럭시 핏3의 특성을 고려해, 스마트폰 안드로이드 앱이 **갤럭시 웨어러블 알림 미러링**으로 길안내를 전송
- **대상 이동수단**: 도보 · 자전거 · 자동차
- **알림 수준**: 단순 도착 알림이 아니라 좌·우회전 방향 기호, 남은 거리, 도로/방면, 도착 예정 시간 등 실제 이동에 필요한 세부 정보 제공
- **비용 원칙(0원)**:
  - 일 무료 한도(약 **950건 안전선**)까지는 국내 지도 API(카카오맵·TMAP)로 고정밀 안내를 받고
  - 한도를 넘거나 오류가 나면 오픈소스 엔진(OSRM 등)으로 자동 전환해 과금 없이 계속 사용
- **동작 및 배터리 원칙**: 화면이 꺼져도 Foreground Service + GPS로 위치를 추적하되, 불필요한 연속 진동 대신 **회전 지점에 다가갈 때만 딱 필요한 시점에 핏3 진동 알림**이 울리도록 설계

---

## 아키텍처 개요

```mermaid
flowchart LR
    A["길찾기 요청<br/>(도보 · 자전거 · 자동차)"] --> B["HybridRouteRepository"]
    B --> C{"QuotaManager<br/>일 950건 / 서킷 브레이커"}
    C -- "한도 내 & 정상" --> D["국내 지도 API<br/>(카카오 모빌리티 / TMAP)"]
    C -- "초과 / 429 / 장애" --> E["오픈소스 엔진<br/>(OSRM Fallback)"]
    D -- "실패 / 429" --> E
    D --> F["NavigationTracker<br/>& TurnAlertPolicy"]
    E --> F
    F -- "상시 갱신 (무음)" --> G["nav_ongoing_silent 채널"]
    F -- "회전 접근 시 (진동)" --> H["nav_turn_alert 채널"]
    G --> I["갤럭시 웨어러블 미러링 → 핏3"]
    H --> I
```

## 프로젝트 구조

```text
app/src/main/java/com/example/fit3nav/
├── MainActivity.kt                        # 권한 요청, 모드 선택, 쿼터 확인, 테스트 알림, 시작/종료 UI
├── route/
│   ├── RouteModels.kt                     # 공통 모델(LatLng, RouteStep, RouteResult, RouteProvider)
│   ├── QuotaManager.kt                    # KST 자정 초기화, 일 950건 안전선, 서킷 브레이커
│   ├── HybridRouteRepository.kt           # 주력 API ↔ 오픈소스 폴백 자동 전환
│   ├── RouteProviderFactory.kt            # API 키 유무에 따라 자동 조합 (키 없이 OSRM 단독 동작 가능)
│   ├── kakao/KakaoRouteProvider.kt        # 카카오 모빌리티 자동차 길찾기 연동 (HTTP 429 → 서킷 오픈)
│   ├── tmap/TmapRouteProvider.kt          # TMAP 보행자/자동차 길찾기 연동 (HTTP 429 → 서킷 오픈)
│   └── osrm/
│       ├── OsrmModels.kt                  # OSRM 응답 DTO
│       ├── OsrmApiService.kt              # Retrofit API 인터페이스
│       └── OsrmRouteProvider.kt           # OSRM 폴백 구현체 (거리/회전 지점 정확 매핑)
├── notification/
│   ├── Fit3NotificationFormatter.kt       # 핏3용 2줄 알림 포맷터
│   └── Fit3NotificationHelper.kt          # 무음 상시 채널 / 진동 회전 알림 채널 관리
├── navigation/
│   ├── TurnAlertPolicy.kt                 # 이동수단별 진동 임계 거리 & 중복 진동 방지
│   └── NavigationTracker.kt               # GPS 위치 기반 남은 거리 계산 및 스텝 전환
└── service/
    └── NavigationForegroundService.kt     # 화면 꺼짐 대응 Foreground Service + GPS 추적
```

## 시작하기

### 1. API 키 설정 (선택 사항)
API 키가 없어도 기본 OSRM 폴백으로 바로 동작합니다. 국내 고정밀 API를 함께 사용하려면 `local.properties.example`을 `local.properties`로 복사해 키를 입력하세요.

```properties
sdk.dir=/opt/android-sdk
KAKAO_REST_API_KEY=여기에_카카오_REST_API_키
TMAP_APP_KEY=여기에_TMAP_APP_키
```

> 무료 쿼터 계정에 **결제수단/비즈월렛을 연결하지 않은 상태**를 유지하면 실수로 과금될 위험이 없습니다.

### 2. 갤럭시 핏3(웨어러블) 설정
1. 스마트폰의 **Galaxy Wearable** 앱 실행
2. **밴드 설정 → 알림 → 앱 알림** 이동
3. **Fit3Nav** 알림 허용 활성화
4. 앱 내 **「핏3 진동 알림 테스트」** 버튼을 눌러 손목에 2줄 길안내 알림과 진동이 정상 도착하는지 확인

### 3. 빌드 및 테스트

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

## 참고 / 확장 포인트
- **진동 임계 거리 (`TurnAlertPolicy`)**
  - 도보: `50m`, `15m`
  - 자전거: `100m`, `30m`
  - 자동차: `300m`, `80m`
- **API별 독립 쿼터**: `RouteProviderFactory`에서 카카오용/TMAP용 `QuotaManager`를 서로 다른 `SharedPreferences` 이름으로 분리해 각각 950건 안전선으로 관리합니다.
- **오픈소스 엔진 고도화**: 공개 데모 서버(`router.project-osrm.org`)는 호출 제한이나 도보/자전거 프로파일 차이가 있을 수 있습니다. 장기 운영 시 `OsrmRouteProvider(baseUrl = ...)`에 자체 구축한 OSRM/Valhalla 서버 주소를 넣거나 BRouter 오프라인 연동으로 교체하는 것을 권장합니다.
