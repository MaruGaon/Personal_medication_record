package com.example.personal_medication_record.domain.drug

/** URL 인코딩 전의 Decoding 인증키를 반환한다. 저장 위치는 호출부와 분리한다. */
interface DrugPermitApiKeyProvider {
    // 허가정보 Repository가 현재 설정된 API 키를 읽기 위해 호출하는 계약이다.
    suspend fun getKey(): String?
}
