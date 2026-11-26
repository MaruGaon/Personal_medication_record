package com.example.personal_medication_record.data.local

import androidx.annotation.StringRes

/** DAO나 Repository의 편집 실패 원인을 수정 ViewModel이 화면 안내 문구로 변환할 때 사용한다. */
internal class MedicationEditException(@param:StringRes /* 수정 화면 오류에 사용할 문자열 리소스 ID */ val messageRes: Int) : IllegalArgumentException()
