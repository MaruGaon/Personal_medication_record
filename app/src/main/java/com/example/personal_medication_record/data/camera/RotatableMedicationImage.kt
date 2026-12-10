package com.example.personal_medication_record.data.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import com.example.personal_medication_record.domain.camera.RecognizedDocument
import java.util.concurrent.atomic.AtomicBoolean

/** The source stays alive until all sequential orientation attempts finish. */
internal interface RotatableMedicationImage : CapturedMedicationImage {
    // 갤러리 OCR이 비교할 회전 각도의 분석 이미지를 요청하는 계약이다.
    fun forRotation(
        // 적용할 시계 방향 회전 각도(0, 90, 180, 270)
        degrees: Int,
    ): CapturedMedicationImage
}

internal class RotatableBitmapMedicationImage(private /* 비트맵 */ val bitmap: Bitmap) : RotatableMedicationImage {
    // 갤러리 원본 비트맵을 이미 해제했는지 여부.
    private val closed = AtomicBoolean(false)
    // OCR 방향을 비교할 때 여러 회전본의 기준이 되는 갤러리 원본 비트맵.
    private val original = BitmapMedicationImage(bitmap, ownsBitmap = false) { OcrImageMode.CONTRAST }

    // 갤러리 이미지가 OCR에 넘길 기본 방향의 입력을 만든다.
    override fun inputImage() = original.inputImage()
    // OCR로 얻은 줄 위치를 기본 방향 이미지의 좌표에 맞춘다.
    override fun mapToSource(
        // 기본 방향 좌표계로 역변환할 OCR 인식 문서
        document: RecognizedDocument,
    ) = original.mapToSource(document)

    // 갤러리 OCR이 후보 각도를 평가할 수 있도록 원본 비트맵의 회전본을 만든다.
    override fun forRotation(
        // 원본 비트맵에 적용할 시계 방향 회전 각도(0, 90, 180, 270)
        degrees: Int,
    ): CapturedMedicationImage {
        check(!closed.get())
        require(degrees in listOf(0, 90, 180, 270))
        // 지정 각도만큼 회전한 이미지 또는 좌표
        val rotated = if (degrees == 0) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
            Matrix().apply { postRotate(degrees.toFloat()) }, true)
        // Each attempt does deskew/crop in its own upright coordinates. Results from different
        // directions are compared, never merged, so their line positions cannot collide.
        return BitmapMedicationImage(rotated, ownsBitmap = rotated !== bitmap) { OcrImageMode.CONTRAST }
    }

    // 이미지 방향 비교가 끝나거나 작업을 취소할 때 원본 비트맵을 해제한다.
    override fun close() {
        if (closed.compareAndSet(false, true)) { original.close(); bitmap.recycle() }
    }
}
