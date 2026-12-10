package com.example.personal_medication_record.data.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.math.roundToInt

/** Reads only the selected URI. Does not copy, modify, or delete the user's image. Call on IO. */
class MedicationImageLoader @Inject constructor(@param:ApplicationContext private /* 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트 */ val context: Context) {
    // 갤러리에서 선택한 URI를 읽어 OCR에 사용할 회전 가능 이미지로 만든다.
    fun load(
        // 갤러리에서 선택한 이미지의 콘텐츠 URI
        uri: Uri,
    ): CapturedMedicationImage {
        // 비트맵
        var bitmap: Bitmap? = null
        try {
            // 크기 제한을 적용해 디코딩한 갤러리 비트맵.
            val decoded = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    // 사진 방향을 보정한 뒤 최대 이미지 길이를 맞출 배율.
                    val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1))
                }
            } else decodeLegacy(uri)
            bitmap = decoded
            // OCR이 처리할 수 있는 최대 길이에 맞춘 축소 비율.
            val ratio = minOf(1f, MAX_EDGE.toFloat() / maxOf(decoded.width, decoded.height))
            // 허용된 범위로 제한한 값
            val bounded = if (ratio < 1f) decoded.scale(
                (decoded.width * ratio).roundToInt().coerceAtLeast(1),
                (decoded.height * ratio).roundToInt().coerceAtLeast(1), filter = true) else decoded
            bitmap = bounded
            if (bounded !== decoded) decoded.recycle()
            return RotatableBitmapMedicationImage(bounded)
        } catch (error: Throwable) {
            bitmap?.recycle()
            throw error
        }
    }

    // ImageDecoder를 쓰지 않는 Android 버전에서 이미지 크기와 회전 정보를 읽어 비트맵을 만든다.
    private fun decodeLegacy(
        // BitmapFactory와 EXIF로 디코딩할 이미지 콘텐츠 URI
        uri: Uri,
    ): Bitmap {
        // 갤러리 URI에서 크기·비트맵·방향 정보를 읽는 데 쓰는 입력 스트림을 연다.
        fun stream() = context.contentResolver.openInputStream(uri) ?: throw IOException("Image cannot be opened")
        // 갤러리 비트맵 디코딩 전에 읽는 원본 이미지 크기.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
        // 갤러리 사진을 디코딩할 때 메모리를 줄이기 위한 샘플 크기.
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight).toLong() / sample > MAX_EDGE) sample *= 2
        // 현재 선택하거나 적용할 수 있는 설정
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        // 비트맵
        val bitmap = stream().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Image decode failed")
        try {
            // 갤러리 사진에 저장된 EXIF 방향 값.
            val orientation = try {
                stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            } catch (_: IOException) { ExifInterface.ORIENTATION_NORMAL }
            // 이미지의 EXIF 방향을 반영해 비트맵을 변환할 행렬.
            val matrix = Matrix().apply {
                when (orientation) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
                }
            }
            // 방향을 바로잡은 이미지
            val upright = if (matrix.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0,
                bitmap.width, bitmap.height, matrix, true)
            if (upright !== bitmap) bitmap.recycle()
            return upright
        } catch (error: Throwable) { bitmap.recycle(); throw error }
    }

    private companion object { const /* 최대 간선 */ val MAX_EDGE = 2560 }
}
