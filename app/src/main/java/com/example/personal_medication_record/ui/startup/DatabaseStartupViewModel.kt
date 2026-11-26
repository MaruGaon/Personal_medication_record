package com.example.personal_medication_record.ui.startup

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.data.local.MedicationDatabase
import com.example.personal_medication_record.data.local.MedicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 앱 시작 시 Room DB 초기화·마이그레이션 진행 상태. */
enum class DatabaseStartupState { LOADING, READY, FAILED }

/** 앱 실행 직후 복약 DB를 열고 일정 보충을 완료한 뒤 메인 화면 진입 가능 여부를 알린다. */
@HiltViewModel
class DatabaseStartupViewModel @Inject constructor(
    // 실제 SQLite 파일 생성과 마이그레이션을 트리거할 Room DB 인스턴스
    private val database: MedicationDatabase,
    // DB 오픈 직후 누락된 복약 일정을 보충할 저장소
    private val repository: MedicationRepository,
) : ViewModel() {
    // Room 파일 열기, 스키마 검증 및 일정 보충의 준비 상태를 기록한다.
    private val mutableState = MutableStateFlow(DatabaseStartupState.LOADING)
    // MainActivity가 앱 본화면과 DB 준비·재시도 화면을 나누는 기준이다.
    val state = mutableState.asStateFlow()
    // 초기화가 진행 중이면 재시도를 겹쳐 실행하지 않도록 추적하는 코루틴.
    private var initialization: Job? = null

    init { initialize() }

    // 앱 시작과 준비 화면 재시도에서 Room을 열어 초기화 또는 마이그레이션 결과를 화면에 전달한다.
    fun initialize() {
        if (initialization?.isActive == true) return
        mutableState.value = DatabaseStartupState.LOADING
        initialization = viewModelScope.launch {
            try {
                // build()만으로는 파일이 열리지 않으므로, 첫 화면 전에 실제 생성/마이그레이션/검증을 수행한다.
                withContext(Dispatchers.IO) {
                    database.openHelper.writableDatabase
                    repository.prepareSchedules()
                }
                mutableState.value = DatabaseStartupState.READY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("DatabaseStartup", "Could not open medication database", error)
                mutableState.value = DatabaseStartupState.FAILED
            }
        }
    }
}
