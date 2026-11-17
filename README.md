# 약한칸 (Personal Medication Record)

개인 복약 일정을 등록·관리하고, 복용 이력 확인 및 의약품 검색·OCR 인식을 지원하는 Android 애플리케이션입니다.

---

## 주요 기능

### 1. 홈 (`Home`)
- **날짜별 복약 일정 관리**: 상단 가로 날짜 줄 및 달력 다이얼로그를 통해 날짜별 예정 약 목록을 확인합니다.
- **복용 상태 기록**: 오늘 날짜의 약 카드를 탭하여 복용 완료/미복용 상태를 전환하고 실제 복용 시각을 기록합니다.
- **약 추가 · 수정 · 삭제**:
  - 약 이름, 복용 요일, 복용 시각, 복용 일수(상시/기간 지정), 구성 약품 및 1회 복용량을 등록·수정합니다.
  - 오늘 및 이후 날짜의 약 카드를 오른쪽으로 스와이프해 이후 일정을 정리(보관 처리)할 수 있으며, 오늘 이전 날짜의 기록은 수정·삭제가 제한됩니다.
  - 카드를 길게 눌러 복용 시작일, 남은 기간, 구성 약 목록을 상세 팝업으로 확인합니다.
- **복약 알림 및 동적 런처 아이콘**:
  - 예정 시각에 맞춰 정확한 알람(`SCHEDULE_EXACT_ALARM`) 기반 알림을 발송하고, 알림에서 바로 복용 완료 처리할 수 있습니다.
  - 당일 미복용 여부에 따라 런처 아이콘을 전환합니다.

### 2. 기록 (`History`)
- **월별 복약 캘린더**: 월 단위로 복용 완료·미복용 현황을 한눈에 확인합니다.
- **최근 복용 목록**: 실제 복용 완료한 기록을 최신순으로 조회하고, 항목 선택 시 홈 화면의 해당 날짜·카드로 이동할 수 있습니다.

### 3. 검색 (`Search`)
- **이름 자동완성 및 검색**: 내장 약품 사전(`DrugNameMatcher`)을 기반으로 약품명을 빠르게 자동완성하고 검색합니다.
- **낱알 특징 검색**: 모양, 색상, 제형, 식별 문자 등 낱알 외형 특징으로 의약품을 조회합니다.
- **의약품 허가 상세정보 조회**: 공공데이터포털 의약품 제품 허가 상세정보 API(`DrugPrdtPrmsnInfoService08`)를 통해 상세 정보를 확인합니다.

### 4. 카메라 · 이미지 OCR
- **실시간 카메라 스캔 및 사진 불러오기**: CameraX와 ML Kit 한국어 텍스트 인식(`text-recognition-korean`)을 사용해 약 봉투·처방전 등에서 약품명을 추출하고, 약품 사전과 매칭된 후보를 선택해 약 추가 화면에 바로 반영합니다.

---

## 기술 스택

| 구분 | 사용 기술 |
| --- | --- |
| **Language** | Kotlin `2.2.10` (JVM 17) |
| **UI** | Jetpack Compose (`Compose BOM 2024.10.01`), Material 3 |
| **Architecture** | MVVM + Repository 패턴 (`StateFlow`, Coroutines `1.9.0`) |
| **DI** | Hilt `2.59.2` |
| **Local DB & Background** | Room `2.7.2` (KSP), WorkManager `2.10.5` |
| **Network** | Retrofit `2.11.0`, OkHttp `4.12.0`, Gson |
| **Camera & OCR** | CameraX `1.6.2`, ML Kit Text Recognition Korean `16.0.1` |
| **Build / SDK** | AGP `9.3.2`, `minSdk 24`, `compileSdk 37`, `targetSdk 37` |
| **Testing** | JUnit 4, Robolectric `4.17`, Compose UI Test, Espresso |

---

## 프로젝트 구조

```text
app/src/main/java/com/example/personal_medication_record/
├─ data/          # Room DB, DAO, Entity, Repository, Retrofit 서비스, CameraX/OCR, 알림 스케줄러
├─ di/            # Hilt 의존성 주입 모듈
├─ domain/        # 복약 일정 계산, OCR 후보 선택·누적, 약품명 매칭, 도메인 모델
├─ ui/
│  ├─ home/       # 홈 화면, 날짜 선택기, 약 카드, 상세 다이얼로그
│  ├─ history/    # 월별 복약 캘린더 및 복용 이력 화면
│  ├─ medication/ # 약 추가·수정 폼, 카메라/이미지 OCR 및 후보 선택 화면
│  ├─ search/     # 약품명·낱알 특징 검색 및 허가 상세정보 화면
│  ├─ startup/    # DB 초기화 및 마이그레이션 대기 화면
│  └─ theme/      # 앱 테마·색상·타이포그래피
├─ MainActivity.kt
├─ MedicationApplication.kt
└─ MedicationLauncherActivity.kt
```

---

## 데이터베이스 구조

개인 복약 기록은 Room DB(`medication.db`, 스키마 버전 `4`)에 저장되며, 모든 외래키는 `ON DELETE RESTRICT`로 설정되어 약을 삭제(보관 처리)하더라도 과거 복약 이력과 당시 구성약 스냅샷이 보존됩니다.

![약한칸 데이터베이스 구조도](images/db-schema.png)

---

## 화면별 앱 진행도

하단 내비게이션(`FloatingBottomNavigationBar`)을 통해 **홈 · 기록 · 검색** 탭을 전환하며, 각 화면의 주요 진행 흐름은 다음과 같습니다.

### 1. 홈 (`Home`)

![홈 화면 앱 진행도](images/flow-home.png)

### 2. 기록 (`History`)

![기록 화면 앱 진행도](images/flow-history.png)

### 3. 검색 (`Search`)

![검색 화면 앱 진행도](images/flow-search.png)

### 4. 약 추가 (`Add Medication · 직접 입력 & OCR`)

![약 추가 진행도](images/flow-ocr-add.png)

---

## 시작하기

### 1. API 인증키 설정
의약품 허가 상세정보 조회 기능을 사용하려면 프로젝트 루트의 `local.properties`에 [공공데이터포털 의약품 제품 허가 상세정보 API](https://www.data.go.kr/data/15095677/openapi.do?dType=API) 인증키를 추가하세요.

```properties
DRUG_PERMIT_API_KEY=여기에_인증키_입력
```

> `DRUG_PERMIT_API_KEY`가 비어 있어도 앱 빌드 및 로컬 복약 관리 기능은 정상 동작하며, 허가 상세정보 API 호출 시에만 인증키 누락 안내를 표시합니다.

### 2. 빌드 및 실행

```bash
# 디버그 APK 빌드
./gradlew assembleDebug

# 단위 테스트 실행
./gradlew testDebugUnitTest
```
