package com.example.personal_medication_record.domain.catalog

/** 완성된 검색 자료. 복원 시 이름 정규화/정렬/트리 생성을 반복하지 않는다. */
internal data class DrugDictionarySnapshot(
    // 사전의 모든 검색 인덱스가 참조하는 제품 목록.
    val medicines: List<CatalogMedication>,
    // 정확 일치 검색기가 비교하는 정규화 약 이름 패턴 목록.
    val patterns: List<String>,
    // 패턴이나 입력과 연결된 대상 목록
    val targets: List<IntArray>,
    // 부분 검색을 위해 패턴을 정렬한 인덱스 순서
    val patternOrder: IntArray,
    // 정확 일치 검색기를 디스크에서 복원할 노드·전이 정보.
    val automaton: AhoSnapshot,
    // OCR의 유사 이름 검색기를 복원할 인덱스 데이터.
    val candidates: CandidateIndexSnapshot,
)

internal data class AhoSnapshot(
    // 노드별 첫 간선 인덱스 배열
    val first: IntArray, /* 문자 불일치 시 이동할 노드의 인덱스 배열 */ val failure: IntArray, /* 각 노드에서 끝나는 패턴의 인덱스 배열 */ val terminal: IntArray, /* 실패 전이를 따라 추가 일치 결과를 찾는 출력 링크 */ val outputLink: IntArray,
    // 트라이 간선마다 비교할 문자
    val edgeChar: CharArray, /* 트라이 간선이 가리키는 도착 노드 */ val edgeChild: IntArray, /* 같은 노드에서 나가는 다음 간선의 인덱스 */ val edgeNext: IntArray, /* 첫 문자에서 트라이 노드로 바로 이동하기 위한 매핑 */ val rootChildren: IntArray,
)

internal data class CandidateIndexSnapshot(
    // 유사 검색 인덱스가 사용한 제품 표시 이름 목록.
    val labels: List<String>, /* 문자열 비교나 복원에 사용하는 기준 항목 */ val bases: List<String>,
    // 정렬된 문자열 목록
    val orderedTexts: List<String>, /* 정렬된 식별자 목록 */ val orderedIds: IntArray, /* 검색 토큰에서 후보 품목 인덱스를 찾는 역색인 */ val postings: Map<String, IntArray>,
)
