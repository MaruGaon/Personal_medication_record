package com.example.personal_medication_record.domain.medication

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class MedicationSlot(/* 복약에서 사용하는 날짜 */ val date: String, /* 복약에서 사용하는 시각 */ val time: String, /* 에폭 밀리초 */ val epochMillis: Long) {
    // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
    val key: String get() = "$date:$time"
}

/** 선택한 요일/시간에서 시작 시각 이후의 슬롯을 시간 순으로 만든다. */
object MedicationSchedule {
    // Room과 알림이 같은 현지 날짜 기준을 사용하도록 밀리초 시각을 YYYY-MM-DD로 바꾼다.
    fun dateAt(
        // YYYY-MM-DD 현지 날짜 문자열로 변환할 에폭 시각(ms)
        epochMillis: Long,
    ): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(epochMillis))

    // 어제 미복용 회차의 복용 완료 전환을 판별할 전일 현지 날짜(YYYY-MM-DD)를 구한다.
    fun yesterdayAt(
        // 전일 날짜를 계산할 기준 에폭 시각(ms)
        epochMillis: Long,
    ): String {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = epochMillis
            add(Calendar.DAY_OF_MONTH, -1)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(calendar.time)
    }

    // 미복용 보충에서 당일의 첫 슬롯을 놓치지 않도록 현지 날짜의 시작 시각을 구한다.
    fun startOfDay(
        // 해당 날짜의 자정(00:00:00.000) 시각을 구할 기준 에폭 시각(ms)
        epochMillis: Long,
    ): Long = Calendar.getInstance().apply {
        timeInMillis = epochMillis
        resetToMidnight()
    }.timeInMillis

    // 홈·기록·알림이 다음 날 갱신 시점을 예약할 때 쓸 현지 자정을 구한다.
    fun nextMidnightAfter(
        // 다음 날 자정(00:00:00.000) 시각을 구할 기준 에폭 시각(ms)
        epochMillis: Long,
    ): Long = Calendar.getInstance().apply {
        timeInMillis = epochMillis
        add(Calendar.DAY_OF_MONTH, 1)
        resetToMidnight()
    }.timeInMillis

    // Room의 등록·수정·보충에서 지정한 요일과 시각의 슬롯을 시작 시각 이후부터 시간순으로 생성한다.
    fun slotsFrom(
        // 슬롯을 생성할 ISO 요일 번호 집합(월요일 1 ~ 일요일 7)
        weekdays: Set<Int>,
        // 복용일에 반복 배치할 HH:mm 형식의 복약 시각 목록
        times: List<String>,
        // 이 시각 이상인 슬롯부터 반환할 시작 기준 에폭 시각(ms)
        from: Long,
    ): Sequence<MedicationSlot> = sequence {
        require(weekdays.isNotEmpty() && weekdays.all { it in 1..7 })
        require(times.isNotEmpty() && times.all { Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(it) })
        // 정렬된 시각 목록
        val orderedTimes = times.distinct().sorted()
        // 요일을 검사하며 하루씩 전진하는 현지 날짜 기준 달력.
        val day = Calendar.getInstance().apply {
            timeInMillis = from
            resetToMidnight()
        }
        // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        while (true) {
            // ISO 요일 번호. 월요일은 1, 일요일은 7
            val isoDay = (day.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            if (isoDay in weekdays) {
                // 현재 복약일의 등록된 시각마다 예정 슬롯을 검토한다.
                for (time in orderedTimes) {
                    // 현지 날짜와 지정 시각을 결합한 회차의 밀리초 시각. 시작 경계와 비교한다.
                    val instant = (day.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, time.substring(0, 2).toInt())
                        set(Calendar.MINUTE, time.substring(3, 5).toInt())
                    }.timeInMillis
                    if (instant >= from) yield(MedicationSlot(format.format(day.time), time, instant))
                }
            }
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
    }

    // 일정 계산에서 달력의 시·분·초와 밀리초를 초기화해 날짜 경계를 만든다.
    private fun Calendar.resetToMidnight() {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
}
