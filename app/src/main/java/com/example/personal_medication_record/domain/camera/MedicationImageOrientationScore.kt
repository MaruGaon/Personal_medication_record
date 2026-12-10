package com.example.personal_medication_record.domain.camera

/** Rank actual drug matches before incidental text; ties keep the earlier/original direction. */
internal data class MedicationImageOrientationScore(
    // 완전히 일치하는 이름 목록
    val exactNames: Int = 0,
    // 약 이름과 연결할 수 있다고 판단한 OCR 줄 목록
    val matchedLines: Int = 0,
    // 약품 사전에 정확히 일치하는 OCR 원문 줄
    val exactLines: Int = 0,
    // 복약 줄 목록
    val medicationLines: Int = 0,
    // OCR 문자열 줄 목록
    val textLines: Int = 0,
    // OCR이 인식한 글자 수
    val recognizedCharacters: Int = 0,
) : Comparable<MedicationImageOrientationScore> {
    // 원본 방향 판정의 신뢰도를 통과했는지 여부
    val isReliableOriginal: Boolean get() = medicationLines > 0 && exactLines == medicationLines &&
        (exactNames >= 2 || (exactNames == 1 && textLines == 1))

    // 갤러리 OCR이 여러 회전 각도를 비교해 약 이름을 잘 읽은 결과를 선택할 때 사용한다.
    override fun compareTo(
        // 현재 회전 방향의 OCR 점수와 비교할 다른 방향의 점수
        other: MedicationImageOrientationScore,
    ): Int =
        compareValuesBy(this, other, { it.exactNames }, { it.matchedLines }, { it.exactLines },
            { it.matchedLines.toDouble() / it.medicationLines.coerceAtLeast(1) }, { it.recognizedCharacters })
}
