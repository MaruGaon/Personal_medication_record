package com.example.personal_medication_record.data.catalog

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

@Singleton
class PillIdentificationPhotoLoader @Inject constructor(
    @ApplicationContext context: Context,
    // 낱알 사진을 HTTPS로 요청하는 OkHttp 클라이언트.
    private val client: OkHttpClient,
) {
    // 현재·다음 페이지에 같은 낱알 이미지가 나올 때 재사용하는 메모리 캐시.
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        // 특징 검색 썸네일 메모리 캐시의 사용량을 비트맵 바이트 단위로 계산한다.
        override fun sizeOf(
            // 캐시 항목 키(이미지 URL)
            key: String,
            // 크기를 측정할 캐시된 비트맵
            value: Bitmap,
        ): Int = value.byteCount
    }
    // 낱알 식별 이미지 썸네일을 저장하는 캐시 디렉터리
    private val thumbnailDirectory = File(context.cacheDir, "pill_identification_thumbnails")
    // 같은 이미지 URL의 동시 다운로드를 줄이는 락 묶음
    private val loadLocks = List(16) { Mutex() }
    // 이미지 디스크 캐시를 정리할 시점을 세는 쓰기 횟수
    private val diskWrites = AtomicInteger()
    // 디스크 캐시 정리가 동시에 중복 실행되지 않도록 직렬화하는 락
    private val trimLock = ReentrantLock()

    // 특징 검색 결과의 약 사진 또는 마크를 불러온다. 메모리와 디스크 캐시를 우선 사용한다.
    suspend fun load(
        // 불러올 낱알 사진 또는 식별 마크의 HTTPS URL
        url: String,
    ): Bitmap? {
        // 낱알 사진을 받을 URL을 검증하고 정규화한 값.
        val address = url.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
        // 이미지 캐시에서 같은 사진을 찾기 위한 URL 키
        val key = address.toString()
        cache.get(key)?.let { return it }
        // 같은 URL의 이미지를 중복 다운로드하지 않도록 하는 락.
        val lock = loadLocks[(key.hashCode() and Int.MAX_VALUE) % loadLocks.size]
        return lock.withLock {
            cache.get(key)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                // 저장소에서 사용할 파일 이름
                val filename = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                // 파일
                val file = File(thumbnailDirectory, "$filename.png")
                // 메모리 또는 디스크에서 이미 준비되어 재사용할 썸네일.
                val cached = if (file.isFile) {
                    file.setLastModified(System.currentTimeMillis())
                    BitmapFactory.decodeFile(file.path)
                } else {
                    null
                }
                if (cached != null) {
                    cache.put(key, cached)
                    return@withContext cached
                }
                download(address)?.also { bitmap ->
                    cache.put(key, bitmap)
                    saveThumbnail(file, bitmap)
                }
            }
        }
    }

    // 캐시가 없을 때 OkHttp로 이미지를 요청한다. 화면을 벗어나 요청이 취소되면 네트워크 호출도 중단한다.
    private suspend fun download(
        // 검증·정규화된 낱알 이미지 요청 URL
        address: HttpUrl,
    ): Bitmap? {
        return suspendCancellableCoroutine { continuation ->
            // 네트워크 요청 한 건의 실행과 취소를 관리하는 객체
            val call = client.newCall(Request.Builder().url(address).build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                // 이미지 다운로드의 실패를 로더의 비동기 결과로 전달한다.
                override fun onFailure(
                    // 실패한 OkHttp 요청 호출 객체
                    call: Call,
                    // 발생한 네트워크 입출력 예외
                    e: IOException,
                ) {
                    if (continuation.isActive) continuation.resume(null)
                }

                // HTTP 응답을 확인하고 사진 디코딩에 사용할 데이터를 전달한다.
                override fun onResponse(
                    // 완료된 OkHttp 요청 호출 객체
                    call: Call,
                    // 서버에서 수신한 HTTP 응답
                    response: Response,
                ) {
                    // 비트맵
                    val bitmap = try {
                        response.use {
                            if (!it.isSuccessful || !continuation.isActive) null
                            else it.body?.source()?.let { source ->
                                if (source.request(4L * 1024 * 1024 + 1)) null
                                else decodeThumbnail(source.readByteArray())
                            }
                        }
                    } catch (_: Throwable) {
                        null
                    }
                    if (continuation.isActive) continuation.resume(bitmap)
                }
            })
        }
    }

    // 다른 페이지에서 같은 사진을 다시 요청할 때 쓸 디스크 썸네일을 저장한다.
    private fun saveThumbnail(
        // 썸네일 PNG를 저장할 디스크 캐시 파일
        file: File,
        // 저장할 축소 썸네일 비트맵
        bitmap: Bitmap,
    ) {
        if (!thumbnailDirectory.isDirectory && !thumbnailDirectory.mkdirs() && !thumbnailDirectory.isDirectory) return
        // 파일 저장 도중 실패해도 기존 파일을 복구할 수 있게 하는 AtomicFile
        val atomic = AtomicFile(file)
        // 스트림
        val stream = try {
            atomic.startWrite()
        } catch (_: IOException) {
            return
        }
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                atomic.failWrite(stream)
                return
            }
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            if (error is Error && error !is OutOfMemoryError) throw error
            return
        }
        if (diskWrites.incrementAndGet() % 16 == 0) trimThumbnailCache()
    }

    // 특징 검색 썸네일 캐시가 지정 용량을 넘으면 오래된 파일을 정리한다.
    private fun trimThumbnailCache() {
        if (!trimLock.tryLock()) return
        try {
            // 용량 제한을 위해 오래된 항목부터 정리할 썸네일 파일 목록.
            val files = thumbnailDirectory.listFiles { file -> file.extension == "png" }.orEmpty()
            // 다운로드 응답에서 읽은 낱알 사진의 바이트 데이터.
            var bytes = files.sumOf { it.length() }
            if (bytes <= 48L * 1024 * 1024) return
            // 방금 읽었거나 저장한 파일이 정리 대상에 포함되지 않도록 유예 기준 시각을 둔다.
            val cutoff = System.currentTimeMillis() - 5_000L
            // 이 반복에서 처리하는 파일
            for (file in files.sortedBy { it.lastModified() }) {
                if (bytes <= 48L * 1024 * 1024) break
                if (file.lastModified() >= cutoff) continue
                // 이미지 응답이나 썸네일 파일에 적용할 데이터 크기.
                val size = file.length()
                if (file.delete()) bytes -= size
            }
        } finally {
            trimLock.unlock()
        }
    }

    // 다운로드한 약 사진을 목록에 적합한 크기의 비트맵으로 디코딩한다.
    private fun decodeThumbnail(
        // 다운로드한 원본 이미지 바이트 배열
        bytes: ByteArray,
    ): Bitmap? {
        // 현재 선택하거나 적용할 수 있는 설정
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        // 목록용 낱알 사진을 작게 디코딩하기 위한 축소 샘플 크기.
        var sample = 1
        // 이미지의 가로와 세로 중 긴 쪽의 길이
        val largerSide = maxOf(options.outWidth, options.outHeight)
        while (largerSide / sample > 320) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
