package com.example.personal_medication_record.domain.catalog

import com.example.personal_medication_record.domain.camera.OcrBounds
import com.example.personal_medication_record.domain.camera.OcrLine
import com.example.personal_medication_record.domain.camera.RecognizedDocument
import kotlin.math.abs

data class MedicationSearchLine(/* 약품 사전에서 사용하는 원본 */ val original: String, /* 약품 사전에서 사용하는 검색어 */ val query: String, /* 약품 사전에서 사용하는 경계 */ val bounds: OcrBounds?, /* 약 이름의 제형 부분을 OCR 오인식 보정으로 바꿨는지 여부 */ val formCorrected: Boolean = false)

/** 정상 제형이 읽힌 약 이름 줄과 같은 열/글자 높이에 있는 줄에 한해 제형 오타를 검토한다. */
object OcrMedicationLineSelector {
    // 약 제품명과 구분할 복약 안내 문구의 패턴
    private val explanations = Regex("성분|함량|용법|용량|복용|보관|주의|효능|치료제|제조|유통")
    // OCR에서 자주 틀리는 제형 문자를 바꾸는 대응 목록
    private val corrections = listOf("졍" to "정", "캅슐" to "캡슐", "캡술" to "캡슐", "캅술" to "캡슐")
        .map { (wrong, correct) -> Regex("$wrong(?=\\s*(?:$|[0-9(]|\\.{2,}|…|⋯))") to correct }

    // OCR 문서의 줄 위치와 제형을 이용해 약품 검색에 넘길 줄과 검색어를 만든다.
    fun select(
        // 줄별 문자열과 위치 경계가 담긴 OCR 인식 문서
        document: RecognizedDocument,
    ): List<MedicationSearchLine> {
        // 후보를 비교할 때 먼저 확인하는 기준 문자열이나 위치
        val anchors = document.lines.filter { isTitle(it) }
        return document.lines.mapNotNull { line ->
            if (line in anchors) return@mapNotNull MedicationSearchLine(line.text, line.text, line.bounds)
            if (explanations.containsMatchIn(line.text)) return@mapNotNull null
            // OCR이 반환한 각 줄의 상대 경계. 같은 제품명 열인지 판단하는 데 사용한다.
            val bounds = line.bounds ?: return@mapNotNull null
            if (anchors.none { anchor -> sameColumnAndSize(anchor, line) }) return@mapNotNull null
            // 제품명 검색에 보낼 줄의 정리된 문구.
            val label = DrugNameText.label(line.text)
            // 제형 오인식 가능성을 고려해 검색할 보정 후보.
            val corrected = corrections.firstNotNullOfOrNull { (pattern, replacement) ->
                if (pattern.containsMatchIn(label)) pattern.replace(label, replacement) else null
            } ?: return@mapNotNull null
            if (!OcrDrugNameFilter.hasDosageForm(corrected)) return@mapNotNull null
            MedicationSearchLine(line.text, corrected, bounds, formCorrected = true)
        }
    }

    // OCR 줄이 약 이름의 제형을 가진 제목 줄인지 판단한다. 설명 키워드 앞에 제품명이 있으면 허용한다.
    private fun isTitle(
        // 약 이름 제목 줄인지 판정할 OCR 한 줄 정보
        line: OcrLine,
    ): Boolean {
        val beforeExplanation = explanations.find(line.text)?.let { line.text.substring(0, it.range.first) } ?: line.text
        return beforeExplanation.isNotBlank() && OcrDrugNameFilter.hasDosageForm(beforeExplanation)
    }

    // 정상 인식한 약 이름 줄을 기준으로 위치와 크기가 비슷한 줄을 보정 후보로 판단한다.
    private fun sameColumnAndSize(
        // 열 위치와 글자 크기의 비교 기준이 되는 정상 약 이름 줄
        anchorLine: OcrLine,
        // 제형 오타 보정 대상으로 검토할 후보 OCR 줄
        candidateLine: OcrLine,
    ): Boolean {
        // 보정 후보 줄의 위치·크기를 비교할 신뢰할 만한 제품명 줄.
        val anchor = anchorLine.bounds ?: return false
        // 제품명 줄로 보정할지 검사 중인 OCR 줄.
        val candidate = candidateLine.bounds ?: return false
        // 기준점 높이
        val anchorHeight = anchorLine.characterHeight ?: return false
        // 후보 높이
        val candidateHeight = candidateLine.characterHeight ?: return false
        if (anchorHeight <= 0 || candidateHeight <= 0) return false
        // 기준 제품명 줄과 후보 줄의 글자 높이 비율.
        val ratio = candidateHeight / anchorHeight
        return ratio in .8f..1.25f && abs(anchor.left - candidate.left) <= .06f &&
            abs(anchor.centerY - candidate.centerY) <= .65f
    }
}
