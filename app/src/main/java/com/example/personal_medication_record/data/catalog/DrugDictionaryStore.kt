package com.example.personal_medication_record.data.catalog

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import android.util.AtomicFile
import android.util.Log
import com.example.personal_medication_record.domain.catalog.DrugDictionaryCodec
import com.example.personal_medication_record.domain.catalog.DrugDictionarySnapshot
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 완성된 사전을 SQLite에 저장한다. 큰 BLOB은 CursorWindow 크기보다 작은 조각으로 나눈다. */
internal class DrugDictionaryStore(private /* 파일 */ val file: File) {
    // 약품 카탈로그 해시와 체크섬이 맞는 사전 스냅샷을 복원한다.
    suspend fun load(
        // 캐시 유효성을 검증할 원본 카탈로그 DB의 SHA-256 해시
        sourceHash: String,
        // 장시간 복원 중 코루틴 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ): DrugDictionarySnapshot? = access.withLock {
        try {
            AtomicFile(file).openRead().use { }
            SQLiteDatabase.openDatabase(file.path, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { database ->
                if (database.version != 1) return@withLock null
                // 사전 버전과 해시, 읽을 청크 수를 확인하는 메타데이터.
                val metadata = database.rawQuery(
                    "SELECT source_sha256, format_version, payload_sha256, chunk_count FROM dictionary_meta WHERE id = 1", null,
                ).use { cursor ->
                    if (!cursor.moveToFirst()) return@withLock null
                    if (cursor.getString(0) != sourceHash || cursor.getInt(1) != DrugDictionaryCodec.VERSION) return@withLock null
                    cursor.getString(2) to cursor.getInt(3)
                }
                require(metadata.second in 1..1024)
                // 사전 스냅샷이 손상됐는지 확인할 SHA-256 계산기.
                val digest = MessageDigest.getInstance("SHA-256")
                DataInputStream(BufferedInputStream(DigestInputStream(
                    ChunkInput(database, metadata.second, checkCancelled), digest), 64 * 1024)).use { input ->
                    // 원본 카탈로그에 대응하는 이름 사전과 검색 인덱스.
                    val snapshot = DrugDictionaryCodec.read(input, checkCancelled)
                    require(input.read() == -1) { "Trailing dictionary payload" }
                    require(digest.digest().hex() == metadata.first) { "Dictionary checksum mismatch" }
                    snapshot
                }
            }
        } catch (_: FileNotFoundException) {
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("MedicationScan", "Saved dictionary is unusable; rebuild required", error)
            null
        }
    }

    // 약품 사전을 새로 만든 뒤 다음 앱 실행에서 재사용할 수 있도록 별도 DB에 저장한다.
    suspend fun save(
        // 스냅샷 메타데이터에 기록할 원본 카탈로그 DB의 SHA-256 해시
        sourceHash: String,
        // SQLite에 청크 단위로 직렬화해 저장할 약품 사전 스냅샷
        snapshot: DrugDictionarySnapshot,
        // 장시간 저장 중 코루틴 취소 여부를 확인하는 콜백
        checkCancelled: () -> Unit = {},
    ) = access.withLock {
        // 사전 SQLite 파일을 준비할 상위 디렉터리.
        val parent = requireNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "Cannot prepare dictionary folder" }
        // 아직 완료되지 않아 다음 처리 대상으로 남은 항목
        val pending = File(parent, "${file.name}.pending")
        // 이전 실행이 강제 종료되어 남은 작성 중 파일도 다시 생성한다.
        pending.delete()
        File(pending.path + "-journal").delete()
        File(pending.path + "-wal").delete()
        File(pending.path + "-shm").delete()
        try {
            SQLiteDatabase.openOrCreateDatabase(pending, null).use { database ->
                database.disableWriteAheadLogging()
                database.version = 1
                database.beginTransaction()
                try {
                    database.execSQL("CREATE TABLE dictionary_meta (id INTEGER PRIMARY KEY CHECK(id=1), " +
                        "source_sha256 TEXT NOT NULL, format_version INTEGER NOT NULL, payload_sha256 TEXT NOT NULL, chunk_count INTEGER NOT NULL)")
                    database.execSQL("CREATE TABLE dictionary_chunks (chunk_id INTEGER PRIMARY KEY, data BLOB NOT NULL)")
                    // 사전 스냅샷이 손상됐는지 확인할 SHA-256 계산기.
                    val digest = MessageDigest.getInstance("SHA-256")
                    // 나눠 저장하거나 읽어야 하는 청크 수
                    val chunkCount = database.compileStatement("INSERT INTO dictionary_chunks(chunk_id, data) VALUES (?, ?)").use { statement ->
                        // 데이터를 저장하는 출력 대상
                        val sink = ChunkOutput(statement, checkCancelled)
                        DataOutputStream(BufferedOutputStream(DigestOutputStream(sink, digest), 64 * 1024)).use { output ->
                            DrugDictionaryCodec.write(output, snapshot, checkCancelled)
                        }
                        sink.chunkCount
                    }
                    database.insertOrThrow("dictionary_meta", null, ContentValues().apply {
                        put("id", 1); put("source_sha256", sourceHash); put("format_version", DrugDictionaryCodec.VERSION)
                        put("payload_sha256", digest.digest().hex()); put("chunk_count", chunkCount)
                    })
                    checkCancelled()
                    database.setTransactionSuccessful()
                } finally { database.endTransaction() }
            }
            // 작성 중인 DB로 기존 사전을 덮지 않는다. SQLite를 닫은 뒤 완성본만 원자적으로 교체한다.
            val atomic = AtomicFile(file)
            // 원자적 파일 저장에 사용하는 임시 출력 스트림
            val output = atomic.startWrite()
            try {
                pending.inputStream().use { input ->
                    // 사전 데이터의 여러 바이트를 청크 단위로 묶는 입출력 버퍼.
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        checkCancelled()
                        // 입력 스트림에서 이번에 읽은 바이트 수
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                checkCancelled()
                atomic.finishWrite(output)
            } catch (error: Throwable) {
                atomic.failWrite(output)
                throw error
            }
        } finally {
            pending.delete()
            File(pending.path + "-journal").delete()
            File(pending.path + "-wal").delete()
            File(pending.path + "-shm").delete()
        }
    }

    private class ChunkOutput(/* 실행할 SQLite 문 */ val statement: SQLiteStatement, /* 장시간 처리 중 취소 여부를 확인하는 콜백 */ val checkCancelled: () -> Unit) : OutputStream() {
        // 사전 데이터의 여러 바이트를 청크 단위로 묶는 입출력 버퍼.
        private val buffer = ByteArray(CHUNK_SIZE)
        // 출력 청크 버퍼에 이미 채운 바이트 수
        private var used = 0
        // 나눠 저장하거나 읽어야 하는 청크 수
        var chunkCount = 0
            private set
        // 사전 스냅샷을 직렬화할 때 한 바이트를 청크 저장소로 넘긴다.
        override fun write(
            // 청크 버퍼에 기록할 단일 바이트 값
            value: Int,
        ) {
            buffer[used++] = value.toByte()
            if (used == buffer.size) flush()
        }
        // 직렬화 버퍼의 바이트 범위를 분할해 SQLite 청크 단위로 저장한다.
        override fun write(
            // 기록할 원본 바이트 배열
            bytes: ByteArray,
            // 배열에서 읽기 시작할 오프셋
            offset: Int,
            // 기록할 바이트 길이
            length: Int,
        ) {
            // 현재 읽거나 처리 중인 위치
            var position = offset
            // 사전 데이터를 입력이나 출력 버퍼로 옮긴 뒤 남은 바이트 수.
            var remaining = length
            while (remaining > 0) {
                // 현재 버퍼에 복사할 바이트 수
                val count = minOf(buffer.size - used, remaining)
                bytes.copyInto(buffer, used, position, position + count)
                used += count; position += count; remaining -= count
                if (used == buffer.size) flush()
            }
        }
        // 버퍼에 남은 데이터를 마지막 청크로 기록한다.
        override fun flush() {
            if (used == 0) return
            checkCancelled()
            statement.clearBindings()
            statement.bindLong(1, chunkCount.toLong())
            statement.bindBlob(2, buffer.copyOf(used))
            statement.executeInsert()
            chunkCount++; used = 0
        }
        // 사전 직렬화가 끝날 때 아직 기록되지 않은 청크를 저장한다.
        override fun close() = flush()
    }

    private class ChunkInput(/* 약품 사전에서 사용하는 데이터베이스 */ val database: SQLiteDatabase, /* 현재 범위에서 집계한 항목 수 */ val count: Int, /* 장시간 처리 중 취소 여부를 확인하는 콜백 */ val checkCancelled: () -> Unit) : InputStream() {
        // 나눠 읽거나 쓰는 데이터 한 조각
        private var chunk = ByteArray(0)
        // 현재 읽거나 처리 중인 위치
        private var position = 0
        // 다음 식별자
        private var nextId = 0
        // 사전 복원 중 읽을 수 있는 데이터가 있는지 확인하고 필요하면 다음 청크를 읽는다.
        private fun availableChunk(): Boolean {
            if (position < chunk.size) return true
            if (nextId >= count) return false
            checkCancelled()
            chunk = database.rawQuery("SELECT data FROM dictionary_chunks WHERE chunk_id = ?", arrayOf(nextId.toString())).use { cursor ->
                require(cursor.moveToFirst()) { "Missing dictionary chunk" }
                cursor.getBlob(0).also { require(it.isNotEmpty() && it.size <= CHUNK_SIZE) }
            }
            nextId++; position = 0
            return true
        }
        // 사전 복원에서 현재 청크의 한 바이트를 반환한다.
        override fun read(): Int = if (availableChunk()) chunk[position++].toInt() and 255 else -1
        // 스냅샷 역직렬화가 요청한 범위만큼 청크에서 버퍼로 복사한다.
        override fun read(
            // 읽은 바이트를 채워 넣을 대상 버퍼
            bytes: ByteArray,
            // 대상 버퍼에 쓰기 시작할 오프셋
            offset: Int,
            // 요청한 최대 읽기 바이트 길이
            length: Int,
        ): Int {
            if (length == 0) return 0
            if (!availableChunk()) return -1
            // 청크를 저장하거나 읽기 위해 계산한 데이터 길이.
            val size = minOf(length, chunk.size - position)
            chunk.copyInto(bytes, offset, position, position + size)
            position += size
            return size
        }
    }

    companion object {
        // 한 청크에 넣는 데이터의 최대 크기
        private const val CHUNK_SIZE = 256 * 1024
        // 사전 스냅샷을 읽는 동안 동시에 갱신하지 않도록 보호하는 락.
        private val access = Mutex()
        // 사전 파일 무결성 검증에 쓰는 체크섬 바이트를 16진수 문자열로 바꾼다.
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
