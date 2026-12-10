package com.example.personal_medication_record.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.personal_medication_record.ui.history.HistoryViewModel
import com.example.personal_medication_record.ui.home.HomeViewModel

/** 실행 앱의 호스트. 홈과 기록 캘린더는 Room 관찰 결과만 사용한다. */
// 앱 실행 시 Home·History ViewModel의 상태와 이벤트를 Compose 화면에 연결하고 화면 복귀를 처리한다.
@Composable
fun MedicationRoot(
    // 홈 화면의 날짜·복약 목록 상태와 액션을 관리하는 Hilt ViewModel
    homeViewModel: HomeViewModel,
    // 기록 화면의 월별 달력·통계·최근 복용 기록을 관리하는 Hilt ViewModel
    historyViewModel: HistoryViewModel,
    // 알림 권한이 해제됐을 때 홈 상단에 표시할 안내 배너 슬롯
    reminderPermissionNotice: (@Composable () -> Unit)? = null,
) {
    // 홈
    val home by homeViewModel.state.collectAsStateWithLifecycle()
    // 기록
    val history by historyViewModel.state.collectAsStateWithLifecycle()
    // 홈 동작 오류를 안내하는 스낵바 상태
    val snackbar = remember { SnackbarHostState() }
    // 동작 오류
    val actionError by homeViewModel.actionError.collectAsStateWithLifecycle()
    // 약 저장 후 홈의 표시 범위를 갱신한다. 기록 화면은 Room 변경을 관찰한다.
    val refreshIntakes = remember(homeViewModel) { homeViewModel::retry }
    LaunchedEffect(actionError) {
        actionError?.let {
            snackbar.showSnackbar(it)
            homeViewModel.clearActionError()
        }
    }
    // 수명 주기 소유자
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, refreshIntakes, historyViewModel) {
        // 시스템 또는 화면 상태 변경을 받아 처리하는 관찰자
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshIntakes()
                historyViewModel.refreshDate()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    MedicationApp(
        uiState = home,
        onDateSelected = homeViewModel::selectDate,
        onDatePicked = homeViewModel::pickDate,
        onAddMedication = { refreshIntakes() },
        onMedicationUpdated = refreshIntakes,
        onDeleteMedication = homeViewModel::deleteMedication,
        onHomeRetry = homeViewModel::retry,
        onTodayClick = homeViewModel::selectToday,
        onDateScrollRequestHandled = homeViewModel::onDateScrollRequestHandled,
        onRecordScrollRequestHandled = homeViewModel::onRecordScrollRequestHandled,
        onHistoryRecordSelected = { homeViewModel.openRecord(it.dateKey, it.id) },
        onHistoryDateSelected = homeViewModel::openHistoryDate,
        onTakenChanged = homeViewModel::setTaken,
        loadMedicationScheduleDetails = homeViewModel::loadMedicationScheduleDetails,
        findSearchableMedicines = homeViewModel::findSearchableMedicines,
        snackbarHostState = snackbar,
        historyUiState = history,
        onHistoryMonthChanged = historyViewModel::selectMonth,
        onHistoryRetry = historyViewModel::retry,
        reminderPermissionNotice = reminderPermissionNotice,
    )
}
