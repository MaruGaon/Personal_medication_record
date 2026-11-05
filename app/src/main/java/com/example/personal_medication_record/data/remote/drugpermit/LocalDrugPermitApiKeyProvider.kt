package com.example.personal_medication_record.data.remote.drugpermit

import android.net.Uri
import com.example.personal_medication_record.BuildConfig
import com.example.personal_medication_record.domain.drug.DrugPermitApiKeyProvider
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalDrugPermitApiKeyProvider @Inject constructor() : DrugPermitApiKeyProvider {
    // 허가정보 Repository가 사용할 BuildConfig 키를 읽어 Retrofit 인코딩 전에 원문 형식으로 정리한다.
    override suspend fun getKey(): String? {
        // 로컬 빌드 설정에서 받은 의약품 허가정보 API 인증키
        val key = BuildConfig.DRUG_PERMIT_API_KEY.trim()
        // 공공데이터포털의 Encoding 키도 원문으로 맞춘 뒤 Retrofit에 전달한다.
        return key.takeIf { it.isNotEmpty() }?.let { Uri.decode(it) }
    }
}
