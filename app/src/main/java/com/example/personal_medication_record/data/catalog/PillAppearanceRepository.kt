package com.example.personal_medication_record.data.catalog

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import android.util.Log
import com.example.personal_medication_record.domain.catalog.PillAppearanceFilters
import com.example.personal_medication_record.domain.catalog.PillAppearanceMatch
import com.example.personal_medication_record.domain.catalog.PillAppearancePage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// 페이지 크기
private const val PageSize = 30
// 앱에 포함된 원본 DB 파일 이름
private const val AssetName = "pill_identification.db"
// 입력 양식 약 묶음
private const val FormGroup = """
    CASE
        WHEN NULLIF(TRIM(FORM_CODE_NAME), '') IS NULL THEN NULL
        WHEN instr(FORM_CODE_NAME, '경질캡슐') > 0 THEN '경질캡슐'
        WHEN instr(FORM_CODE_NAME, '연질캡슐') > 0 THEN '연질캡슐'
        WHEN FORM_CODE_NAME = '정제' OR FORM_CODE_NAME GLOB '*정' OR FORM_CODE_NAME LIKE '정제,%'
            OR FORM_CODE_NAME LIKE '%정(%' THEN '정제'
        ELSE '기타'
    END
"""

@Singleton
class PillAppearanceRepository @Inject constructor(
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
    // 약품 약품 사전
    private val drugCatalog: DrugCatalogRepository,
) {
    // 번들 DB 파일의 동시 복사를 막는 락
    private val copyLock = Mutex()

    // 특징 검색 ViewModel이 요청한 조건과 페이지를 로컬 낱알 DB에서 조회한다. 제품의 색과 주성분 등 표에 표시할 값을 반환한다.
    suspend fun search(
        // 사용자가 선택한 낱알 식별문자·색상·모양·제형·분할선 검색 조건
        filters: PillAppearanceFilters,
        // 조회할 페이지 번호(1부터 시작)
        page: Int,
    ): PillAppearancePage =
        withContext(Dispatchers.IO) {
            require(page >= 1)
            if (!filters.hasCriteria) return@withContext PillAppearancePage(emptyList(), false)

            // 각 필터를 SQL에 적용할 조건 목록
            val conditions = mutableListOf<String>()
            // SQL 자리표시자에 순서대로 바인딩하는 검색 값
            val args = mutableListOf<String>()
            // 특징 검색 SQL에 조건과 자리표시자 값을 함께 추가한다.
            fun add(
                // WHERE 절에 추가할 SQL 조건식
                condition: String,
                // 조건식의 자리표시자(?)에 순서대로 바인딩할 인자 값들
                vararg values: String,
            ) {
                conditions += condition
                args.addAll(values)
            }
            // 앞뒷면 식별문자·제품명·회사명 검색에 정확 또는 부분 일치 조건을 추가한다.
            fun matchText(
                // 비교할 DB 테이블 컬럼 이름
                column: String,
                // 사용자가 입력한 텍스트 검색어
                input: String,
                // 정확 일치로 비교할지 여부 (false면 부분 일치)
                exact: Boolean = false,
            ) {
                // 공백을 정리하고 비어 있지 않은 검색 입력값
                val value = input.trim().takeIf { it.isNotEmpty() } ?: return
                if (exact) add("TRIM($column) = ? COLLATE NOCASE", value)
                else add("instr(UPPER($column), UPPER(?)) > 0", value)
            }
            matchText("PRINT_FRONT", filters.frontImprint, filters.frontExact)
            matchText("PRINT_BACK", filters.backImprint, filters.backExact)
            matchText("ITEM_NAME", filters.productName)
            matchText("ENTP_NAME", filters.manufacturer)

            if (filters.colors.isNotEmpty()) {
                // 두 색상 컬럼을 쉼표 단위로 비교하기 위한 SQL 식
                val colorTokens = "',' || replace(COALESCE(COLOR_CLASS1, '') || ',' || COALESCE(COLOR_CLASS2, ''), ' ', '') || ','"
                // 선택한 색 중 하나라도 일치하도록 묶은 SQL 조건
                val colorCondition = filters.colors.joinToString(" OR ", prefix = "(", postfix = ")") {
                    "instr($colorTokens, ?) > 0"
                }
                // 선택한 색을 앞·뒷면 색상 컬럼의 비교 토큰으로 바꾼 목록.
                val colors = filters.colors.map { if (it == "흰색") ",하양," else ",$it," }
                add(colorCondition, *colors.toTypedArray())
            }
            if (filters.shapes.isNotEmpty()) {
                add("DRUG_SHAPE IN (${filters.shapes.joinToString(",") { "?" }})", *filters.shapes.toTypedArray())
            }
            if (filters.dosageForm.isNotEmpty()) add("($FormGroup) = ?", filters.dosageForm)
            when (filters.scoreLine) {
                "없음" -> add("NULLIF(TRIM(LINE_FRONT), '') IS NULL AND NULLIF(TRIM(LINE_BACK), '') IS NULL")
                "(+)형" -> add("(LINE_FRONT = ? OR LINE_BACK = ?)", "+", "+")
                "(-)형" -> add("(LINE_FRONT = ? OR LINE_BACK = ?)", "-", "-")
                "기타" -> add("(LINE_FRONT = ? OR LINE_BACK = ?)", "기타", "기타")
            }
            if (conditions.isEmpty()) return@withContext PillAppearancePage(emptyList(), false)

            // 조건을 적용한 낱알 결과. 다음 페이지 확인을 위해 표시할 건수보다 한 건 더 읽는다.
            val matches = SQLiteDatabase.openDatabase(
                databaseFile().path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ).use { db ->
                db.rawQuery(
                    """SELECT ITEM_SEQ, ITEM_NAME, ENTP_NAME, PRINT_FRONT, PRINT_BACK, FORM_CODE_NAME,
                            ITEM_IMAGE, MARK_CODE_FRONT_IMG, MARK_CODE_BACK_IMG, LENG_LONG, LENG_SHORT, THICK,
                            COLOR_CLASS1, COLOR_CLASS2
                        FROM pill_identification WHERE ${conditions.joinToString(" AND ")}
                        ORDER BY ITEM_NAME, id LIMIT ? OFFSET ?""",
                    (args + listOf((PageSize + 1).toString(), ((page - 1L) * PageSize).toString())).toTypedArray(),
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            // 필수 컬럼(품목코드·약 이름)이 NULL이거나 비어 있는 행은 건너뛴다.
                            val itemSeq = cursor.getString(0)?.trim().orEmpty()
                            val name = cursor.getString(1)?.trim().orEmpty()
                            if (itemSeq.isEmpty() || name.isEmpty()) continue
                            add(PillAppearanceMatch(
                                itemSeq = itemSeq,
                                name = name,
                                manufacturer = cursor.getString(2),
                                frontImprint = cursor.getString(3),
                                backImprint = cursor.getString(4),
                                dosageForm = cursor.getString(5),
                                imageUrl = cursor.getString(6),
                                frontMarkUrl = cursor.getString(7),
                                backMarkUrl = cursor.getString(8),
                                longAxis = cursor.getString(9),
                                shortAxis = cursor.getString(10),
                                thickness = cursor.getString(11),
                                colors = listOfNotNull(cursor.getString(12), cursor.getString(13))
                                    .map(String::trim).filter(String::isNotEmpty).distinct(),
                            ))
                        }
                    }
                }
            }
            // 페이지 일치 항목 목록
            val pageMatches = matches.take(PageSize)
            // 검색 페이지의 품목코드로 약품 사전에서 조회한 주성분 맵.
            val ingredients = try {
                drugCatalog.mainIngredients(pageMatches.map { it.itemSeq }.distinct())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("PillAppearanceSearch", "Could not read ingredient names", error)
                emptyMap()
            }
            PillAppearancePage(
                pageMatches.map { it.copy(ingredient = ingredients[it.itemSeq]) },
                matches.size > PageSize,
            )
        }

    // 첫 특징 검색 시 앱 자산의 낱알 DB를 읽기 가능한 캐시 위치에 복사하거나 기존 복사본을 돌려준다.
    private suspend fun databaseFile(): File = copyLock.withLock {
        // 이 데이터가 마지막으로 변경된 시각(ms)
        val updatedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        // 파일
        val file = File(context.cacheDir, "pill_identification_$updatedAt.db")
        if (!file.isFile) {
            // 이전 복사본을 보호하며 파일을 교체하는 AtomicFile
            val atomicFile = AtomicFile(file)
            // 원자적 파일 저장에 사용하는 임시 출력 스트림
            val output = atomicFile.startWrite()
            try {
                context.assets.open("databases/$AssetName").use { input ->
                    // 낱알 SQLite 자산을 캐시 파일로 복사하는 데 쓰는 버퍼.
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        // 낱알 DB 파일 또는 복사 상태를 검증할 데이터 크기.
                        val size = input.read(buffer)
                        if (size < 0) break
                        output.write(buffer, 0, size)
                    }
                }
                atomicFile.finishWrite(output)
            } catch (error: Throwable) {
                atomicFile.failWrite(output)
                throw error
            }
        }
        cleanObsoleteIdentificationDatabases(context.cacheDir, file.name)
        file
    }

    // 새 낱알 식별 복사본 외에 이전 앱 버전(updatedAt)으로 생성된 캐시 DB 및 보조 파일들을 정리한다.
    private fun cleanObsoleteIdentificationDatabases(
        // 이전 낱알 DB 캐시 파일들을 정리할 캐시 디렉터리
        cacheDir: File,
        // 삭제 대상에서 제외할 현재 활성 낱알 DB 파일 이름
        currentFileName: String,
    ) {
        try {
            val obsoleteFiles = cacheDir.listFiles { candidate ->
                candidate.isFile && candidate.name.startsWith("pill_identification_") &&
                    !candidate.name.startsWith(currentFileName)
            }.orEmpty()
            for (obsolete in obsoleteFiles) {
                obsolete.delete()
            }
        } catch (error: Exception) {
            Log.w("PillAppearanceSearch", "Failed to clean obsolete pill identification databases", error)
        }
    }
}
