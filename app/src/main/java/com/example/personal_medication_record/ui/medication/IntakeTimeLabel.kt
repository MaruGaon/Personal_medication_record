package com.example.personal_medication_record.ui.medication

import android.content.Context
import com.example.personal_medication_record.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 예정일과 실제 복용일이 다르면 날짜도 표시해 늦게 기록한 시각을 구분한다. */
// 홈과 최근 기록에 실제 복용 완료 시각을 표시할 문자열을 만든다.
internal fun intakeTimeLabel(
    // 시각·날짜 포맷 문자열 리소스를 조회할 안드로이드 컨텍스트
    context: Context,
    // 실제 복용을 완료한 UTC 밀리초 타임스탬프(미복용이면 null)
    takenAt: Long?,
    // 예정 복용 날짜 문자열(yyyy-MM-dd)
    scheduledDate: String,
): String? {
    // 홈과 기록에서 현지 시간으로 변환할 실제 복용 완료 시각.
    val instant = takenAt?.let(::Date) ?: return null
    // 실제 날짜
    val actualDate = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(instant)
    // 현재 문자열에서 비교하거나 해석할 패턴
    val pattern = when {
        actualDate == scheduledDate -> R.string.intake_time_pattern
        actualDate.take(4) == scheduledDate.take(4) -> R.string.intake_month_day_time_pattern
        else -> R.string.intake_date_time_pattern
    }
    return SimpleDateFormat(context.getString(pattern), Locale.KOREAN).format(instant)
}
