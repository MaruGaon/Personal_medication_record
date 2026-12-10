package com.example.personal_medication_record.domain.camera

/** 좌표는 가이드 내부 영상 기준 0~1이다. 원본 이미지/텍스트는 영구 저장하지 않는다. */
data class OcrBounds(/* 약 이름 인식에서 사용하는 왼쪽 */ val left: Float, /* 약 이름 인식에서 사용하는 위쪽 */ val top: Float, /* 약 이름 인식에서 사용하는 오른쪽 */ val right: Float, /* 약 이름 인식에서 사용하는 아래쪽 */ val bottom: Float) {
    // 높이
    val height get() = bottom - top
    // 영역의 세로 중심 좌표
    val centerY get() = (top + bottom) / 2f
}

data class OcrLine(/* 현재 프레임 또는 이미지에서 인식한 문자열 */ val text: String, /* 약 이름 인식에서 사용하는 경계 */ val bounds: OcrBounds? = null, /* 글자 크기를 대표하는 높이(px) */ val characterHeight: Float? = bounds?.height)

data class RecognizedDocument(/* 현재 프레임 또는 이미지에서 인식한 문자열 */ val text: String, /* 약 이름 인식에서 사용하는 줄 목록 */ val lines: List<OcrLine>) {
    companion object {
        // 줄 위치를 제공하지 않는 인식 결과를 OCR 검색이 사용하는 문서·줄 모델로 바꾼다.
        fun fromText(
            // OCR 또는 테스트에서 전달한 전체 원문 문자열
            text: String,
        ) = RecognizedDocument(text.trim(),
            text.lineSequence().filter { it.isNotBlank() }.map { OcrLine(it.trim()) }.toList())
    }
}
