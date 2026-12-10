package com.example.personal_medication_record.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.history.HistoryIntakeItem
import com.example.personal_medication_record.ui.history.HistoryMonth
import com.example.personal_medication_record.ui.history.HistoryScreen
import com.example.personal_medication_record.ui.history.HistoryUiState
import com.example.personal_medication_record.ui.home.HomeRecordScrollRequest
import com.example.personal_medication_record.ui.home.HomeScreen
import com.example.personal_medication_record.ui.home.HomeUiState
import com.example.personal_medication_record.ui.home.MedicationDetailSearchTarget
import com.example.personal_medication_record.ui.home.MedicationForm
import com.example.personal_medication_record.ui.home.MedicationScheduleDetails
import com.example.personal_medication_record.ui.home.MedicationUiItem
import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import com.example.personal_medication_record.ui.home.components.DateSelectorScrollRequest
import com.example.personal_medication_record.ui.medication.AddMedicationScreen
import com.example.personal_medication_record.ui.medication.EditMedicationScreen
import com.example.personal_medication_record.ui.navigation.FloatingBottomNavigationBar
import com.example.personal_medication_record.ui.navigation.MainTab
import com.example.personal_medication_record.ui.search.DrugNameSearchDialog
import com.example.personal_medication_record.ui.search.DrugPermitResultScreen
import com.example.personal_medication_record.ui.search.PillAppearanceSearchScreen
import com.example.personal_medication_record.ui.search.SearchScreen
import com.example.personal_medication_record.ui.settings.SettingsScreen
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private enum class SearchPage { NAME, APPEARANCE }

/** 화면 전환을 관리한다. 실행 앱의 조회 상태는 MedicationRoot에서 전달한다. */
// 하단 탭과 약 추가·수정, 검색 팝업 및 상세 화면 사이의 이동 상태를 관리한다.
@Composable
fun MedicationApp(
    // 홈 탭에 전달할 날짜·약 목록·로딩·오류 UI 상태
    uiState: HomeUiState,
    // 홈 가로 날짜 줄에서 날짜를 선택했을 때 호출하는 콜백
    onDateSelected: (DateSelectorItem) -> Unit,
    // 약 추가 화면에서 저장이 완료됐을 때 입력 폼 결과를 전달하는 콜백
    onAddMedication: (MedicationForm) -> Unit,
    // 홈에서 약 삭제를 확정했을 때 삭제 대상 카드 ID를 전달하는 콜백
    onDeleteMedication: (String) -> Unit,
    // 최상위 Scaffold에 적용할 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 홈 복약 상세 팝업에서 약 수정 화면으로 진입할 때 선택 카드를 알리는 콜백
    onEditMedication: (MedicationUiItem) -> Unit = {},
    // 하단 탭(검색·홈·기록)이 전환됐을 때 선택된 탭을 알리는 콜백
    onDestinationSelected: (MainTab) -> Unit = {},
    // 기록 탭에 표시할 월별 캘린더·통계·최근 복용 목록 상태
    historyUiState: HistoryUiState = HistoryUiState(HistoryMonth.current()),
    // 기록 탭에서 이전·다음 달로 이동했을 때 선택 연월을 전달하는 콜백
    onHistoryMonthChanged: (HistoryMonth) -> Unit = {},
    // 홈 목록 조회 실패 시 재시도를 요청하는 콜백
    onHomeRetry: () -> Unit = {},
    // 동작 오류나 안내 메시지를 표시할 스낵바 호스트 상태
    snackbarHostState: SnackbarHostState? = null,
    // 홈 약 카드의 복용 완료/미복용 상태를 전환할 때 호출하는 콜백
    onTakenChanged: ((MedicationUiItem, Boolean) -> Unit)? = null,
    // 홈 상단 '오늘' 버튼을 눌렀을 때 오늘 날짜로 이동하는 콜백
    onTodayClick: (() -> Unit)? = null,
    // 홈 날짜 줄의 스크롤 요청 처리가 끝났음을 알리는 콜백
    onDateScrollRequestHandled: (DateSelectorScrollRequest) -> Unit = {},
    // 약 수정 저장이 완료된 뒤 홈 목록과 날짜 경계를 갱신하는 콜백
    onMedicationUpdated: () -> Unit = {},
    // 기록 탭 조회 실패 시 재시도를 요청하는 콜백
    onHistoryRetry: () -> Unit = {},
    // 기록 탭의 최근 복용 기록 항목을 눌렀을 때 홈의 해당 날짜·카드로 이동하는 콜백
    onHistoryRecordSelected: (HistoryIntakeItem) -> Unit = {},
    // 기록 탭에서 요청한 홈 카드 스크롤 처리가 끝났음을 알리는 콜백
    onRecordScrollRequestHandled: (HomeRecordScrollRequest) -> Unit = {},
    // 홈 상단에 표시할 알림·정확한 알람 권한 안내 배너 슬롯
    reminderPermissionNotice: (@Composable () -> Unit)? = null,
    // 홈 달력 다이얼로그에서 날짜를 직접 골랐을 때 호출하는 콜백
    onDatePicked: (DateSelectorItem) -> Unit = onDateSelected,
    // 기록 탭 캘린더에서 날짜를 탭했을 때 홈의 해당 날짜로 이동하는 콜백
    onHistoryDateSelected: ((String) -> Unit)? = null,
    // 복약 상세 팝업에서 recordId로 첫 복용일·남은 기간을 조회하는 비동기 함수
    loadMedicationScheduleDetails: (suspend (Long) -> MedicationScheduleDetails)? = null,
    // 복약 상세 팝업의 구성 약 중 약품 사전에 존재하는 약을 조회하는 비동기 함수
    findSearchableMedicines: (suspend (List<String>) -> Map<String, MedicationDetailSearchTarget>)? = null,
) {
    // 약 추가 화면이 열려 있는지 여부
    var addingMedication by rememberSaveable { mutableStateOf(false) }
    // 약 수정 화면에서 열어 둔 복약 회차 ID
    var editingRecordId by rememberSaveable { mutableStateOf<Long?>(null) }
    // 홈 복약 상세 팝업에서 열어 둔 약 허가 상세정보 요청(제품명, 품목기준코드)
    var homeDrugPermitRequest by rememberSaveable { mutableStateOf<Pair<String, String?>?>(null) }
    // 옵션 화면이 열려 있는지 여부
    var showingSettings by rememberSaveable { mutableStateOf(false) }
    // 선택한 탭
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    // 검색 페이지
    var searchPage by rememberSaveable { mutableStateOf<SearchPage?>(null) }
    // 검색 팝업에서 입력 중인 약 이름
    var drugNameQuery by rememberSaveable { mutableStateOf<String?>(null) }
    // 상세 조회에 전달할 확정 제품명과 선택 품목코드
    var drugNameRequest by rememberSaveable { mutableStateOf<Pair<String, String?>?>(null) }
    // 현재 선택한 탭에서 실제로 열려 있는 검색 하위 화면
    val activeSearchPage = searchPage.takeIf {
        selectedTab == MainTab.SEARCH && (it != SearchPage.NAME || drugNameRequest != null)
    }
    // 검색 탭 위에 약 이름 입력 팝업을 표시할지 여부
    val showDrugNameDialog = selectedTab == MainTab.SEARCH && activeSearchPage == null &&
        drugNameQuery != null && !addingMedication && editingRecordId == null &&
        homeDrugPermitRequest == null && !showingSettings
    // 탭을 옮겨도 이전 화면의 저장 가능한 상태를 유지하는 객체
    val tabStateHolder = rememberSaveableStateHolder()
    // 홈 복약 목록의 세로 스크롤 상태
    val homeListState = rememberLazyListState()
    BackHandler(enabled = !addingMedication && editingRecordId == null && homeDrugPermitRequest == null &&
        !showingSettings && activeSearchPage == null && selectedTab != MainTab.HOME) {
        selectedTab = MainTab.HOME
        onDestinationSelected(MainTab.HOME)
    }
    BackHandler(enabled = addingMedication) { addingMedication = false }
    BackHandler(enabled = homeDrugPermitRequest != null) { homeDrugPermitRequest = null }
    BackHandler(enabled = showingSettings) { showingSettings = false }
    // 닫기 검색 페이지
    val closeSearchPage = {
        drugNameRequest = null
        searchPage = null
    }
    BackHandler(enabled = activeSearchPage != null, onBack = closeSearchPage)

    Scaffold(
        modifier = modifier.fillMaxSize().then(
            if (showDrugNameDialog) Modifier.blur(24.dp) else Modifier,
        ),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        bottomBar = {
            if (!addingMedication && editingRecordId == null && homeDrugPermitRequest == null &&
                !showingSettings && activeSearchPage == null) {
                FloatingBottomNavigationBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        selectedTab = tab
                        onDestinationSelected(tab)
                    },
                )
            }
        },
    ) { padding ->
        if (addingMedication) {
            AddMedicationScreen(
                onBack = { addingMedication = false },
                onAddMedication = {
                    onAddMedication(it)
                    addingMedication = false
                },
                modifier = Modifier.padding(padding),
            )
        } else if (editingRecordId != null) {
            EditMedicationScreen(
                recordId = requireNotNull(editingRecordId),
                onBack = { editingRecordId = null },
                onSaved = { onMedicationUpdated(); editingRecordId = null },
                modifier = Modifier.padding(padding),
            )
        } else if (homeDrugPermitRequest != null) {
            val (name, itemSeq) = requireNotNull(homeDrugPermitRequest)
            DrugPermitResultScreen(
                query = name,
                onBack = { homeDrugPermitRequest = null },
                modifier = Modifier.padding(padding),
                preferredItemSeq = itemSeq,
            )
        } else if (showingSettings) {
            SettingsScreen(
                onBack = { showingSettings = false },
                modifier = Modifier.padding(padding),
            )
        } else if (activeSearchPage == SearchPage.NAME) {
            // 확정한 제품명과 상세 결과를 구분할 품목기준코드
            val (name, itemSeq) = requireNotNull(drugNameRequest)
            DrugPermitResultScreen(
                query = name,
                onBack = closeSearchPage,
                modifier = Modifier.padding(padding),
                preferredItemSeq = itemSeq,
            )
        } else if (activeSearchPage == SearchPage.APPEARANCE) {
            PillAppearanceSearchScreen(
                onBack = closeSearchPage,
                modifier = Modifier.padding(padding),
            )
        } else {
            tabStateHolder.SaveableStateProvider(selectedTab.name) {
                when (selectedTab) {
                    MainTab.HOME -> HomeScreen(
                        uiState = uiState,
                        onDateSelected = onDateSelected,
                        onDatePicked = onDatePicked,
                        onAddMedication = { addingMedication = true },
                        onEditMedication = { medication ->
                            editingRecordId = medication.recordId
                            onEditMedication(medication)
                        },
                        onDeleteMedication = onDeleteMedication,
                        onRetry = onHomeRetry,
                        onTakenChanged = onTakenChanged,
                        loadMedicationScheduleDetails = loadMedicationScheduleDetails,
                        findSearchableMedicines = findSearchableMedicines,
                        onOpenDrugDetail = { name, itemSeq -> homeDrugPermitRequest = name to itemSeq },
                        onOpenSettings = { showingSettings = true },
                        onTodayClick = onTodayClick,
                        onDateScrollRequestHandled = onDateScrollRequestHandled,
                        onRecordScrollRequestHandled = onRecordScrollRequestHandled,
                        reminderPermissionNotice = reminderPermissionNotice,
                        listState = homeListState,
                        modifier = Modifier.padding(padding).testTag("home_screen"),
                    )
                    MainTab.SEARCH -> {
                        SearchScreen(
                            onSearchByName = {
                                searchPage = null
                                drugNameQuery = ""
                            },
                            onSearchByAppearance = { searchPage = SearchPage.APPEARANCE },
                            modifier = Modifier.padding(padding),
                        )
                        if (showDrugNameDialog) {
                            DrugNameSearchDialog(
                                query = requireNotNull(drugNameQuery),
                                onQueryChange = { drugNameQuery = it },
                                onSearch = { name, itemSeq ->
                                    drugNameQuery = null
                                    drugNameRequest = name to itemSeq
                                    searchPage = SearchPage.NAME
                                },
                                onDismiss = { drugNameQuery = null },
                            )
                        }
                    }
                    MainTab.HISTORY -> HistoryScreen(
                        uiState = historyUiState,
                        onMonthChanged = onHistoryMonthChanged,
                        onRetry = onHistoryRetry,
                        onDateSelected = onHistoryDateSelected?.let { select ->
                            { date ->
                                select(date)
                                selectedTab = MainTab.HOME
                                onDestinationSelected(MainTab.HOME)
                            }
                        },
                        onRecordSelected = { record ->
                            onHistoryRecordSelected(record)
                            selectedTab = MainTab.HOME
                            onDestinationSelected(MainTab.HOME)
                        },
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }
    }
}

/**
 * 프리뷰에서 화면 전환과 팝업을 확인하는 호스트. 목록은 메모리에만 보관한다.
 * 실행 앱은 실제 DB를 관찰하는 MedicationRoot를 사용한다.
 */
// Studio 프리뷰에서 홈·기록·검색의 UI를 샘플 상태로 확인한다.
@Composable
internal fun MedicationUiDemo() {
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    val context = LocalContext.current
    // 일수
    val days = remember { demoDays() }
    // 사용자가 선택한 날짜의 DB 조회 키
    var selectedDateKey by rememberSaveable { mutableStateOf(days[30].item.dateKey) }
    // 프리뷰에서 날짜별로 관리하는 예시 약 목록
    val medicationsByDate = remember { mutableStateMapOf<String, List<MedicationUiItem>>() }
    // 복약 항목 목록
    val medications = medicationsByDate[selectedDateKey].orEmpty()
    // 기록 화면 초기 진입의 기기 기준 연월
    val currentHistoryMonth = remember { HistoryMonth.current() }
    // 기록 연도
    var historyYear by rememberSaveable { mutableIntStateOf(currentHistoryMonth.year) }
    // 기록 월
    var historyMonth by rememberSaveable { mutableIntStateOf(currentHistoryMonth.month) }
    // 기록 UI 상태
    val historyUiState = remember(historyYear, historyMonth) {
        HistoryUiState(HistoryMonth(historyYear, historyMonth))
    }

    MedicationApp(
        uiState = HomeUiState(
            dates = days.map { it.item },
            selectedDateKey = selectedDateKey,
            selectedDateLabel = days.firstOrNull { it.item.dateKey == selectedDateKey }?.label ?: selectedDateKey,
            medications = medications,
        ),
        onDateSelected = { selectedDateKey = it.dateKey },
        onAddMedication = { form ->
            // 프리뷰에서만 입력 폼의 저장 결과를 메모리 목록으로 표시한다.
            medicationsByDate[selectedDateKey] = medications + form.times.map { time ->
                MedicationUiItem(id = UUID.randomUUID().toString(), name = form.name,
                    timeLabel = time.displayLabel(context), doseLabel = context.getString(R.string.ingredient_count, form.medicines.size))
            }
        },
        onEditMedication = { updated ->
            medicationsByDate[selectedDateKey] = medications.map { if (it.id == updated.id) updated else it }
        },
        onDeleteMedication = { id ->
            medicationsByDate[selectedDateKey] = medications.filterNot { it.id == id }
        },
        historyUiState = historyUiState,
        onHistoryMonthChanged = { month ->
            historyYear = month.year
            historyMonth = month.month
        },
    )
}

private data class DemoDay(/* 항목 */ val item: DateSelectorItem, /* 화면 표시 문구 */ val label: String)

// 프리뷰 홈의 가로 날짜 줄에 넣을 날짜 목록을 만든다.
private fun demoDays(): List<DemoDay> {
    // 달력
    val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -30) }
    // 조회·저장에 쓰는 키 형식
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    // 요일 형식
    val weekdayFormat = SimpleDateFormat("E", Locale.KOREAN)
    // 화면 표시 문구 형식
    val labelFormat = SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREAN)
    return List(61) {
        DemoDay(
            DateSelectorItem(keyFormat.format(calendar.time), weekdayFormat.format(calendar.time),
                calendar.get(Calendar.DAY_OF_MONTH)),
            labelFormat.format(calendar.time),
        ).also { calendar.add(Calendar.DAY_OF_MONTH, 1) }
    }
}

// Android Studio에서 앱의 기본 화면 구성을 보여 준다.
@Preview(name = "화면 전환 및 팝업 확인", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun MedicationAppPreview() {
    MaterialTheme { MedicationUiDemo() }
}
