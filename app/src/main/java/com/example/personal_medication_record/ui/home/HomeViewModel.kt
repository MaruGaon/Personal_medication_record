package com.example.personal_medication_record.ui.home

import android.content.Context
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationRepository
import com.example.personal_medication_record.data.settings.AppSettingsRepository
import com.example.personal_medication_record.data.settings.HomeMedicationSortOrder
import com.example.personal_medication_record.domain.catalog.MedicationNameSearch
import com.example.personal_medication_record.domain.medication.GroupRemainingPeriod
import com.example.personal_medication_record.domain.medication.MedicationDateBounds
import com.example.personal_medication_record.domain.medication.MedicationOccurrence
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import com.example.personal_medication_record.ui.home.components.DateSelectorScrollRequest
import com.example.personal_medication_record.ui.medication.MedicationTime
import com.example.personal_medication_record.ui.medication.doseUnitLabel
import com.example.personal_medication_record.ui.medication.intakeTimeLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    // 홈의 Room 조회와 복용 상태 저장·삭제를 수행하는 저장소.
    private val repository: MedicationRepository,
    // 복약 상세 팝업의 구성 약이 약품 사전에 있는지 확인하는 검색 계약.
    private val medicationNameSearch: MedicationNameSearch,
    // 옵션 화면에서 선택한 홈 약 목록 정렬 방식을 관찰하는 설정 저장소.
    private val settingsRepository: AppSettingsRepository,
    // 저장된 상태
    private val savedState: SavedStateHandle,
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    // 오늘 날짜
    private val todayDate = MutableStateFlow(dateKey(Calendar.getInstance()))
    // 선택한 날짜
    private val selectedDate = savedState.getStateFlow("home_selected_date", todayDate.value)
    // 홈에서 앞뒤 한 달의 회차를 읽을 범위에 속하는 날짜 목록.
    private val dates = MutableStateFlow(context.homeDates(selectedDate.value))
    // 값을 바꾸면 홈 날짜 경계와 회차 범위의 Room 구독을 다시 시작한다.
    private val reload = MutableStateFlow(0)
    // 홈 가로 날짜 줄의 기준일과 달력 이동 여부를 저장한다.
    private val navigation = MutableStateFlow(initialNavigation(selectedDate.value))
    // 날짜 선택
    private val dateSelection = MutableStateFlow<HomeDateSelection?>(null)
    // 날짜를 연속 선택했을 때 이전 조회를 취소하는 작업
    private var dateSelectionJob: Job? = null
    // 날짜 이동 요청을 구분하는 증가 번호
    private var dateRequestId = 0
    // 복용 상태 저장이 진행 중인 회차 ID 집합
    private val changingRecords = MutableStateFlow<Set<Long>>(emptySet())
    // 삭제를 처리 중인 회차 ID 집합
    private val deletingRecords = mutableSetOf<Long>()
    // 복용 상태 변경과 삭제의 DB 호출 순서를 유지하는 락
    private val recordActions = Mutex()
    // 화면 동작 실패를 저장하고 사용자에게 전달하는 내부 상태
    private val mutableActionError = MutableStateFlow<String?>(null)
    // 동작 오류
    val actionError = mutableActionError.asStateFlow()
    // 재조회에 실패하거나 로딩 중일 때 재사용할 직전 범위 결과
    private var lastLoadedRange: HomeRangeCache? = null

    // DB에 남은 첫 복약 날짜와 마지막 복약 날짜
    private val dateBounds = reload.flatMapLatest {
        repository.observeHomeDateBounds().catch { error ->
            Log.e("HomeMedication", "Could not load medication date bounds", error)
            emit(MedicationDateBounds())
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MedicationDateBounds())

    // 가로 날짜 줄의 범위와 실제 약 목록 캐시 범위를 분리한다.
    private val visibleDates = combine(navigation, dateBounds, todayDate) { location, bounds, today ->
        withContext(Dispatchers.Default) { context.visibleHomeDates(location, bounds, today) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), dates.value)

    // 날짜 선택은 이 Flow의 키가 아니다. 범위/재시도 변경 시에만 DB 관찰을 시작한다.
    private val cachedRange = combine(dates, reload) { days, _ -> days }
        .flatMapLatest { days ->
            repository.observeHomeMedicationsInRange(days.first().item.dateKey, dayAfter(days.last().item.dateKey))
                .map { occurrences ->
                    // OCR 후보나 일정 항목을 기준별로 묶은 결과
                    val grouped = withContext(Dispatchers.Default) {
                        // 캐시에는 DB에서 조회한 예정 시각순 원본을 보관하고, 최종 정렬은 설정에 따라 적용한다.
                        occurrences.groupBy { it.date }.mapValues { (_, rows) -> rows.map { it.toHomeItem(context) } }
                    }
                    HomeRangeCache(days, grouped, loaded = true).also { lastLoadedRange = it }
                }.onStart {
                    // 앱 복귀/자정/재시도에도 이미 읽은 목록을 비우거나 로딩 화면으로 바꾸지 않는다.
                    emit(lastLoadedRange?.takeIf { it.dates == days } ?: HomeRangeCache(days))
                }.catch { error ->
                    Log.e("HomeMedication", "Could not load medication date range", error)
                    // 새 값과 비교하거나 복원할 직전 값
                    val previous = lastLoadedRange?.takeIf { it.dates == days } ?: HomeRangeCache(days)
                    emit(previous.copy(error = context.getString(R.string.home_load_error)))
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeRangeCache(dates.value))

    // 선택한 날짜와 기기 기준 오늘 날짜의 조합
    private val selectedAndToday = combine(selectedDate, todayDate) { selected, today -> selected to today }

    // 오늘·미래 날짜에서 홈 카드 하단에 표시할 선택 날짜 기준 활성 약 묶음별 남은 기간 문구 맵
    private val remainingPeriodsByGroup = combine(selectedAndToday, reload) { selectionDates, _ -> selectionDates }
        .flatMapLatest { (selected, today) ->
            if (selected < today) {
                flowOf(selected to emptyMap())
            } else {
                repository.observeActiveGroupRemainingPeriods(selected)
                    .map { rows ->
                        val labels = withContext(Dispatchers.Default) {
                            buildMap {
                                for (row in rows) {
                                    context.homeCardRemainingLabel(row)?.let { put(row.groupId, it) }
                                }
                            }
                        }
                        selected to labels
                    }.catch { error ->
                        Log.w("HomeMedication", "Could not load remaining periods", error)
                        emit(selected to emptyMap())
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), selectedDate.value to emptyMap())

    // 옵션에서 선택한 홈 약 목록 정렬 방식
    private val homeSortOrder = settingsRepository.settings
        .map { it.homeMedicationSortOrder }
        .distinctUntilChanged()

    // 홈 복약 목록에 사용하는 상태
    val state = combine(selectedAndToday, dates, cachedRange, visibleDates, dateSelection) { selectionDates, days, cache, displayed, selection ->
        // date는 홈에서 선택한 날짜이고 today는 복용 전환을 허용할 기기 기준 오늘이다.
        val (date, today) = selectionDates
        // 현재 선택일이 이미 로딩한 홈 회차 범위에 포함되는지 여부.
        val cached = cache.contains(date)
        // 현재 선택 범위에서 DB 조회가 실패했을 때 홈에 표시할 메시지.
        val error = cache.error.takeIf { cache.dates == days }
        // 현재 사용자가 선택한 항목
        val selected = days.firstOrNull { it.item.dateKey == date } ?: context.homeDate(date)
        // 달력으로 직접 고른 날짜나 방금 삭제한 날짜도 선택 상태에서 사라지지 않게 한다.
        val displayedDays = if (displayed.any { it.item.dateKey == date }) displayed
            else (displayed + selected).sortedBy { it.item.dateKey }
        HomeUiState(
            dates = displayedDays.map { it.item },
            selectedDateKey = date,
            selectedDateLabel = selected.label,
            medications = if (cached) cache.itemsByDate[date].orEmpty() else emptyList(),
            isLoading = !cached && error == null,
            loadError = error,
            dateNotice = selection?.takeIf { it.date == date }?.notice,
            dateScrollRequest = selection?.takeIf { it.date == date }?.scrollRequest,
            recordScrollRequest = selection?.takeIf { it.date == date }?.recordScrollRequest,
            canChangeIntakeStatus = date == today,
            canMarkYesterdayTaken = date == shiftDays(today, -1),
            canModifyMedications = date >= today,
            todayDateKey = today,
        )
    }.combine(changingRecords) { ui, changing ->
        ui.copy(changingRecordIds = changing)
    }.combine(remainingPeriodsByGroup) { ui, (remainingDate, remaining) ->
        val isTodayOrFuture = ui.todayDateKey?.let { ui.selectedDateKey >= it } == true
        if (!isTodayOrFuture || remainingDate != ui.selectedDateKey || remaining.isEmpty() || ui.medications.isEmpty()) ui
        else ui.copy(
            medications = ui.medications.map { item ->
                val label = item.groupId?.takeIf { !item.isArchived }?.let { remaining[it] }
                if (label == item.remainingPeriodLabel) item else item.copy(remainingPeriodLabel = label)
            },
        )
    }.combine(homeSortOrder) { ui, sortOrder ->
        if (sortOrder == HomeMedicationSortOrder.SCHEDULED_TIME || ui.medications.size <= 1) ui
        else ui.copy(medications = ui.medications.sortedBy { it.isTaken })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000),
        HomeUiState(dates.value.map { it.item }, selectedDate.value,
            dates.value.first { it.item.dateKey == selectedDate.value }.label,
            isLoading = true, todayDateKey = todayDate.value))

    // 홈 날짜 줄에서 누른 날짜를 그대로 선택하고 범위 내 약 목록을 보여 준다.
    fun selectDate(
        // 사용자가 가로 날짜 줄에서 선택한 날짜 항목
        date: DateSelectorItem,
    ) {
        dateSelectionJob?.cancel()
        applyDateSelection(date.dateKey)
    }

    // 홈 달력으로 고른 날짜를 실제 DB 첫날·마지막 날에 따라 보정한 뒤 표시한다.
    fun pickDate(
        // 달력 팝업에서 사용자가 직접 선택한 날짜 항목
        date: DateSelectorItem,
    ) {
        // 달력에서 오늘을 골라도 DB 경계로 보정하지 않는다.
        if (date.dateKey == dateKey(Calendar.getInstance())) {
            selectToday()
            return
        }
        dateSelectionJob?.cancel()
        dateSelectionJob = viewModelScope.launch {
            try {
                // 선택일 보정이나 날짜 줄 구성에 쓰는 DB 첫·마지막 활성 회차 날짜.
                val bounds = repository.getHomeDateBounds()
                // 오늘 날짜의 현지 DB 키. 홈의 선택과 당일 상태 변경 허용에 사용한다.
                val today = dateKey(Calendar.getInstance())
                // 입력값과 현재 조건을 확인해 실제로 사용할 대상
                val target = when {
                    // 항상 표시하는 오늘 이전 2일도 빈 날짜 그대로 선택할 수 있다.
                    date.dateKey in shiftDays(today, -2)..today -> date.dateKey
                    bounds.firstDate != null && date.dateKey < bounds.firstDate -> bounds.firstDate
                    bounds.lastDate != null && date.dateKey > bounds.lastDate -> bounds.lastDate
                    bounds.firstDate == null && bounds.lastDate == null -> {
                        // 빈 DB에서 수만 개 날짜 리스트가 생성되지 않도록 기본 탐색 범위를 전후 1개월로 제한한다.
                        val emptyMin = shiftMonth(today, -1)
                        val emptyMax = shiftDays(today, 30)
                        date.dateKey.coerceIn(emptyMin, emptyMax)
                    }
                    else -> date.dateKey
                }
                // 달력에서 고른 날짜가 DB 범위를 벗어난 경우 표시할 안내
                val notice = if (target != date.dateKey) {
                    context.getString(
                        R.string.home_closest_date, context.homeDate(date.dateKey).label, context.homeDate(target).label,
                    )
                } else null
                applyDateSelection(target, notice, scrollToDate = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("HomeMedication", "Could not select medication date", error)
                mutableActionError.value = context.getString(R.string.home_date_error)
            }
        }
    }

    // 날짜 줄과 달력 선택이 공유한다. 필요하면 캐시 범위를 옮기고 스크롤 이벤트와 선택 상태를 갱신한다.
    private fun applyDateSelection(
        // 선택 상태로 적용할 날짜 키(yyyy-MM-dd)
        date: String,
        // 날짜 경계 보정 시 홈 상단에 표시할 안내 문구(없으면 null)
        notice: String? = null,
        // 가로 날짜 줄을 선택 날짜로 자동 스크롤할지 여부
        scrollToDate: Boolean = false,
    ) {
        // 가로 날짜 줄을 확장해야 하는지 확인한다.
        val outsideVisibleRange = visibleDates.value.none { it.item.dateKey == date }
        if (outsideVisibleRange) navigation.value = HomeDateNavigation(date, custom = true)
        // 과거 날짜 줄이 길어도 약 목록은 선택일 앞뒤 한 달씩만 조회한다.
        if (dates.value.none { it.item.dateKey == date }) dates.value = context.homeDates(date)
        dateSelection.value = HomeDateSelection(
            date = date,
            notice = notice,
            scrollRequest = if (scrollToDate || outsideVisibleRange) {
                DateSelectorScrollRequest(date, ++dateRequestId)
            } else null,
        )
        savedState["home_selected_date"] = date
    }

    // 날짜 줄이 지정일로 이동한 뒤 소비한 이벤트를 지운다.
    fun onDateScrollRequestHandled(
        // 가로 날짜 줄에서 스크롤을 완료해 소비할 요청 객체
        request: DateSelectorScrollRequest,
    ) {
        // 이번 변경이나 비교에 사용하는 현재 값
        val current = dateSelection.value ?: return
        if (current.scrollRequest == request) dateSelection.value = current.copy(scrollRequest = null)
    }

    // 기록 캘린더에서 고른 날짜를 그대로 열고 홈 날짜 줄을 해당 위치로 이동한다.
    fun openHistoryDate(
        // 기록 화면 캘린더에서 선택해 홈으로 이동할 날짜 키(yyyy-MM-dd)
        date: String,
    ) {
        dateSelectionJob?.cancel()
        applyDateSelection(date, scrollToDate = true)
    }

    // 최근 복용 목록에서 선택한 회차의 날짜로 이동하고 해당 카드에 스크롤을 요청한다.
    fun openRecord(
        // 선택한 복용 기록이 속한 날짜 키(yyyy-MM-dd)
        date: String,
        // 홈 목록에서 스크롤해 보여 줄 복약 카드 식별자
        medicationId: String,
    ) {
        dateSelectionJob?.cancel()
        // DB에서 선택한 실제 기록의 날짜를 그대로 사용한다. 일반 달력의 경계 보정은 적용하지 않는다.
        if (visibleDates.value.none { it.item.dateKey == date }) navigation.value = HomeDateNavigation(date, custom = true)
        if (dates.value.none { it.item.dateKey == date }) dates.value = context.homeDates(date)
        // 요청 식별자
        val requestId = ++dateRequestId
        dateSelection.value = HomeDateSelection(
            date = date,
            scrollRequest = DateSelectorScrollRequest(date, requestId),
            recordScrollRequest = HomeRecordScrollRequest(date, medicationId, requestId),
        )
        savedState["home_selected_date"] = date
    }

    // 홈 목록이 회차 이동 요청을 처리하면 이벤트를 지우고 없는 기록은 안내한다.
    fun onRecordScrollRequestHandled(
        // 홈 목록에서 스크롤 처리를 완료해 소비할 회차 이동 요청
        request: HomeRecordScrollRequest,
    ) {
        // 이번 변경이나 비교에 사용하는 현재 값
        val current = dateSelection.value ?: return
        if (current.recordScrollRequest != request) return
        dateSelection.value = current.copy(recordScrollRequest = null)
        if (state.value.medications.none { it.id == request.medicationId }) {
            mutableActionError.value = context.getString(R.string.home_record_missing)
        }
    }

    // 앱 복귀·자정·저장 완료 또는 재시도에서 오늘 날짜와 Room 홈 조회를 갱신한다.
    fun retry() {
        todayDate.value = dateKey(Calendar.getInstance())
        if (!navigation.value.custom) navigation.value = HomeDateNavigation(todayDate.value)
        reload.value++
    }

    // 홈 상단의 오늘 버튼에서 호출한다. 선택일과 가로 날짜 줄을 오늘로 이동한다.
    fun selectToday() {
        dateSelectionJob?.cancel()
        // 오늘 날짜의 현지 DB 키. 홈의 선택과 당일 상태 변경 허용에 사용한다.
        val today = dateKey(Calendar.getInstance())
        navigation.value = HomeDateNavigation(today)
        // 오래된 선택 날짜를 복원한 경우에도 오늘을 포함하는 범위로 돌아온다.
        if (dates.value.none { it.item.dateKey == today }) dates.value = context.homeDates(today)
        savedState["home_selected_date"] = today
        dateSelection.value = HomeDateSelection(
            date = today,
            scrollRequest = DateSelectorScrollRequest(today, ++dateRequestId),
        )
        retry()
    }

    init {
        viewModelScope.launch {
            while (isActive) {
                // 오늘 날짜와 다음 자정 갱신을 계산할 기기 시각.
                val now = System.currentTimeMillis()
                // 홈의 오늘 날짜를 다시 계산할 다음 자정의 시각(ms)
                val midnight = MedicationSchedule.nextMidnightAfter(now)
                delay((midnight - now).coerceAtLeast(1_000).milliseconds)
                retry()
            }
        }
    }

    // 상세 팝업에서 첫 실제 복용일과 기기 기준 오늘의 남은 기간을 표시한다.
    suspend fun loadMedicationScheduleDetails(
        // 첫 복용일과 남은 기간을 조회할 DB 복약 회차 고유 ID
        recordId: Long,
    ): MedicationScheduleDetails {
        // 일정 요약 조회에 실패했을 때 대신 표시할 안내 문구
        val unavailable = context.getString(R.string.medication_load_short_error)
        // 실패 시 반환할 기본 상세 정보 모델
        val unavailableDetails = MedicationScheduleDetails(unavailable, unavailable)
        return try {
            // 남은 기간 계산의 기준이 되는 기기 현지 오늘 날짜
            val today = MedicationSchedule.dateAt(System.currentTimeMillis())
            // 선택한 회차가 속한 약 묶음의 첫 복용 시각·마지막 예정일·완료 수 요약
            val schedule = repository.getScheduleOverview(recordId, today) ?: return unavailableDetails
            // 화면 표시용 날짜 문자열 포맷터
            val dateLabel = SimpleDateFormat(context.getString(R.string.home_date_pattern), Locale.KOREAN)
            // 해당 약 묶음의 최초 실제 복용일 문구(이력이 없으면 미복용 안내)
            val firstTakenDate = schedule.firstTakenAt?.let { dateLabel.format(Date(it)) }
                ?: context.getString(R.string.home_details_first_taken_missing)
            // 삭제·반복·완료·남은 기간 여부에 따라 상세 팝업에 표시할 남은 기간 문구
            val remainingPeriod = when {
                schedule.deletedAt != null -> context.getString(R.string.home_details_period_ended)
                schedule.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS ->
                    context.getString(R.string.home_details_period_ongoing)
                schedule.totalIntakeCount?.let { schedule.completedIntakeCount >= it } == true ->
                    context.getString(R.string.taken)
                schedule.lastPendingDate != null -> context.remainingPeriodLabel(today, schedule.lastPendingDate)
                else -> context.getString(R.string.no_intake_schedule)
            }
            MedicationScheduleDetails(firstTakenDate, remainingPeriod)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("HomeMedication", "Could not load medication schedule details", error)
            unavailableDetails
        }
    }

    // 복약 상세 팝업의 구성 약 중 약품 사전에 정확히 일치하는 약만 상세 검색 대상으로 반환한다.
    suspend fun findSearchableMedicines(
        // 약품 사전에서 일치 여부를 확인할 구성 약 이름 목록
        names: List<String>,
    ): Map<String, MedicationDetailSearchTarget> {
        val uniqueNames = names.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        if (uniqueNames.isEmpty()) return emptyMap()
        return try {
            buildMap {
                for (name in uniqueNames) {
                    val matches = medicationNameSearch.exactMatches(name)
                    if (matches.isEmpty()) continue
                    val target = if (matches.size == 1) {
                        MedicationDetailSearchTarget(matches[0].name, matches[0].itemSeq)
                    } else {
                        val exactRaw = matches.filter { it.name.trim() == name }
                        if (exactRaw.size == 1) {
                            MedicationDetailSearchTarget(exactRaw[0].name, exactRaw[0].itemSeq)
                        } else {
                            val searchName = matches[0].name.substringBefore('(').trim().ifEmpty { matches[0].name }
                            MedicationDetailSearchTarget(searchName, null)
                        }
                    }
                    put(name, target)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("HomeMedication", "Could not resolve searchable medicines from catalog", error)
            emptyMap()
        }
    }

    // 오늘(양방향) 또는 어제(미복용→복용 완료) 카드의 복용 상태를 바꿀 때 실제 버튼 시각을 Room에 전달하고 중복 저장을 막는다.
    fun setTaken(
        // 복용 상태를 변경할 홈 복약 카드 항목
        medication: MedicationUiItem,
        // 저장할 복용 완료 여부(true: 복용 완료, false: 미복용)
        taken: Boolean,
    ) {
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = medication.recordId ?: return
        // IO 작업이 대기하더라도 완료 시각은 실제 버튼을 누른 순간으로 저장한다.
        val changedAt = System.currentTimeMillis()
        val today = MedicationSchedule.dateAt(changedAt)
        val yesterday = MedicationSchedule.yesterdayAt(changedAt)
        val isAllowed = selectedDate.value == today ||
            (selectedDate.value == yesterday && taken && !medication.isTaken)
        if (!isAllowed) return
        if (recordId in deletingRecords || recordId in changingRecords.value) return
        changingRecords.value += recordId
        viewModelScope.launch {
            try {
                recordActions.withLock { repository.setTaken(recordId, taken, changedAt) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("HomeMedication", "Could not update intake status", error)
                mutableActionError.value = if (error is IllegalArgumentException) {
                    context.getString(R.string.home_change_status_unavailable)
                } else context.getString(R.string.home_change_status_error)
            } finally {
                changingRecords.value -= recordId
            }
        }
    }

    // 홈의 스낵바가 동작 오류를 표시한 뒤 한 번 전달한 메시지를 지운다.
    fun clearActionError() { mutableActionError.value = null }

    // 홈 삭제 확인 후 선택한 회차와 클릭 시각을 Repository에 전달해 이후 일정을 정리한다.
    fun deleteMedication(
        // 삭제 확인 팝업에서 삭제를 확정한 홈 복약 카드 식별자
        id: String,
    ) {
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = state.value.medications.firstOrNull { it.id == id }?.recordId
        if (recordId == null) {
            mutableActionError.value = context.getString(R.string.home_delete_missing)
            return
        }
        if (!deletingRecords.add(recordId)) return
        // 확인 버튼을 누른 시각을 고정해 코루틴/DB 대기 시간과 무관하게 적용한다.
        val deletedAt = System.currentTimeMillis()
        if (selectedDate.value < MedicationSchedule.dateAt(deletedAt)) {
            deletingRecords.remove(recordId)
            return
        }
        viewModelScope.launch {
            try {
                // 진행 중인 상태 변경 뒤에 삭제를 처리해 확인 이벤트를 놓치지 않는다.
                recordActions.withLock { repository.archiveMedication(recordId, deletedAt) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("HomeMedication", "Could not archive medication", error)
                mutableActionError.value = context.getString(R.string.home_delete_error)
            } finally {
                deletingRecords.remove(recordId)
            }
        }
    }
}

private data class HomeDate(/* 홈 복약 목록에서 사용하는 항목 */ val item: DateSelectorItem, /* 홈 복약 목록에서 사용하는 화면 표시 문구 */ val label: String)

private data class HomeDateNavigation(/* 홈 복약 목록에서 사용하는 기준점 */ val anchor: String, /* 기본 날짜 범위 대신 직접 고른 범위를 표시 중인지 여부 */ val custom: Boolean = false)

private data class HomeDateSelection(
    // 홈 약 목록과 선택 상태가 가리키는 날짜 키.
    val date: String,
    // 달력에서 범위를 벗어난 날을 골랐을 때 홈에 표시할 이동 안내.
    val notice: String? = null,
    // 스크롤 요청
    val scrollRequest: DateSelectorScrollRequest? = null,
    // 지정된 복약 회차의 카드로 스크롤하라는 요청
    val recordScrollRequest: HomeRecordScrollRequest? = null,
)

private data class HomeRangeCache(
    // 홈에서 앞뒤 한 달의 회차를 읽을 범위에 속하는 날짜 목록.
    val dates: List<HomeDate>,
    // 복약 목록을 날짜 키별로 묶은 맵
    val itemsByDate: Map<String, List<MedicationUiItem>> = emptyMap(),
    // 해당 날짜 캐시의 DB 결과를 한 번 이상 받았는지 여부.
    val loaded: Boolean = false,
    // 현재 선택 범위에서 DB 조회가 실패했을 때 홈에 표시할 메시지.
    val error: String? = null,
) {
    // 현재 메모리 캐시에 선택일의 목록을 표시할 수 있는지 판정한다.
    fun contains(
        // 캐시 범위에 포함되는지 확인할 날짜 키(yyyy-MM-dd)
        date: String,
    ): Boolean = loaded && date >= dates.first().item.dateKey && date <= dates.last().item.dateKey
}

// 오늘과 마지막 예정 날짜를 비교해 남은 달력 일수를 구한다.
private fun Context.remainingPeriodLabel(
    // 남은 기간 계산의 기준이 되는 오늘 날짜 키(yyyy-MM-dd)
    today: String,
    // 아직 복용하지 않은 마지막 예정 날짜 키(yyyy-MM-dd)
    lastDate: String,
): String {
    if (lastDate == today) return getString(R.string.home_details_period_today)
    // DST 오차 없이 정확한 달력 일수 차이를 계산하기 위한 UTC 기준 날짜 포맷터
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }
    // 마지막 예정일과 오늘 날짜의 UTC 자정 시각
    val end = requireNotNull(dateFormat.parse(lastDate))
    val start = requireNotNull(dateFormat.parse(today))
    // 오늘부터 마지막 예정일까지 남은 일수
    val days = TimeUnit.MILLISECONDS.toDays(end.time - start.time)
    // 사용자에게 표시할 마지막 예정일 포맷 문자열
    val endLabel = SimpleDateFormat(getString(R.string.home_date_pattern), Locale.KOREAN).apply {
        timeZone = dateFormat.timeZone
    }.format(end)
    return getString(R.string.home_details_period_days, days, endLabel)
}

// 홈 카드 하단 용량·종류 뒤에 붙일 짧은 남은 기간 문구를 만든다.
private fun Context.homeCardRemainingLabel(
    // 약 묶음의 총 일수·완료 횟수·남은 예정 일수 요약 정보
    period: GroupRemainingPeriod,
): String? {
    if (period.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS) {
        return getString(R.string.home_details_period_ongoing)
    }
    if (period.supplyDays == null) return null
    if (period.totalIntakeCount?.let { period.completedIntakeCount >= it } == true) return null
    return if (period.remainingScheduledDays > 0) {
        getString(R.string.home_card_remaining_days, period.remainingScheduledDays)
    } else null
}

// Room에서 읽은 회차를 홈 약 카드의 시간, 용량, 완료 시각과 상태로 변환한다.
private fun MedicationOccurrence.toHomeItem(
    // 시간·단위·문구 문자열 리소스를 불러올 안드로이드 컨텍스트
    context: Context,
): MedicationUiItem {
    // 해석한 시각
    val parsedTime = MedicationTime(time.substring(0, 2).toInt(), time.substring(3, 5).toInt())
    // 상세 팝업에 표시할 구성 약과 1회 복용량. 단일 약의 문구는 카드에서도 사용한다.
    val detailItems = items.map { item ->
        MedicationDetailItem(
            name = item.name,
            doseLabel = context.getString(
                R.string.dose_amount_and_unit,
                BigDecimal.valueOf(item.amount).stripTrailingZeros().toPlainString(),
                context.doseUnitLabel(item.unit),
            ),
        )
    }
    // 홈 회차 카드에 붙이는 1회 복용량 또는 약 종류 수 문구.
    val dose = when (detailItems.size) {
        0 -> context.getString(R.string.home_no_medication_details)
        1 -> detailItems.single().doseLabel
        else -> context.getString(R.string.ingredient_count, detailItems.size)
    }
    return MedicationUiItem(key, name, parsedTime.displayLabel(context), dose, isTaken, recordId,
        takenTimeLabel = if (isTaken) intakeTimeLabel(context, takenAt, date) else null,
        detailItems = detailItems, isArchived = isArchived, groupId = groupId)
}

// 홈 선택과 날짜 범위 계산에서 사용할 현지 날짜 키를 만든다.
private fun dateKey(
    // 날짜 키(yyyy-MM-dd)로 변환할 Calendar 객체
    calendar: Calendar,
): String = MedicationSchedule.dateAt(calendar.timeInMillis)

// 복원한 선택 날짜가 오늘 주변인지 확인해 홈 날짜 줄의 첫 범위를 정한다.
private fun initialNavigation(
    // 복원되거나 초기 선택된 날짜 키(yyyy-MM-dd)
    selected: String,
): HomeDateNavigation {
    // 오늘 날짜의 현지 DB 키. 홈의 선택과 당일 상태 변경 허용에 사용한다.
    val today = dateKey(Calendar.getInstance())
    return if (selected >= shiftMonth(today, -1) && selected <= shiftMonth(today, 1)) HomeDateNavigation(today)
        else HomeDateNavigation(selected, custom = true)
}

// DB 기록 경계와 오늘을 이용해 가로 날짜 줄에 보여 줄 날짜를 생성한다.
private fun Context.visibleHomeDates(
    // 현재 날짜 줄의 기준일과 사용자 직접 이동 여부
    location: HomeDateNavigation,
    // DB에 저장된 첫·마지막 활성 회차 날짜 경계
    bounds: MedicationDateBounds,
    // 기기 기준 오늘 날짜 키(yyyy-MM-dd)
    today: String,
): List<HomeDate> {
    // 홈 날짜 목록에 기록이 없을 때 사용하는 한 달 전 경계.
    val before = shiftMonth(location.anchor, -1)
    // 홈 날짜 줄의 기본 미래 경계인 오늘부터 30일 뒤 날짜.
    val after = shiftDays(today, 30)
    // DB 첫 활성 회차 날짜 또는 기본 과거 경계.
    val first = bounds.firstDate ?: before
    // DB 마지막 활성 회차 날짜 또는 기본 미래 경계.
    val last = bounds.lastDate ?: after
    // 기본 과거 범위는 DB 첫 기록까지, 미래는 최소 오늘부터 30일 뒤까지 표시한다.
    // DB 일정이 더 멀리 있으면 마지막 일정일까지 늘린다. 약 목록 캐시는 별도로 유지한다.
    val rawStart = minOf(location.anchor, if (location.custom) maxOf(first, before) else first)
    // 날짜 줄에 표시할 마지막 날짜 키.
    val end = if (bounds.lastDate == null && location.custom) {
        maxOf(shiftDays(location.anchor, 30), after)
    } else {
        maxOf(location.anchor, last, after)
    }
    // SavedStateHandle 복원 등으로 기준일이 과도하게 멀어져도 날짜 줄 생성량이 폭발하지 않도록 상한을 둔다.
    val start = maxOf(rawStart, shiftDays(end, -1095))
    // 캐시 조회 또는 날짜 줄 구성에 사용한 표시용 날짜 항목들.
    val days = homeDatesBetween(start, end)
    // 오늘과 그 이전 2일은 DB 기록 유무와 이동한 범위에 관계없이 남긴다.
    val recentDays = homeDatesBetween(shiftDays(today, -2), today)
    return (days + recentDays).distinctBy { it.item.dateKey }.sortedBy { it.item.dateKey }
}

// 홈 날짜 캐시의 앞뒤 한 달 경계를 계산한다.
private fun shiftMonth(
    // 이동 기준이 되는 날짜 키(yyyy-MM-dd)
    date: String,
    // 기준 날짜에서 더하거나 뺄 월 수(음수면 과거, 양수면 미래)
    amount: Int,
): String {
    // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    // 현지 날짜 키를 읽고 월 또는 일 단위로 이동하는 달력.
    val calendar = Calendar.getInstance().apply { time = requireNotNull(format.parse(date)); add(Calendar.MONTH, amount) }
    return format.format(calendar.time)
}

// 날짜 키 한 개를 가로 선택 항목과 화면 제목 문구로 변환한다.
private fun Context.homeDate(
    // 화면 표시용 HomeDate로 변환할 날짜 키(yyyy-MM-dd)
    date: String,
): HomeDate {
    // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    // 현지 날짜 키를 읽고 월 또는 일 단위로 이동하는 달력.
    val calendar = Calendar.getInstance().apply { time = requireNotNull(format.parse(date)) }
    return HomeDate(DateSelectorItem(date, SimpleDateFormat("E", Locale.KOREAN).format(calendar.time), calendar.get(Calendar.DAY_OF_MONTH)),
        SimpleDateFormat(getString(R.string.home_date_pattern), Locale.KOREAN).format(calendar.time))
}

// 선택일 주변에 Room 목록을 미리 읽을 날짜 범위를 만든다.
private fun Context.homeDates(
    // 앞뒤 한 달 캐시 범위의 기준이 되는 선택 날짜 키(yyyy-MM-dd)
    selectedDate: String,
): List<HomeDate> {
    // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    // 그리거나 배치할 영역의 중심 위치
    val center = Calendar.getInstance()
    // 기본 홈 캐시가 시작하는 현재 날짜 기준 한 달 전.
    val lower = (center.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
    // 기본 홈 캐시가 끝나는 현재 날짜 기준 한 달 뒤.
    val upper = (center.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
    if (selectedDate < key.format(lower.time) || selectedDate > key.format(upper.time)) {
        key.parse(selectedDate)?.let { center.time = it }
    }
    return homeDatesBetween(key.format((center.clone() as Calendar).apply { add(Calendar.MONTH, -1) }.time),
        key.format((center.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.time))
}

// 홈 날짜 줄 또는 캐시에 사용할 날짜 목록을 양 끝을 포함해 생성한다.
private fun Context.homeDatesBetween(
    // 생성 범위의 시작 날짜 키(yyyy-MM-dd, 포함)
    start: String,
    // 생성 범위의 종료 날짜 키(yyyy-MM-dd, 포함)
    endKey: String,
): List<HomeDate> {
    // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    // 현지 날짜 키를 읽고 월 또는 일 단위로 이동하는 달력.
    val calendar = Calendar.getInstance().apply { time = requireNotNull(key.parse(start)) }
    // 홈 날짜 줄의 요일 문구를 현지화하는 포맷터.
    val weekday = SimpleDateFormat("E", Locale.KOREAN)
    // 홈 날짜 제목에 표시할 현지화된 날짜 문자열 또는 포맷터.
    val label = SimpleDateFormat(getString(R.string.home_date_pattern), Locale.KOREAN)
    return buildList {
        while (key.format(calendar.time) <= endKey) {
            add(HomeDate(DateSelectorItem(key.format(calendar.time), weekday.format(calendar.time), calendar.get(Calendar.DAY_OF_MONTH)),
                label.format(calendar.time)))
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
    }
}

// Room 날짜 범위 조회의 배타적 종료일을 계산한다.
private fun dayAfter(
    // 다음 날을 구할 기준 날짜 키(yyyy-MM-dd)
    date: String,
): String = shiftDays(date, 1)

// 홈의 오늘 이전 이틀과 미래 30일 등 날짜 경계를 계산한다.
private fun shiftDays(
    // 이동 기준이 되는 날짜 키(yyyy-MM-dd)
    date: String,
    // 기준 날짜에서 더하거나 뺄 일 수(음수면 과거, 양수면 미래)
    amount: Int,
): String {
    // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    // 현지 날짜 키를 읽고 월 또는 일 단위로 이동하는 달력.
    val calendar = Calendar.getInstance().apply { time = requireNotNull(format.parse(date)); add(Calendar.DAY_OF_MONTH, amount) }
    return format.format(calendar.time)
}
