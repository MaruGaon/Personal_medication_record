package com.example.personal_medication_record.data.camera

import androidx.core.graphics.createBitmap
import com.example.personal_medication_record.domain.camera.OcrBounds
import com.example.personal_medication_record.domain.camera.OcrLine
import com.example.personal_medication_record.domain.camera.RecognizedDocument
import com.example.personal_medication_record.domain.camera.ScanProcessing
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.math.hypot

/** UI와 인식 엔진을 분리하여 촬영/정리 흐름을 실제 OCR 없이도 검증할 수 있다. */
fun interface MedicationTextRecognizer {
    // OCR 엔진이 이미지에서 인식한 문자열을 반환하는 기본 계약이다.
    suspend fun recognize(
        // 텍스트를 인식할 ML Kit 입력 이미지
        image: InputImage,
    ): String
    // 카메라와 갤러리 OCR에서 줄 단위 문서를 얻는다. 위치를 지원하지 않는 구현은 문자열로 문서를 만든다.
    suspend fun recognizeDocument(
        // 줄 단위 문서와 좌표를 인식할 ML Kit 입력 이미지
        image: InputImage,
    ): RecognizedDocument = RecognizedDocument.fromText(recognize(image))
    // 스캔 시작 시 OCR 엔진의 첫 작업 지연을 줄이기 위해 준비한다.
    suspend fun prepare() {}
    // 스캔 종료 시 인식기 자원을 정리하는 계약이다.
    fun release() {}
}

/** 프레임의 소유권은 수신자가 넘겨받으며 인식 완료/실패/취소 후 반드시 close한다. */
interface CapturedMedicationImage : AutoCloseable {
    // OCR 작업에서 ML Kit에 전달할 입력 이미지를 요청한다.
    fun inputImage(): InputImage
    /** 크롭/기울기 보정 후 인식 좌표를 원래 가이드 좌표로 되돌린다. */
    // 전처리 이미지의 OCR 좌표를 원본 이미지 좌표로 돌리는 계약이다.
    fun mapToSource(
        // 원본 이미지 좌표계로 역변환할 인식 문서
        document: RecognizedDocument,
    ): RecognizedDocument = document
}

class KoreanMedicationTextRecognizer internal constructor(
    // 인식에 사용할 클라이언트를 생성하는 함수
    private val createClient: () -> TextRecognizer,
) : MedicationTextRecognizer {
    @Inject constructor() : this({ TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) })

    private class Worker {
        // 이 OCR 작업 슬롯에서 사용 중인 ML Kit 인식기.
        var client: TextRecognizer? = null
        // 병렬 OCR 슬롯이 현재 다른 요청에 배정됐는지 여부.
        var busy = false
        // OCR 슬롯의 인식기가 첫 준비 작업을 완료했는지 여부.
        var prepared = false
        // 현재 작업이 끝나면 클라이언트를 정리해야 하는지 여부
        var retireAfterUse = false
    }
    // OCR 작업 슬롯의 인식기와 사용 여부를 동시에 갱신하지 않게 하는 락.
    private val lock = Any()
    // 실행 중인 작업 객체 목록
    private val workers = List(ScanProcessing.MAX_PARALLEL_FRAMES) { Worker() }
    // 동시에 분석할 수 있는 작업 수를 제어하는 객체
    private val permits = Semaphore(ScanProcessing.MAX_PARALLEL_FRAMES)
    // 인식 준비 작업을 중복 실행하지 않게 하는 락
    private val preparationLock = Mutex()

    // 스캔 시작 시 최대 병렬 처리 수에 맞춰 ML Kit 인식기를 준비한다.
    override suspend fun prepare() {
        preparationLock.withLock {
            if (synchronized(lock) { workers.all { it.prepared && it.client != null } }) return@withLock
            coroutineScope {
                repeat(ScanProcessing.MAX_PARALLEL_FRAMES) {
                    launch {
                        withWorker { worker, client ->
                            if (!synchronized(lock) { worker.prepared }) {
                                // 비트맵
                                val bitmap = createBitmap(64, 64)
                                try { processOnWorker(worker, client, InputImage.fromBitmap(bitmap, 0)) }
                                finally { bitmap.recycle() }
                            }
                        }
                    }
                }
            }
        }
    }

    // OCR 호출자가 원문 문자열만 필요할 때 ML Kit 결과의 텍스트를 반환한다.
    override suspend fun recognize(
        // 원문 문자열을 추출할 ML Kit 입력 이미지
        image: InputImage,
    ): String = process(image).text.trim()

    // 약 이름 줄 필터와 프레임 누적에 쓰도록 인식한 글자와 줄 위치를 함께 반환한다.
    override suspend fun recognizeDocument(
        // 줄 텍스트와 위치 경계를 추출할 ML Kit 입력 이미지
        image: InputImage,
    ): RecognizedDocument {
        // 이미지에 OCR을 적용해 반환된 텍스트 인식 결과
        val result = process(image)
        // 글자와 상대 위치가 함께 있는 OCR 줄 목록.
        val lines = result.textBlocks.flatMap { block -> block.lines.map { line ->
            // OCR 줄의 위치를 이미지 너비·높이로 나눈 경계. 제품명 줄 선택에 사용한다.
            val bounds = line.boundingBox?.takeIf { it.width() > 0 && it.height() > 0 }?.let { rect ->
                OcrBounds(rect.left.toFloat() / image.width, rect.top.toFloat() / image.height,
                    rect.right.toFloat() / image.width, rect.bottom.toFloat() / image.height)
            }
            // 글자나 영역의 꼭짓점 좌표 목록
            val corners = line.cornerPoints
            // 글자 크기를 대표하는 높이(px)
            val characterHeight = if (corners != null && corners.size == 4) (0..3).minOf { index ->
                // 현재 꼭짓점과 이어지는 다음 꼭짓점
                val next = corners[(index + 1) % 4]
                hypot((corners[index].x - next.x).toDouble(), (corners[index].y - next.y).toDouble())
            }.toFloat() / image.height else bounds?.height
            OcrLine(line.text.trim(), bounds, characterHeight)
        } }
        return RecognizedDocument(result.text.trim(), lines)
    }

    // 문자열 및 문서 인식에서 사용할 작업 슬롯과 ML Kit 클라이언트를 배정한다.
    private suspend fun process(
        // 작업 슬롯에 배정해 OCR을 실행할 ML Kit 입력 이미지
        image: InputImage,
    ): Text = withWorker { worker, client ->
        processOnWorker(worker, client, image)
    }

    // ML Kit 작업이 실제로 끝날 때까지 입력 자원을 유지한다. 사용한 작업 슬롯을 준비 완료 상태로 표시한다.
    private suspend fun processOnWorker(
        // 이번 OCR 작업을 수행할 병렬 작업 슬롯
        worker: Worker,
        // 슬롯에 할당된 ML Kit 텍스트 인식기 클라이언트
        client: TextRecognizer,
        // 인식기에 전달할 ML Kit 입력 이미지
        image: InputImage,
    ): Text {
        // 취소만으로 ML Kit Task는 멈추지 않으므로 완료까지 입력과 전용 인식기를 유지한다.
        return withContext(NonCancellable) { client.process(image).await() }
            .also { synchronized(lock) { worker.prepared = true } }
    }

    // 병렬 OCR 요청에 비어 있는 인식기를 하나 배정하고 종료 시 슬롯을 돌려준다.
    private suspend fun <T> withWorker(
        // 배정받은 작업 슬롯과 인식기 클라이언트로 실행할 작업 블록
        block: suspend (Worker, TextRecognizer) -> T,
    ): T = permits.withPermit {
        // worker는 배정한 OCR 슬롯이고 client는 그 슬롯에서만 사용하는 ML Kit 인식기다.
        val (worker, client) = synchronized(lock) {
            // 인식기 하나와 그 사용 상태를 관리하는 병렬 작업 슬롯.
            val worker = workers.firstOrNull { !it.busy && !it.prepared } ?: workers.first { !it.busy }
            // 이 OCR 작업 슬롯에서 사용 중인 ML Kit 인식기.
            val client = worker.client ?: createClient().also { worker.client = it }
            worker.busy = true
            worker to client
        }
        try {
            currentCoroutineContext().ensureActive()
            block(worker, client)
        } finally {
            synchronized(lock) {
                worker.busy = false
                if (worker.retireAfterUse) closeWorker(worker)
            }
        }
    }

    // 스캔 종료 시 쉬고 있는 인식기를 닫고, 사용 중인 인식기는 작업이 끝난 뒤 닫도록 표시한다.
    override fun release() {
        synchronized(lock) {
            workers.forEach { if (it.busy) it.retireAfterUse = true else closeWorker(it) }
        }
    }

    // OCR 인식기 한 개를 닫고 다음 사용 시 다시 준비할 수 있도록 내부 상태를 초기화한다.
    private fun closeWorker(
        // 인식기 클라이언트를 닫고 상태를 초기화할 작업 슬롯
        worker: Worker,
    ) {
        worker.client?.close()
        worker.client = null
        worker.prepared = false
        worker.retireAfterUse = false
    }
}
