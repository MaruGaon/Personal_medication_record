package com.example.personal_medication_record.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.home.components.AddMedicationButton
import com.example.personal_medication_record.ui.home.components.DateSelector
import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import com.example.personal_medication_record.ui.home.components.DateSelectorScrollRequest
import com.example.personal_medication_record.ui.home.components.MedicationCard
import com.example.personal_medication_record.ui.localizedContentDescription
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.launch

/** DB 조회/저장은 호출부의 책임이며, 화면은 전달받은 상태를 그리고 사용자 이벤트만 전달한다. */
// 홈 날짜 줄과 약 목록, 길게 누르기로 여는 복약 상세를 표시한다.
@Composable
fun HomeScreen(
    // 홈 화면에 표시할 날짜 목록, 선택 날짜, 약 목록, 로딩·오류 상태
    uiState: HomeUiState,
    // 상단 가로 날짜 줄에서 날짜를 탭했을 때 선택 날짜를 변경하는 콜백
    onDateSelected: (DateSelectorItem) -> Unit,
    // 하단 '약 추가하기' 버튼을 눌렀을 때 약 추가 화면으로 이동하는 콜백
    onAddMedication: () -> Unit,
    // 복약 상세 팝업에서 '수정하기'를 눌렀을 때 약 수정 화면으로 이동하는 콜백
    onEditMedication: (MedicationUiItem) -> Unit,
    // 약 카드 스와이프 삭제 확인 팝업에서 삭제를 확정했을 때 카드 ID를 전달하는 콜백
    onDeleteMedication: (String) -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 홈 약 목록 LazyColumn의 스크롤 상태(상위 호스트에서 유지)
    listState: LazyListState = rememberLazyListState(),
    // 약 목록 조회 실패 시 '다시 시도' 버튼을 눌렀을 때 재조회를 요청하는 콜백
    onRetry: () -> Unit = {},
    // 오늘 약 카드를 탭했을 때 (선택 카드, 변경할 복용 완료 여부)를 전달하는 콜백
    onTakenChanged: ((MedicationUiItem, Boolean) -> Unit)? = null,
    // 상단 '오늘' 텍스트를 탭했을 때 오늘 날짜로 이동·스크롤하는 콜백
    onTodayClick: (() -> Unit)? = null,
    // 가로 날짜 줄의 자동 스크롤 요청을 소비 완료했음을 ViewModel에 알리는 콜백
    onDateScrollRequestHandled: (DateSelectorScrollRequest) -> Unit = {},
    // 기록 탭에서 넘어온 특정 약 카드 스크롤 요청을 소비 완료했음을 알리는 콜백
    onRecordScrollRequestHandled: (HomeRecordScrollRequest) -> Unit = {},
    // 알림 또는 정확한 알람 권한이 꺼져 있을 때 홈 상단에 표시할 안내 배너 슬롯
    reminderPermissionNotice: (@Composable () -> Unit)? = null,
    // 날짜 텍스트를 눌러 연 달력 팝업에서 날짜를 직접 골랐을 때 호출하는 콜백
    onDatePicked: (DateSelectorItem) -> Unit = onDateSelected,
    // 복약 상세 팝업이 열릴 때 recordId로 첫 복용일과 남은 기간을 비동기 조회하는 함수
    loadMedicationScheduleDetails: (suspend (Long) -> MedicationScheduleDetails)? = null,
    // 복약 상세 팝업의 구성 약 이름 목록 중 약품 사전에 있는 항목만 검색 대상으로 조회하는 함수
    findSearchableMedicines: (suspend (List<String>) -> Map<String, MedicationDetailSearchTarget>)? = null,
    // 복약 상세 팝업에서 사전에 있는 구성 약을 탭했을 때 (제품명, 품목기준코드)로 약 상세 화면을 여는 콜백
    onOpenDrugDetail: ((String, String?) -> Unit)? = null,
    // 홈 우측 상단 옵션(톱니바퀴) 버튼을 눌렀을 때 옵션 화면으로 이동하는 콜백
    onOpenSettings: (() -> Unit)? = null,
) {
    // 상세 팝업을 열어 둔 선택 날짜의 복약 카드 ID.
    var detailsId by rememberSaveable(uiState.selectedDateKey) { mutableStateOf<String?>(null) }
    // 삭제 확인 팝업에 표시할 복약 카드의 ID
    var deletingId by rememberSaveable(uiState.selectedDateKey) { mutableStateOf<String?>(null) }
    // 어제 미복용 회차를 복용 완료로 변경하기 전 확인 팝업에 표시할 복약 카드의 ID
    var confirmingYesterdayTakenId by rememberSaveable(uiState.selectedDateKey) { mutableStateOf<String?>(null) }
    // 홈에서 날짜나 약 카드 위치로 스크롤을 실행하는 Compose 코루틴 범위.
    val scope = rememberCoroutineScope()
    // 날짜 이동 요청을 구분하는 증가 번호
    var dateRequestId by remember { mutableIntStateOf(0) }
    // 날짜 선택 줄의 이동 대상과 요청 ID
    var dateScrollRequest by remember { mutableStateOf<DateSelectorScrollRequest?>(null) }
    // 날짜 선택 팝업을 열어 두었는지 여부
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.dateScrollRequest) {
        if (uiState.dateScrollRequest != null) {
            // DB 경계로 보정된 실제 날짜를 사용하고 달력의 원래 요청은 버린다.
            dateScrollRequest = null
            if (uiState.recordScrollRequest == null) listState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(uiState.recordScrollRequest, uiState.selectedDateKey, uiState.isLoading, uiState.loadError, uiState.medications) {
        // 최근 복용 기록에서 홈 카드로 이동하기 위한 스크롤 요청.
        val request = uiState.recordScrollRequest ?: return@LaunchedEffect
        if (request.dateKey != uiState.selectedDateKey || uiState.isLoading || uiState.loadError != null) return@LaunchedEffect
        // 선택한 복용 기록이 홈 약 목록에서 차지하는 위치
        val medicationIndex = uiState.medications.indexOfFirst { it.id == request.medicationId }
        // 헤더/날짜 줄과 선택 날짜 안내 다음부터 약 카드가 시작한다.
        val firstMedication = 2 + (if (uiState.dateNotice != null) 1 else 0) +
            (if (reminderPermissionNotice != null) 1 else 0)
        withFrameNanos { }
        listState.animateScrollToItem(if (medicationIndex >= 0) firstMedication + medicationIndex else 0)
        // 목록 갱신으로 취소되지 않고 스크롤이 정상 완료된 경우에만 요청을 소비한다.
        onRecordScrollRequestHandled(request)
    }

    // 상단/날짜도 일반 item이므로 아래로 스크롤하면 사라지고 맨 위로 돌아오면 다시 보인다.
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("home_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            val isDark = LocalAppDarkTheme.current
            val glowColor = if (isDark) Color(0xFF1D3557) else Color(0xFFD7EEFF)
            Box(Modifier.fillMaxWidth().heightIn(min = 124.dp)) {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 18.dp).size(128.dp).background(
                    Brush.radialGradient(listOf(glowColor, glowColor.copy(alpha = 0f))), CircleShape))
                Image(
                    painter = painterResource(R.drawable.history_header_medicine),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp).size(116.dp),
                )
                if (onOpenSettings != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp,
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(44.dp)
                                .localizedContentDescription(stringResource(R.string.settings_open))
                                .testTag("home_open_settings"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                Column(Modifier.padding(top = 8.dp, end = 110.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.today), fontSize = 36.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.go_to_today)) {
                                if (onTodayClick != null) {
                                    // ViewModel이 오늘 이동과 스크롤 요청(uiState.dateScrollRequest)을 함께 발행한다.
                                    onTodayClick()
                                } else {
                                    // 프리뷰 등 ViewModel 없는 로컬 상태에서만 직접 오늘 날짜로 스크롤한다.
                                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Calendar.getInstance().time)
                                    uiState.dates.firstOrNull { it.dateKey == today }?.let(onDateSelected)
                                    dateScrollRequest = DateSelectorScrollRequest(today, ++dateRequestId)
                                    scope.launch { listState.animateScrollToItem(0) }
                                }
                            }.testTag("home_go_to_today"))
                    Text(uiState.selectedDateLabel, fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.choose_date)) { pickingDate = true }
                            .testTag("home_open_date_picker"))
                }
            }
        }
        item(key = "dates", contentType = "dates") {
            DateSelector(uiState.dates, uiState.selectedDateKey, onDateSelected,
                scrollRequest = uiState.dateScrollRequest ?: dateScrollRequest,
                todayDateKey = uiState.todayDateKey,
                onScrollRequestHandled = { request ->
                    if (uiState.dateScrollRequest == request) {
                        dateScrollRequest = null
                        onDateScrollRequestHandled(request)
                    } else if (dateScrollRequest == request) dateScrollRequest = null
                })
        }
        if (reminderPermissionNotice != null) {
            item(key = "reminder_permissions", contentType = "status") {
                reminderPermissionNotice()
            }
        }
        uiState.dateNotice?.let { message ->
            item(key = "date_notice", contentType = "status") {
                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("home_date_notice"))
            }
        }
        if (uiState.isLoading) {
            item(key = "loading", contentType = "status") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.home_loading))
                }
            }
        }
        uiState.loadError?.let { message ->
            item(key = "load_error", contentType = "status") {
                Column {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        if (!uiState.isLoading && uiState.loadError == null && uiState.medications.isEmpty()) {
            item(key = "empty_medications", contentType = "status") {
                Text(stringResource(R.string.home_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("home_empty_medications"))
            }
        }
        items(
            items = uiState.medications,
            key = { "medication:${it.id}" },
            contentType = { if (uiState.canModifyMedications && !it.isArchived) "medication_swipeable" else "medication_static" },
        ) { medication ->
            MedicationCard(
                medication = medication,
                onLongClick = { detailsId = medication.id },
                onSwipeDelete = if (uiState.canModifyMedications && !medication.isArchived) ({ deletingId = medication.id }) else null,
                // 날짜 전환 시 이전 카드가 fadeOut으로 겹쳐 보이지 않도록 페이드 애니메이션은 끄고, 상태 변경 가능한 날의 자리 이동만 유지한다.
                modifier = if (uiState.canChangeIntakeStatus || uiState.canMarkYesterdayTaken) {
                    Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                } else {
                    Modifier
                },
                onTakenChanged = when {
                    onTakenChanged == null || medication.isArchived -> null
                    uiState.canChangeIntakeStatus -> { taken: Boolean -> onTakenChanged(medication, taken) }
                    uiState.canMarkYesterdayTaken && !medication.isTaken -> { taken: Boolean ->
                        if (taken) confirmingYesterdayTakenId = medication.id
                    }
                    else -> null
                },
                isChangingStatus = medication.recordId?.let { it in uiState.changingRecordIds } == true,
            )
        }
        // 빈 목록에서도 이 항목은 항상 존재한다.
        item(key = "add_medication", contentType = "add_medication") {
            AddMedicationButton(onClick = onAddMedication)
        }
    }

    if (pickingDate) {
        HomeDatePickerDialog(
            selectedDateKey = uiState.selectedDateKey,
            onDatePicked = { date ->
                pickingDate = false
                onDatePicked(date)
                // ViewModel의 pickDate가 연결된 경우 비동기 경계 보정 후 uiState.dateScrollRequest로 단일 스크롤한다.
                if (onDatePicked === onDateSelected) {
                    dateScrollRequest = DateSelectorScrollRequest(date.dateKey, ++dateRequestId)
                    scope.launch { listState.animateScrollToItem(0) }
                }
            },
            onDismiss = { pickingDate = false },
        )
    }

    uiState.medications.firstOrNull { it.id == detailsId }?.let { medication ->
        // 선택 회차나 오늘 날짜가 바뀌면 다시 읽고, 팝업을 닫으면 조회를 취소한다.
        val recordId = medication.recordId
        val schedule by produceState<MedicationScheduleDetails?>(
            null, recordId, medication.takenTimeLabel, uiState.todayDateKey, loadMedicationScheduleDetails,
        ) {
            value = null
            if (recordId != null && loadMedicationScheduleDetails != null) {
                value = loadMedicationScheduleDetails(recordId)
            }
        }
        // 구성 약 중 약품 사전에 존재하는 항목만 상세 정보 화면 이동 대상으로 조회한다.
        val detailNames = remember(medication.detailItems) { medication.detailItems.map { it.name } }
        val searchableMedicines by produceState(
            emptyMap(), detailNames, findSearchableMedicines,
        ) {
            value = if (findSearchableMedicines != null && detailNames.isNotEmpty()) {
                findSearchableMedicines(detailNames)
            } else {
                emptyMap()
            }
        }
        // 선택 날짜가 오늘 이후이고 보관(삭제)된 약이 아닐 때만 수정·삭제를 허용한다.
        val canModify = uiState.canModifyMedications && !medication.isArchived
        HomeMedicationDetailsDialog(
            medication = medication,
            schedule = schedule,
            isLoading = schedule == null && recordId != null && loadMedicationScheduleDetails != null,
            canEdit = canModify,
            searchableMedicines = searchableMedicines,
            onDismiss = { detailsId = null },
            onEdit = {
                if (canModify) {
                    detailsId = null
                    onEditMedication(medication)
                }
            },
            onOpenDrugDetail = onOpenDrugDetail,
        )
    }

    uiState.medications.firstOrNull { it.id == confirmingYesterdayTakenId }
        ?.takeIf { uiState.canMarkYesterdayTaken && !it.isArchived && !it.isTaken && onTakenChanged != null }
        ?.let { medication ->
            AlertDialog(
                onDismissRequest = { confirmingYesterdayTakenId = null },
                title = { Text(stringResource(R.string.confirm_yesterday_taken_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.confirm_yesterday_taken_message,
                            medication.name,
                            medication.timeLabel,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmingYesterdayTakenId = null
                            onTakenChanged?.invoke(medication, true)
                        },
                    ) { Text(stringResource(R.string.confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingYesterdayTakenId = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }

    uiState.medications.firstOrNull { it.id == deletingId }?.takeIf { uiState.canModifyMedications && !it.isArchived }?.let { medication ->
        // 직접 선택한 당일 미복용 회차도 삭제할지 여부
        val deleteSelectedDose = uiState.canChangeIntakeStatus && !medication.isTaken
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text(stringResource(R.string.confirm_delete)) },
            text = {
                Text(
                    if (deleteSelectedDose) {
                        stringResource(R.string.delete_today_dose, medication.name)
                    } else {
                        stringResource(R.string.delete_upcoming_doses, medication.name)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { deletingId = null; onDeleteMedication(medication.id) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// 약 카드가 있는 일반 홈 화면을 미리 보여 준다.
@Preview(name = "약 목록 있음", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun HomeScreenPreview() {
    MaterialTheme {
        HomeScreen(previewHomeState(), {}, {}, {}, {})
    }
}

// 작은 화면에서 홈 상단 제목과 일러스트의 배치를 확인한다.
@Preview(name = "홈 상단 일러스트 · 작은 화면", showBackground = true, widthDp = 320, heightDp = 640)
@Composable
private fun CompactHomeHeaderPreview() {
    MaterialTheme { HomeScreen(previewHomeState(), {}, {}, {}, {}) }
}

// 선택한 날짜에 약이 없는 홈 화면과 추가 버튼을 확인한다.
@Preview(name = "약 목록 없음", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun EmptyHomeScreenPreview() {
    MaterialTheme {
        HomeScreen(previewHomeState().copy(medications = emptyList()), {}, {}, {}, {})
    }
}

// 달력에서 DB 경계 밖 날짜를 골랐을 때 안내를 미리 보여 준다.
@Preview(name = "DB 날짜 범위 밖 선택", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun NearestDatabaseDatePreview() {
    MaterialTheme {
        HomeScreen(previewHomeState().copy(dateNotice =
            "선택한 날짜에 등록된 약이 없습니다.\n가장 가까운 기록 날짜인 2024년 8월 1일 (목)로 이동했습니다."), {}, {}, {}, {})
    }
}

// 선택일 조회 중 로딩 상태를 미리 보여 준다.
@Preview(name = "약 목록 조회 중", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun LoadingHomeScreenPreview() {
    MaterialTheme { HomeScreen(previewHomeState().copy(medications = emptyList(), isLoading = true), {}, {}, {}, {}) }
}

// DB 조회 실패와 재시도 버튼이 표시되는 화면을 확인한다.
@Preview(name = "약 목록 조회 실패", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun FailedHomeScreenPreview() {
    MaterialTheme {
        HomeScreen(previewHomeState().copy(medications = emptyList(),
            loadError = stringResource(R.string.home_load_error)), {}, {}, {}, {})
    }
}

// 오늘 날짜로 돌아가는 홈 화면 상태를 미리 확인한다.
@Preview(name = "오늘 날짜로 이동", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun GoToTodayPreview() {
    // 프리뷰에서 날짜 줄을 채우는 가짜 날짜 목록.
    val days = remember {
        // 홈 프리뷰의 날짜를 계산할 달력.
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -2) }
        // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
        val key = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        // 홈 프리뷰 날짜의 요일 표시 문구를 만드는 포맷터.
        val weekday = SimpleDateFormat("E", Locale.KOREAN)
        // 홈 화면의 선택 날짜 또는 프리뷰에서 보여 줄 날짜 문구.
        val label = SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREAN)
        List(5) {
            (DateSelectorItem(key.format(calendar.time), weekday.format(calendar.time), calendar.get(Calendar.DAY_OF_MONTH))
                to label.format(calendar.time)).also { calendar.add(Calendar.DAY_OF_MONTH, 1) }
        }
    }
    // 현재 사용자가 선택한 항목
    var selected by remember { mutableStateOf(days[1].first.dateKey) }
    MaterialTheme {
        HomeScreen(HomeUiState(days.map { it.first }, selected, days.firstOrNull { it.first.dateKey == selected }?.second ?: selected),
            onDateSelected = { selected = it.dateKey }, onAddMedication = {}, onEditMedication = {}, onDeleteMedication = {})
    }
}

// 홈의 여러 Studio 프리뷰가 공유할 날짜와 약 카드 상태를 만든다.
private fun previewHomeState() = HomeUiState(
    dates = listOf(
        DateSelectorItem("2024-07-29", "월", 29), DateSelectorItem("2024-07-30", "화", 30),
        DateSelectorItem("2024-07-31", "수", 31), DateSelectorItem("2024-08-01", "목", 1),
        DateSelectorItem("2024-08-02", "금", 2),
    ),
    selectedDateKey = "2024-08-01", selectedDateLabel = "2024년 8월 1일 (목)",
    medications = listOf(
        MedicationUiItem("1", "감기약", "오전 8:00", "1정", true, takenTimeLabel = "오전 8:05"),
        MedicationUiItem("2", "비타민", "오후 12:00", "1정", true, takenTimeLabel = "오후 12:10"),
        MedicationUiItem("3", "혈압약", "오후 6:00", "1정"),
    ),
)
