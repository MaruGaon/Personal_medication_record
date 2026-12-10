package com.example.personal_medication_record.data.remote

import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.Response

/** URL 쿼리/헤더/본문은 기록하지 않고 요청 경로, 상태 코드, 소요 시간만 기록한다. */
internal class ApiDebugLoggingInterceptor : Interceptor {
    // 디버그 네트워크 요청과 응답의 진단 정보를 기록한다. 로그에 출력하는 URL의 인증 정보를 가린다.
    override fun intercept(
        // 현재 네트워크 요청과 다음 인터셉터 실행을 담은 OkHttp 체인
        chain: Interceptor.Chain,
    ): Response {
        // 요청
        val request = chain.request()
        // 경로
        val path = "${request.url.scheme}://${request.url.host}:${request.url.port}${request.url.encodedPath}"
        // 처리가 이미 시작됐는지 추적하는 상태
        val started = System.nanoTime()
        Log.d("MedicationApi", "--> ${request.method} $path")
        try {
            // 응답
            val response = chain.proceed(request)
            // 경과 시간
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            Log.d("MedicationApi", "<-- ${response.code} $path (${elapsed}ms)")
            return response
        } catch (error: IOException) {
            // 경과 시간
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            Log.d("MedicationApi", "<-- ${error.javaClass.simpleName} $path (${elapsed}ms)")
            throw error
        }
    }
}
