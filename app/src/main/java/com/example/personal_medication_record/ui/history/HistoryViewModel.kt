package com.example.personal_medication_record.ui.history

import android.content.Context
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationRepository
import com.example.personal_medication_record.domain.medication.MedicationOccurrence
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import com.example.personal_medication_record.ui.medication.MedicationTime
import com.example.personal_medication_record.ui.medication.doseUnitLabel
import com.example.personal_medication_record.ui.medication.intakeTimeLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    // 기록 화면에 필요한 날짜별 집계와 최근 회차를 공급하는 Room 저장소.
    private val repository: MedicationRepository,
    // 저장된 상태
    private val savedState: SavedStateHandle,
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    // SavedStateHandle에 보존하는 연월 선택 키
    private val monthKey = savedState.getStateFlow("history_selected_month", HistoryMonth.current().key())
    // 선택한 월
    private val selectedMonth = monthKey.map(::historyMonth).distinctUntilChanged()
    // 기록 화면의 월별 및 최근 회차 조회를 다시 시작하는 신호.
    private val reload = MutableStateFlow(0)
    // 앱 복귀 시 기기 시각을 다시 읽고 다음 자정 예약을 조정한다.
    private val dateRefresh = MutableStateFlow(0)
    // 마지막 불러온
    private var lastLoaded: HistoryUiState? = null
    // 마지막 최근
    private var lastRecent: RecentIntakesState? = null
    private var lastMedicationLists: HistoryMedicationLists? = null

    // 월별 복용 집계에 적용할 기기 현지 날짜 키
    private val asOfDate = dateRefresh.flatMapLatest {
        // 현재 날짜를 확인해 자정 이후 월별 집계 날짜를 갱신한다.
        flow {
            while (currentCoroutineContext().isActive) {
                // 현지 날짜와 다음 자정까지의 대기 시간을 계산하는 현재 시각.
                val now = System.currentTimeMillis()
                emit(MedicationSchedule.dateAt(now))
                delay((MedicationSchedule.nextMidnightAfter(now) - now).coerceAtLeast(1).milliseconds)
            }
        }
    }.distinctUntilChanged().shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    // 월별 복용 상태 조회 결과를 전달하는 흐름
    private val monthly = combine(selectedMonth, asOfDate, reload) { month, date, _ -> month to date }
        .flatMapLatest { (month, date) ->
            repository.observeMonthlyIntakeSummaries(month.year, month.month, date)
                .map { rows ->
                    HistoryUiState(month, rows.associate { row ->
                        row.date.takeLast(2).toInt() to DailyMedicationSummary(row.scheduledDoses, row.takenDoses)
                    }).also { lastLoaded = it }
                }
                .onStart {
                    // 다른 월의 결과를 재사용하지 않는다. 같은 월 재조회 시에는 기존 표시를 유지한다.
                    emit(lastLoaded?.takeIf { it.displayedMonth == month } ?: HistoryUiState(month, isLoading = true))
                }
                .catch { error ->
                    Log.e("MedicationHistory", "Could not load monthly intake history", error)
                    emit((lastLoaded?.takeIf { it.displayedMonth == month } ?: HistoryUiState(month))
                        .copy(loadError = context.getString(R.string.history_load_error)))
                }
        }

    // 선택 월을 이 Flow의 키로 사용하지 않는다. 달력 이동 시에도 목록과 구독을 유지한다.
    private val recent = reload.flatMapLatest {
        repository.observeRecentIntakes()
            .map { rows -> RecentIntakesState(rows.map { it.toHistoryItem(context) }).also { lastRecent = it } }
            .onStart { emit(lastRecent ?: RecentIntakesState(isLoading = true)) }
            .catch { error ->
                Log.e("MedicationHistory", "Could not load recent intake history", error)
                emit((lastRecent ?: RecentIntakesState()).copy(error = context.getString(R.string.recent_intakes_error)))
            }
    }

    // 개별 약 이름 목록은 캘린더의 선택 월과 독립적으로 관찰한다.
    private val medicationLists = combine(asOfDate, reload) { date, _ -> date }
        .flatMapLatest { date ->
            repository.observeMedicationNames(date)
                .map { medications ->
                    val (current, previous) = medications.partition { it.isCurrent }
                    HistoryMedicationLists(current.map { it.name }, previous.map { it.name })
                        .also { lastMedicationLists = it }
                }
                .onStart { emit(lastMedicationLists ?: HistoryMedicationLists(isLoading = true)) }
                .catch { error ->
                    Log.e("MedicationHistory", "Could not load medication names", error)
                    emit((lastMedicationLists ?: HistoryMedicationLists())
                        .copy(loadError = context.getString(R.string.history_medications_error)))
                }
        }

    // 복약 기록에 사용하는 상태
    val state = combine(monthly, recent, medicationLists) { month, latest, lists ->
        month.copy(
            recentIntakes = latest.items,
            isLoadingRecent = latest.isLoading,
            recentLoadError = latest.error,
            medicationLists = lists,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000),
        HistoryUiState(historyMonth(monthKey.value), isLoading = true, isLoadingRecent = true,
            medicationLists = HistoryMedicationLists(isLoading = true)))

    // 캘린더 월 이동 버튼에서 받은 연월을 저장해 해당 월의 Room 조회를 갱신한다.
    fun selectMonth(
        // 새로 표시할 기록 캘린더의 연월
        month: HistoryMonth,
    ) { savedState["history_selected_month"] = month.key() }

    // 앱 복귀 시 날짜 변경 여부를 확인해 월별 조회 기준일과 다음 자정 대기를 갱신한다.
    fun refreshDate() { dateRefresh.value++ }

    // 기록 화면에서 읽기에 실패했을 때 월별 기록과 최근 복용 목록의 조회를 다시 시도한다.
    fun retry() {
        refreshDate()
        reload.value++
    }
}

private data class RecentIntakesState(
    // 월과 관계없이 최근에 복용 완료한 회차를 표시하는 목록.
    val items: List<HistoryIntakeItem> = emptyList(),
    // 로딩 여부
    val isLoading: Boolean = false,
    // 최근 복용 기록을 가져오지 못했을 때 표시할 문구.
    val error: String? = null,
)

// 선택 월을 SavedStateHandle에 저장할 연월 키로 변환한다.
private fun HistoryMonth.key(): String = String.format(Locale.ROOT, "%04d-%02d", year, month)

// 복원한 연월 키를 기록 화면이 사용하는 월 모델로 바꾼다.
private fun historyMonth(
    // SavedStateHandle에 저장된 연월 문자열 키(yyyy-MM)
    key: String,
): HistoryMonth = HistoryMonth(key.substring(0, 4).toInt(), key.substring(5, 7).toInt())

// 최근 기록에서 사용할 이름·용량·예정 시간·실제 완료 시간 문구를 만든다.
private fun MedicationOccurrence.toHistoryItem(
    // 날짜·시각·단위 문자열 리소스를 불러올 안드로이드 컨텍스트
    context: Context,
): HistoryIntakeItem {
    // 해석한 날짜
    val parsedDate = requireNotNull(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }.parse(date))
    return HistoryIntakeItem(key, name,
        SimpleDateFormat(context.getString(R.string.recent_date_pattern), Locale.KOREAN).format(parsedDate),
        MedicationTime(time.substring(0, 2).toInt(), time.substring(3, 5).toInt()).displayLabel(context),
        items.joinToString(" · ") {
            context.getString(
                R.string.history_item_dose, it.name,
                BigDecimal.valueOf(it.amount).stripTrailingZeros().toPlainString(), context.doseUnitLabel(it.unit),
            )
        },
        isTaken, dateKey = date, takenTimeLabel = if (isTaken) intakeTimeLabel(context, takenAt, date) else null)
}
