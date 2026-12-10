package com.example.personal_medication_record.data.remote

import com.example.personal_medication_record.domain.network.ApiFailureReason
import com.example.personal_medication_record.domain.network.ApiResult
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import retrofit2.Response

/** Repository에서 suspend API를 호출할 때 공통 결과로 변환한다. 취소는 호출부까지 전달한다. */
@Singleton
class ApiCallExecutor @Inject constructor() {
    // Retrofit 호출을 실행해 HTTP 오류, 연결 실패, 빈 응답을 앱의 ApiResult로 변환한다.
    suspend fun <T : Any> execute(
        // IO 스레드에서 실행할 Retrofit API 호출 람다
        request: suspend () -> Response<T>,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            // 응답
            val response = request()
            when {
                !response.isSuccessful -> {
                    // 사용하지 않는 오류 본문의 연결 자원을 해제한다.
                    response.errorBody()?.close()
                    ApiResult.Failure(ApiFailureReason.HTTP, response.code())
                }
                response.code() == 204 || response.code() == 205 -> ApiResult.NoContent
                else -> response.body()?.let { ApiResult.Success(it) }
                    ?: ApiResult.Failure(ApiFailureReason.EMPTY_RESPONSE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: InterruptedIOException) {
            ApiResult.Failure(ApiFailureReason.TIMEOUT)
        } catch (error: HttpException) {
            error.response()?.errorBody()?.close()
            ApiResult.Failure(ApiFailureReason.HTTP, error.code())
        } catch (_: JsonParseException) {
            ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)
        } catch (_: MalformedJsonException) {
            ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)
        } catch (_: EOFException) {
            ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)
        } catch (_: IOException) {
            ApiResult.Failure(ApiFailureReason.NETWORK)
        } catch (_: Exception) {
            ApiResult.Failure(ApiFailureReason.UNEXPECTED)
        }
    }
}
