package com.example.personal_medication_record.domain.catalog

/** 다수의 검색어를 함께 찾는 Aho–Corasick. 노드별 Map 대신 배열에 간선을 보관한다. */
internal class AhoCorasick private constructor(
    // OCR 원문에서 한 번에 검색할 정규화 약 이름 패턴 목록.
    private val patterns: List<String>, restored: AhoSnapshot?, checkCancelled: () -> Unit,
) {
    constructor(patterns: List<String>, checkCancelled: () -> Unit = {}) : this(patterns, null, checkCancelled)
    // 노드별 첫 번째 간선 인덱스. 연결된 간선이 없으면 -1
    private var first = IntArray(1024) { -1 }
    // 다음 문자가 일치하지 않을 때 이동할 노드의 인덱스
    private var failure = IntArray(1024)
    // 이 노드에서 끝나는 패턴의 인덱스. 끝나는 패턴이 없으면 -1
    private var terminal = IntArray(1024) { -1 }
    // 실패 전이를 따라 추가 일치 결과를 찾는 출력 링크
    private var outputLink = IntArray(1024) { -1 }
    // 트라이 간선마다 비교할 문자
    private var edgeChar = CharArray(1024)
    // 트라이 간선이 가리키는 도착 노드
    private var edgeChild = IntArray(1024)
    // 같은 노드에서 나가는 다음 간선의 인덱스
    private var edgeNext = IntArray(1024) { -1 }
    // 첫 문자에서 트라이 노드로 바로 이동하기 위한 매핑
    private var rootChildren = IntArray(65536) { -1 }
    // 루트 노드를 포함해 현재 할당된 노드 수
    private var nodes = 1
    // 현재 추가한 간선 수이자 다음 간선 인덱스
    private var edges = 0

    init {
        if (restored != null) {
            // 노드 개수
            val nodeCount = restored.first.size
            // 간선 개수
            val edgeCount = restored.edgeChar.size
            require(nodeCount > 0 && restored.rootChildren.size == 65536)
            require(restored.failure.size == nodeCount && restored.terminal.size == nodeCount && restored.outputLink.size == nodeCount)
            require(restored.edgeChild.size == edgeCount && restored.edgeNext.size == edgeCount)
            restored.first.indices.forEach { index ->
                if (index % 1024 == 0) checkCancelled()
                require(restored.first[index] in -1 until edgeCount)
                require(restored.failure[index] in 0 until nodeCount)
                require(restored.terminal[index] in -1 until patterns.size)
                require(restored.outputLink[index] in -1 until nodeCount)
            }
            require(restored.edgeChild.all { it in 0 until nodeCount })
            require(restored.edgeNext.all { it in -1 until edgeCount })
            require(restored.rootChildren.all { it in -1 until nodeCount })
            first = restored.first; failure = restored.failure; terminal = restored.terminal
            outputLink = restored.outputLink; edgeChar = restored.edgeChar; edgeChild = restored.edgeChild
            edgeNext = restored.edgeNext; rootChildren = restored.rootChildren
            nodes = nodeCount; edges = edgeCount
        } else {
            patterns.forEachIndexed { index, pattern ->
                require(pattern.isNotEmpty())
                if (index % 256 == 0) checkCancelled()
                // 패턴을 추가하거나 스캔할 때 현재 위치를 가리키는 검색 노드.
                var node = 0
                // 현재 패턴을 트라이에 추가할 때 순서대로 확인하는 문자
                for (char in pattern) {
                    // 현재 문자로 전이하는 자식 노드.
                    var child = child(node, char)
                    if (child < 0) {
                        child = newNode()
                        addEdge(node, char, child)
                    }
                    node = child
                }
                check(terminal[node] == -1) { "Patterns must be unique" }
                terminal[node] = index
            }
            // 실패 링크를 만들 때 깊이 순으로 탐색할 노드 목록.
            val queue = IntArray(nodes)
            // 배열 기반 대기열에서 다음 항목을 꺼낼 위치
            var head = 0
            // 배열 기반 대기열에 다음 항목을 넣을 위치
            var tail = 0
            // 검색 노드에서 다른 노드로 이어지는 문자 전이.
            var edge = first[0]
            while (edge >= 0) {
                queue[tail++] = edgeChild[edge]
                edge = edgeNext[edge]
            }
            while (head < tail) {
                if (head % 1024 == 0) checkCancelled()
                // 새 문자 전이를 연결할 출발 노드.
                val parent = queue[head++]
                edge = first[parent]
                while (edge >= 0) {
                    // 현재 자동 검색 상태에서 전이를 찾을 문자.
                    val char = edgeChar[edge]
                    // 패턴을 추가하거나 스캔할 때 현재 위치를 가리키는 검색 노드.
                    val node = edgeChild[edge]
                    // 부모 노드의 실패 링크부터 거슬러 올라가며 확인할 대체 노드
                    var fallback = failure[parent]
                    // 문자 전이를 따라간 뒤 도착하는 검색 상태.
                    var destination = child(fallback, char)
                    while (fallback != 0 && destination < 0) {
                        fallback = failure[fallback]
                        destination = child(fallback, char)
                    }
                    failure[node] = if (destination >= 0) destination else 0
                    // 현재 노드의 실패 전이 대상 또는 그 연결 배열
                    val fail = failure[node]
                    outputLink[node] = if (terminal[fail] >= 0) fail else outputLink[fail]
                    queue[tail++] = node
                    edge = edgeNext[edge]
                }
            }
            first = first.copyOf(nodes)
            failure = failure.copyOf(nodes)
            terminal = terminal.copyOf(nodes)
            outputLink = outputLink.copyOf(nodes)
            edgeChar = edgeChar.copyOf(edges)
            edgeChild = edgeChild.copyOf(edges)
            edgeNext = edgeNext.copyOf(edges)
        }
    }

    // 정확 이름 검색에 쓰는 노드와 전이 배열을 디스크 사전에 저장할 형태로 제공한다.
    fun snapshot() = AhoSnapshot(first, failure, terminal, outputLink, edgeChar, edgeChild, edgeNext, rootChildren)

    companion object {
        // 디스크 사전을 불러올 때 저장된 상태로 정확 검색기를 복원한다.
        fun restore(
            // 오토마톤과 함께 사용할 정규화 약 이름 패턴 목록
            patterns: List<String>,
            // 디스크 사전에서 읽어 온 오토마톤 상태·전이 스냅샷
            snapshot: AhoSnapshot,
            // 복원 검증 도중 작업 취소 여부를 확인하는 콜백
            checkCancelled: () -> Unit,
        ) =
            AhoCorasick(patterns, snapshot, checkCancelled)
    }

    // 한 OCR 줄에서 사전에 등록된 패턴과 일치한 구간을 모두 콜백으로 보낸다.
    fun scan(
        // 패턴 일치를 탐색할 정규화된 OCR 문자열
        text: String,
        // 패턴이 일치할 때마다 시작·끝(배타) 인덱스와 패턴 인덱스를 전달받는 콜백
        onMatch: (start: Int, endExclusive: Int, pattern: Int) -> Unit,
    ) {
        // 현재 입력 문자까지 처리한 오토마톤 노드 번호
        var state = 0
        text.forEachIndexed { index, char ->
            // 입력 문자를 따라 이동할 다음 트라이 노드
            var next = child(state, char)
            while (state != 0 && next < 0) {
                state = failure[state]
                next = child(state, char)
            }
            state = if (next >= 0) next else 0
            // 현재 노드에서 일치 결과를 열거할 시작 위치
            var output = state
            while (output >= 0) {
                // 현재 문자열에서 비교하거나 해석할 패턴
                val pattern = terminal[output]
                if (pattern >= 0) onMatch(index + 1 - patterns[pattern].length, index + 1, pattern)
                output = outputLink[output]
            }
        }
    }

    // 스캔과 인덱스 구성에서 현재 노드의 문자 전이를 찾는다.
    private fun child(
        // 자식 전이를 조회할 현재 트라이 노드 인덱스
        node: Int,
        // 다음 노드로 이동할 기준 문자
        char: Char,
    ): Int {
        if (node == 0) return rootChildren[char.code]
        // 검색 노드에서 다른 노드로 이어지는 문자 전이.
        var edge = first[node]
        while (edge >= 0) {
            if (edgeChar[edge] == char) return edgeChild[edge]
            edge = edgeNext[edge]
        }
        return -1
    }

    // 사전 패턴을 인덱스에 넣을 때 다음 노드를 할당한다.
    private fun newNode(): Int {
        if (nodes == first.size) {
            // 새 값과 비교할 변경 전 값
            val old = first.size
            first = first.copyOf(old * 2).also { it.fill(-1, old) }
            failure = failure.copyOf(old * 2)
            terminal = terminal.copyOf(old * 2).also { it.fill(-1, old) }
            outputLink = outputLink.copyOf(old * 2).also { it.fill(-1, old) }
        }
        return nodes++
    }

    // 사전 패턴의 문자를 따라 탐색할 수 있도록 노드 사이의 전이를 추가한다.
    private fun addEdge(
        // 새 간선이 출발하는 부모 트라이 노드 인덱스
        parent: Int,
        // 부모에서 자식으로 전이할 때 비교할 문자
        char: Char,
        // 간선이 가리킬 도착 자식 트라이 노드 인덱스
        child: Int,
    ) {
        if (edges == edgeChar.size) {
            edgeChar = edgeChar.copyOf(edges * 2)
            edgeChild = edgeChild.copyOf(edges * 2)
            edgeNext = edgeNext.copyOf(edges * 2)
        }
        edgeChar[edges] = char
        edgeChild[edges] = child
        edgeNext[edges] = first[parent]
        first[parent] = edges++
        if (parent == 0) rootChildren[char.code] = child
    }
}
