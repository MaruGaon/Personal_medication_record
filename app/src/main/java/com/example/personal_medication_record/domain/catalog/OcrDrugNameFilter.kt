package com.example.personal_medication_record.domain.catalog

/** OCR 자동 검색에만 적용한다. 수동 검색과 원본 약품 이름은 변경하지 않는다. */
object OcrDrugNameFilter {
    // 공백을 인식하거나 제거하는 기준
    private val whitespace = Regex("\\s+")
    // OCR 결과에서 잘린 제품명 뒤에 붙는 줄임표의 패턴
    private val ellipsis = Regex("\\.{2,}|…|⋯")
    // OCR에서 실제 제품명 줄인지 판정할 정·캡슐 등의 제형 표현.
    private val forms = listOf(
        "서방정", "장용정", "구강붕해정", "츄어블정", "설하정", "발포정", "정",
        "연질캡슐", "경질캡슐", "캡슐",
        "과립", "세립", "산", "환",
        "건조시럽", "시럽", "현탁액", "내복액", "액",
        "점안액", "점이액", "점비액", "분무액",
        "연고", "크림", "겔", "로션", "패취", "패치", "플라스타",
        "주사액", "주", "좌제", "질정", "흡입액", "구강용해필름", "트로키",
    )
    // 제형은 이름 끝이나 함량/괄호 앞에 있어야 한다. 단어 중간의 '정' 등은 제외한다.
    private val formEnding = Regex(
        forms.sortedByDescending { it.length }.joinToString("|", "(?:", ")") { Regex.escape(it) } +
            "(?=$|[0-9(])",
    )

    // OCR 줄에 제품명 뒤에 쓰이는 제형 표현이 있는지 판정한다.
    fun hasDosageForm(line: String): Boolean {
        // 제형 검사를 위해 줄에서 잘라 낸 제품명 부분.
        val label = DrugNameText.label(line)
        // 제형을 확인할 OCR 줄의 표시 문자열.
        val visible = ellipsis.find(label)?.let { label.substring(0, it.range.first) } ?: label
        // 현재 항목을 표시하거나 조회할 때 사용하는 이름
        val name = whitespace.replace(visible, "").trimEnd { it in ".,;:!?)]}。" }
        return formEnding.findAll(name).any { match ->
            // 제형 앞에서 제품명 본문이 있는지 확인할 문자열.
            val prefix = name.substring(0, match.range.first)
            // 괄호 안 설명이나 '1정', 단독 '캡슐'은 제품명으로 취급하지 않는다.
            prefix.count { it == '(' } == prefix.count { it == ')' } &&
                prefix.any { it.isLetter() }
        }
    }

    // 처방전 OCR에서 설명 줄을 걸러 약 이름 검색에 넘길 텍스트를 추린다.
    fun eligibleLines(text: String): List<String> = text.lineSequence()
        .filter { it.isNotBlank() && hasDosageForm(it) }
        .toList()
}
