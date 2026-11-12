package com.example.personal_medication_record.data.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import android.util.Log
import com.example.personal_medication_record.domain.catalog.CatalogMatch
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.DrugNameMatcher
import com.example.personal_medication_record.domain.catalog.MedicationCatalogSearch
import com.example.personal_medication_record.domain.catalog.MedicationCandidateSearch
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup
import com.example.personal_medication_record.domain.catalog.OcrDrugNameFilter
import com.example.personal_medication_record.domain.catalog.MedicationNameSearch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.FileNotFoundException
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 개인 기록 Room DB와 분리된, 배포용 의약품 카탈로그의 읽기 전용 저장소. */
@Singleton
class DrugCatalogRepository @Inject constructor(
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
) : MedicationCatalogSearch, MedicationCandidateSearch, MedicationNameSearch {
    // 약품 사전이 동시에 여러 번 생성되지 않도록 하는 락
    private val buildLock = Mutex()
    // 캐시용 파일을 준비하는 과정을 직렬화하는 락
    private val fileLock = Mutex()
    // 검색 요청마다 재생성하지 않고 재사용하는 약품 이름 매처
    @Volatile private var cachedMatcher: DrugNameMatcher? = null
    // 앱에서 이미 확인한 카탈로그 DB 파일과 해시
    @Volatile private var cachedSource: CatalogSource? = null
    private data class CatalogSource(/* 파일 */ val file: File, /* 약품 사전에서 사용하는 해시 */ val hash: String)

    // OCR이 시작되기 전에 매칭에 필요한 사전을 메모리에서 사용할 수 있게 준비한다.
    override suspend fun prepare() {
        withContext(Dispatchers.IO) { databaseFile() }
    }

    /** 앱 시작 때 호출한다. 동시 검색도 같은 buildLock과 cachedMatcher를 공유한다. */
    // 앱 시작 시 사전 준비를 미리 시작해 첫 OCR이나 자동완성의 지연을 줄인다.
    suspend fun preloadDictionary() {
        // 작업을 시작한 시각. 경과 시간 계산의 기준점
        val startedAt = System.nanoTime()
        matcher()
        Log.d("MedicationScan", "catalog_preload_ms=${(System.nanoTime() - startedAt) / 1_000_000}")
    }

    // OCR 텍스트를 약품 사전과 대조해 일치한 제품 정보를 반환한다.
    override suspend fun find(text: String): CatalogMatch {
        if (text.isBlank()) return CatalogMatch()
        // 정규화한 약 이름을 사전과 비교하는 매처
        val matcher = matcher()
        return withContext(Dispatchers.Default) {
            // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
            val job = currentCoroutineContext()
            matcher.find(text) { job.ensureActive() }
        }
    }

    // 약 추가와 이름 검색 화면에서 입력 중인 이름의 자동완성 후보를 조회한다.
    override suspend fun suggestions(query: String, limit: Int): List<CatalogMedication> {
        if (query.isBlank()) return emptyList()
        // 정규화한 약 이름을 사전과 비교하는 매처
        val matcher = matcher()
        return withContext(Dispatchers.Default) {
            // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
            val job = currentCoroutineContext()
            matcher.suggestions(query, limit) { job.ensureActive() }
        }
    }

    // OCR로 읽은 제품명에 대해 한 이름 그룹의 정확 일치 또는 유사 후보를 반환한다.
    override suspend fun candidates(text: String): List<MedicationCandidateGroup> {
        // 카탈로그 후보 검색에 사용할 OCR 약 이름 줄.
        val lines = OcrDrugNameFilter.eligibleLines(text)
        if (lines.isEmpty()) return emptyList()
        // 작업을 시작한 시각. 경과 시간 계산의 기준점
        val startedAt = System.nanoTime()
        // 사전의 제품명·용량 정규화 규칙을 일반/부분/유사 검색에서 동일하게 사용한다.
        val matcher = matcher()
        return withContext(Dispatchers.Default) {
            // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
            val job = currentCoroutineContext()
            // OCR에서 찾은 약 이름별 제품 후보 묶음.
            val groups = matcher.candidates(lines) { job.ensureActive() }
            Log.d("MedicationScan", "catalog memory_ms=${(System.nanoTime() - startedAt) / 1_000_000}")
            groups
        }
    }

    // OCR과 자동완성이 공용으로 쓰는 매칭 인덱스를 얻는다. 저장된 사전이 유효하면 복원하고 필요할 때 재생성한다.
    private suspend fun matcher(): DrugNameMatcher = cachedMatcher ?: buildLock.withLock {
        cachedMatcher ?: run {
            // 검색에 사용할 번들 약품 DB 파일과 해시
            val source = withContext(Dispatchers.IO) { catalogSource() }
            // 약품 사전 스냅샷을 SQLite로 읽고 쓰는 저장소.
            val store = DrugDictionaryStore(context.getDatabasePath("drug_dictionary.db"))
            // 파일 또는 메모리로 이동할 수 있는 약 이름 사전과 검색 인덱스.
            val snapshot = withContext(Dispatchers.IO) {
                // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
                val job = currentCoroutineContext()
                store.load(source.hash) { job.ensureActive() }
            }
            // 원본 해시가 맞는 경우 저장소에서 읽은 약 이름 사전.
            val restored = if (snapshot == null) null else try {
                withContext(Dispatchers.Default) {
                    // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
                    val job = currentCoroutineContext()
                    DrugNameMatcher.restore(snapshot) { job.ensureActive() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("MedicationScan", "Dictionary structure is invalid; rebuild required", error)
                null
            }
            // 사용 가능한 상태로 복원하거나 생성한 약 이름 검색기.
            val ready = restored ?: run {
                // SQLite 제품 목록에서 읽은 이름·품목코드·제조사 데이터.
                val medicines = withContext(Dispatchers.IO) { loadNames() }
                // 원본으로부터 새로 구성한 데이터
                val built = withContext(Dispatchers.Default) {
                    // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
                    val job = currentCoroutineContext()
                    DrugNameMatcher(medicines) { job.ensureActive() }
                }
                try {
                    withContext(Dispatchers.IO) {
                        // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
                        val job = currentCoroutineContext()
                        store.save(source.hash, built.snapshot()) { job.ensureActive() }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // 파생 캐시 저장 실패가 이번 실행의 약 검색을 막지는 않는다.
                    Log.w("MedicationScan", "Dictionary persistence failed; using memory copy", error)
                }
                built
            }
            Log.d("MedicationScan", if (restored != null) "dictionary restored from DB" else "dictionary rebuilt")
            ready.also { cachedMatcher = it }
        }
    }

    // 성분 조회와 약품 이름 로딩에서 사용하는 SQLite 파일 경로를 반환한다.
    private suspend fun databaseFile(): File = catalogSource().file

    // 낱알 특징 검색에서 결과의 품목코드로 주성분 텍스트를 한 번에 조회한다.
    internal suspend fun mainIngredients(itemSeqs: List<String>): Map<String, String> {
        if (itemSeqs.isEmpty()) return emptyMap()
        return withContext(Dispatchers.IO) {
            openDatabase(databaseFile()).use { db ->
                db.rawQuery(
                    "SELECT ITEM_SEQ, MAIN_ITEM_INGR FROM drug_catalog WHERE ITEM_SEQ IN (${itemSeqs.joinToString(",") { "?" }})",
                    itemSeqs.toTypedArray(),
                ).use { cursor ->
                    buildMap {
                        while (cursor.moveToNext()) {
                            cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                put(cursor.getString(0), it)
                            }
                        }
                    }
                }
            }
        }
    }

    // 약품 사전을 열 때 복사본과 원본 해시 정보를 재사용한다. 첫 접근만 파일 준비를 수행한다.
    private suspend fun catalogSource(): CatalogSource = cachedSource ?: fileLock.withLock {
        cachedSource ?: prepareCatalogSource().also { cachedSource = it }
    }

    // 원본 자산을 해시로 식별하고 SQLite 복사본을 검증하거나 새로 복사한다.
    private suspend fun prepareCatalogSource(): CatalogSource {
        // 파일 내용으로 버전을 구분한다. assets DB 교체 시 수동 버전 변경 없이 새 사전을 만든다.
        val digest = MessageDigest.getInstance("SHA-256")
        // 원본 자산을 읽고 해시를 계산하거나 복사하는 데 사용할 버퍼.
        val buffer = ByteArray(64 * 1024)
        context.assets.open("databases/drug_catalog.db").use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                // 입력 스트림에서 이번에 읽은 바이트 수
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        // 번들에 포함된 약품 DB 파일 내용의 SHA-256 해시
        val sourceHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        // 파일
        val file = context.getDatabasePath("drug_catalog_$sourceHash.db")
        // 앱 내부의 카탈로그 복사본과 관련 파일을 보관하는 디렉터리.
        val folder = file.parentFile ?: throw IOException("No catalog folder")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot prepare catalog folder")
        // 파일 저장 도중 실패해도 기존 파일을 복구할 수 있게 하는 AtomicFile
        val atomic = AtomicFile(file)
        // 파일 또는 항목이 이미 준비되어 있는지 여부
        val present = try {
            atomic.openRead().use { }
            true
        } catch (_: FileNotFoundException) {
            false
        }
        if (!present) {
            // 원자적 파일 저장에 사용하는 임시 출력 스트림
            val output = atomic.startWrite()
            try {
                // 원본에서 복사해 사용 중인 데이터 또는 검증 해시
                val copied = MessageDigest.getInstance("SHA-256")
                context.assets.open("databases/drug_catalog.db").use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        // 입력 스트림에서 이번에 읽은 바이트 수
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied.update(buffer, 0, count)
                    }
                }
                require(copied.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == sourceHash)
                atomic.finishWrite(output)
            } catch (error: Throwable) {
                atomic.failWrite(output)
                throw error
            }
        }
        // AtomicFile의 이전 중단 상태를 복구한 뒤 SQLite로 연다.
        atomic.openRead().use { }
        cleanObsoleteCatalogDatabases(folder, file.name)
        return CatalogSource(file, sourceHash)
    }

    // 새 카탈로그 복사본 외에 이전 버전이나 다른 해시로 생성된 카탈로그 DB 및 저널 파일들을 정리한다.
    private fun cleanObsoleteCatalogDatabases(folder: File, currentFileName: String) {
        try {
            val obsoleteFiles = folder.listFiles { candidate ->
                candidate.isFile && candidate.name.startsWith("drug_catalog_") &&
                    !candidate.name.startsWith(currentFileName)
            }.orEmpty()
            for (obsolete in obsoleteFiles) {
                obsolete.delete()
            }
        } catch (error: Exception) {
            Log.w("MedicationScan", "Failed to clean obsolete catalog databases", error)
        }
    }

    // 약품 이름과 성분 조회에서 카탈로그 파일을 읽기 전용으로 연다.
    private fun openDatabase(file: File): SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)

    // OCR 및 자동완성 인덱스를 새로 구성할 때 SQLite에서 품목코드와 약 이름을 읽는다.
    private suspend fun loadNames(): List<CatalogMedication> {
        return openDatabase(databaseFile()).use { database ->
            database.rawQuery("SELECT ITEM_SEQ, ITEM_NAME, ENTP_NAME FROM drug_catalog", null).use { cursor ->
                // 조회하면서 채우는 결과 목록
                val result = ArrayList<CatalogMedication>(cursor.count)
                while (cursor.moveToNext()) {
                    if (result.size % 256 == 0) currentCoroutineContext().ensureActive()
                    // 현재 항목을 표시하거나 조회할 때 사용하는 이름
                    val name = cursor.getString(1).trim()
                    if (name.isNotEmpty()) result += CatalogMedication(cursor.getString(0), name, cursor.getString(2).trim())
                }
                if (result.isEmpty()) throw IOException("Drug catalog is empty")
                result
            }
        }
    }
}
