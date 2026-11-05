package com.example.personal_medication_record.ui.medication

import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.example.personal_medication_record.domain.camera.ScanGuide
import java.util.concurrent.TimeUnit

/** Main-thread, camera-session-scoped focus control. No OCR work or camera rebinding. */
internal class MedicationCameraFocus(
    // 가이드의 상대 위치를 카메라 초점 위치로 변환할 PreviewView.
    private val preview: PreviewView,
    // 가이드 중앙의 초점 요청을 전달할 CameraX 카메라.
    private val camera: Camera,
    owner: LifecycleOwner,
) : AutoCloseable {
    // 카메라 팝업을 닫아 새 초점 요청을 중단했는지 여부.
    private var closed = false
    // 카메라 프리뷰에서 영상이 표시되고 있는지 여부
    private var streaming = false
    // 카메라 프리뷰의 영상 상태를 관찰하는 객체
    private val streamObserver = Observer<PreviewView.StreamState> { state ->
        // 이전 단계에서 카메라 프리뷰가 재생 중이었는지 여부
        val wasStreaming = streaming
        streaming = state == PreviewView.StreamState.STREAMING
        if (streaming && !wasStreaming && !closed) {
            focusGuideCenter()
        }
    }

    init {
        // MeteringPointFactory is only valid after the preview starts streaming.
        preview.previewStreamState.observe(owner, streamObserver)
    }

    // 카메라를 준비한 뒤 스캔 가이드 중앙을 기준으로 초점과 노출 측정을 요청한다.
    private fun focusGuideCenter() {
        if (closed || !streaming || preview.width <= 0 || preview.height <= 0) return
        try {
            // PreviewView accounts for FILL_CENTER, rotation, and the front-camera mirror.
            val point = preview.meteringPointFactory.createPoint(
                preview.width * (ScanGuide.LEFT + ScanGuide.RIGHT) / 2f,
                preview.height * (ScanGuide.TOP + ScanGuide.BOTTOM) / 2f)
            // 가이드 중앙을 기준으로 카메라 초점과 노출을 설정하는 요청.
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
            if (camera.cameraInfo.isFocusMeteringSupported(action)) {
                // Non-blocking. Closing the camera can cancel this request normally.
                camera.cameraControl.startFocusAndMetering(action)
            }
        } catch (_: Exception) {
            // Unsupported focus or a closing camera must not prevent scanning/closing the screen.
            Log.d("MedicationScan", "Focus request unavailable")
        }
    }

    // 카메라 화면을 정리할 때 가이드 중앙 초점 처리에 쓴 자원을 해제한다.
    override fun close() {
        if (closed) return
        closed = true
        preview.previewStreamState.removeObserver(streamObserver)
        runCatching { camera.cameraControl.cancelFocusAndMetering() }
    }
}
