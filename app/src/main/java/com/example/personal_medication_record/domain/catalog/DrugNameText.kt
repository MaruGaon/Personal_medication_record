package com.example.personal_medication_record.domain.catalog

import java.text.Normalizer
import java.util.Locale

/** 검색어 표기만 통일한다. 함량/복용량 필드에 값을 추출하거나 입력하지 않는다. */
object DrugNameText {
    // 약 이름 검색에서 같은 형태로 치환할 함량 단위 목록.
    private val units = listOf(
        Regex("마이크로\\s*그[램람]|[μµ]g") to "mcg",
        Regex("밀리\\s*그[램람]") to "mg",
        Regex("밀리\\s*리터") to "ml",
        Regex("그[램람]") to "g",
    )
    // 제품명 끝의 용량 표기를 식별하는 패턴
    private val trailingStrength = Regex("\\s*\\(?\\d+(?:\\.\\d+)?\\s*(?:mcg|mg|ml|g|l|iu|meq|mmol|%)?(?:\\s*/\\s*\\d+(?:\\.\\d+)?\\s*(?:mcg|mg|ml|g|l|iu|meq|mmol|%)?)*\\s*\\)?$")

    // 약품 사전과 입력값에 공통 문자 정규화를 적용한다.
    fun canonical(
        // 유니코드·대소문자·함량 단위를 통일할 원본 약 이름 문자열
        text: String,
    ): String {
        // 유니코드와 대소문자를 정규화한 이름
        var value = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        units.forEach { (pattern, replacement) -> value = pattern.replace(value, replacement) }
        return value
    }

    // 이름 중복 검사에 사용하는 기본 비교 키를 만든다.
    fun key(
        // 기본 비교 키로 변환할 원본 약 이름 문자열
        text: String,
    ): String = compact(canonical(text)).text

    /** 검색에만 사용한다. 공식 제품명과 입력 폼의 제품 식별 키는 바꾸지 않는다. */
    // OCR 및 자동완성 검색에 사용할 키를 만든다. 용량 비율 표기에 필요한 일부 구분자는 유지한다.
    fun searchKey(
        // OCR·자동완성 검색 키로 변환할 원본 문자열
        text: String,
    ): String = compact(searchText(text), preserveRatios = true).text

    // 검색 키를 만들기 전에 약 이름과 함량 표현을 비교하기 쉬운 형태로 맞춘다.
    internal fun searchText(
        // 검색용으로 정규화할 원본 문자열
        text: String,
    ): String = canonical(text)

    /** 용량이 없는 OCR의 유사 후보 검색용이며, 정확 일치 사전에는 등록하지 않는다. */
    // 유사 후보 비교에서 제품 표시 이름 뒤의 함량 표기를 덜어 이름 부분을 얻는다.
    internal fun suggestionName(
        // 끝부분 용량 표기를 제거할 공식 제품명 문자열
        text: String,
    ): String = trailingStrength.replace(label(text), "").trim()

    /** 성분/수출명 설명은 생략할 수 있지만 숫자가 있는 괄호는 제품 구분을 위해 유지한다. */
    // 사전 검색에서 제품명과 별칭을 만들기 위해 공식 이름에서 표시할 이름 부분을 분리한다.
    fun label(
        // 불필요한 괄호 설명을 제거할 공식 제품명 문자열
        text: String,
    ): String {
        // 기호와 단위를 통일한 약 이름
        val value = canonical(text)
        // 문자를 순서대로 이어 붙이는 출력 버퍼
        val result = StringBuilder()
        // 현재 검사 중인 원본 문자열의 글자 위치.
        var index = 0
        while (index < value.length) {
            if (value[index] != '(') {
                result.append(value[index++])
                continue
            }
            // 표시 이름으로 남길 구간의 끝 위치.
            var end = index + 1
            // 공식 제품명에서 괄호가 중첩된 깊이. 바깥 이름과 주석을 구분한다.
            var depth = 1
            while (end < value.length && depth > 0) {
                if (value[end] == '(') depth++
                if (value[end] == ')') depth--
                end++
            }
            if (depth != 0) {
                result.append(value.substring(index))
                break
            }
            // 바깥 경계나 구분자를 제외하고 남긴 안쪽 값
            val inner = value.substring(index + 1, end - 1).trim()
            // 약 이름 괄호 안 내용이 부가 설명에 해당하는지 여부
            val annotation = inner.startsWith("수출명") || inner.startsWith("군납명") || inner.startsWith("수출용")
            if (inner.any { it.isDigit() } && !annotation) result.append(value.substring(index, end))
            index = end
        }
        return result.toString().trim()
    }

    // OCR 결과를 폼에 합칠 때 기존 이름과 비교할 정규화 키를 만든다.
    fun comparableName(
        // 기존 항목과 동일 제품인지 비교할 약 이름 문자열
        text: String,
    ): String = key(label(text))

    internal class CompactText(/* 현재 화면에 표시하거나 비교할 문자열 */ val text: String, /* 약품 사전에서 사용하는 오프셋 목록 */ val offsets: IntArray)

    // 공백과 기호를 정리한 문자열과 원본 글자 위치를 함께 반환한다. OCR 패턴 일치 범위를 원문에 다시 대응시킬 때 사용한다.
    internal fun compact(
        // 공백과 기호를 정리할 정규화 문자열
        canonical: String,
        // 함량 비율 표기의 '/'와 '.' 구분자를 유지할지 여부
        preserveRatios: Boolean = false,
    ): CompactText {
        // 문자를 순서대로 이어 붙이는 출력 버퍼
        val result = StringBuilder()
        // 정규화 후 글자의 위치를 OCR 원문 글자 인덱스로 되돌리는 배열.
        val offsets = IntArray(canonical.length)
        canonical.forEachIndexed { index, char ->
            // 숫자에서 소수점으로 인정하는 조건
            val decimal = char == '.' && canonical.getOrNull(index - 1)?.isDigit() == true &&
                canonical.getOrNull(index + 1)?.isDigit() == true
            // 점이나 슬래시 주위에 숫자가 있는지 확인해 소수점·함량 비율의 구분자를 유지할지 결정한다.
            fun adjacentDigit(
                // 현재 위치에서 인접 숫자를 탐색할 방향(-1은 앞쪽, 1은 뒤쪽)
                direction: Int,
            ): Boolean {
                // 약 이름 끝부분의 함량이나 괄호 표기를 해석할 때 현재 읽는 위치.
                var at = index + direction
                while (canonical.getOrNull(at)?.isWhitespace() == true) at += direction
                return canonical.getOrNull(at)?.isDigit() == true
            }
            // 숫자끼리 구분하는 기호를 판별하는 기준
            val numericSeparator = preserveRatios && (char == '/' || char == '.') && adjacentDigit(-1) && adjacentDigit(1)
            if (char.isLetterOrDigit() || char == '%' || decimal || numericSeparator) {
                offsets[result.length] = index
                result.append(char)
            }
        }
        return CompactText(result.toString(), offsets.copyOf(result.length))
    }
}
