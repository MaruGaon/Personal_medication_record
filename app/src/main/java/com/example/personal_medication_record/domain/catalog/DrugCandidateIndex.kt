package com.example.personal_medication_record.domain.catalog

/** 한 OCR 약 이름에 대한 선택 그룹. 정확한 일치는 1개, 그 외는 최대 5개다. */
data class MedicationCandidateGroup(
    // 약 묶음을 구분하는 식별자
    val id: String,
    // OCR 엔진에서 읽어 낸 원문
    val recognizedText: String,
    // 정확 일치가 없을 때 다시 비교할 약품 후보.
    val candidates: List<CatalogMedication>,
    // 정규화된 후보 이름이 OCR 입력과 일치했는지 나타내는 값.
    val exact: Boolean,
    // 여러 프레임에서 같은 약 이름을 관측한 횟수
    val observationCount: Int = 1,
    // OCR 근거가 부족해 사용자가 확인해야 하는 후보인지 여부
    val needsReview: Boolean = false,
    // 약 이름의 제형 부분을 OCR 오인식 보정으로 바꿨는지 여부
    val formCorrected: Boolean = false,
) {
    init {
        require(candidates.isNotEmpty() && candidates.size <= 5)
        require(!exact || candidates.size == 1)
    }
}

fun interface MedicationCandidateSearch {
    // OCR이 읽은 한 이름에 대해 비교할 품목 후보를 찾는 검색 계약이다.
    suspend fun candidates(
        // 후보를 조회할 OCR 인식 문자열
        text: String,
    ): List<MedicationCandidateGroup>
    // OCR 시작 전에 유사 이름 검색 인덱스를 준비하는 계약이다.
    suspend fun prepare() {}
}

/** 앞부분/부분 이름은 정렬 색인으로, 오타는 2글자 색인으로 후보를 좁힌 뒤 비교한다. */
internal class DrugCandidateIndex private constructor(
    // 검색 인덱스 위치를 품목코드와 실제 제품명에 연결하는 약 목록.
    private val medicines: List<CatalogMedication>, restored: CandidateIndexSnapshot?, checkCancelled: () -> Unit,
) {
    constructor(medicines: List<CatalogMedication>, checkCancelled: () -> Unit) : this(medicines, null, checkCancelled)
    private data class Key(/* 현재 화면에 표시하거나 비교할 문자열 */ val text: String, /* 약품 사전에서 사용하는 약 */ val medicine: Int)
    // 유사 후보 정렬과 표시에서 사용할 제품명 변형.
    private val labels = restored?.labels ?: medicines.map { DrugNameText.searchKey(DrugNameText.label(it.name)) }
    // 문자열 비교나 복원에 사용하는 기준 항목
    private val bases = restored?.bases ?: medicines.map { DrugNameText.searchKey(DrugNameText.suggestionName(it.name)) }
    // 접두사 검색에 쓰는 정렬된 약 이름 인덱스.
    private val ordered: List<Key>
    // 검색 토큰에서 후보 품목 인덱스를 찾는 역색인
    private val postings: Map<String, IntArray>
    // 검색 후보에서 무시하는 문구나 패턴
    private val ignored = Regex("복용|보관|주의|효능|성분|제조|유통|치료제|1일|1회")
    // OCR 줄 맨 앞에 붙는 제목이나 분류 표기를 찾는 패턴
    private val heading = Regex("^(?:약\\s*이름|제품명|약품명)\\s*[:：]?\\s*")
    // OCR 결과에서 잘린 제품명 뒤에 붙는 줄임표의 패턴
    private val ellipsis = Regex("\\.{2,}|…|⋯")

    init {
        if (restored != null) {
            require(labels.size == medicines.size && bases.size == medicines.size)
            require(restored.orderedTexts.size == restored.orderedIds.size)
            ordered = restored.orderedTexts.mapIndexed { index, text ->
                if (index % 256 == 0) checkCancelled()
                // 현재 처리하는 항목을 구분하는 식별자
                val id = restored.orderedIds[index]
                require(id in medicines.indices)
                Key(text, id)
            }
            restored.postings.values.forEach { ids -> require(ids.all { it in medicines.indices }) }
            postings = restored.postings
        } else {
            // OCR 텍스트에서 약 이름 후보를 찾을 정규화 키.
            val keys = ArrayList<Key>()
            // 유사 약 이름 검색에 쓰는 문자 조각 목록
            val grams = HashMap<String, MutableList<Int>>()
            medicines.indices.forEach { id ->
                if (id % 256 == 0) checkCancelled()
                // 한 제품에 대응해 유사도 계산에 사용할 여러 이름 표현.
                val variants = listOf(labels[id], bases[id]).filter { it.isNotEmpty() }.distinct()
                variants.forEach { keys += Key(it, id) }
                variants.flatMap { bigrams(it) }.toSet().forEach { gram -> grams.getOrPut(gram) { mutableListOf() } += id }
            }
            ordered = keys.sortedWith(compareBy<Key> { it.text }.thenBy { medicines[it.medicine].itemSeq })
            postings = grams.mapValues { it.value.toIntArray() }
        }
    }

    // 유사 검색에 쓰는 이름과 인덱스 구조를 사전 스냅샷으로 내보낸다.
    fun snapshot() = CandidateIndexSnapshot(labels, bases, ordered.map { it.text },
        ordered.map { it.medicine }.toIntArray(), postings)

    companion object {
        // 저장된 사전을 읽을 때 유사 이름 인덱스를 복원한다.
        fun restore(
            // 인덱스 번호와 연결할 약품 사전 목록
            medicines: List<CatalogMedication>,
            // 디스크 사전에서 복원한 유사 이름 검색 인덱스 스냅샷
            snapshot: CandidateIndexSnapshot,
            // 복원 도중 작업 취소 여부를 확인하는 콜백
            checkCancelled: () -> Unit,
        ) =
            DrugCandidateIndex(medicines, snapshot, checkCancelled)
    }

    // 정확히 일치하지 않은 OCR 줄에서 정규화 이름과 유사도를 이용해 제품 후보를 추린다.
    fun find(
        // 유사 약품 후보를 찾을 OCR 원문 한 줄
        rawLine: String,
    ): List<CatalogMedication> {
        // 제품명 같은 제목을 제거한 OCR 후보 원문
        val raw = heading.replace(rawLine.trim(), "")
        // OCR에서 실제로 보인 부분만 뽑아 만든 이름.
        val visible = ellipsis.find(raw)?.let { raw.substring(0, it.range.first) } ?: raw
        // 낱알 또는 OCR 제품 이름과 비교할 검색 키.
        val query = DrugNameText.searchKey(visible)
        if (query.length > 120 || ignored.containsMatchIn(raw)) return emptyList()
        // 용량이나 안내 표기를 분리하고 남은 약 이름 부분
        val namePart = query
        // 숫자와 단위로 된 복용량이 들어 있는지 여부
        val includesAmount = query.any { it.isDigit() } || '%' in query
        if (namePart.count { it.isLetter() } < 3 || query in setOf("서방정", "캡슐", "밀리그램", "비타민")) return emptyList()
        // 탐색 범위의 하한
        var low = 0
        // 탐색 범위의 상한
        var high = ordered.size
        while (low < high) {
            // 이진 탐색 범위의 가운데 인덱스
            val mid = (low + high) ushr 1
            if (ordered[mid].text < query) low = mid + 1 else high = mid
        }
        // OCR에 일부만 표시된 제품을 찾을 접두사.
        val prefix = linkedSetOf<Int>()
        // 정렬된 이름 배열 또는 문자 비교에서 현재 접근할 위치.
        var offset = low
        while (offset < ordered.size && ordered[offset].text.startsWith(query) && prefix.size < 200) {
            prefix += ordered[offset++].medicine
        }
        if (prefix.isNotEmpty()) return prefix.sortedWith(compareBy<Int> {
            minOf(labels[it].length, bases[it].length.takeIf { length -> length >= query.length } ?: Int.MAX_VALUE)
        }.thenBy { medicines[it].name }).take(5).map { medicines[it] }

        // OCR 검색어와 두 글자 토큰이 겹친 정도를 후보별로 센 값.
        val votes = HashMap<Int, Int>()
        bigrams(query).distinct().mapNotNull { postings[it] }.sortedBy { it.size }.take(6).forEach { ids ->
            ids.forEach { votes[it] = (votes[it] ?: 0) + 1 }
        }
        // 오타가 있는 OCR 이름의 후보를 좁히는 두 글자 토큰.
        val tokens = visible.split(Regex("\\s+")).map { DrugNameText.searchKey(it) }.filter { it.length >= 2 }
        return votes.entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .take(160).mapNotNull { (id, _) ->
                // 한 제품에 대응해 유사도 계산에 사용할 여러 이름 표현.
                val variants = if (includesAmount) listOf(labels[id]) else listOf(labels[id], bases[id])
                // 유사 후보 순서를 결정할 일치 점수.
                val score = variants.maxOf { key ->
                    when {
                        key.contains(query) -> .95 - (key.length - query.length).coerceAtLeast(0) * .002
                        tokens.size > 1 && tokens.all { it in key } -> .91
                        else -> {
                            // 편집 거리 계산 또는 후보 개수에 적용할 한도.
                            val limit = minOf(3, (maxOf(query.length, key.length) * .35).toInt())
                            // 두 이름 사이의 편집 거리. 유사 후보 정렬에 사용한다.
                            val distance = editDistance(query, key, limit)
                            if (distance > limit) 0.0 else 1.0 - distance.toDouble() / maxOf(query.length, key.length)
                        }
                    }
                }
                if (score >= .65) id to score else null
            }.sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { medicines[it.first].name })
            .take(5).map { medicines[it.first] }
    }

    // 유사 후보를 좁힐 때 비교할 연속 두 글자 토큰을 만든다.
    private fun bigrams(
        // 2글자 토큰으로 분해할 정규화 약 이름 문자열
        value: String,
    ): List<String> = (0 until (value.length - 1).coerceAtLeast(0)).map { value.substring(it, it + 2) }

    // 정확 일치가 없는 이름의 글자 오류 수를 추정해 후보 순위를 정한다.
    private fun editDistance(
        // 비교할 첫 번째 정규화 문자열(검색어)
        a: String,
        // 비교할 두 번째 정규화 문자열(후보 이름)
        b: String,
        // 계산을 조기 중단할 최대 허용 편집 거리
        limit: Int,
    ): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        // 새 값과 비교하거나 복원할 직전 값
        var previous = IntArray(b.length + 1) { it }
        // 문자열 편집 거리를 계산하는 현재 행
        var current = IntArray(b.length + 1)
        // 이 반복에서 처리하는 현재 배열이나 목록을 순회하는 인덱스
        for (i in 1..a.length) {
            current[0] = i
            // 편집 거리 계산에서 허용 한도를 벗어났는지 판단할 최소 거리.
            var minimum = i
            // 이 반복에서 처리하는 내부 반복에서 순회하는 인덱스
            for (j in 1..b.length) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                minimum = minOf(minimum, current[j])
            }
            if (minimum > limit) return limit + 1
            // 현재 값과 교체할 임시 값
            val swap = previous; previous = current; current = swap
        }
        return previous[b.length]
    }
}
