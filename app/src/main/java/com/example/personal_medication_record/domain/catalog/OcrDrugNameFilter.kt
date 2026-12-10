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
    // 제형은 이름 끝이나 함량·구분자·공백 앞에 있어야 한다. 단어 중간의 '정' 등은 제외한다.
    private val formBoundary = "(?=$|[\\s0-9(\\[/,·.\\-])"
    // 긴 제형(예: 구강붕해정)이 짧은 제형(예: 정)보다 먼저 일치하도록 길이 내림차순으로 묶은 패턴
    private val formPattern = forms.sortedByDescending { it.length }.joinToString("|", "(?:", ")") { Regex.escape(it) }
    // 제품명 끝에 제형과 경계 조건이 이어지는지 검사하는 정규식
    private val formEnding = Regex(formPattern + formBoundary)
    // 단독으로 쓰이면 복용량·기간과 헷갈리기 쉬워 앞 글자 검증을 강화하는 1글자 제형 집합
    private val singleCharForms = setOf("정", "산", "환", "액", "주")

    // OCR 줄에 제품명 뒤에 쓰이는 제형 표현이 있는지 판정한다.
    fun hasDosageForm(
        // 제형 포함 여부를 검사할 OCR 원문 한 줄
        line: String,
    ): Boolean = matchedFormEnd(line) != null

    // 처방전 한 줄에서 제형까지만 남겨 뒤쪽 복용 안내가 유사 검색을 방해하지 않게 한다.
    fun stripTrailingDosage(
        // 뒤쪽 복용량·안내 문구를 잘라낼 OCR 원문 한 줄
        line: String,
    ): String {
        // 괄호 설명 등을 정리한 표시용 약 이름 후보
        val label = DrugNameText.label(line)
        // 줄임표 이후 잘린 꼬리를 제거한 문자열
        val visible = ellipsis.find(label)?.let { label.substring(0, it.range.first) } ?: label
        // 유효한 제형 표현이 끝나는 문자 위치(없으면 정리된 문자열 전체 반환)
        val end = matchedFormEnd(line) ?: return visible.trim()
        return visible.substring(0, end).trim()
    }

    // 한 줄에서 유효한 제품명 제형이 끝나는 인덱스를 찾아 반환한다. 제형이 없으면 null이다.
    private fun matchedFormEnd(
        // 제형 끝 위치를 탐색할 OCR 원문 한 줄
        line: String,
    ): Int? {
        // 제형 검사를 위해 줄에서 잘라 낸 제품명 부분.
        val label = DrugNameText.label(line)
        // 제형을 확인할 OCR 줄의 표시 문자열.
        val visible = ellipsis.find(label)?.let { label.substring(0, it.range.first) } ?: label
        // 끝 문장부호를 제거해 제형 경계 검사가 안정적으로 맞도록 정리한 문자열
        val trimmed = visible.trimEnd { it in ".,;:!?)]}。" }
        return formEnding.findAll(trimmed).firstNotNullOfOrNull { match ->
            // 제형 앞에서 제품명 본문이 있는지 확인할 문자열.
            val rawPrefix = trimmed.substring(0, match.range.first)
            // 공백을 제거한 제형 앞 본문(최소 글자 수 판정에 사용)
            val prefix = whitespace.replace(rawPrefix, "")
            // 이번에 매칭된 제형 문자열
            val form = match.value
            // 제형 바로 앞 문자(숫자·공백 직후 단독 '정'/'주' 등을 배제하는 기준)
            val prevChar = rawPrefix.lastOrNull()
            // 단음절 제형('정', '주' 등)은 숫자·공백 뒤 단독 사용('1정', '1주')을 제외하고 2글자 이상 이름 뒤에만 인정한다.
            val validSingleForm = form !in singleCharForms ||
                (prevChar != null && !prevChar.isDigit() && !prevChar.isWhitespace() && prefix.count { it.isLetter() } >= 2)
            // 괄호 짝이 맞고 실제 문자 본문이 존재할 때만 유효한 제품명 제형으로 채택한다.
            val valid = validSingleForm &&
                prefix.count { it == '(' } == prefix.count { it == ')' } &&
                prefix.any { it.isLetter() }
            if (valid) match.range.last + 1 else null
        }
    }

    // 처방전 OCR에서 설명 줄을 걸러 약 이름 검색에 넘길 텍스트를 추린다.
    fun eligibleLines(
        // 제형이 있는 약 이름 줄만 추려낼 OCR 전체 원문 문자열
        text: String,
    ): List<String> = text.lineSequence()
        .filter { it.isNotBlank() && hasDosageForm(it) }
        .toList()
}
