package com.example.personal_medication_record.ui.medication

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.camera.CapturedMedicationImage
import com.example.personal_medication_record.data.camera.KoreanMedicationTextRecognizer
import com.example.personal_medication_record.data.camera.MedicationImageLoader
import com.example.personal_medication_record.data.camera.MedicationTextRecognizer
import com.example.personal_medication_record.data.camera.RotatableMedicationImage
import com.example.personal_medication_record.data.catalog.DrugCatalogRepository
import com.example.personal_medication_record.domain.camera.MedicationImageOrientationScore
import com.example.personal_medication_record.domain.camera.MedicationObservation
import com.example.personal_medication_record.domain.camera.MedicationScanAccumulator
import com.example.personal_medication_record.domain.camera.ScanProcessing
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.DrugNameText
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup
import com.example.personal_medication_record.domain.catalog.MedicationCandidateSearch
import com.example.personal_medication_record.domain.catalog.OcrMedicationLineSelector
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class MedicationOcrResult(/* 약 이름 인식에서 사용하는 약 목록 */ val medicines: List<CatalogMedication>, /* 일괄 처리 묶음 식별자 */ val batchId: String)

/** 저장된 유효한 선택을 우선 복원하고, 후보가 하나인 그룹만 기본 선택한다. */
// 후보 팝업에서 전에 고른 유효한 품목을 복원하거나 후보가 하나일 때 기본 선택을 적용한다.
internal fun candidateSelections(
    // 선택을 계산할 OCR 약 이름 후보 그룹 목록
    groups: List<MedicationCandidateGroup>,
    // 복원 시 우선 유지할 기존 그룹 ID별 선택 품목코드 맵
    previous: Map<String, String> = emptyMap(),
): Map<String, String> = groups.mapNotNull { group ->
    // 현재 사용자가 선택한 항목
    val selected = previous[group.id]?.takeIf { id -> group.candidates.any { it.itemSeq == id } }
        ?: group.candidates.singleOrNull()?.itemSeq
    selected?.let { group.id to it }
}.toMap()

data class MedicationCameraUiState(
    // 카메라 다이얼로그를 표시 중인지 여부
    val cameraOpen: Boolean = false,
    // OCR 엔진이 현재 글자를 인식 중인지 여부
    val isRecognizing: Boolean = false,
    // 매칭 여부
    val isMatching: Boolean = false,
    // 선택 화면에 보여 주거나 상태 복원에 사용할 약 이름 후보 그룹 목록.
    val groups: List<MedicationCandidateGroup> = emptyList(),
    // 후보 그룹별로 사용자가 선택한 품목코드 맵
    val selectedIds: Map<String, String> = candidateSelections(groups),
    // 작업을 수행한 뒤 받은 결과
    val result: MedicationOcrResult? = null,
    // 인식 작업의 현재 진행 상황을 설명하는 메시지
    val statusMessage: String? = null,
    // 화면에 표시하기 위해 일부만 남긴 OCR 결과
    val recognizedPreview: String = "",
    // OCR 결과를 누적한 프레임 수
    val collectedFrames: Int = 0,
    // 현재까지 찾은 약 이름 후보 수
    val detectedCount: Int = 0,
    // 동시에 분석 중인 카메라 프레임 수
    val inFlightFrames: Int = 0,
    // OCR에서 읽을 수 있는 글자를 찾지 못했는지 여부
    val isTextUnrecognized: Boolean = false,
    // 인식기 준비에 실패해 카메라 프레임 수신을 멈춘 상태
    val ocrPreparationFailed: Boolean = false,
    // 선택한 이미지에서 약 이름을 읽고 있는지 여부
    val isProcessingSelectedImage: Boolean = false,
    // 선택한 사진의 OCR 실패 시 표시할 메시지
    val selectedImageError: String? = null,
    // 시작 선택한 이미지
    val fromSelectedImage: Boolean = false,
) {
    // 처리 중 여부
    val isBusy get() = isRecognizing || isMatching
    // 선택된 항목을 확인할 수 있는지 여부
    val canConfirm get() = groups.isNotEmpty() && groups.all { group ->
        group.candidates.any { it.itemSeq == selectedIds[group.id] }
    }
}

/** 실시간 OCR → 후보 선택 → 선택한 이름만 폼에 반영한다. 이미지와 OCR 원문은 저장하지 않는다. */
@HiltViewModel
class MedicationCameraViewModel(
    // 카메라와 이미지의 한국어 글자를 읽는 OCR 구현.
    private val recognizer: MedicationTextRecognizer,
    // 카메라와 후보 선택 상태를 복원하는 SavedStateHandle.
    private val saved: SavedStateHandle,
    // 인식한 약 이름을 정확·유사 제품 후보로 변환하는 사전 조회 구현.
    private val catalog: MedicationCandidateSearch,
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @field:SuppressLint("StaticFieldLeak")
    private val context: Context,
    // 사진 선택기가 전달한 URI에서 OCR용 이미지를 읽는 로더
    private val imageLoader: MedicationImageLoader? = null,
) : ViewModel() {
    @Inject
    constructor(
        recognizer: KoreanMedicationTextRecognizer,
        saved: SavedStateHandle,
        catalog: DrugCatalogRepository,
        imageLoader: MedicationImageLoader,
        @ApplicationContext context: Context,
    ) : this(recognizer, saved, catalog, context, imageLoader)

    // 저장 상태에서 복원한 OCR 약 이름 후보 묶음
    private val restoredGroups = restoreGroups(saved["scanGroups"])
    // 내부에서 갱신하며 읽기 전용 상태로 공개하는 값
    private val mutableState = MutableStateFlow(MedicationCameraUiState(
        cameraOpen = saved.get<Boolean>("scanOpen") == true && restoredGroups.isEmpty(),
        groups = restoredGroups,
        selectedIds = candidateSelections(restoredGroups, restoredGroups.mapNotNull { group ->
            saved.get<String>("choice:${group.id}")?.let { group.id to it }
        }.toMap()),
        result = restoreSelectedResult(saved),
        fromSelectedImage = saved.get<Boolean>("scanFromImage") == true,
    ))
    // 외부에서 읽기만 할 수 있도록 공개한 상태
    val state = mutableState.asStateFlow()
    // 이전 스캔에서 늦게 돌아온 결과를 거르기 위한 실행 번호.
    private var session = 0L
    // 다음 카메라 프레임에 배정할 식별자
    private var nextFrameId = 0L
    private enum class Phase { RECOGNIZING, MATCHING, READY }
    private data class FrameResult(
        // OCR에서 확인한 후보 그룹과 줄 위치를 묶은 관측 목록.
        val observations: List<MedicationObservation> = emptyList(),
        // OCR 원문에서 내부 진행 상태에 보관하는 일부 텍스트.
        val preview: String? = null,
        // OCR 처리·실패·재시도 상황을 안내할 문구.
        val message: String? = null,
        // OCR에서 읽을 수 있는 글자를 찾지 못했는지 여부
        val isTextUnrecognized: Boolean? = null,
        // 방향 점수
        val orientationScore: MedicationImageOrientationScore = MedicationImageOrientationScore(),
        // 매칭 실패
        val matchingFailed: Boolean = false,
    )
    private class FrameWork(/* 현재 처리하는 항목을 구분하는 식별자 */ val id: Long, /* 약 이름 인식에서 사용하는 이미지 */ val image: CapturedMedicationImage) {
        // 각 프레임이 인식·매칭·합산 대기 중 어느 단계인지 나타내는 값.
        var phase = Phase.RECOGNIZING
        // 작업을 수행한 뒤 받은 결과
        var result: FrameResult? = null
        // 코루틴 작업
        lateinit var job: Job
        // 처리 중인 이미지가 이미 해제됐는지 추적하는 값.
        private val closed = AtomicBoolean(false)
        // 카메라 및 갤러리 OCR 작업에서 같은 이미지가 중복 해제되는 것을 막는다.
        fun closeImage() { if (closed.compareAndSet(false, true)) image.close() }
    }
    // 메인 스레드에서 설정된 개수의 작업과 최신 대기 1개, 완료 순서를 관리한다.
    private val frameWork = mutableListOf<FrameWork>()
    // 대기 중인 카메라 프레임
    private var pendingFrame: CapturedMedicationImage? = null
    // 조회 캐시
    private val lookupCache = linkedMapOf<String, List<MedicationCandidateGroup>>()
    // 조회 요청 목록
    private val lookupRequests = mutableMapOf<String, Deferred<List<MedicationCandidateGroup>>>()
    // 정지 카메라에서 여러 프레임의 약품 후보를 합치는 상태 객체.
    private val accumulator = MedicationScanAccumulator()
    // 약품 사전을 백그라운드에서 준비하는 코루틴 작업
    private var catalogPreparationJob: Job? = null
    // 카메라와 갤러리 요청이 공유하는 인식기 준비 결과
    private var ocrPreparation: Deferred<Boolean>? = null
    // 선택한 이미지 코루틴 작업
    private var selectedImageJob: Job? = null

    init { prepareForScanning() }

    // 스캔을 시작할 때 ML Kit 인식기와 약품 사전을 준비한다.
    private fun prepareForScanning() {
        if (catalogPreparationJob?.isActive != true) catalogPreparationJob = viewModelScope.launch(Dispatchers.IO) {
            // 작업을 시작한 시각. 경과 시간 계산의 기준점
            val startedAt = System.nanoTime()
            try {
                catalog.prepare()
                Log.d("MedicationScan", "catalog_prepare_ms=${(System.nanoTime() - startedAt) / 1_000_000}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("MedicationScan", "Catalog preparation will retry on lookup", error)
            }
        }
        if (ocrPreparation?.isCompleted == true) ocrPreparation = null
        prepareOcr().let { }
    }

    // 준비 중인 작업과 완료 결과를 재사용해 프레임마다 예열하지 않는다.
    private fun prepareOcr(): Deferred<Boolean> = ocrPreparation ?: viewModelScope.async(Dispatchers.Default) {
        // 작업을 시작한 시각. 경과 시간 계산의 기준점
        val startedAt = System.nanoTime()
        try {
            recognizer.prepare()
            Log.d("MedicationScan", "ocr_prepare_ms=${(System.nanoTime() - startedAt) / 1_000_000}")
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("MedicationScan", "OCR preparation failed", error)
            false
        }
    }.also { ocrPreparation = it }

    // 실제 이미지를 ML Kit 입력으로 만들기 전에 인식기 준비가 성공했는지 확인한다.
    private suspend fun awaitOcrPreparation(
        // 요청 시작 시점의 세션 번호(세션 변경 시 실패 상태 반영을 무시)
        token: Long,
        // 갤러리 선택 이미지 분석 흐름인지 여부(false면 실시간 카메라 스캔)
        selectedImage: Boolean,
    ): Boolean {
        if (prepareOcr().await()) return true
        if (token != session) return false

        session++
        cancelProcessing()
        releaseRecognizer()
        // 카메라 가이드와 갤러리 팝업에 각각 준비 실패를 표시한다.
        val failureState = if (selectedImage) {
            MedicationCameraUiState(
                fromSelectedImage = true,
                selectedImageError = context.getString(R.string.ocr_preparation_error),
            )
        } else {
            MedicationCameraUiState(cameraOpen = true, ocrPreparationFailed = true)
        }
        update(failureState)
        return false
    }

    // 스캔 종료나 다시 시도할 때 인식기의 자원을 정리한다.
    private fun releaseRecognizer() {
        ocrPreparation?.cancel()
        ocrPreparation = null
        recognizer.release()
    }

    // OCR 화면 상태를 갱신하고 후보·선택·스캔 관련 복원 값을 SavedStateHandle에 기록한다.
    private fun update(
        // 화면에 게시하고 SavedStateHandle에 동기화할 새 카메라·OCR 상태
        value: MedicationCameraUiState,
    ) {
        // 제외한 후보 그룹을 뺀 뒤 선택 화면에 남은 약 목록.
        val remaining = value.groups.map { it.id }.toSet()
        state.value.groups.filterNot { it.id in remaining }.forEach { saved.remove<String>("choice:${it.id}") }
        mutableState.value = value
        saved["scanOpen"] = value.cameraOpen
        saved["scanFromImage"] = value.fromSelectedImage
        saved["scanGroups"] = encodeGroups(value.groups)
        value.groups.forEach { saved["choice:${it.id}"] = value.selectedIds[it.id] }
        saved["selectedBatch"] = value.result?.batchId
        saved["selectedDrugIds"] = ArrayList(value.result?.medicines.orEmpty().map { it.itemSeq })
        saved["selectedDrugNames"] = ArrayList(value.result?.medicines.orEmpty().map { it.name })
        saved["selectedManufacturers"] = ArrayList(value.result?.medicines.orEmpty().map { it.manufacturer })
    }

    // 약 추가의 카메라 버튼 또는 재시도에서 새 OCR 세션을 시작한다.
    fun openScanner() {
        if (state.value.isBusy) return
        session++
        resetSearchHistory()
        update(MedicationCameraUiState(cameraOpen = true))
        prepareForScanning()
    }

    // 약 추가에서 고른 갤러리 URI를 OCR 이미지 로더에 넘긴다.
    fun analyzeSelectedImage(
        // 갤러리 사진 선택기에서 사용자가 고른 이미지 URI
        uri: Uri,
    ) {
        analyzeSelectedImage { checkNotNull(imageLoader).load(uri) }
    }

    /** A still image is one observation, not ten duplicate camera frames. */
    // 갤러리 이미지에서 방향별 OCR 점수를 비교하고 가장 잘 읽힌 방향의 약품 후보를 제공한다.
    fun analyzeSelectedImage(
        // IO 스레드에서 OCR 대상 이미지를 불러오는 람다
        load: () -> CapturedMedicationImage,
    ) {
        if (state.value.isBusy || !viewModelScope.isActive) return
        session++
        cancelProcessing()
        resetSearchHistory()
        // 이 OCR 작업이 시작될 당시의 세션 번호.
        val token = session
        update(MedicationCameraUiState(isRecognizing = true, isProcessingSelectedImage = true,
            fromSelectedImage = true, statusMessage = context.getString(R.string.ocr_image_working)))
        prepareForScanning()
        selectedImageJob = viewModelScope.launch {
            // ML Kit에 넘기기 전 준비하거나 처리 중인 OCR 이미지.
            var image: CapturedMedicationImage? = null
            // 이미지와 자원 소유권을 추적하는 한 프레임 처리 단위.
            var work: FrameWork? = null
            try {
                // Assign ownership inside IO so dispatcher-return cancellation cannot leak the bitmap.
                withContext(Dispatchers.IO) { image = load() }
                currentCoroutineContext().ensureActive()
                if (!awaitOcrPreparation(token, selectedImage = true)) return@launch
                // 원본에서 읽은 입력 데이터
                val source = checkNotNull(image)
                // 회전 보정을 위해 비교할 각도 목록
                val angles = if (source is RotatableMedicationImage) listOf(0, 90, 180, 270) else listOf(0)
                // 비교한 후보 중 현재 점수가 가장 좋은 결과
                var best: FrameResult? = null
                // 사진에서 약 이름을 가장 잘 읽는 방향을 고르기 위해 회전 각도를 비교한다.
                for (angle in angles) {
                    currentCoroutineContext().ensureActive()
                    if (token != session) throw CancellationException("Obsolete image session")
                    update(state.value.copy(isRecognizing = true, isMatching = false, statusMessage =
                        if (angle == 0) context.getString(R.string.ocr_image_working) else context.getString(R.string.ocr_image_orientation)))
                    // 현재 처리하는 항목을 구분하는 식별자
                    val id = ++nextFrameId
                    // Assign work inside the dispatcher to retain ownership if cancellation wins the return.
                    withContext(Dispatchers.Default) {
                        work = FrameWork(id, if (source is RotatableMedicationImage) source.forRotation(angle) else source)
                    }
                    // 이번 조회나 처리에서 시도 중인 입력 또는 옵션
                    val attempt = recognizeFrame(checkNotNull(work), token, selectedImage = true)
                    if (best == null || attempt.orientationScore > best.orientationScore) best = attempt
                    if (attempt.matchingFailed || (angle == 0 && attempt.orientationScore.isReliableOriginal)) break
                }
                // 작업을 수행한 뒤 받은 결과
                val result = checkNotNull(best)
                if (token != session) return@launch
                // 선택 화면에 보여 주거나 상태 복원에 사용할 약 이름 후보 그룹 목록.
                val groups = MedicationScanAccumulator(requiredFrames = 1).addFrame(result.observations).groups
                releaseRecognizer()
                update(MedicationCameraUiState(groups = groups, fromSelectedImage = true,
                    selectedImageError = if (groups.isEmpty()) {
                        if (result.isTextUnrecognized == true) context.getString(R.string.ocr_image_unrecognized)
                        else result.message ?: context.getString(R.string.ocr_image_no_match)
                    } else null))
            } catch (cancelled: CancellationException) {
                if (token == session) {
                    releaseRecognizer()
                    update(MedicationCameraUiState(fromSelectedImage = true, selectedImageError = context.getString(R.string.ocr_image_interrupted)))
                }
                throw cancelled
            } catch (error: Throwable) {
                if (error is Error && error !is OutOfMemoryError) throw error
                if (token == session) {
                    releaseRecognizer()
                    update(MedicationCameraUiState(fromSelectedImage = true,
                        selectedImageError = context.getString(R.string.ocr_image_read_error)))
                }
            } finally {
                work?.closeImage()
                if (image is RotatableMedicationImage || work == null) image?.close()
            }
        }
    }

    // 카메라 분석기가 새 프레임을 OCR로 보내도 되는지 현재 화면과 후보 상태를 확인한다.
    fun canAnalyzeFrame(): Boolean = state.value.cameraOpen && state.value.groups.isEmpty() &&
        !state.value.ocrPreparationFailed

    // 가이드 영상이 흔들려 다시 정지 상태를 기다릴 때 카메라의 진행 안내를 갱신한다.
    fun awaitSteadyFrame() {
        if (canAnalyzeFrame() && !state.value.isBusy) update(state.value.copy(
            statusMessage = if (state.value.collectedFrames > 0)
                context.getString(R.string.ocr_hold_progress, state.value.collectedFrames, accumulator.requiredFrames, state.value.detectedCount)
                else context.getString(R.string.ocr_hold_guide)))
    }

    // 카메라에서 받은 이미지의 OCR 작업을 시작하거나 병렬 한도가 찬 경우 최신 대기 프레임을 보관한다.
    fun analyzeFrame(
        // CameraX 분석기가 전달한 가이드 크롭 카메라 프레임 이미지
        image: CapturedMedicationImage,
    ) {
        if (!canAnalyzeFrame() || !viewModelScope.isActive) { image.close(); return }
        if (frameWork.size >= ScanProcessing.MAX_PARALLEL_FRAMES) {
            pendingFrame?.close()
            pendingFrame = image
            return
        }
        startFrame(image)
    }

    // 프레임 하나를 병렬 작업 목록에 추가하고 완료 결과를 수신 순서대로 합칠 수 있게 표시한다.
    private fun startFrame(
        // 병렬 OCR 작업 슬롯에 등록해 분석할 카메라 프레임 이미지
        image: CapturedMedicationImage,
    ) {
        // 이 OCR 작업이 시작될 당시의 세션 번호.
        val token = session
        // 이미지와 자원 소유권을 추적하는 한 프레임 처리 단위.
        val work = FrameWork(++nextFrameId, image)
        frameWork += work
        Log.d("MedicationScan", "frame_start id=${work.id} in_flight=${frameWork.size}")
        work.job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            // 작업을 수행한 뒤 받은 결과
            val result = try {
                if (!awaitOcrPreparation(token, selectedImage = false)) return@launch
                recognizeFrame(work, token)
            } catch (cancelled: CancellationException) {
                // 검색 저장소 자체가 취소된 경우에도 현재 세션의 슬롯은 반환한다.
                if (token == session && state.value.cameraOpen) {
                    work.result = FrameResult(message = context.getString(R.string.ocr_frame_interrupted))
                    work.phase = Phase.READY
                    drainResults(token)
                }
                throw cancelled
            } catch (error: Throwable) {
                if (error is Error && error !is OutOfMemoryError) throw error
                FrameResult(message = context.getString(R.string.ocr_reposition), isTextUnrecognized = true)
            }
            if (token == session && state.value.cameraOpen) {
                work.result = result
                work.phase = Phase.READY
                drainResults(token)
            }
        }
        // 실행 전에 취소되어도 이미지를 해제하고, 실행했으면 ML Kit 완료 후에만 해제한다.
        work.job.invokeOnCompletion {
            work.closeImage()
            Log.d("MedicationScan", "frame_task_end id=${work.id}")
        }
        publishBusy(context.getString(R.string.ocr_parallel_progress, state.value.collectedFrames, accumulator.requiredFrames, frameWork.size, state.value.detectedCount))
        work.job.start()
    }

    // 프레임 또는 갤러리 이미지 한 장을 OCR하고 약 이름 줄을 골라 사전 후보로 변환한다.
    private suspend fun recognizeFrame(
        // OCR 대상 이미지와 진행 단계를 보유한 프레임 작업 단위
        work: FrameWork,
        // 작업 시작 시점의 세션 번호(구 세션 결과 무시용)
        token: Long,
        // 갤러리 선택 이미지 분석인지 여부(true면 방향 점수 계산 및 갤러리 진행 상태 갱신)
        selectedImage: Boolean = false,
    ): FrameResult {
        // ML Kit에 넘기기 전 준비하거나 처리 중인 OCR 이미지.
        val image = work.image
        // 작업을 시작한 시각. 경과 시간 계산의 기준점
        val startedAt = System.nanoTime()
        // 프레임 또는 이미지에서 얻은 OCR 텍스트와 줄 위치.
        val document = try {
            withContext(Dispatchers.Default) { image.mapToSource(recognizer.recognizeDocument(image.inputImage())) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (error is Error && error !is OutOfMemoryError) throw error
            return FrameResult(message = context.getString(R.string.ocr_reposition_in_guide), isTextUnrecognized = true)
        } finally {
            work.closeImage()
            Log.d("MedicationScan", "ocr_ms=${(System.nanoTime() - startedAt) / 1_000_000}")
        }
        if (token != session || (!state.value.cameraOpen && !state.value.isProcessingSelectedImage))
            throw CancellationException("Obsolete scan session")
        // 현재 프레임 또는 이미지에서 인식한 문자열
        val text = document.text.trim()
        // OCR 문자열 점수
        val textScore = if (selectedImage) MedicationImageOrientationScore(
            textLines = document.lines.count { line -> line.text.any { it.isLetterOrDigit() } },
            recognizedCharacters = text.count { it.isLetterOrDigit() }) else MedicationImageOrientationScore()
        if (text.none { it.isLetterOrDigit() }) {
            return FrameResult(preview = "", message = context.getString(R.string.ocr_no_text),
                isTextUnrecognized = true)
        }
        // OCR 결과에서 실제 사전 검색을 실행할 제품명 줄 목록.
        val lines = OcrMedicationLineSelector.select(document)
        if (lines.isEmpty()) {
            return FrameResult(preview = text.take(500), message = context.getString(R.string.ocr_no_product_line),
                isTextUnrecognized = false, orientationScore = textScore)
        }
        work.phase = Phase.MATCHING
        if (selectedImage) update(state.value.copy(isRecognizing = false, isMatching = true,
            statusMessage = context.getString(R.string.ocr_match_search))) else publishBusy()
        // OCR에서 확인한 후보 그룹과 줄 위치를 묶은 관측 목록.
        val observations = try {
            // 작업을 수행한 뒤 받은 결과
            val result = mutableListOf<MedicationObservation>()
            // 제품명으로 선별된 OCR 줄만 약품 사전과 대조한다.
            for (line in lines) {
                // 선택 화면에 보여 주거나 상태 복원에 사용할 약 이름 후보 그룹 목록.
                val groups = cachedCandidates(line.query, token)
                groups.forEach { group -> result += MedicationObservation(group.copy(
                    recognizedText = line.original,
                    exact = group.exact && !line.formCorrected,
                    formCorrected = line.formCorrected,
                ), line.bounds) }
            }
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return FrameResult(preview = text.take(500), message = context.getString(R.string.ocr_dictionary_error),
                isTextUnrecognized = false, orientationScore = textScore, matchingFailed = true)
        }
        // 여러 이미지 방향을 비교해 가장 잘 읽힌 방향을 고를 점수.
        val score = if (selectedImage) {
            // 사진 방향의 점수를 계산할 때 확정 품목으로 인정한 정확 일치 관측.
            val exact = observations.filter { it.group.exact && !it.group.formCorrected && it.group.candidates.size == 1 }
            textScore.copy(
                exactNames = exact.map { it.group.candidates.single().itemSeq }.distinct().size,
                matchedLines = observations.map { it.group.recognizedText }.distinct().size,
                exactLines = exact.map { it.group.recognizedText }.distinct().size,
                medicationLines = lines.size)
        } else textScore
        return FrameResult(observations, text.take(500), if (observations.isEmpty()) context.getString(R.string.ocr_no_match) else null,
            isTextUnrecognized = false, orientationScore = score)
    }

    // 같은 세션에서 같은 정규화 이름의 사전 조회 결과와 진행 중 요청을 재사용한다.
    private suspend fun cachedCandidates(
        // 로컬 약품 사전에서 후보를 조회할 OCR 인식 약 이름 문자열
        query: String,
        // 현재 스캔 세션 유효성을 검증할 세션 번호
        token: Long,
    ): List<MedicationCandidateGroup> {
        if (token != session) throw CancellationException("Obsolete scan session")
        // 약 이름 비교를 위해 정규화한 검색 키
        val key = DrugNameText.searchKey(query)
        lookupCache[key]?.let { return it }
        // 같은 이름을 여러 프레임에서 동시에 찾아도 한 검색 요청을 공유한다.
        val request = lookupRequests[key] ?: viewModelScope.async(start = CoroutineStart.LAZY) {
            catalog.candidates(query)
        }.also { lookupRequests[key] = it; it.start() }
        // 작업을 수행한 뒤 받은 결과
        val result = try { request.await() } finally {
            if (request.isCompleted && lookupRequests[key] === request) lookupRequests.remove(key).let { }
        }
        if (token != session) throw CancellationException("Obsolete scan session")
        if (lookupCache.size >= 64 && key !in lookupCache) lookupCache.remove(lookupCache.keys.first())
        lookupCache[key] = result
        return result
    }

    // 앞서 들어온 프레임부터 완료 결과를 누적한다. 충분한 프레임에서 후보가 확인되면 선택 화면으로 전환한다.
    private fun drainResults(
        // 완료된 프레임 결과를 현재 세션과 대조하기 위한 세션 번호
        token: Long,
    ) {
        // 완료가 역순이어도 수신 순서대로만 합친다. 먼저 끝난 결과도 작업 슬롯을 유지한다.
        while (token == session && frameWork.firstOrNull()?.phase == Phase.READY) {
            // 작업을 수행한 뒤 받은 결과
            val result = checkNotNull(frameWork.removeAt(0).result)
            // 누적 프레임에서 계산한 후보와 선택 화면 전환 여부.
            val progress = accumulator.addFrame(result.observations)
            if (progress.complete) {
                session++
                cancelProcessing()
                releaseRecognizer()
                update(MedicationCameraUiState(groups = progress.groups))
                return
            }
            update(state.value.copy(collectedFrames = progress.frames, detectedCount = progress.groups.size,
                recognizedPreview = result.preview ?: state.value.recognizedPreview,
                isTextUnrecognized = result.isTextUnrecognized ?: state.value.isTextUnrecognized,
                statusMessage = result.message ?: context.getString(R.string.ocr_prescription_progress, progress.frames, accumulator.requiredFrames, progress.groups.size)))
        }
        if (token != session) return
        if (state.value.cameraOpen && viewModelScope.isActive && frameWork.size < ScanProcessing.MAX_PARALLEL_FRAMES) {
            // 다음 처리 단계에서 확인할 값
            val next = pendingFrame
            pendingFrame = null
            if (next != null) startFrame(next)
        }
        publishBusy()
    }

    // 카메라에 표시할 인식·사전 검색 진행 상태와 작업 중인 프레임 수를 갱신한다.
    private fun publishBusy(
        // 카메라 하단에 새로 덮어쓸 진행 안내 문구(null이면 기존 문구 유지)
        message: String? = null,
    ) {
        if (!state.value.cameraOpen) return
        update(state.value.copy(isRecognizing = frameWork.any { it.phase == Phase.RECOGNIZING },
            isMatching = frameWork.any { it.phase == Phase.MATCHING }, inFlightFrames = frameWork.size,
            statusMessage = message ?: state.value.statusMessage))
    }

    // 카메라 프레임 읽기에 실패했을 때 다시 가이드 영역을 맞추도록 상태 메시지를 설정한다.
    fun frameFailed() {
        if (state.value.cameraOpen && !state.value.isBusy) update(state.value.copy(statusMessage = context.getString(R.string.ocr_prepare_area)))
    }

    // 카메라가 화면에서 분리되면 작업과 프레임 누적을 비워 이전 화면의 결과가 뒤늦게 반영되지 않게 한다.
    fun cameraDetached() {
        if (!state.value.cameraOpen) return
        session++
        cancelProcessing()
        releaseRecognizer()
        resetSearchHistory()
        update(state.value.copy(isRecognizing = false, isMatching = false, inFlightFrames = 0, collectedFrames = 0,
            detectedCount = 0, statusMessage = null, isTextUnrecognized = false))
    }

    // 후보 화면에서 선택한 그룹의 품목코드가 유효하면 선택 상태를 갱신한다.
    fun selectCandidate(
        // 후보를 선택할 약 이름 그룹의 ID
        groupId: String,
        // 사용자가 라디오 버튼으로 고른 약품의 품목코드
        itemSeq: String,
    ) {
        // 한 인식 줄에 대응하는 약품 후보 그룹.
        val group = state.value.groups.firstOrNull { it.id == groupId } ?: return
        if (group.candidates.none { it.itemSeq == itemSeq }) return
        update(state.value.copy(selectedIds = state.value.selectedIds + (groupId to itemSeq)))
    }

    // 후보 화면에서 선택하지 않을 약 이름 그룹을 빼고 남은 후보 또는 재스캔을 표시한다.
    fun excludeGroup(
        // 후보 목록에서 제외할 약 이름 그룹의 ID
        groupId: String,
    ) {
        // 제외한 후보 그룹을 뺀 뒤 선택 화면에 남은 약 목록.
        val remaining = state.value.groups.filterNot { it.id == groupId }
        saved.remove<String>("choice:$groupId")
        if (remaining.isEmpty()) {
            if (state.value.fromSelectedImage) clearSession() else openScanner()
        } else update(state.value.copy(groups = remaining,
            selectedIds = state.value.selectedIds - groupId))
    }

    // 후보 화면에서 유효한 선택을 확정해 약 추가 폼에 전달할 약 이름 목록과 배치 ID를 만든다.
    fun confirmSelection() {
        // 현재 조건을 검사하거나 변환할 값
        val value = state.value
        if (!value.canConfirm) return
        // 후보 선택을 확정해 약 추가 입력에 반영할 제품 목록.
        val medicines = value.groups.map { group -> group.candidates.first { it.itemSeq == value.selectedIds[group.id] } }
            .distinctBy { it.itemSeq }
        update(MedicationCameraUiState(result = MedicationOcrResult(medicines, UUID.randomUUID().toString())))
    }

    // 스캔 닫기와 폼 종료에서 OCR 요청, 선택 결과 및 복원 상태를 초기화한다.
    fun clearSession() {
        session++
        cancelProcessing()
        releaseRecognizer()
        resetSearchHistory()
        state.value.groups.forEach { saved.remove<String>("choice:${it.id}") }
        update(MedicationCameraUiState())
    }

    // 새 스캔 세션에서 이전 사전 조회 캐시와 프레임 누적 결과를 비운다.
    private fun resetSearchHistory() { lookupCache.clear(); accumulator.reset() }
    // 대기 프레임을 새 프레임으로 바꾸거나 스캔을 닫을 때 이전 이미지를 정리한다.
    private fun closePendingFrame() { pendingFrame?.close(); pendingFrame = null }
    // 카메라·이미지 OCR과 사전 조회 코루틴을 취소하고 소유 중인 자원을 정리한다.
    private fun cancelProcessing() {
        selectedImageJob?.cancel()
        selectedImageJob = null
        closePendingFrame()
        // 스캔을 닫을 때 취소할 프레임 코루틴 목록.
        val jobs = frameWork.map { it.job }
        frameWork.clear()
        jobs.forEach { it.cancel() }
        // 세션이 끝나면 취소할 진행 중 사전 조회 목록.
        val requests = lookupRequests.values.toList()
        lookupRequests.clear()
        requests.forEach { it.cancel() }
    }
    // ViewModel이 제거될 때 남은 OCR 작업과 인식기를 정리한다.
    override fun onCleared() { session++; cancelProcessing(); releaseRecognizer(); super.onCleared() }
}

// 후보 팝업이 화면 재생성 후 복원되도록 그룹과 약 목록을 문자열로 저장한다.
private fun encodeGroups(
    // SavedStateHandle에 직렬화해 저장할 약 이름 후보 그룹 목록
    groups: List<MedicationCandidateGroup>,
): String = JSONArray().apply {
    groups.forEach { group -> put(JSONObject().put("id", group.id).put("text", group.recognizedText).put("exact", group.exact)
        .put("observations", group.observationCount).put("needsReview", group.needsReview).put("formCorrected", group.formCorrected)
        .put("candidates", JSONArray().apply {
            group.candidates.forEach { put(JSONObject().put("id", it.itemSeq).put("name", it.name).put("manufacturer", it.manufacturer)) }
        })) }
}.toString()

// SavedStateHandle의 후보 정보를 읽어 OCR 후보 팝업 상태를 복원한다.
private fun restoreGroups(
    // SavedStateHandle에 저장되어 있던 후보 그룹 JSON 문자열(없으면 null)
    serialized: String?,
): List<MedicationCandidateGroup> = runCatching {
    // 선택 화면에 보여 주거나 상태 복원에 사용할 약 이름 후보 그룹 목록.
    val groups = JSONArray(serialized ?: "[]")
    (0 until groups.length()).map { index ->
        // 한 인식 줄에 대응하는 약품 후보 그룹.
        val group = groups.getJSONObject(index)
        // 현재 선택하거나 적용할 수 있는 설정
        val options = group.getJSONArray("candidates")
        MedicationCandidateGroup(group.getString("id"), group.getString("text"),
            (0 until minOf(5, options.length())).map {
                // 현재 선택 메뉴에 표시하거나 적용할 옵션
                val option = options.getJSONObject(it)
                CatalogMedication(option.getString("id"), option.getString("name"), option.optString("manufacturer"))
            }, group.getBoolean("exact"), group.optInt("observations", 1).coerceAtLeast(1),
            group.optBoolean("needsReview", true), group.optBoolean("formCorrected", false))
    }
}.getOrDefault(emptyList())

// 이미 선택을 마친 약 이름 결과를 SavedStateHandle에서 복원한다.
private fun restoreSelectedResult(
    // 확정된 OCR 선택 결과(배치 ID·약품 목록)를 읽어 올 SavedStateHandle
    saved: SavedStateHandle,
): MedicationOcrResult? {
    // 약 추가 폼이 같은 OCR 선택 결과를 다시 넣지 않도록 구분하는 ID.
    val batch = saved.get<String>("selectedBatch") ?: return null
    // 후보 그룹과 선택 품목을 식별하는 ID 목록.
    val ids = saved.get<ArrayList<String>>("selectedDrugIds").orEmpty()
    // 상태에서 복원하거나 약 추가 폼에 반영할 제품명 목록.
    val names = saved.get<ArrayList<String>>("selectedDrugNames").orEmpty()
    // 복원할 OCR 후보의 제조사 문자열 목록.
    val manufacturers = saved.get<ArrayList<String>>("selectedManufacturers").orEmpty()
    // 후보 선택을 확정해 약 추가 입력에 반영할 제품 목록.
    val medicines = ids.mapIndexedNotNull { i, id -> names.getOrNull(i)?.let {
        CatalogMedication(id, it, manufacturers.getOrElse(i) { "" })
    } }
    return medicines.takeIf { it.isNotEmpty() }?.let { MedicationOcrResult(it, batch) }
}
