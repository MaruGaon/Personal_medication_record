package com.example.personal_medication_record.data.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import android.util.Log
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import com.example.personal_medication_record.domain.catalog.CatalogMatch
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.DrugNameMatcher
import com.example.personal_medication_record.domain.catalog.MedicationCatalogSearch
import com.example.personal_medication_record.domain.catalog.MedicationCandidateSearch
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup
import com.example.personal_medication_record.domain.catalog.OcrDrugNameFilter
import com.example.personal_medication_record.domain.catalog.MedicationNameSearch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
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
    override suspend fun find(
        // 약품 사전과 대조할 OCR 인식 전체 텍스트
        text: String,
    ): CatalogMatch {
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
    override suspend fun suggestions(
        // 사용자가 입력 중인 약 이름 검색어
        query: String,
        // 반환할 자동완성 후보 최대 개수
        limit: Int,
    ): List<CatalogMedication> {
        if (query.isBlank()) return emptyList()
        // 정규화한 약 이름을 사전과 비교하는 매처
        val matcher = matcher()
        return withContext(Dispatchers.Default) {
            // 현재 코루틴의 취소 여부를 확인하는 컨텍스트
            val job = currentCoroutineContext()
            matcher.suggestions(query, limit) { job.ensureActive() }
        }
    }

    // 복약 상세 등에서 구성약 이름이 약품 사전에 정확히 일치하는지 조회한다.
    override suspend fun exactMatches(
        // 정확 일치 여부를 조회할 약 이름
        query: String,
    ): List<CatalogMedication> {
        if (query.isBlank()) return emptyList()
        val matcher = matcher()
        return withContext(Dispatchers.Default) {
            val job = currentCoroutineContext()
            matcher.exactMatches(query) { job.ensureActive() }
        }
    }

    // OCR로 읽은 제품명에 대해 한 이름 그룹의 정확 일치 또는 유사 후보를 반환한다.
    override suspend fun candidates(
        // 후보 그룹을 추출할 OCR 인식 텍스트
        text: String,
    ): List<MedicationCandidateGroup> {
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
    internal suspend fun mainIngredients(
        // 주성분을 조회할 의약품 품목기준코드(ITEM_SEQ) 목록
        itemSeqs: List<String>,
    ): Map<String, String> {
        if (itemSeqs.isEmpty()) return emptyMap()
        return withContext(Dispatchers.IO) {
            openDatabase(databaseFile()).use { db ->
                db.rawQuery(
                    "SELECT ITEM_SEQ, MAIN_ITEM_INGR FROM drug_catalog WHERE ITEM_SEQ IN (${itemSeqs.joinToString(",") { "?" }})",
                    itemSeqs.toTypedArray(),
                ).use { cursor ->
                    buildMap {
                        while (cursor.moveToNext()) {
                            // NULL 컬럼 행에서 NPE가 나지 않도록 품목코드와 주성분을 안전하게 읽는다.
                            val seq = cursor.getString(0)?.trim().orEmpty()
                            val ingredient = cursor.getString(1)?.trim().orEmpty()
                            if (seq.isNotEmpty() && ingredient.isNotEmpty()) put(seq, ingredient)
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
    private suspend fun prepareCatalogSource(): CatalogSource = withContext(Dispatchers.IO) {
        // 이전에 확인한 APK 지문과 카탈로그 해시를 보관하는 앱 내부 설정 저장소
        val prefs = context.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE)
        // 현재 설치된 APK의 버전 코드와 최종 업데이트 시각 조합
        val apkFingerprint = currentApkFingerprint()
        // APK가 바뀌지 않았고 이전에 준비한 해시 DB가 그대로 있으면 48.8MB 자산을 다시 읽지 않는다.
        if (apkFingerprint != null && prefs.getString(KEY_APK_FINGERPRINT, null) == apkFingerprint) {
            // 직전 실행에서 계산해 저장해 둔 번들 DB의 SHA-256 해시
            val cachedHash = prefs.getString(KEY_SOURCE_HASH, null).orEmpty()
            if (cachedHash.isNotEmpty()) {
                // 캐시된 해시에 대응하는 내부 카탈로그 SQLite 파일
                val existingFile = context.getDatabasePath("drug_catalog_$cachedHash.db")
                // 복사된 카탈로그 파일이 손상 없이 읽기 가능한지 여부
                val present = try {
                    AtomicFile(existingFile).openRead().use { }
                    true
                } catch (_: FileNotFoundException) {
                    false
                }
                if (present) return@withContext CatalogSource(existingFile, cachedHash)
            }
        }

        // 임시 파일에 1회 복사하면서 동시에 SHA-256 해시를 계산해 중복 읽기를 없앤다.
        val staging = context.getDatabasePath("drug_catalog_staging.db")
        // 앱 내부 카탈로그 DB 복사본을 저장할 databases 디렉터리
        val folder = staging.parentFile ?: throw IOException("No catalog folder")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot prepare catalog folder")
        // 번들 DB 내용을 복사하면서 동시에 검증 해시를 계산할 SHA-256 다이제스트
        val digest = MessageDigest.getInstance("SHA-256")
        // 스트림 복사 및 해시 계산에 재사용하는 64KB 버퍼
        val buffer = ByteArray(64 * 1024)
        try {
            FileOutputStream(staging).use { output ->
                context.assets.open("databases/drug_catalog.db").use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        // 입력 스트림에서 이번에 읽은 바이트 수
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                    }
                }
                output.flush()
                output.fd.sync()
            }
        } catch (error: Throwable) {
            staging.delete()
            throw error
        }

        // 번들에 포함된 약품 DB 파일 내용의 SHA-256 해시
        val sourceHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        // 계산된 해시 이름으로 최종 보관할 카탈로그 SQLite 파일
        val file = context.getDatabasePath("drug_catalog_$sourceHash.db")
        // 중단된 쓰기 복구와 원자적 교체를 담당하는 AtomicFile 래퍼
        val atomic = AtomicFile(file)
        // 동일 해시의 카탈로그 파일이 이미 존재하는지 여부
        val present = try {
            atomic.openRead().use { }
            true
        } catch (_: FileNotFoundException) {
            false
        }
        if (present) {
            staging.delete()
        } else if (!staging.renameTo(file)) {
            // renameTo가 실패한 경우 AtomicFile 경로로 안전하게 복사한다.
            val output = atomic.startWrite()
            try {
                staging.inputStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        // 스테이징 파일에서 이번에 읽은 바이트 수
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                atomic.finishWrite(output)
            } catch (error: Throwable) {
                atomic.failWrite(output)
                throw error
            } finally {
                staging.delete()
            }
        }

        // AtomicFile의 이전 중단 상태를 복구한 뒤 SQLite로 연다.
        atomic.openRead().use { }
        cleanObsoleteCatalogDatabases(folder, file.name)
        if (apkFingerprint != null) {
            prefs.edit {
                putString(KEY_APK_FINGERPRINT, apkFingerprint)
                putString(KEY_SOURCE_HASH, sourceHash)
            }
        }
        CatalogSource(file, sourceHash)
    }

    // 현재 설치된 APK의 버전 코드와 최종 업데이트 시각으로 번들 자산 변경 여부를 식별한다.
    private fun currentApkFingerprint(): String? = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${PackageInfoCompat.getLongVersionCode(info)}_${info.lastUpdateTime}"
    } catch (_: Exception) {
        null
    }

    // 새 카탈로그 복사본 외에 이전 버전이나 다른 해시로 생성된 카탈로그 DB 및 저널 파일들을 정리한다.
    private fun cleanObsoleteCatalogDatabases(
        // 이전 카탈로그 파일들을 정리할 databases 디렉터리
        folder: File,
        // 삭제 대상에서 제외할 현재 활성 카탈로그 파일 이름
        currentFileName: String,
    ) {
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
    private fun openDatabase(
        // 읽기 전용으로 열 카탈로그 SQLite 파일
        file: File,
    ): SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)

    // OCR 및 자동완성 인덱스를 새로 구성할 때 SQLite에서 품목코드와 약 이름을 읽는다.
    private suspend fun loadNames(): List<CatalogMedication> {
        return openDatabase(databaseFile()).use { database ->
            database.rawQuery("SELECT ITEM_SEQ, ITEM_NAME, ENTP_NAME FROM drug_catalog", null).use { cursor ->
                // 조회하면서 채우는 결과 목록
                val result = ArrayList<CatalogMedication>(cursor.count)
                while (cursor.moveToNext()) {
                    if (result.size % 256 == 0) currentCoroutineContext().ensureActive()
                    // 품목코드·약 이름·제조사명 컬럼이 NULL인 행에서도 안전하게 읽는다.
                    val itemSeq = cursor.getString(0)?.trim().orEmpty()
                    val name = cursor.getString(1)?.trim().orEmpty()
                    val manufacturer = cursor.getString(2)?.trim().orEmpty()
                    if (itemSeq.isNotEmpty() && name.isNotEmpty()) {
                        result += CatalogMedication(itemSeq, name, manufacturer)
                    }
                }
                if (result.isEmpty()) throw IOException("Drug catalog is empty")
                result
            }
        }
    }

    private companion object {
        // 카탈로그 DB 캐시 메타데이터를 저장하는 SharedPreferences 이름
        const val CATALOG_PREFS = "drug_catalog_meta"
        // 마지막으로 검증한 APK 버전·업데이트 시각 지문 키
        const val KEY_APK_FINGERPRINT = "apk_fingerprint"
        // 마지막으로 준비한 번들 카탈로그 DB의 SHA-256 해시 키
        const val KEY_SOURCE_HASH = "source_hash"
    }
}
