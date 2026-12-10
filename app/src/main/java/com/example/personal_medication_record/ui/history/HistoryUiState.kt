package com.example.personal_medication_record.ui.history

import com.example.personal_medication_record.R
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/** 조회할 연월. java.time/desugaring 없이 minSdk 24에서도 사용할 수 있다. */
data class HistoryMonth(/* 복약 기록에서 사용하는 연도 */ val year: Int, /* 복약 기록에서 사용하는 월 */ val month: Int) {
    init {
        require(year in 1..9999 && month in 1..12)
    }

    // 현재 캘린더 연월에 포함된 일수
    val daysInMonth: Int get() = firstDayCalendar().getActualMaximum(Calendar.DAY_OF_MONTH)
    // 이전 달로 이동할 수 있는지 여부
    val canMovePrevious: Boolean get() = year > 1 || month > 1
    // 다음 달로 이동할 수 있는지 여부
    val canMoveNext: Boolean get() = year < 9999 || month < 12

    // 기록 캘린더에서 이전 월로 이동할 대상 연월을 계산한다.
    fun previous(): HistoryMonth {
        check(canMovePrevious)
        return if (month == 1) HistoryMonth(year - 1, 12) else copy(month = month - 1)
    }

    // 기록 캘린더에서 다음 월로 이동할 대상 연월을 계산한다.
    fun next(): HistoryMonth {
        check(canMoveNext)
        return if (month == 12) HistoryMonth(year + 1, 1) else copy(month = month + 1)
    }

    // 월별 일수와 캘린더 앞쪽 빈 날짜 계산에 사용할 UTC 기준 월 첫날을 만든다.
    internal fun firstDayCalendar() = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply {
        clear()
        set(year, month - 1, 1)
    }

    companion object {
        // 기록 탭의 기본 선택 연월을 기기 현지 날짜에서 구한다.
        fun current(): HistoryMonth = Calendar.getInstance().let {
            HistoryMonth(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1)
        }
    }
}

enum class DayIntakeStatus(/* 화면 표시 문구 리소스 ID */ val labelRes: Int) {
    COMPLETED(R.string.taken),
    PARTIAL(R.string.partial),
    MISSED(R.string.missed),
    NO_SCHEDULE(R.string.no_intake_schedule),
}

/** 날짜별 조회 집계값. 약 개수가 아니라 예정된 복용 횟수와 실제 복용 횟수를 전달한다. */
data class DailyMedicationSummary(/* 집계 범위에 포함되는 전체 복약 회차 수 */ val scheduledDoses: Int, /* 집계 범위에서 복용 완료한 회차 수 */ val takenDoses: Int) {
    init {
        require(scheduledDoses >= 0 && takenDoses in 0..scheduledDoses)
    }

    // 예정·완료 횟수에서 계산한 하루의 캘린더 상태.
    val status: DayIntakeStatus get() = when {
        scheduledDoses == 0 -> DayIntakeStatus.NO_SCHEDULE
        takenDoses == scheduledDoses -> DayIntakeStatus.COMPLETED
        takenDoses == 0 -> DayIntakeStatus.MISSED
        else -> DayIntakeStatus.PARTIAL
    }
}

/**
 * 월 DB 조회 결과를 일자(1~31)별 집계로 매핑해 전달한다.
 * 조회할 월과 조회 결과를 함께 교체해 이전 월의 상태가 다른 월에 표시되지 않도록 한다.
 * 일정 없는 날/미래 날짜 등 표시 대상이 아닌 날짜는 맵에서 생략한다.
 */
data class HistoryUiState(
    // 현재 캘린더에 표시하는 연월
    val displayedMonth: HistoryMonth,
    // 날짜별 예정 및 완료 횟수 집계
    val dailySummaries: Map<Int, DailyMedicationSummary> = emptyMap(),
    // 로딩 여부
    val isLoading: Boolean = false,
    // 조회 실패 시 사용자에게 보여 줄 메시지
    val loadError: String? = null,
    // 실제 복용 완료 시각을 기준으로 정렬한 최근 복용 목록
    val recentIntakes: List<HistoryIntakeItem> = emptyList(),
    // 로딩 최근 여부
    val isLoadingRecent: Boolean = false,
    // 최근 복용 목록 조회에 실패했을 때의 안내 문구
    val recentLoadError: String? = null,
    // 현재 복용 중인 약과 이전에 복용했던 약 이름 목록 상태
    val medicationLists: HistoryMedicationLists = HistoryMedicationLists(),
) {
    init {
        require(dailySummaries.keys.all { it in 1..displayedMonth.daysInMonth })
    }
}

/** 기록 화면 하단에 표시하는 현재 복용 중·이전 복용 약 이름 목록과 조회 상태. */
data class HistoryMedicationLists(
    // 오늘 이후에도 예정 일정이 남아 있는 활성 약 이름 목록
    val current: List<String> = emptyList(),
    // 복용이 종료되었거나 삭제(보관)된 이전 약 이름 목록
    val previous: List<String> = emptyList(),
    // 약 이름 목록을 DB에서 조회 중인지 여부
    val isLoading: Boolean = false,
    // 약 이름 목록 조회 실패 시 표시할 오류 문구
    val loadError: String? = null,
)

/** 기록 화면의 최근 복용 완료 목록 한 행을 표시하기 위한 UI 모델. */
data class HistoryIntakeItem(
    // 복약 회차을 구분하는 식별자
    val id: String,
    // 현재 항목을 표시하거나 조회할 때 사용하는 이름
    val name: String,
    // 날짜 화면 표시 문구
    val dateLabel: String,
    // 화면에 표시할 예정 시각
    val timeLabel: String,
    // 홈 카드에서 보여 줄 복용량 또는 약 종류 개수
    val doseLabel: String,
    // 회차가 복용 완료 상태인지 여부
    val isTaken: Boolean,
    // DB 조회와 화면 날짜 선택에 쓰는 YYYY-MM-DD 키
    val dateKey: String,
    // 화면에 표시할 실제 복용 완료 시각
    val takenTimeLabel: String? = null,
)

/** 복용률은 회차 기준, 상태별 일수는 캘린더의 날짜별 상태 기준으로 계산한다. */
data class MonthlyMedicationOverview(
    // 집계 범위에 포함되는 전체 복약 회차 수
    val scheduledDoses: Long,
    // 집계 범위에서 복용 완료한 회차 수
    val takenDoses: Long,
    // 하루 일정을 모두 복용한 일수
    val completedDays: Int,
    // 하루 일정 일부만 복용한 일수
    val partialDays: Int,
    // 예정된 약을 하나도 복용하지 않은 일수
    val missedDays: Int,
) {
    // 이 달에 복용 일정이 집계된 일수
    val recordedDays: Int get() = completedDays + partialDays + missedDays
    // 전체 예정 회차 중 완료 회차의 비율(%)
    val adherencePercent: Int get() = if (scheduledDoses == 0L) 0
        else kotlin.math.round(takenDoses.toDouble() * 100 / scheduledDoses).toInt()
}

// 월간 현황에서 복용률과 상태별 일수를 표시할 집계를 계산한다.
internal fun HistoryUiState.monthlyOverview(): MonthlyMedicationOverview = MonthlyMedicationOverview(
    scheduledDoses = dailySummaries.values.sumOf { it.scheduledDoses.toLong() },
    takenDoses = dailySummaries.values.sumOf { it.takenDoses.toLong() },
    completedDays = dailySummaries.values.count { it.status == DayIntakeStatus.COMPLETED },
    partialDays = dailySummaries.values.count { it.status == DayIntakeStatus.PARTIAL },
    missedDays = dailySummaries.values.count { it.status == DayIntakeStatus.MISSED },
)

internal data class HistoryCalendarDay(/* 복약 기록에서 사용하는 연도 */ val year: Int, /* 복약 기록에서 사용하는 월 */ val month: Int, /* 복약 기록에서 사용하는 일자 */ val day: Int, /* 현재 월 여부 */ val isCurrentMonth: Boolean) {
    // DB 조회와 화면 날짜 선택에 쓰는 YYYY-MM-DD 키
    val dateKey: String get() = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
}

/** 일요일 시작, 인접 월 날짜를 포함한 4~6주 그리드. */
// 일요일부터 시작하도록 이전·다음 달의 인접 날짜까지 포함한 표시용 달력 칸을 만든다.
internal fun calendarDays(
    // 4~6주 달력 그리드 날짜 칸을 생성할 대상 연월
    month: HistoryMonth,
): List<HistoryCalendarDay> {
    // 월별 표시 날짜를 생성하며 하루씩 이동할 기준 달력.
    val calendar = month.firstDayCalendar()
    // 현재 월의 첫 날짜 앞에 표시할 날짜 칸 수
    val leadingDays = calendar.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    // 셀 개수
    val cellCount = ((leadingDays + month.daysInMonth + 6) / 7) * 7
    calendar.add(Calendar.DAY_OF_MONTH, -leadingDays)
    return List(cellCount) {
        HistoryCalendarDay(
            year = calendar.get(Calendar.YEAR), month = calendar.get(Calendar.MONTH) + 1,
            day = calendar.get(Calendar.DAY_OF_MONTH),
            isCurrentMonth = calendar.get(Calendar.YEAR) == month.year && calendar.get(Calendar.MONTH) + 1 == month.month,
        ).also { calendar.add(Calendar.DAY_OF_MONTH, 1) }
    }
}
