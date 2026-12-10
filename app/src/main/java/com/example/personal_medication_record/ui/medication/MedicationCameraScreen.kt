package com.example.personal_medication_record.ui.medication

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Size
import android.view.Surface
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview as CameraPreview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as DrawSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.camera.CapturedMedicationImage
import com.example.personal_medication_record.data.camera.MedicationFrameAnalyzer
import com.example.personal_medication_record.domain.camera.ScanGuide
import com.example.personal_medication_record.ui.localizedContentDescription
import java.util.concurrent.Executors

// 카메라 OCR 팝업에서 권한, CameraX 미리보기, 프레임 분석과 닫기 동작을 연결한다.
@Composable
internal fun MedicationCameraDialog(
    // 현재 실시간 카메라 OCR 진행·오류·인식 상태
    state: MedicationCameraUiState,
    // 프레임 분석기가 새 프레임을 OCR에 전달해도 되는지 확인하는 콜백
    canAnalyze: () -> Boolean,
    // 안정화된 카메라 프레임을 OCR 분석으로 넘기는 콜백
    onFrame: (CapturedMedicationImage) -> Unit,
    // 닫기 버튼이나 뒤로가기로 카메라 팝업을 종료하는 콜백
    onClose: () -> Unit,
    // 카메라 프레임 읽기·변환에 실패했을 때 안내를 갱신하는 콜백
    onFrameError: () -> Unit,
    // 카메라가 화면에서 해제될 때 진행 중인 OCR 세션을 정리하는 콜백
    onCameraDetached: () -> Unit,
    // 흔들림 이후 다시 안정화된 프레임을 기다릴 때 안내 문구를 갱신하는 콜백
    onAwaitingStability: () -> Unit = {},
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
        val context = LocalContext.current
        // 카메라 다이얼로그가 사용하는 안드로이드 창
        val cameraWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        @Suppress("DEPRECATION")
        DisposableEffect(cameraWindow) {
            // 카메라 전용 Dialog 창에만 적용한다. 다른 화면의 시스템 바 설정은 건드리지 않는다.
            cameraWindow?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                    window.isStatusBarContrastEnforced = false
                }
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
            onDispose { }
        }
        // 미리보기와 이미지 분석을 바인딩할 수명 주기 소유자.
        val owner = LocalLifecycleOwner.current
        // 카메라의 권한 상태를 확인할 Activity.
        val activity = remember(context) { context.findActivity() }
        // 현재 카메라 권한이 부여됐는지 여부.
        var granted by remember { mutableStateOf(context.hasCameraPermission()) }
        // 실제로 요청한 값 또는 요청이 발생했는지 추적하는 상태
        var requested by rememberSaveable { mutableStateOf(false) }
        // 권한 요청창을 다시 띄울 수 없어 설정 이동이 필요한지 여부
        var permanentlyDenied by rememberSaveable { mutableStateOf(false) }
        // 재시도 조회·저장에 쓰는 키
        var retryKey by remember { mutableIntStateOf(0) }
        // 화면 뷰 크기
        var viewSize by remember { mutableStateOf(IntSize.Zero) }
        // 카메라가 미리보기와 분석을 시작할 준비가 됐는지 여부.
        var ready by remember { mutableStateOf(false) }
        // 카메라 바인딩이 실패했을 때 표시하는 안내
        var bindError by remember { mutableStateOf<String?>(null) }
        // CameraX 프리뷰를 화면에 그리는 뷰
        val previewView = remember(context) { PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        } }
        // 시스템 카메라 권한 창을 여는 실행기 또는 권한 상태.
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            granted = allowed
            permanentlyDenied = !allowed && activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        }
        // 카메라 권한을 수동으로 변경할 시스템 앱 설정 이동 동작.
        val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            granted = context.hasCameraPermission()
        }
        LaunchedEffect(Unit) {
            if (!granted && !requested) { requested = true; permission.launch(Manifest.permission.CAMERA) }
        }
        DisposableEffect(owner, context) {
            // 시스템 또는 화면 상태 변경을 받아 처리하는 관찰자
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) granted = context.hasCameraPermission()
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        if (granted && viewSize.width > 0 && viewSize.height > 0) {
            DisposableEffect(owner, previewView, retryKey, viewSize) {
                // 카메라 팝업이 닫혀 늦게 도착한 바인딩 결과를 무시해야 하는지 여부.
                var disposed = false
                // CameraX 사용 사례를 화면의 수명 주기에 바인딩하는 제공자.
                var provider: ProcessCameraProvider? = null
                // 포커스 세션
                var focusSession: MedicationCameraFocus? = null
                // 가이드와 크롭을 맞추기 위해 읽은 미리보기의 실제 크기.
                val size = viewSize
                // CameraX 분석 콜백을 처리할 백그라운드 실행기.
                val executor = Executors.newSingleThreadExecutor()
                // 카메라 프레임을 받아 전처리와 인식을 시작하는 분석기
                val analyzer = MedicationFrameAnalyzer(ContextCompat.getMainExecutor(context), canAnalyze,
                    { size.width to size.height }, onFrame, onFrameError, onAwaitingStability)
                // 실시간 카메라 영상과 가이드 위치 계산의 기준이 되는 PreviewView.
                val preview = CameraPreview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                // 카메라 프레임을 OCR 처리기로 전달하는 CameraX 분석 용도
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                        .build()).build()
                analysis.setAnalyzer(executor, analyzer)
                ready = false
                bindError = null
                previewView.doOnLayout {
                    @Suppress("KotlinConstantConditions")
                    if (!disposed) {
                        // CameraX 제공자가 준비된 뒤 미리보기와 분석을 바인딩하기 위한 결과.
                        val future = ProcessCameraProvider.getInstance(context)
                        future.addListener({
                            if (!disposed) try {
                                // 카메라 프리뷰와 분석기를 바인딩하는 CameraX 공급 객체
                                val cameraProvider = future.get()
                                provider = cameraProvider
                                // 카메라 또는 인식 대상을 고르는 선택기
                                val selector = when {
                                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                                    else -> error("No camera available")
                                }
                                analysis.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                                preview.targetRotation = analysis.targetRotation
                                // 공통 ViewPort의 cropRect로 미리보기와 분석 프레임의 시야를 맞춘다.
                                val group = UseCaseGroup.Builder().setViewPort(checkNotNull(previewView.viewPort))
                                    .addUseCase(preview).addUseCase(analysis).build()
                                // 미리보기와 분석을 현재 화면에 바인딩한 CameraX 카메라.
                                val camera = cameraProvider.bindToLifecycle(owner, selector, group)
                                focusSession = MedicationCameraFocus(previewView, camera, owner)
                                ready = true
                            } catch (_: Exception) {
                                bindError = context.getString(R.string.camera_start_error)
                            }
                        }, ContextCompat.getMainExecutor(context))
                    }
                }
                onDispose {
                    disposed = true
                    focusSession?.close()
                    analyzer.close()
                    analysis.clearAnalyzer()
                    provider?.unbind(preview, analysis)
                    executor.shutdown()
                    ready = false
                    onCameraDetached()
                }
            }
        }
        MedicationCameraContent(state, granted, ready, bindError, onClose,
            onPermission = {
                if (permanentlyDenied) settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri()))
                else { requested = true; permission.launch(Manifest.permission.CAMERA) }
            },
            onRetry = { retryKey++ },
            permissionActionLabel = if (permanentlyDenied) stringResource(R.string.camera_permission_settings) else stringResource(R.string.camera_permission_allow),
            onPreviewSize = { viewSize = it },
            preview = { AndroidView(factory = { previewView }, modifier = it) })
    }
}

// 카메라 미리보기 위에 가이드, 처리 안내, 인식 실패 및 닫기 버튼을 표시한다.
@Composable
internal fun MedicationCameraContent(
    // 가이드 하단 안내 문구 결정에 사용하는 현재 OCR 상태
    state: MedicationCameraUiState,
    // 기기의 카메라 권한이 허용되어 있는지 여부
    permissionGranted: Boolean,
    // CameraX 미리보기와 분석기 바인딩이 완료되어 준비되었는지 여부
    cameraReady: Boolean,
    // 카메라 시작 실패 시 표시할 오류 메시지(정상 시 null)
    cameraError: String?,
    // 상단 닫기 버튼 클릭 시 카메라 화면을 닫는 콜백
    onClose: () -> Unit,
    // 권한 안내 화면에서 권한 요청 또는 앱 설정 이동 버튼을 눌렀을 때 호출하는 콜백
    onPermission: () -> Unit = {},
    // 카메라 오류 화면에서 재시도 버튼을 눌렀을 때 호출하는 콜백
    onRetry: () -> Unit = {},
    // 권한 요청 버튼에 표시할 문구(권한 허용 / 설정 열기)
    permissionActionLabel: String = stringResource(R.string.camera_permission_allow),
    // 카메라 미리보기 영역의 실제 픽셀 크기가 바뀔 때 전달하는 콜백
    onPreviewSize: (IntSize) -> Unit = {},
    // 권한이 허용되었을 때 배경에 배치할 카메라 미리보기 Composable 슬롯
    preview: @Composable (Modifier) -> Unit = {},
) {
    Box(Modifier.fillMaxSize().background(Color(0xFF101827)).testTag("medication_camera_screen")) {
        // 문구는 미리보기 위에 겹친다. 처리 상태가 바뀌어도 미리보기/크롭 좌표는 고정한다.
        BoxWithConstraints(Modifier.fillMaxSize().onSizeChanged(onPreviewSize), contentAlignment = Alignment.Center) {
            // 현재 화면에서 레이아웃에 사용할 수 있는 가로 길이
            val viewportWidth = this.maxWidth
            // 현재 화면에서 레이아웃에 사용할 수 있는 세로 길이
            val viewportHeight = this.maxHeight
            if (permissionGranted) preview(Modifier.matchParentSize())
            when {
                !permissionGranted -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.camera_permission_help), color = Color.White)
                    Button(onClick = onPermission, modifier = Modifier.testTag("medication_camera_permission")) { Text(permissionActionLabel) }
                }
                cameraError != null -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(cameraError, color = Color.White)
                    Button(onClick = onRetry, modifier = Modifier.testTag("retry_medication_camera")) { Text(stringResource(R.string.retry)) }
                }
                else -> {
                    // 가이드 영역 왼쪽
                    val guideLeft = viewportWidth * ScanGuide.LEFT
                    // 가이드 영역 위쪽
                    val guideTop = viewportHeight * ScanGuide.TOP
                    // 가이드 영역 너비
                    val guideWidth = viewportWidth * (ScanGuide.RIGHT - ScanGuide.LEFT)
                    // 가이드 영역 아래쪽
                    val guideBottom = viewportHeight * ScanGuide.BOTTOM
                    MedicationScanGuide(Modifier.matchParentSize())
                    // 실제 가이드 내부 영역을 의미/접근성 좌표에도 동일하게 노출한다.
                    Box(Modifier.align(Alignment.TopStart).offset(guideLeft, guideTop)
                        .size(guideWidth, guideBottom - guideTop).testTag("medication_scan_guide")
                        .localizedContentDescription(stringResource(R.string.camera_scan_area)))
                    // 카메라 프리뷰 위 안내 문구의 글자 스타일
                    val instructionStyle = MaterialTheme.typography.bodyMedium.copy(
                        shadow = Shadow(color = Color.Black, blurRadius = 6f))
                    Column(Modifier.align(Alignment.TopStart).offset(x = guideLeft)
                        .width(guideWidth).height(guideTop).padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.camera_guide), color = Color.White,
                            fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, style = instructionStyle,
                            modifier = Modifier.fillMaxWidth().testTag("medication_camera_instruction"))
                    }
                    Column(Modifier.align(Alignment.TopStart).offset(x = guideLeft, y = guideBottom)
                        .width(guideWidth).height(viewportHeight - guideBottom).padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        when {
                            state.ocrPreparationFailed -> Text(stringResource(R.string.ocr_preparation_error), color = Color.White,
                                fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, style = instructionStyle,
                                modifier = Modifier.fillMaxWidth().testTag("live_scan_status"))
                            !cameraReady -> Text(stringResource(R.string.camera_preparing), color = Color.White, style = instructionStyle,
                                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            // Keep the last completed OCR result visible while subsequent frames retry.
                            // Otherwise continuous parallel processing hides the unreadable-text notice.
                            state.isTextUnrecognized -> Text(stringResource(R.string.camera_unrecognized), color = Color.White,
                                fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, style = instructionStyle,
                                modifier = Modifier.fillMaxWidth().testTag("live_scan_status"))
                            state.isBusy -> Text(stringResource(R.string.camera_processing), color = Color.White,
                                fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, style = instructionStyle,
                                modifier = Modifier.fillMaxWidth().testTag("live_scan_status"))
                            else -> Unit
                        }
                    }
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)
                .statusBarsPadding().displayCutoutPadding()
                .padding(top = 4.dp, end = 8.dp).testTag("close_medication_camera")) {
                Text(stringResource(R.string.close), color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(
                    shadow = Shadow(color = Color.Black, blurRadius = 6f)))
            }
        }
    }
}

// OCR 영역의 네 모서리를 카메라 미리보기 위에 그린다.
@Composable
private fun MedicationScanGuide(
    // 미리보기 전체 영역을 채우기 위해 전달하는 레이아웃 Modifier
    modifier: Modifier,
) {
    Canvas(modifier) {
        // 카메라 가이드의 실제 Canvas 왼쪽 경계.
        val left = size.width * ScanGuide.LEFT; /* 현재 UI 배치에서 사용하는 위쪽 */ val top = size.height * ScanGuide.TOP
        // 카메라 가이드의 실제 Canvas 오른쪽 경계.
        val right = size.width * ScanGuide.RIGHT; /* 현재 UI 배치에서 사용하는 아래쪽 */ val bottom = size.height * ScanGuide.BOTTOM
        // 배경에 겹쳐 표시하는 음영 색
        val shade = Color.Black.copy(alpha = .48f)
        drawRect(shade, Offset.Zero, DrawSize(size.width, top))
        drawRect(shade, Offset(0f, bottom), DrawSize(size.width, size.height - bottom))
        drawRect(shade, Offset(0f, top), DrawSize(left, bottom - top))
        drawRect(shade, Offset(right, top), DrawSize(size.width - right, bottom - top))
        // 둥근 모서리의 반경 또는 가이드의 모서리 길이
        val corner = minOf(30.dp.toPx(), (right - left) / 4, (bottom - top) / 4)
        // 가이드 네 모서리를 그릴 선의 두께.
        val stroke = 4.dp.toPx()
        // 이 반복에서 처리하는 x는 현재 UI 배치에서 사용하는 가로 좌표 · dx는 기준점으로부터 가로 방향으로 이동한 양
        for ((x, dx) in listOf(left to corner, right to -corner)) {
            // 이 반복에서 처리하는 y는 현재 UI 배치에서 사용하는 세로 좌표 · dy는 기준점으로부터 세로 방향으로 이동한 양
            for ((y, dy) in listOf(top to corner, bottom to -corner)) {
                drawLine(Color.White, Offset(x, y), Offset(x + dx, y), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(x, y), Offset(x, y + dy), stroke, StrokeCap.Round)
            }
        }
    }
}

// 카메라 팝업에서 기기의 카메라 권한 부여 여부를 확인한다.
private fun Context.hasCameraPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
// 카메라 바인딩과 권한 처리에 필요한 Activity를 Compose Context에서 찾는다.
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.findActivity()
    else -> null
}

// 전체 화면 스캔 가이드와 닫기 버튼을 Studio에서 미리 보여 준다.
@Preview(name = "실시간 약 이름 스캔", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun LiveMedicationCameraPreview() {
    MaterialTheme { MedicationCameraContent(MedicationCameraUiState(cameraOpen = true), true, true, null, {}) }
}

// 카메라 권한 요청이 필요한 화면을 미리 보여 준다.
@Preview(name = "카메라 권한 안내", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun MedicationCameraPermissionPreview() {
    MaterialTheme { MedicationCameraContent(MedicationCameraUiState(cameraOpen = true), false, false, null, {}) }
}

// 가이드 아래 OCR 처리 안내를 미리 보여 준다.
@Preview(name = "OCR 처리 중 안내", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun MedicationCameraProcessingPreview() {
    MaterialTheme { MedicationCameraContent(MedicationCameraUiState(cameraOpen = true,
        inFlightFrames = 3, isRecognizing = true), true, true, null, {}) }
}

// 글자를 인식하지 못했을 때의 카메라 안내를 미리 보여 준다.
@Preview(name = "글자 인식 실패 안내", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun MedicationCameraUnrecognizedTextPreview() {
    MaterialTheme { MedicationCameraContent(MedicationCameraUiState(cameraOpen = true,
        inFlightFrames = 3, isRecognizing = true, isTextUnrecognized = true), true, true, null, {}) }
}
