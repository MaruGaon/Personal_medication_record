package com.example.personal_medication_record.domain.catalog

import java.io.DataInput
import java.io.DataOutput

/** 사전에 저장하는 정규화/색인 생성 규칙 또는 저장 구조를 바꾸면 VERSION도 올린다. */
internal object DrugDictionaryCodec {
    // 사전 데이터의 저장 형식을 식별하는 버전. 읽기 시 호환성을 확인한다.
    const val VERSION = 3
    // 파일의 저장 형식을 확인하기 위한 고정 식별 값
    private const val MAGIC = 0x44524731
    // 최대 개수
    private const val MAX_COUNT = 2_000_000

    // 사전 저장소가 약 목록과 검색 인덱스를 디스크에 저장할 때 바이너리로 직렬화한다.
    fun write(
        // 직렬화된 사전 바이너리를 기록할 출력 스트림
        output: DataOutput,
        // 디스크에 저장할 약품 목록 및 검색 인덱스 스냅샷
        snapshot: DrugDictionarySnapshot,
        // 직렬화 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ) {
        // 사전 저장 형식으로 문자열과 배열을 쓰는 객체.
        val writer = Writer(output, checkCancelled)
        output.writeInt(MAGIC)
        output.writeInt(VERSION)
        output.writeInt(snapshot.medicines.size)
        snapshot.medicines.forEach { medicine ->
            checkCancelled()
            writer.string(medicine.itemSeq); writer.string(medicine.name); writer.string(medicine.manufacturer)
        }
        writer.strings(snapshot.patterns)
        output.writeInt(snapshot.targets.size)
        snapshot.targets.forEach { writer.ints(it) }
        writer.ints(snapshot.patternOrder)
        with(snapshot.automaton) {
            writer.ints(first); writer.ints(failure); writer.ints(terminal); writer.ints(outputLink)
            output.writeInt(edgeChar.size)
            edgeChar.forEachIndexed { index, char ->
                if (index % 1024 == 0) checkCancelled()
                output.writeChar(char.code)
            }
            writer.ints(edgeChild); writer.ints(edgeNext); writer.ints(rootChildren)
        }
        with(snapshot.candidates) {
            writer.strings(labels); writer.strings(bases); writer.strings(orderedTexts); writer.ints(orderedIds)
            output.writeInt(postings.size)
            postings.forEach { (gram, ids) -> writer.string(gram); writer.ints(ids) }
        }
    }

    // 사전 저장소가 바이너리에서 약 목록과 검색 인덱스를 복원한다.
    fun read(
        // 저장된 사전 바이너리를 읽어 들일 입력 스트림
        input: DataInput,
        // 역직렬화 도중 작업 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ): DrugDictionarySnapshot {
        // 저장 형식에서 문자열과 배열을 읽고 크기를 확인하는 객체.
        val reader = Reader(input, checkCancelled)
        require(input.readInt() == MAGIC && input.readInt() == VERSION) { "Unsupported dictionary format" }
        // 저장하거나 복원할 사전의 제품 이름과 품목코드 목록.
        val medicines = List(reader.count(200_000)) {
            checkCancelled()
            CatalogMedication(reader.string(), reader.string(), reader.string())
        }
        // 정확 이름 검색에 사용한 정규화 패턴 목록.
        val patterns = reader.strings()
        // 패턴이나 입력과 연결된 대상 목록
        val targets = List(reader.count()) { reader.ints() }
        // 패턴을 사전식으로 나열한 인덱스 순서.
        val order = reader.ints()
        // 노드별 첫 간선 인덱스 배열
        val first = reader.ints(); /* 문자 불일치 시 이동할 노드의 인덱스 배열 */ val failure = reader.ints(); /* 각 노드에서 끝나는 패턴의 인덱스 배열 */ val terminal = reader.ints(); /* 검색 사전에서 읽은 오토마톤 출력 링크 배열 */ val output = reader.ints()
        // 정확 검색 인덱스에 저장한 문자 전이 코드 배열.
        val chars = CharArray(reader.count()) { index ->
            if (index % 1024 == 0) checkCancelled()
            input.readChar()
        }
        // 정확 일치 인덱스의 상태와 전이 배열을 담은 스냅샷.
        val automaton = AhoSnapshot(first, failure, terminal, output, chars, reader.ints(), reader.ints(), reader.ints())
        // 유사 이름 검색용 인덱스에서 사용한 표시 이름 목록.
        val labels = reader.strings(); /* 문자열 비교나 복원에 사용하는 기준 항목 */ val bases = reader.strings(); /* 약품 사전에서 사용하는 문자열 목록 */ val texts = reader.strings(); /* 약품 사전에서 사용하는 식별자 목록 */ val ids = reader.ints()
        // 검색 토큰에서 후보 품목 인덱스를 찾는 역색인
        val postings = LinkedHashMap<String, IntArray>()
        repeat(reader.count(200_000)) {
            // 유사 검색에 쓰는 문자 조각 하나
            val gram = reader.string()
            require(postings.put(gram, reader.ints()) == null) { "Duplicate dictionary gram" }
        }
        return DrugDictionarySnapshot(medicines, patterns, targets, order, automaton,
            CandidateIndexSnapshot(labels, bases, texts, ids, postings))
    }

    private class Writer(/* 현재 단계에서 내보내는 처리 결과 */ val output: DataOutput, /* 장시간 처리 중 취소 여부를 확인하는 콜백 */ val checkCancelled: () -> Unit) {
        // 사전 저장 형식에 문자열 길이와 UTF-8 데이터를 기록한다.
        fun string(
            // UTF-8 바이트로 변환해 기록할 문자열
            value: String,
        ) {
            // 사전 파일에 쓰거나 복원할 UTF-8 문자열 바이트.
            val bytes = value.toByteArray(Charsets.UTF_8)
            output.writeInt(bytes.size); output.write(bytes)
        }
        // 약 이름 및 검색 패턴 목록의 개수와 문자열을 기록한다.
        fun strings(
            // 개수와 함께 순서대로 기록할 문자열 목록
            values: List<String>,
        ) {
            output.writeInt(values.size)
            values.forEachIndexed { index, value ->
                if (index % 256 == 0) checkCancelled()
                string(value)
            }
        }
        // 검색 인덱스의 정수 배열을 사전 저장 형식으로 기록한다.
        fun ints(
            // 길이와 함께 순서대로 기록할 정수 배열
            values: IntArray,
        ) {
            checkCancelled()
            output.writeInt(values.size)
            values.forEachIndexed { index, value ->
                if (index % 1024 == 0) checkCancelled()
                output.writeInt(value)
            }
        }
    }

    private class Reader(/* 현재 처리 단계에 들어온 입력 */ val input: DataInput, /* 장시간 처리 중 취소 여부를 확인하는 콜백 */ val checkCancelled: () -> Unit) {
        // 사전을 복원할 때 길이가 지정 범위인지 검사해 잘못된 크기를 거른다.
        fun count(
            // 손상된 파일 방지를 위해 허용할 최대 항목 개수
            maximum: Int = MAX_COUNT,
        ): Int = input.readInt().also { require(it in 0..maximum) }
        // 저장된 길이를 검증한 뒤 사전의 UTF-8 문자열 한 건을 읽는다.
        fun string(): String {
            // 사전 파일에 쓰거나 복원할 UTF-8 문자열 바이트.
            val bytes = ByteArray(count(262_144))
            input.readFully(bytes)
            return bytes.toString(Charsets.UTF_8)
        }
        // 길이와 문자열을 읽어 약 이름 또는 패턴 목록을 복원한다.
        fun strings(): List<String> = List(count()) { index ->
            if (index % 256 == 0) checkCancelled()
            string()
        }
        // 저장된 검색 인덱스의 정수 배열을 복원한다.
        fun ints(): IntArray {
            checkCancelled()
            return IntArray(count()) { index ->
                if (index % 1024 == 0) checkCancelled()
                input.readInt()
            }
        }
    }
}
