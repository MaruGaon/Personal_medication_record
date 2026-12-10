package com.example.personal_medication_record.domain.camera

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** PreviewView FILL_CENTER와 동일한 좌표계. 가이드와 실제 OCR 크롭이 같은 상수를 쓴다. */
object ScanGuide {
    // 카메라 가이드 왼쪽을 정하는 화면 너비의 상대 위치.
    const val LEFT = .10f
    // 카메라 가이드 위쪽을 정하는 화면 높이의 상대 위치.
    const val TOP = .12f
    // 카메라 가이드 오른쪽을 정하는 화면 너비의 상대 위치.
    const val RIGHT = .90f
    // 카메라 가이드 아래쪽을 정하는 화면 높이의 상대 위치.
    const val BOTTOM = .88f
    data class Crop(/* 현재 이미지 처리 영역의 왼쪽(px) */ val left: Int, /* 현재 이미지 처리 영역의 위쪽(px) */ val top: Int, /* 현재 이미지 처리 영역의 오른쪽(px) */ val right: Int, /* 현재 이미지 처리 영역의 아래쪽(px) */ val bottom: Int) {
        // 현재 이미지 처리 영역의 너비(px)
        val width get() = right - left
        // 현재 이미지 처리 영역의 높이(px)
        val height get() = bottom - top
    }
    // 카메라 미리보기의 가이드 좌표를 실제 분석 프레임에서 사용할 크롭 좌표로 변환한다.
    fun crop(
        // 분석할 카메라 프레임 이미지의 가로 크기(px)
        imageWidth: Int,
        // 분석할 카메라 프레임 이미지의 세로 크기(px)
        imageHeight: Int,
        // 화면에 표시되는 미리보기 뷰의 가로 크기(px)
        viewWidth: Int,
        // 화면에 표시되는 미리보기 뷰의 세로 크기(px)
        viewHeight: Int,
    ): Crop? {
        if (minOf(imageWidth, imageHeight, viewWidth, viewHeight) <= 0) return null
        // 실제 분석 이미지와 화면 미리보기 사이의 좌표 변환 배율.
        val scale = max(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
        // 현재 이미지 처리 영역의 가로 좌표(px)
        val x = (viewWidth - imageWidth * scale) / 2f
        // 현재 이미지 처리 영역의 세로 좌표(px)
        val y = (viewHeight - imageHeight * scale) / 2f
        // 미리보기 가이드에 맞춰 실제 프레임에서 사용할 이미지 영역.
        val crop = Crop(
            floor((viewWidth * LEFT - x) / scale).toInt().coerceIn(0, imageWidth),
            floor((viewHeight * TOP - y) / scale).toInt().coerceIn(0, imageHeight),
            ceil((viewWidth * RIGHT - x) / scale).toInt().coerceIn(0, imageWidth),
            ceil((viewHeight * BOTTOM - y) / scale).toInt().coerceIn(0, imageHeight))
        return crop.takeIf { it.width >= 2 && it.height >= 2 }
    }
}
