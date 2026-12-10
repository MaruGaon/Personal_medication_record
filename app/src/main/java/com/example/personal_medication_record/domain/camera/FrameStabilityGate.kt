package com.example.personal_medication_record.domain.camera

import kotlin.math.abs

/** 밝기 변화와 작은 손떨림을 보정한 가이드 영상이 약 0.3초 유지되면 OCR을 허용한다. */
class FrameStabilityGate(
    // 정지 상태가 유지돼야 하는 최소 시간(ms)
    private val holdMillis: Long = 300L,
    // 이어진 프레임으로 인정하는 최대 시간 차이(ms)
    private val maxGapMillis: Long = 1500L,
    // 표본 너비
    private val sampleWidth: Int = 48,
) {
    // 현재 정지 구간의 첫 프레임 밝기 표본.
    private var anchor: IntArray? = null
    // 새 값과 비교하거나 복원할 직전 값
    private var previous: IntArray? = null
    // 프레임의 정지 판정이 시작된 시각
    private var stableSince = 0L
    // 마지막 시각
    private var lastAt: Long? = null
    // 정지 구간에서 비교한 연속 밝기 표본 수.
    private var observations = 0

    // 카메라 분석기가 밝기 표본을 넘길 때 호출한다. 연속 프레임이 정지 기준 시간을 채우면 OCR을 허용한다.
    fun observe(
        // 현재 카메라 프레임의 가이드 영역에서 추출한 픽셀 밝기 표본 배열
        luminance: IntArray,
        // 현재 프레임을 관측한 기준 시각(ms)
        nowMillis: Long,
    ): Boolean {
        require(luminance.isNotEmpty())
        // 프레임 안정 판정을 시작한 시각
        val start = anchor
        // 현재 프레임과 비교할 직전 프레임 표본
        val last = previous
        // 직전 표본부터 지난 시간. 너무 길면 정지 관찰을 다시 시작한다.
        val gap = lastAt?.let { nowMillis - it }
        // 기준 프레임과도 비교하여 조금씩 계속 이동하는 경우를 정지로 판단하지 않는다.
        val changed = start == null || last == null || gap == null || gap < 0 || gap > maxGapMillis ||
            !similar(start, luminance) || !similar(last, luminance)
        if (changed) {
            anchor = luminance.copyOf()
            stableSince = nowMillis
            observations = 1
        } else {
            observations++
        }
        previous = luminance.copyOf()
        lastAt = nowMillis
        return !changed && observations >= 3 && nowMillis - stableSince >= holdMillis
    }

    // 프레임 비교 기준과 정지 누적 시간을 지워 다음 장면부터 다시 판정한다.
    fun reset() {
        anchor = null
        previous = null
        lastAt = null
        observations = 0
    }

    // 정지 판정에서 밝기와 작은 위치 변화에도 같은 장면인지 비교한다.
    private fun similar(
        // 비교 기준이 되는 이전 프레임의 밝기 표본 배열
        first: IntArray,
        // 기준과 비교할 현재 프레임의 밝기 표본 배열
        second: IntArray,
    ): Boolean {
        if (first.size != second.size) return false
        // 현재 이미지 처리 영역의 너비(px)
        val width = sampleWidth.takeIf { it >= 3 && first.size % it == 0 } ?: first.size
        // 현재 이미지 처리 영역의 높이(px)
        val height = first.size / width
        // 48×64 표본에서 한 칸 이내의 이동은 손떨림으로 허용한다.
        val margin = if (width >= 3 && height >= 3) 1 else 0
        // 이 반복에서 처리하는 기준점으로부터 세로 방향으로 이동한 양
        for (dy in -margin..margin) {
            // 이 반복에서 처리하는 기준점으로부터 가로 방향으로 이동한 양
            for (dx in -margin..margin) {
                if (alignedSimilarity(first, second, width, height, margin, dx, dy)) return true
            }
        }
        return false
    }

    // 표본을 지정한 만큼 이동해 겹치는 영역의 밝기 차이를 확인한다.
    private fun alignedSimilarity(
        // 비교 기준이 되는 이전 프레임의 밝기 표본 배열
        first: IntArray,
        // 기준과 비교할 현재 프레임의 밝기 표본 배열
        second: IntArray,
        // 밝기 표본 격자의 가로 픽셀 수
        width: Int,
        // 밝기 표본 격자의 세로 픽셀 수
        height: Int,
        // 이동 비교 시 가장자리에서 제외할 여백 픽셀 수
        margin: Int,
        // 기준 표본을 가로 방향으로 이동해 맞출 오프셋(px)
        dx: Int,
        // 기준 표본을 세로 방향으로 이동해 맞출 오프셋(px)
        dy: Int,
    ): Boolean {
        // 가장자리 여백을 제외한 비교용 픽셀 수
        val count = (width - margin * 2) * (height - margin * 2)
        // 프레임 간 평균 밝기 변화량
        var brightnessDifference = 0L
        // 중간 밝기 구간에서의 대비 변화량
        var midtoneDifference = 0L
        // 중간 밝기에 해당하는 픽셀 수
        var midtoneCount = 0
        // 이 반복에서 처리하는 현재 이미지 처리 영역의 세로 좌표(px)
        for (y in margin until height - margin) {
            // 이 반복에서 처리하는 현재 이미지 처리 영역의 가로 좌표(px)
            for (x in margin until width - margin) {
                // 추정한 이동량을 적용해 직전 프레임에서 찾은 비교용 픽셀 밝기
                val before = first[(y + dy) * width + x + dx]
                // 프레임의 같은 영역에서 비교한 현재 밝기 값.
                val after = second[y * width + x]
                brightnessDifference += after - before
                // 흰 종이 배경은 이미 밝기가 최대여서 실제 노출 변화량을 반영하지 못한다.
                if (before in 16..239 && after in 16..239) {
                    midtoneDifference += after - before
                    midtoneCount++
                }
            }
        }
        // 자동 노출로 화면 전체가 밝아지거나 어두워지는 변화는 움직임에서 제외한다.
        val exposure = if (midtoneCount >= maxOf(8, count / 20))
            (midtoneDifference / midtoneCount).toInt() else (brightnessDifference / count).toInt()
        // 비교한 픽셀의 밝기 차이 합계. 정지 허용 범위 판정에 사용한다.
        var total = 0L
        // 이전 프레임과 밝기 차이가 기준을 넘은 픽셀 수
        var changedPixels = 0
        // 이 반복에서 처리하는 현재 이미지 처리 영역의 세로 좌표(px)
        for (y in margin until height - margin) {
            // 이 반복에서 처리하는 현재 이미지 처리 영역의 가로 좌표(px)
            for (x in margin until width - margin) {
                // 테스트에서 기대하는 결과
                val expected = (first[(y + dy) * width + x + dx] + exposure).coerceIn(0, 255)
                // 두 프레임을 같은 장면으로 볼 수 있는지 판정할 밝기 차이.
                val difference = abs(second[y * width + x] - expected)
                total += difference
                if (difference > 30) changedPixels++
            }
        }
        // 초점 조정/센서 노이즈는 허용하고, 넓은 영역의 실제 위치 변화는 대기를 초기화한다.
        return total <= count * 12L && changedPixels * 100L <= count * 15L
    }
}
