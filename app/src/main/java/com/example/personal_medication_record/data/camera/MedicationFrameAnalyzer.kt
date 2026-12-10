package com.example.personal_medication_record.data.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.core.graphics.scale
import com.example.personal_medication_record.domain.camera.FrameStabilityGate
import com.example.personal_medication_record.domain.camera.ScanGuide
import com.example.personal_medication_record.domain.camera.RecognizedDocument
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** 가이드 영상이 0.3초 안정되면 OCR에 넘긴다. 대기 중인 Bitmap은 즉시 해제한다. */
class MedicationFrameAnalyzer(
    // 메인 스레드에서 콜백을 실행하는 실행기
    private val mainExecutor: Executor,
    // 새 프레임을 분석할 수 있는지 확인하는 콜백
    private val canAnalyze: () -> Boolean,
    // 카메라 미리보기 크롭 좌표를 계산할 실제 화면 크기.
    private val viewport: () -> Pair<Int, Int>,
    // 카메라 프레임 이벤트를 상위 호출부에 전달하는 콜백
    private val onFrame: (CapturedMedicationImage) -> Unit,
    // 오류 이벤트를 상위 호출부에 전달하는 콜백
    private val onError: () -> Unit,
    // 정지 판정을 기다리는 중임을 전달하는 콜백
    private val onAwaitingStability: () -> Unit = {},
    // 현재 시각 밀리초
    private val nowMillis: () -> Long = { SystemClock.elapsedRealtime() },
) : ImageAnalysis.Analyzer, AutoCloseable {
    // CameraX 분석 해제 이후 프레임 처리를 막는 플래그.
    private val disposed = AtomicBoolean(false)
    // 결과가 전달되는 중인지 추적하는 상태
    private val delivering = AtomicBoolean(false)
    // 마지막으로 처리한 프레임의 시각
    private var lastFrameAt = Long.MIN_VALUE
    // 마지막 OCR 시각
    private var lastOcrAt = Long.MIN_VALUE
    // 처리 완료된 프레임 수
    private val processedFrames = AtomicInteger(0)
    // 가이드 이미지가 OCR에 충분히 정지했는지 계산하는 상태 객체.
    private val stability = FrameStabilityGate()
    // 대기 안내를 이미 전달했는지 여부
    private var awaitingNotified = false

    // CameraX가 전달한 프레임을 가이드 기준으로 검사한다. 흔들림과 처리 간격을 확인한 뒤 사용할 이미지의 소유권을 OCR에 넘긴다.
    override fun analyze(
        // CameraX가 전달한 실시간 카메라 프레임 프록시
        image: ImageProxy,
    ) {
        // 프레임 간격과 정지 시간을 비교할 단조 증가 시각.
        val now = nowMillis()
        if (disposed.get() || !canAnalyze()) {
            stability.reset()
            awaitingNotified = false
            image.close()
            return
        }
        if ((lastFrameAt != Long.MIN_VALUE && now - lastFrameAt < 100L) ||
            !delivering.compareAndSet(false, true)) {
            image.close()
            return
        }
        lastFrameAt = now
        // 가이드에 해당하는 잘라낸 분석 프레임.
        val frame = try {
            // width는 현재 이미지 처리 영역의 너비(px) · height는 현재 이미지 처리 영역의 높이(px)
            val (width, height) = viewport()
            cropFrame(image, width, height)
        } catch (error: Throwable) {
            if (error is Error && error !is OutOfMemoryError) throw error
            mainExecutor.execute { if (!disposed.get()) onError() }
            null
        } finally {
            image.close()
        }
        if (frame == null) {
            stability.reset()
            delivering.set(false)
            return
        }
        // 현재 프레임이 정지 판정을 통과했는지 여부.
        val stable = try {
            stability.observe(frame.luminanceSample(), now)
        } catch (error: Throwable) {
            frame.close()
            stability.reset()
            delivering.set(false)
            if (error is Error && error !is OutOfMemoryError) throw error
            mainExecutor.execute { if (!disposed.get()) onError() }
            return
        }
        if (!stable) {
            frame.close()
            delivering.set(false)
            if (!awaitingNotified) {
                awaitingNotified = true
                mainExecutor.execute { if (!disposed.get()) onAwaitingStability() }
            }
            return
        }
        // 안정화 뒤에는 OCR 처리와 별개로 최신 프레임을 약 0.1초 간격으로 전달한다.
        if (lastOcrAt != Long.MIN_VALUE && now - lastOcrAt < 100L) {
            frame.close()
            delivering.set(false)
            return
        }
        lastOcrAt = now
        awaitingNotified = false
        try {
            mainExecutor.execute {
                try {
                    if (disposed.get()) frame.close() else onFrame(frame)
                } finally {
                    delivering.set(false)
                }
            }
        } catch (error: Throwable) {
            frame.close()
            delivering.set(false)
            if (error is Error && error !is OutOfMemoryError) throw error
        }
    }

    // 카메라 분석을 해제할 때 호출한다. 새 프레임의 OCR 전달을 중단한다.
    override fun close() { disposed.set(true) }

    // 분석 프레임에서 미리보기의 가이드에 대응하는 영역만 잘라낸다.
    private fun cropFrame(
        // 가이드 영역을 잘라낼 CameraX 원본 프레임
        image: ImageProxy,
        // 카메라 미리보기 뷰의 너비(px)
        viewWidth: Int,
        // 카메라 미리보기 뷰의 높이(px)
        viewHeight: Int,
    ): BitmapMedicationImage? {
        // 한 프레임 크롭 과정에서 생성한 임시 비트맵 목록. 반환할 이미지 외에는 해제한다.
        val bitmaps = mutableListOf<Bitmap>()
        // 크롭 중 새로 만든 중간 비트맵을 기록해 함수 종료 시 정리할 수 있게 한다.
        fun keep(
            // 종료 시 일괄 해제 목록에 등록할 중간 비트맵
            bitmap: Bitmap,
        ): Bitmap = bitmap.also { bitmaps += it }
        // 다음 단계 비트맵과 다른 이전 중간 비트맵을 즉시 해제해 피크 메모리를 줄인다.
        fun releaseIfReplaced(
            // 교체 대상이 되는 이전 단계 비트맵
            previous: Bitmap,
            // 새로 생성된 다음 단계 비트맵
            current: Bitmap,
        ) {
            if (previous !== current) {
                bitmaps.removeAll { it === previous }
                if (!previous.isRecycled) previous.recycle()
            }
        }
        try {
            // 잘라내기 또는 축약 전의 전체 범위나 값
            val full = keep(image.toBitmap())
            // 카메라가 넘긴 원본 프레임의 크롭 영역
            val source = image.cropRect
            if (source.width() <= 0 || source.height() <= 0) return null
            // 가이드 영역에 맞춰 잘라 OCR에 전달할 이미지.
            val cropped = keep(Bitmap.createBitmap(full, source.left, source.top, source.width(), source.height()))
            releaseIfReplaced(full, cropped)
            // 방향을 바로잡은 이미지
            val upright = if (image.imageInfo.rotationDegrees == 0) cropped else keep(Bitmap.createBitmap(
                cropped, 0, 0, cropped.width, cropped.height,
                Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true))
            releaseIfReplaced(cropped, upright)
            // 미리보기 가이드와 대응하는 이미지 크롭 영역.
            val region = ScanGuide.crop(upright.width, upright.height, viewWidth, viewHeight) ?: return null
            // 분석 프레임에서 OCR 대상으로 사용할 관심 영역.
            val roi = keep(Bitmap.createBitmap(upright, region.left, region.top, region.width, region.height))
            releaseIfReplaced(upright, roi)
            // createBitmap이 원본 객체를 반환하는 경우도 고려하여 ROI 소유권만 남긴다.
            bitmaps.removeAll { it === roi }
            // 대기 중 버린 영상은 세지 않고 실제 OCR을 시작할 때만 보정 방식을 바꾼다.
            return BitmapMedicationImage(roi) {
                OcrImageMode.entries[processedFrames.getAndIncrement() % OcrImageMode.entries.size]
            }
        } finally {
            bitmaps.distinct().forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}

internal class BitmapMedicationImage(
    // 비트맵
    private val bitmap: Bitmap,
    // 호출자가 비트맵 수명과 정리를 맡는지 여부
    private val ownsBitmap: Boolean = true,
    // 다음 모드
    private val nextMode: () -> OcrImageMode = { OcrImageMode.ORIGINAL },
) : CapturedMedicationImage {
    // 비트맵 자원을 이미 해제했는지 확인하는 플래그.
    private val closed = AtomicBoolean(false)
    // OCR 입력용 전처리 비트맵과 원본 좌표 변환 정보.
    private var prepared: PreparedOcrImage? = null
    // OCR 작업이 프레임의 비트맵을 전처리하고 ML Kit 입력으로 변환할 때 호출한다.
    override fun inputImage(): InputImage {
        check(!closed.get())
        // 현재 처리 단계에 들어온 입력
        val input = prepared ?: run {
            // 이 OCR 프레임에 적용할 영상 전처리 방식.
            val mode = nextMode()
            // 처리가 이미 시작됐는지 추적하는 상태
            val started = System.nanoTime()
            // 카메라 프레임을 OCR에 넘기기 전에 전처리한 결과
            val result = try { OcrImagePreprocessor.prepare(bitmap, mode) } catch (error: Throwable) {
                if (error is Error && error !is OutOfMemoryError) throw error
                Log.w("MedicationScan", "Image preprocessing failed; using original", error)
                PreparedOcrImage(bitmap, bitmap)
            }
            Log.d("MedicationScan", "preprocess_ms=${(System.nanoTime() - started) / 1_000_000} mode=$mode " +
                "size=${result.bitmap.width}x${result.bitmap.height} deskew=${result.correctionDegrees}")
            result.also { prepared = it }
        }
        return InputImage.fromBitmap(input.bitmap, 0)
    }
    // ML Kit가 반환한 좌표를 전처리 전의 가이드 이미지 기준으로 변환한다.
    override fun mapToSource(
        // 원본 가이드 좌표계로 역변환할 OCR 인식 문서
        document: RecognizedDocument,
    ): RecognizedDocument = prepared?.mapToSource(document) ?: document
    // 정지 판정에 사용할 작은 밝기 표본을 프레임에서 읽는다.
    fun luminanceSample(): IntArray {
        // 정지 비교에 사용할 축소 비트맵.
        val thumbnail = bitmap.scale(48, 64)
        return try {
            // 밝기 표본 계산을 위해 비트맵에서 읽은 픽셀 배열.
            val pixels = IntArray(48 * 64)
            thumbnail.getPixels(pixels, 0, 48, 0, 0, 48, 64)
            IntArray(pixels.size) { index ->
                // 표본의 회색조 밝기를 계산할 픽셀 색.
                val color = pixels[index]
                (77 * ((color ushr 16) and 255) + 150 * ((color ushr 8) and 255) +
                    29 * (color and 255)) shr 8
            }
        } finally {
            if (thumbnail !== bitmap) thumbnail.recycle()
        }
    }
    // 프레임 처리 완료·취소 시 원본과 전처리 비트맵을 해제한다.
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            prepared?.close()
            if (ownsBitmap) bitmap.recycle()
        }
    }
}
