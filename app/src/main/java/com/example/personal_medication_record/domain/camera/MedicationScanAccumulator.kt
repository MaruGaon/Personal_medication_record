package com.example.personal_medication_record.domain.camera

import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup
import kotlin.math.abs

data class MedicationObservation(/* 약 이름 인식에서 사용하는 약 묶음 */ val group: MedicationCandidateGroup, /* 약 이름 인식에서 사용하는 경계 */ val bounds: OcrBounds? = null)
data class ScanProgress(/* 약 이름 인식에서 사용하는 카메라 프레임 목록 */ val frames: Int, /* 약 이름 인식에서 사용하는 약 묶음 목록 */ val groups: List<MedicationCandidateGroup>, /* 약 이름 인식에서 사용하는 완료 */ val complete: Boolean)

/** 서로 다른 프레임의 증거를 모은다. 같은 프레임의 중복 검출은 반복 인식으로 세지 않는다. */
class MedicationScanAccumulator(/* 후보 확정 전에 모을 목표 프레임 수 */ val requiredFrames: Int = 10) {
    // 여러 프레임에 걸쳐 유지 중인 약 이름 줄별 상태 목록.
    private val tracks = mutableListOf<Track>()
    // 약 이름 관측이 포함돼 후보 확정에 반영한 프레임 수.
    private var frames = 0

    // 카메라를 다시 시작하거나 다른 처방전으로 판단했을 때 이전 프레임 증거를 비운다.
    fun reset() { tracks.clear(); frames = 0 }

    // 카메라 OCR 프레임의 후보를 위치와 품목코드로 기존 후보에 합치고 확정 가능 여부를 돌려준다.
    fun addFrame(
        // 한 카메라 프레임에서 인식해 찾은 약 후보와 위치 관측 목록
        observations: List<MedicationObservation>,
    ): ScanProgress {
        if (observations.isEmpty()) return progress()
        if (tracks.isNotEmpty()) {
            // 여러 작업이 같이 사용하는 객체나 데이터
            val shared = observations.count { observation -> tracks.any { it.overlaps(observation) } }
            // 판정 기준과 비교한 값
            val compared = minOf(tracks.size, observations.size)
            // 대부분 다른 이름인 처방전으로 바뀌면 이전 처방전 결과와 합치지 않는다.
            if (shared * 5 < compared * 2) reset()
        }
        // 프레임 간 같은 위치의 약 이름을 비교하기 위한 추적 정보
        val frameTracks = linkedMapOf<Track, MutableList<MedicationObservation>>()
        observations.forEach { observation ->
            // 같은 약 이름 줄이라고 판단해 프레임 간에 연결한 관측 상태.
            val track = tracks.filter { it.overlaps(observation) }.maxByOrNull { it.score(observation) }
                ?: Track(observation.group.id.let { id ->
                    if (tracks.any { it.id == id }) "$id:${tracks.size}" else id
                }, observation.group.recognizedText, observation.bounds).also { tracks += it }
            frameTracks.getOrPut(track) { mutableListOf() } += observation
            // 같은 프레임에서 같은 제품이 두 번 읽혀도 같은 Track을 찾을 수 있게 한다.
            observation.group.candidates.forEach { track.medicines[it.itemSeq] = it }
        }
        frameTracks.forEach { (track, evidence) -> track.observe(evidence) }
        frames++
        return progress()
    }

    // 카메라 ViewModel에 보여 줄 처리 프레임 수와 후보를 계산한다.
    private fun progress(): ScanProgress {
        // 카메라 ViewModel이 후보 확인 화면에 표시할 약 이름 묶음.
        val groups = tracks.map { it.group() }
            .sortedWith(compareBy<MedicationCandidateGroup> { it.needsReview }.thenByDescending { it.observationCount })
            .distinctBy { if (it.candidates.size == 1) "drug:${it.candidates.single().itemSeq}" else "group:${it.id}" }
        return ScanProgress(frames, groups, frames >= requiredFrames && groups.isNotEmpty())
    }

    private class Track(/* 현재 처리하는 항목을 구분하는 식별자 */ val id: String, /* 현재 프레임 또는 이미지에서 인식한 문자열 */ var text: String, /* 약 이름 인식에서 사용하는 경계 */ var bounds: OcrBounds?) {
        // 프레임 간 비교와 후보 표시를 위해 품목코드로 모은 제품 목록.
        val medicines = linkedMapOf<String, CatalogMedication>()
        // 해당 품목을 서로 다른 프레임에서 몇 번 읽었는지 세는 맵.
        private val votes = mutableMapOf<String, Int>()
        // 완전히 일치하는 일치 표 목록
        private val exactVotes = mutableMapOf<String, Int>()
        // 중복을 방지하기 위해 이미 확인한 키
        private var seen = 0
        // 후보 줄이 제형 글자 보정으로 찾아진 적이 있는지 여부.
        private var corrected = false

        // 프레임에서 찾은 후보가 이 줄의 기존 품목 및 위치와 겹치는지 확인한다.
        fun overlaps(
            // 기존 추적 줄과 같은 약인지 비교할 현재 프레임의 관측 정보
            observation: MedicationObservation,
        ): Boolean {
            // 한 제품명 줄에서 관측했거나 최종 선택에 보여 줄 후보 묶음.
            val group = observation.group
            if (group.candidates.none { it.itemSeq in medicines }) return false
            // 확정적으로 같은 제품이면 카메라의 작은 위치 변화와 무관하게 묶는다.
            if (group.exact && group.candidates.size == 1 && group.candidates.single().itemSeq in exactVotes) return true
            // 새 값과 비교하거나 복원할 직전 값
            val previous = bounds
            // 현재 프레임에서 찾은 약 이름의 경계
            val current = observation.bounds
            return previous == null || current == null ||
                abs(previous.centerY - current.centerY) <= maxOf(.025f, maxOf(previous.height, current.height) * 1.5f)
        }

        // 여러 줄이 같은 후보를 포함할 때 제품 일치 정도와 위치 차이로 우선순위를 정한다.
        fun score(
            // 이 추적 줄과의 결합 우선순위를 계산할 현재 프레임의 관측 정보
            observation: MedicationObservation,
        ): Float {
            // 두 문자 경계 또는 매칭 범위가 겹친 정도
            val overlap = observation.group.candidates.count { it.itemSeq in medicines }.toFloat()
            return overlap - if (bounds != null && observation.bounds != null)
                abs(bounds!!.centerY - observation.bounds.centerY) else 0f
        }

        // 같은 프레임에서 반복 검출된 제품에 중복 표를 주지 않고 각 후보의 일치 증거를 누적한다.
        fun observe(
            // 현재 프레임에서 이 추적 줄에 연결된 약 후보 관측 목록
            evidence: List<MedicationObservation>,
        ) {
            seen++
            evidence.flatMap { it.group.candidates }.map { it.itemSeq }.toSet().forEach { id -> votes[id] = (votes[id] ?: 0) + 1 }
            evidence.filter { it.group.exact && !it.group.formCorrected }.map { it.group.candidates.single().itemSeq }.toSet()
                .forEach { id -> exactVotes[id] = (exactVotes[id] ?: 0) + 1 }
            corrected = corrected || evidence.any { it.group.formCorrected }
            // 해당 줄의 대표 문구와 위치를 갱신하는 데 쓸 최근 인식 정보.
            val latest = evidence.firstOrNull { it.group.exact && !it.group.formCorrected } ?: evidence.first()
            text = latest.group.recognizedText
            bounds = latest.bounds ?: bounds
        }

        // 누적 점수를 후보 선택 화면에서 사용할 약 이름 그룹으로 바꾼다.
        fun group(): MedicationCandidateGroup {
            // 완전히 일치하는 식별자
            val exactId = exactVotes.keys.singleOrNull()
            // 여러 프레임에서 동일하게 정확 일치한 결과
            val repeatedExact = exactId?.takeIf { (exactVotes[it] ?: 0) >= 2 }
            // 현재 선택하거나 적용할 수 있는 설정
            val options = if (repeatedExact != null) listOf(medicines.getValue(repeatedExact)) else medicines.values
                .sortedWith(compareByDescending<CatalogMedication> { exactVotes[it.itemSeq] ?: 0 }
                    .thenByDescending { votes[it.itemSeq] ?: 0 }.thenBy { it.name }).take(5)
            // 정확한 이름 일치로 확인된 후보 또는 누적 득표.
            val exact = exactId != null && options.size == 1
            return MedicationCandidateGroup(id, text, options, exact, seen,
                needsReview = seen < 2 || !exact || repeatedExact == null || corrected, formCorrected = corrected)
        }
    }
}
