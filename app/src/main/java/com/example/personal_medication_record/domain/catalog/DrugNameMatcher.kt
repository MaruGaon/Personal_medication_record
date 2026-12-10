package com.example.personal_medication_record.domain.catalog

data class CatalogMedication(/* 식약처 품목기준코드. 낱알 정보와 약품 사전을 연결하는 키 */ val itemSeq: String, /* 현재 복약 항목 또는 제품의 이름 */ val name: String, /* 약품 사전에서 사용하는 제조사 */ val manufacturer: String = "")
data class CatalogMatch(/* 약품 사전에서 사용하는 약 목록 */ val medicines: List<CatalogMedication> = emptyList(), /* 후보가 여러 개라 자동으로 확정할 수 없는 이름 목록 */ val ambiguousNames: List<String> = emptyList())
fun interface MedicationCatalogSearch {
    // OCR 원문에서 확정한 약과 모호한 이름을 반환하는 사전 검색 계약이다.
    suspend fun find(
        // 약 이름을 탐색할 OCR 인식 원문 문자열
        text: String,
    ): CatalogMatch
}

/** 한 번 만든 사전은 읽기 전용으로 재사용한다. 모호한 이름은 자동 선택하지 않는다. */
class DrugNameMatcher private constructor(
    // 이름 비교 결과의 인덱스로 실제 품목코드와 제품명을 얻는 목록.
    private val medicines: List<CatalogMedication>,
    restored: DrugDictionarySnapshot?,
    checkCancelled: () -> Unit,
) {
    constructor(medicines: List<CatalogMedication>, checkCancelled: () -> Unit = {}) :
        this(medicines, null, checkCancelled)
    private data class Alias(/* 약품 사전에서 사용하는 식별자 목록 */ val ids: MutableSet<Int> = linkedSetOf())
    // OCR 정확 검색에 넣은 서로 다른 약 이름 키 목록.
    private val patterns: List<String>
    // 패턴이나 입력과 연결된 대상 목록
    private val targets: List<IntArray>
    // OCR 문서에서 여러 약 이름을 한 번에 찾는 정확 검색 인덱스.
    private val automaton: AhoCorasick
    // 부분 일치·유사 약 이름 후보를 찾는 검색 인덱스
    private val candidateIndex: DrugCandidateIndex
    // 부분 검색을 위해 패턴을 정렬한 인덱스 순서
    private val patternOrder: IntArray
    // Build once from ITEM_NAME, then reuse for typing. No DB reads per keystroke.
    private val suggestionNames by lazy { medicines.map { DrugNameText.searchKey(it.name) } }

    init {
        if (restored != null) {
            require(restored.patterns.size == restored.targets.size)
            require(restored.patternOrder.size == restored.patterns.size)
            require(restored.patternOrder.all { it in restored.patterns.indices })
            restored.targets.forEach { ids -> require(ids.all { it in medicines.indices }) }
            patterns = restored.patterns
            targets = restored.targets
            patternOrder = restored.patternOrder
            automaton = AhoCorasick.restore(patterns, restored.automaton, checkCancelled)
            candidateIndex = DrugCandidateIndex.restore(medicines, restored.candidates, checkCancelled)
        } else {
            // 사전을 구성하는 동안 공식명·표시명을 제품 인덱스로 연결한 맵.
            val aliases = linkedMapOf<String, Alias>()
            // 새 사전을 만들 때 제품명이나 표시 이름을 품목 배열 위치에 연결한다.
            fun add(
                // 정규화해 사전 별칭으로 등록할 약 이름 문자열
                value: String,
                // 별칭과 연결할 약품 목록(medicines) 내 인덱스
                id: Int,
            ) {
                // 약 이름 비교를 위해 정규화한 검색 키
                val key = DrugNameText.searchKey(value)
                if (key.length < 2) return
                // 정규화 이름 하나에 연결된 제품 목록의 인덱스 집합.
                val alias = aliases.getOrPut(key) { Alias() }
                alias.ids += id
            }
            medicines.forEachIndexed { index, medicine ->
                if (index % 256 == 0) checkCancelled()
                add(medicine.name, index)
                // 제품의 공식 표기에서 사전 별칭으로 함께 비교할 이름.
                val label = DrugNameText.label(medicine.name)
                add(label, index)
            }
            patterns = aliases.keys.toList()
            targets = aliases.values.map { it.ids.toIntArray() }
            aliases.clear()
            automaton = AhoCorasick(patterns, checkCancelled)
            patternOrder = patterns.indices.sortedBy { patterns[it] }.toIntArray()
            candidateIndex = DrugCandidateIndex(medicines, checkCancelled)
        }
    }

    // 제품명 패턴과 정확·유사 검색 인덱스를 별도 사전 DB에 저장할 형태로 만든다.
    internal fun snapshot() = DrugDictionarySnapshot(medicines, patterns, targets, patternOrder,
        automaton.snapshot(), candidateIndex.snapshot())

    companion object {
        // 이미 저장된 사전에서 약 이름 검색기를 복원한다.
        internal fun restore(
            // 디스크 사전에서 읽어 온 약품 목록 및 검색 인덱스 스냅샷
            snapshot: DrugDictionarySnapshot,
            // 복원 도중 작업 취소 여부를 확인하는 콜백
            checkCancelled: () -> Unit = {},
        ): DrugNameMatcher =
            DrugNameMatcher(snapshot.medicines, snapshot, checkCancelled)
    }

    /** 공식 제품명의 일치 → 앞부분 일치 → 포함 순서. 직접 입력에는 OCR 필터를 적용하지 않는다. */
    // 약 등록과 이름 검색 입력란에 제공할 후보를 정확 일치·접두사·포함 순으로 정렬한다.
    fun suggestions(
        // 사용자가 입력한 약 이름 검색어
        text: String,
        // 반환할 자동완성 후보의 최대 개수
        limit: Int = 3,
        // 검색 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ): List<CatalogMedication> {
        // 입력값을 약품 이름과 같은 규칙으로 정규화한 비교 키.
        val query = DrugNameText.searchKey(text)
        if (query.isEmpty() || query.length > 120 || limit <= 0) return emptyList()
        // 정규화 이름이 검색어와 같은 자동완성 후보 목록.
        val exact = mutableListOf<CatalogMedication>()
        // 정규화 이름이 검색어로 시작하는 자동완성 후보 목록.
        val prefix = mutableListOf<CatalogMedication>()
        // 검색어가 이름 중간에 들어간 자동완성 후보 목록.
        val contains = mutableListOf<CatalogMedication>()
        suggestionNames.forEachIndexed { index, name ->
            if (index % 256 == 0) checkCancelled()
            // 자동완성 후보를 정확·접두사·포함 중 한 순위에 모으는 목록.
            val bucket = when {
                name == query -> exact
                name.startsWith(query) -> prefix
                query in name -> contains
                else -> null
            }
            if (bucket != null && bucket.size < limit) bucket += medicines[index]
        }
        checkCancelled()
        return (exact + prefix + contains).distinctBy { it.itemSeq }.take(limit)
    }

    // 입력한 약 이름이 사전의 공식 제품명 또는 표시명과 정확히 일치하는 품목 목록을 이진 탐색으로 조회한다.
    fun exactMatches(
        // 정확 일치 여부를 확인할 약 이름 문자열
        text: String,
        // 이진 탐색 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ): List<CatalogMedication> {
        // 입력값을 사전 패턴과 같은 규칙으로 정규화한 비교 키.
        val query = DrugNameText.searchKey(text)
        if (query.length !in 2..120) return emptyList()
        var low = 0
        var high = patternOrder.lastIndex
        while (low <= high) {
            checkCancelled()
            val mid = (low + high) ushr 1
            val patternIndex = patternOrder[mid]
            val comparison = patterns[patternIndex].compareTo(query)
            when {
                comparison < 0 -> low = mid + 1
                comparison > 0 -> high = mid - 1
                else -> return targets[patternIndex].map { medicines[it] }.distinctBy { it.itemSeq }
            }
        }
        return emptyList()
    }

    // OCR 텍스트를 줄별로 검색해 숫자·용량 경계까지 맞는 약을 확정하고 모호한 이름을 별도로 반환한다.
    fun find(
        // 약 이름을 탐색할 OCR 전체 원문 문자열
        text: String,
        // 줄별 검색 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ): CatalogMatch {
        data class Hit(/* 약품 사전에서 사용하는 시작 */ val start: Int, /* 약품 사전에서 사용하는 종료 */ val end: Int, /* 현재 문자열에서 비교하거나 해석할 패턴 */ val pattern: Int)
        // OCR에서 확정한 약을 품목코드별로 중복 없이 모은 맵.
        val found = linkedMapOf<String, CatalogMedication>()
        // 약 이름을 하나로 확정할 수 없는 매칭 결과
        val ambiguous = linkedSetOf<String>()
        // 서로 다른 줄의 약 이름이 붙지 않도록 줄 경계에서 검색 상태를 초기화한다.
        text.lineSequence().forEach { rawLine ->
            checkCancelled()
            // 원문에서 한 줄씩 읽어 약 이름 비교를 위해 정규화한 값.
            val line = DrugNameText.searchText(rawLine)
            // 비교하기 쉽도록 공백과 일부 기호를 줄인 값
            val compact = DrugNameText.compact(line, preserveRatios = true)
            // 사전 패턴에 일치한 위치 목록
            val hits = mutableListOf<Hit>()
            automaton.scan(compact.text) { start, end, pattern ->
                // 원본 시작
                val originalStart = compact.offsets[start]
                // 원본 종료
                val originalEnd = compact.offsets[end - 1] + 1
                // 일치한 약 이름 바로 앞의 문자. 이름 중간에서 잘못 일치했는지 확인할 때 사용
                val before = line.getOrNull(originalStart - 1)
                // OCR에서 이름이 일치한 범위 바로 다음 글자. 함량이나 다른 이름의 일부인지 확인한다.
                val after = line.getOrNull(originalEnd)
                if (before?.isLetterOrDigit() == true || after?.isLetterOrDigit() == true || after == '%') return@scan
                // 약품명 일치 범위 바로 뒤에 있는 문자
                val next = compact.text.getOrNull(end)
                // 원문에서 공백 없이 바로 숫자가 이어지는 경우(위 after 검사)와 숫자-숫자 연결만 차단하고,
                // 공백 뒤에 나오는 복용량·횟수('1정', '1일 3회')는 허용한다.
                if (next == '%') return@scan
                if (next?.isDigit() == true && compact.text[end - 1].isDigit()) return@scan
                if ((next == '.' || next == '/') && compact.text.getOrNull(end + 1)?.isDigit() == true) return@scan
                if (compact.text[end - 1].isDigit() && next?.isLetter() == true && after?.isWhitespace() != true) return@scan
                // 5를 0.5의 일부로, 10mg을 10mg/5mL 전체로 잘못 확정하지 않는다.
                if (compact.text[start].isDigit() && (before == '.' || before == '/') &&
                    line.getOrNull(originalStart - 2)?.isDigit() == true) return@scan
                if ((after == '.' || after == '/') && line.substring(originalEnd + 1).trimStart().firstOrNull()?.isDigit() == true) return@scan
                hits += Hit(start, end, pattern)
            }
            // 이미 매칭에 사용한 문자열 범위 또는 데이터 개수
            var consumed = 0
            // 이 반복에서 처리하는 사전 패턴에 일치한 한 위치
            for (hit in hits.sortedWith(compareBy<Hit> { it.start }.thenByDescending { it.end - it.start })) {
                if (hit.start < consumed) continue
                consumed = hit.end
                // 이름 패턴과 연결된 품목 목록의 배열 인덱스.
                val ids = targets[hit.pattern]
                if (ids.size == 1) {
                    // 정확 일치 또는 자동완성에서 화면에 보낼 약품 정보 한 건.
                    val medicine = medicines[ids[0]]
                    found.putIfAbsent(medicine.itemSeq, medicine)
                } else {
                    ambiguous += line.substring(compact.offsets[hit.start], compact.offsets[hit.end - 1] + 1)
                }
            }
        }
        return CatalogMatch(found.values.toList(), ambiguous.toList())
    }

    // 이미 선별한 OCR 줄을 정확·유사 검색에 전달하고 품목 후보를 그룹으로 묶는다.
    internal fun candidates(
        // 약 이름 후보를 조회할 선별된 OCR 줄 목록
        lines: List<String>,
        // 후보 검색 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit,
    ): List<MedicationCandidateGroup> {
        // 인식 줄마다 찾은 품목을 후보 화면용으로 묶은 결과.
        val groups = linkedMapOf<String, MedicationCandidateGroup>()
        lines.forEach { line ->
            checkCancelled()
            // 정규화된 약 이름이 정확히 일치한 항목
            val exactMatches = find(line, checkCancelled)
            exactMatches.medicines.forEach { medicine ->
                // 약 이름 비교를 위해 정규화한 검색 키
                val key = DrugNameText.searchKey(line)
                // 정규화 이름이 검색어와 같은 자동완성 후보 목록.
                val exact = key.contains(DrugNameText.searchKey(medicine.name)) ||
                    key.contains(DrugNameText.searchKey(DrugNameText.label(medicine.name)))
                groups.putIfAbsent("drug:${medicine.itemSeq}", MedicationCandidateGroup(
                    "drug:${medicine.itemSeq}", line.trim(), listOf(medicine), exact))
            }
            exactMatches.ambiguousNames.forEach { name ->
                // 약 이름 비교를 위해 정규화한 검색 키
                val key = DrugNameText.searchKey(name)
                // 현재 문자열에서 비교하거나 해석할 패턴
                val pattern = patternFor(key)
                if (pattern >= 0) {
                    // 현재 선택하거나 적용할 수 있는 설정
                    val options = targets[pattern].take(5).map { medicines[it] }
                    groups.putIfAbsent(key, MedicationCandidateGroup(key, name, options, false))
                }
            }
            if (exactMatches.medicines.isEmpty() && exactMatches.ambiguousNames.isEmpty()) {
                // 처방전 줄 뒤에 복용량·횟수가 붙은 경우 핵심 제품명 부분으로 먼저 유사 검색을 시도한다.
                val trimmedLine = OcrDrugNameFilter.stripTrailingDosage(line)
                val options = candidateIndex.find(trimmedLine).ifEmpty {
                    if (trimmedLine != line) candidateIndex.find(line) else emptyList()
                }
                if (options.isNotEmpty()) {
                    // 약 이름 비교를 위해 정규화한 검색 키
                    val key = DrugNameText.searchKey(trimmedLine.ifBlank { line })
                    groups.putIfAbsent(key, MedicationCandidateGroup(key, line.trim(), options, false))
                }
            }
        }
        // 같은 제품 집합이 다른 줄에서 반복 검출되어도 한 그룹만 보여준다.
        return groups.values.sortedByDescending { it.exact }.distinctBy {
            it.candidates.map { candidate -> candidate.itemSeq }.sorted()
        }
    }

    // 줄의 정규화 이름에 대응하는 정렬된 패턴 위치를 찾는다.
    private fun patternFor(
        // 패턴 배열에서 인덱스를 찾을 정규화 검색 키
        key: String,
    ): Int {
        // 탐색 범위의 하한
        var low = 0
        // 탐색 범위의 상한
        var high = patternOrder.size
        while (low < high) {
            // 이진 탐색 범위의 가운데 인덱스
            val mid = (low + high) ushr 1
            if (patterns[patternOrder[mid]] < key) low = mid + 1 else high = mid
        }
        return patternOrder.getOrNull(low)?.takeIf { patterns[it] == key } ?: -1
    }
}
