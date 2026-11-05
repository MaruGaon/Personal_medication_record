package com.example.personal_medication_record.domain.network

/** UI/도메인은 Retrofit Response나 예외 타입에 의존하지 않는다. */
sealed interface ApiResult<out T> {
    data class Success<T>(/* 현재 요청으로 읽거나 전달하는 데이터 */ val data: T) : ApiResult<T>
    data object NoContent : ApiResult<Nothing>
    data class Failure(
        // 결과가 실패하거나 제외된 원인
        val reason: ApiFailureReason,
        // 서버가 응답한 HTTP 상태 코드
        val httpCode: Int? = null,
        // 식약처 API 응답의 결과 코드
        val serviceCode: String? = null,
    ) : ApiResult<Nothing>
}

enum class ApiFailureReason {
    HTTP,
    NETWORK,
    TIMEOUT,
    INVALID_RESPONSE,
    EMPTY_RESPONSE,
    UNEXPECTED,
    MISSING_API_KEY,
    INVALID_REQUEST,
    API_SERVICE,
}
