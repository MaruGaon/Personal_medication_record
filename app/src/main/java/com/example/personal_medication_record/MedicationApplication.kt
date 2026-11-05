package com.example.personal_medication_record

import android.app.Application
import android.util.Log
import com.example.personal_medication_record.data.catalog.DrugCatalogRepository
import com.example.personal_medication_record.data.local.MedicationScheduleWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class MedicationApplication : Application() {
    // 약품 사전
    @Inject lateinit var catalog: DrugCatalogRepository
    // 앱 프로세스 수명 동안 백그라운드 작업을 실행하는 범위
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // 약품 사전 초기 준비 작업의 중복 실행을 막는 코루틴
    private var catalogWarmup: Job? = null

    // 앱 프로세스가 시작될 때 Hilt 초기화 뒤 정기 일정 작업을 등록하고 약품 사전을 준비한다.
    override fun onCreate() {
        super.onCreate()
        MedicationScheduleWorker.enqueue(this)
    }

    // 프로세스 시작 시 백그라운드에서 OCR과 자동완성에 필요한 약품 사전 준비를 시작한다.
    internal fun preloadCatalog() {
        if (catalogWarmup != null) return
        // 화면 수명과 분리하여 프로세스가 살아 있는 동안 같은 Singleton 사전을 재사용한다.
        catalogWarmup = applicationScope.launch {
            try {
                catalog.preloadDictionary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // 초기 준비가 실패해도 앱은 열리며 실제 검색에서 다시 준비할 수 있다.
                Log.w("MedicationScan", "Startup catalog preparation failed; lookup will retry", error)
            }
        }
    }
}
