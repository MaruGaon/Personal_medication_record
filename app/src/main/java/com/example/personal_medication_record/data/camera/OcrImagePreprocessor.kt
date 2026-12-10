package com.example.personal_medication_record.data.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import com.example.personal_medication_record.domain.camera.OcrBounds
import com.example.personal_medication_record.domain.camera.RecognizedDocument
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class OcrImageMode { CONTRAST, BINARY, ORIGINAL }

/** 생성한 영상만 소유한다. 원본은 CapturedMedicationImage가 해제한다. */
internal class PreparedOcrImage(
    // 비트맵
    val bitmap: Bitmap,
    // 원본에서 읽은 입력 데이터
    private val source: Bitmap,
    sourceToInput: Matrix = Matrix(),
    // 이미지 기울기를 바로잡을 회전 각도
    val correctionDegrees: Float = 0f,
) : AutoCloseable {
    // 전처리 이미지 좌표를 원본 이미지로 되돌리는 변환
    private val inputToSource = Matrix().also { check(sourceToInput.invert(it)) }
    // 전처리된 이미지와 원본 사이의 확대 비율. 문자 높이를 원본 기준으로 변환한다.
    private val scale = FloatArray(9).also(sourceToInput::getValues).let {
        kotlin.math.hypot(it[Matrix.MSCALE_Y].toDouble(), it[Matrix.MSKEW_X].toDouble()).toFloat()
    }

    // 크롭·회전·축소를 거친 이미지에서 얻은 글자 위치를 원본 위치로 환산한다.
    fun mapToSource(
        // 전처리 이미지 기준으로 인식된 OCR 문서
        document: RecognizedDocument,
    ): RecognizedDocument = document.copy(lines = document.lines.map { line ->
        // 인식된 줄이나 연결 성분의 이미지 내 경계.
        val bounds = line.bounds?.let { b ->
            // OCR 줄의 상대 경계를 비트맵 픽셀 좌표로 바꾼 사각형.
            val rect = RectF(b.left * bitmap.width, b.top * bitmap.height, b.right * bitmap.width, b.bottom * bitmap.height)
            inputToSource.mapRect(rect)
            OcrBounds((rect.left / source.width).coerceIn(0f, 1f), (rect.top / source.height).coerceIn(0f, 1f),
                (rect.right / source.width).coerceIn(0f, 1f), (rect.bottom / source.height).coerceIn(0f, 1f))
        }
        line.copy(bounds = bounds, characterHeight = line.characterHeight?.let { it * bitmap.height / scale / source.height })
    })

    // OCR이 끝났을 때 전처리 과정에서 소유한 비트맵을 해제한다.
    override fun close() { if (bitmap !== source && !bitmap.isRecycled) bitmap.recycle() }
}

/** 파일 없이 처리한다. 기울기는 충분한 글자 모양이 있을 때만 ±7도 안에서 보정한다. */
internal object OcrImagePreprocessor {
    // 카메라 및 이미지 OCR에서 사용할 대비 보정본이나 이진화본을 만든다. 기울기와 문자 영역을 보정하고 원본과의 좌표 관계를 보관한다.
    fun prepare(
        // 전처리할 원본 카메라 또는 갤러리 비트맵
        source: Bitmap,
        // 적용할 전처리 모드(원본·대비 보정·이진화)
        mode: OcrImageMode,
    ): PreparedOcrImage {
        if (mode == OcrImageMode.ORIGINAL) return PreparedOcrImage(source, source)
        // 전처리 후 정리해야 하는 중간 이미지 목록
        val owned = mutableListOf<Bitmap>()
        // 처리 도중 생성한 비트맵을 보관해 최종 출력 외의 중간 이미지를 정리한다.
        fun keep(
            // 종료 시 정리 대상 목록에 등록할 중간 비트맵
            bitmap: Bitmap,
        ) = bitmap.also { if (it !== source) owned += it }
        // 이전 단계 중간 비트맵이 더 이상 필요 없을 때 즉시 해제해 병렬 전처리 피크 메모리를 낮춘다.
        fun releaseIfOwned(
            // 해제를 시도할 이전 단계 중간 비트맵
            bitmap: Bitmap,
            // 계속 사용할 새 비트맵 (동일 인스턴스면 해제하지 않음)
            retained: Bitmap? = null,
        ) {
            if (bitmap !== source && bitmap !== retained) {
                owned.removeAll { it === bitmap }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
        try {
            // 과도한 메모리/처리 시간을 제한한다. DPI 메타데이터 변경이나 무조건 확대는 하지 않는다.
            val ratio = minOf(1f, 1920f / maxOf(source.width, source.height))
            // 전처리 단계에서 현재 작업 중인 중간 비트맵
            val working = if (ratio < 1f) keep(Bitmap.createScaledBitmap(source,
                (source.width * ratio).roundToInt().coerceAtLeast(1),
                (source.height * ratio).roundToInt().coerceAtLeast(1), true)) else source
            // 축소본의 너비·높이를 보관해 working을 회색조 추출 직후 해제할 수 있게 한다.
            val workingWidth = working.width
            val workingHeight = working.height
            // 원본 좌표에서 전처리 좌표로 이동하는 변환 행렬.
            val transform = Matrix().apply { setScale(workingWidth.toFloat() / source.width, workingHeight.toFloat() / source.height) }
            // 원본 색상을 회색조로 바꾼 픽셀 배열.
            val gray = grayscale(working)
            releaseIfOwned(working)
            normalize(gray)
            // OCR 전처리에서 가로 글자 줄을 맞추기 위해 적용할 각도.
            val angle = estimateSkew(gray, workingWidth, workingHeight)
            // 대비 보정 또는 이진화가 끝난 출력 픽셀의 밝기 배열.
            val values = if (mode == OcrImageMode.BINARY) threshold(gray, workingWidth, workingHeight) else gray
            // 별도 픽셀 배열을 추가 할당하지 않고 values 배열을 제자리에서 ARGB 색상 값으로 변환한다.
            for (i in values.indices) {
                // 현재 위치의 회색조 밝기 값
                val v = values[i]
                values[i] = Color.rgb(v, v, v)
            }
            // 밝기 보정을 적용해 만든 OCR 입력 비트맵
            var result = keep(Bitmap.createBitmap(values, workingWidth, workingHeight, Bitmap.Config.ARGB_8888))
            if (angle != 0f) {
                // 전처리 출력 비트맵을 보정 각도만큼 회전하는 행렬.
                val rotation = Matrix().apply { setRotate(angle) }
                // 좌표 또는 픽셀이 차지하는 전체 범위
                val extent = RectF(0f, 0f, result.width.toFloat(), result.height.toFloat())
                rotation.mapRect(extent)
                rotation.postTranslate(-extent.left, -extent.top)
                // 지정 각도만큼 회전한 이미지 또는 좌표
                val rotated = keep(createBitmap(ceil(extent.width().toDouble()).toInt(),
                    ceil(extent.height().toDouble()).toInt()))
                Canvas(rotated).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(result, rotation, Paint().apply { isFilterBitmap = mode != OcrImageMode.BINARY })
                }
                transform.postConcat(rotation)
                releaseIfOwned(result, rotated)
                result = rotated
            }
            // 회전과 대비 보정 뒤 글자 영역만 남기기 위한 사각형.
            val crop = inkCrop(result)
            if (crop.width() != result.width || crop.height() != result.height) {
                // 잉크 영역만 잘라낸 새 비트맵
                val cropped = keep(Bitmap.createBitmap(result, crop.left, crop.top, crop.width(), crop.height()))
                transform.postTranslate(-crop.left.toFloat(), -crop.top.toFloat())
                releaseIfOwned(result, cropped)
                result = cropped
            }
            // 출력 비율
            val outputRatio = minOf(1f, 1920f / maxOf(result.width, result.height))
            if (outputRatio < 1f) {
                // 분석 크기에 맞춰 축소하거나 확대한 이미지
                val scaled = keep(Bitmap.createScaledBitmap(result,
                    (result.width * outputRatio).roundToInt().coerceAtLeast(1),
                    (result.height * outputRatio).roundToInt().coerceAtLeast(1), mode != OcrImageMode.BINARY))
                transform.postScale(scaled.width.toFloat() / result.width, scaled.height.toFloat() / result.height)
                releaseIfOwned(result, scaled)
                result = scaled
            }
            return PreparedOcrImage(result, source, transform, angle).also {
                owned.removeAll { bitmap -> bitmap === result }
            }
        } finally {
            owned.distinct().forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    // 대비 보정과 이진화에서 사용할 픽셀 밝기 배열을 만든다.
    private fun grayscale(
        // 회색조 밝기 배열로 변환할 비트맵
        bitmap: Bitmap,
    ): IntArray = IntArray(bitmap.width * bitmap.height).also { pixels ->
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        // 이 반복에서 처리하는 현재 배열이나 목록을 순회하는 인덱스
        for (i in pixels.indices) {
            // 현재 위치에 들어 있는 ARGB 픽셀 값
            val c = pixels[i]
            pixels[i] = (77 * ((c ushr 16) and 255) + 150 * ((c ushr 8) and 255) + 29 * (c and 255)) shr 8
        }
    }

    // OCR 전처리에서 배경과 문자의 밝기 차이가 드러나도록 범위를 조정한다.
    private fun normalize(
        // 제자리에서 대비를 정규화할 회색조 픽셀 배열
        gray: IntArray,
    ) {
        // 밝기 백분위와 대비 범위를 계산하는 값별 픽셀 빈도.
        val histogram = IntArray(256)
        gray.forEach { histogram[it]++ }
        // 명암 범위를 계산할 때 밝기 히스토그램의 지정 백분위 값을 찾는다.
        fun percentile(
            // 누적 픽셀 수 목표 기준치
            target: Int,
        ): Int {
            // 밝기나 투영 분포를 계산하기 위해 누적하는 값.
            var sum = 0
            // 이 반복에서 처리하는 현재 위치의 계산값
            for (v in histogram.indices) { sum += histogram[v]; if (sum >= target) return v }
            return 255
        }
        // 탐색 범위의 하한
        val low = percentile((gray.size / 200).coerceAtLeast(1))
        // 탐색 범위의 상한
        val high = percentile((gray.size * 199 / 200).coerceAtLeast(1))
        if (high - low < 12) return
        // 밝기 대비를 늘릴 때 적용하는 배율
        val gain = minOf(3f, 232f / (high - low))
        // 픽셀 배열이나 표본에서 현재 접근할 시작 위치.
        val offset = 248f - high * gain
        // 이 반복에서 처리하는 현재 배열이나 목록을 순회하는 인덱스
        for (i in gray.indices) gray[i] = (gray[i] * gain + offset).roundToInt().coerceIn(0, 255)
    }

    /** 주변 평균으로 조명 얼룩에 적응한다. 획을 지우는 침식/열기 연산은 하지 않는다. */
    // 이진화 모드에서 밝기 표본을 글자와 배경 두 값으로 나눈다.
    private fun threshold(
        // 적응형 이진화를 적용할 회색조 픽셀 배열
        gray: IntArray,
        // 이미지 가로 크기(px)
        width: Int,
        // 이미지 세로 크기(px)
        height: Int,
    ): IntArray {
        // 이미지 표본에서 다음 줄이나 픽셀로 이동할 배열 간격.
        val stride = width + 1
        // 픽셀 밝기의 영역 합을 빠르게 계산하는 누적합 배열
        val integral = IntArray(stride * (height + 1))
        // 이 반복에서 처리하는 현재 이미지 처리 영역의 세로 좌표(px)
        for (y in 0 until height) {
            // 전처리 중 현재 읽거나 집계하는 픽셀 행.
            var row = 0
            // 이 반복에서 처리하는 현재 이미지 처리 영역의 가로 좌표(px)
            for (x in 0 until width) {
                row += gray[y * width + x]
                integral[(y + 1) * stride + x + 1] = integral[y * stride + x + 1] + row
            }
        }
        // 처리 영역이나 그리는 도형의 반지름
        val radius = (minOf(width, height) / 32).coerceIn(12, 40)
        return IntArray(gray.size) { index ->
            // 현재 이미지 처리 영역의 가로 좌표(px)
            val x = index % width; /* 현재 이미지 처리 영역의 세로 좌표(px) */ val y = index / width
            // 현재 이미지 처리 영역의 왼쪽(px)
            val left = (x - radius).coerceAtLeast(0); /* 현재 이미지 처리 영역의 위쪽(px) */ val top = (y - radius).coerceAtLeast(0)
            // 현재 이미지 처리 영역의 오른쪽(px)
            val right = (x + radius + 1).coerceAtMost(width); /* 현재 이미지 처리 영역의 아래쪽(px) */ val bottom = (y + radius + 1).coerceAtMost(height)
            // 밝기나 투영 분포를 계산하기 위해 누적하는 값.
            val sum = integral[bottom * stride + right] - integral[top * stride + right] -
                integral[bottom * stride + left] + integral[top * stride + left]
            if (gray[index] < sum / ((right - left) * (bottom - top)) - 10) 0 else 255
        }
    }

    // 문자 줄의 기울기를 추정해 OCR 이미지 회전에 사용할 작은 보정 각도를 계산한다.
    private fun estimateSkew(
        // 기울기를 추정할 회색조 픽셀 배열
        gray: IntArray,
        // 이미지 가로 크기(px)
        width: Int,
        // 이미지 세로 크기(px)
        height: Int,
    ): Float {
        // 기울기 또는 여백 탐지에 사용할 픽셀 표본 간격.
        val step = ceil(maxOf(width, height) / 640.0).toInt().coerceAtLeast(1)
        // 처리 영역의 너비
        val w = width / step; /* 처리 영역의 높이 */ val h = height / step
        if (w < 32 || h < 32) return 0f
        // 기울기 계산 비용을 줄이기 위해 원본에서 간격을 두고 뽑은 밝기 값.
        val sample = IntArray(w * h) { gray[(it / w * step) * width + it % w * step] }
        // 기울기 또는 문자 영역을 탐지하는 데 사용하는 이진 밝기 배열.
        val binary = threshold(sample, w, h)
        // 탐색 중 이미 확인한 항목을 표시하는 집합 또는 배열
        val visited = BooleanArray(binary.size)
        // 연결된 전경 픽셀을 탐색할 때 아직 방문할 위치.
        val queue = IntArray(binary.size)
        // 기울기 후보를 비교하는 데 사용하는 글자 표본 좌표.
        val points = mutableListOf<Int>()
        // 문자 영역 추정에 사용하는 연결 픽셀 묶음 목록.
        var components = 0
        // 긴 표 테두리/큰 그림은 각도 계산에서 제외한다.
        for (start in binary.indices) {
            if (visited[start] || binary[start] != 0) continue
            // 배열 기반 대기열에서 다음 항목을 꺼낼 위치
            var head = 0; /* 배열 기반 대기열에 다음 항목을 넣을 위치 */ var tail = 1
            queue[0] = start; visited[start] = true
            // 현재 이미지 처리 영역의 왼쪽(px)
            var left = w; /* 현재 이미지 처리 영역의 오른쪽(px) */ var right = 0; /* 현재 이미지 처리 영역의 위쪽(px) */ var top = h; /* 현재 이미지 처리 영역의 아래쪽(px) */ var bottom = 0
            while (head < tail) {
                // 연결 영역 탐색 대기열에서 꺼낸 픽셀 인덱스
                val p = queue[head++]; /* 현재 이미지 처리 영역의 가로 좌표(px) */ val x = p % w; /* 현재 이미지 처리 영역의 세로 좌표(px) */ val y = p / w
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
                // 기울기 계산 중 밝기 조건을 만족하는 표본 좌표를 모은다.
                fun visit(
                    // 연결 성분 탐색 대기열에 추가할 이웃 픽셀 인덱스
                    next: Int,
                ) {
                    if (!visited[next] && binary[next] == 0) { visited[next] = true; queue[tail++] = next }
                }
                if (x > 0) visit(p - 1)
                if (x + 1 < w) visit(p + 1)
                if (y > 0) visit(p - w)
                if (y + 1 < h) visit(p + w)
            }
            if (tail >= 5 && right - left < w * .3f && bottom - top in 2..maxOf(3, h / 10)) {
                components++
                // 이번 처리 대상에서 제외해야 하는지 판단하는 조건
                val skip = (tail / 100).coerceAtLeast(1)
                // 이 반복에서 처리하는 현재 배열이나 목록을 순회하는 인덱스
                for (i in 0 until tail step skip) points += queue[i]
            }
        }
        if (components < 12 || points.size < 100) return 0f
        // 좌표 이동 간격
        val pointStep = (points.size / 20000).coerceAtLeast(1)
        // 각도 후보별로 글자 위치가 같은 줄에 모이는 정도를 계산한다.
        fun score(
            // 평가할 후보 회전 각도(도)
            degrees: Float,
        ): Double {
            // OCR 전처리에서 가로 글자 줄을 맞추기 위해 적용할 각도.
            val angle = Math.toRadians(degrees.toDouble()); /* 회전 계산에 쓰는 각도의 사인 값 */ val s = sin(angle); /* 회전 계산에 쓰는 각도의 코사인 값 */ val c = cos(angle)
            // 기울기 점수를 계산할 때 문자 픽셀이 모인 행별 분포.
            val rows = IntArray((w + h) * 2 + 4)
            // 이 반복에서 처리하는 현재 배열이나 목록을 순회하는 인덱스
            for (i in points.indices step pointStep) {
                // 현재 회전 변환을 적용할 점의 좌표
                val p = points[i]
                // 전처리 중 현재 읽거나 집계하는 픽셀 행.
                val row = (s * (p % w - w / 2f) + c * (p / w - h / 2f)).roundToInt() + w + h
                rows[row]++
            }
            return rows.sumOf { it.toDouble() * it }
        }
        // 비교에 사용하는 기준값
        val baseline = score(0f)
        // 비교한 후보 중 현재 점수가 가장 좋은 결과
        var best = baseline; /* 약 이름 인식에서 사용하는 각도 */ var angle = 0f
        // 이 반복에서 처리하는 기울기 후보를 비교하는 데 쓰는 반 도 단위 각도
        for (halfDegrees in -14..14) {
            // 전처리에서 기울기나 문자 영역을 결정할 때 비교하는 후보 값.
            val candidate = halfDegrees * .5f
            // 현재 후보의 비교 점수
            val value = score(candidate)
            if (value > best) { best = value; angle = candidate }
        }
        return angle.takeIf { abs(it) >= .5f && abs(it) < 7f && best > baseline * 1.12 } ?: 0f
    }

    /** 글자/그림을 포함한 잉크 영역에 여유를 주고, 각 변의 15% 이내에서만 빈 여백을 자른다. */
    // 전처리에서 글자 주위의 불필요한 여백을 잘라낼 범위를 계산한다.
    private fun inkCrop(
        // 빈 여백을 제외할 잉크 영역을 계산할 비트맵
        bitmap: Bitmap,
    ): Rect {
        // 현재 이미지 처리 영역의 너비(px)
        val width = bitmap.width; /* 현재 이미지 처리 영역의 높이(px) */ val height = bitmap.height
        // 원본 색상을 회색조로 바꾼 픽셀 배열.
        val gray = grayscale(bitmap)
        // 현재 이미지 처리 영역의 왼쪽(px)
        var left = width; /* 현재 이미지 처리 영역의 위쪽(px) */ var top = height; /* 현재 이미지 처리 영역의 오른쪽(px) */ var right = -1; /* 현재 이미지 처리 영역의 아래쪽(px) */ var bottom = -1
        // 이 반복에서 처리하는 현재 이미지 처리 영역의 세로 좌표(px)
        for (y in 0 until height) /* 이 반복에서 처리하는 현재 이미지 처리 영역의 가로 좌표(px) */ for (x in 0 until width) {
            // 가로·세로 좌표를 픽셀 배열의 인덱스로 바꾼 값
            val p = y * width + x
            if (gray[p] >= 210) continue
            // 고립된 한 픽셀 잡음은 여백으로 취급한다.
            if (!((x + 1 < width && gray[p + 1] < 210) || (y + 1 < height && gray[p + width] < 210))) continue
            left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x + 1); bottom = maxOf(bottom, y + 1)
        }
        if (right < left || bottom < top) return Rect(0, 0, width, height)
        // 처리 영역 경계에 추가하는 여백
        val pad = maxOf(12, minOf(width, height) / 40)
        return Rect((left - pad).coerceIn(0, width * 15 / 100), (top - pad).coerceIn(0, height * 15 / 100),
            (right + pad).coerceIn(width * 85 / 100, width), (bottom + pad).coerceIn(height * 85 / 100, height))
    }
}
