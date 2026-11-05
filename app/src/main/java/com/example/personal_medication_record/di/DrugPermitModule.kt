package com.example.personal_medication_record.di

import com.example.personal_medication_record.BuildConfig
import com.example.personal_medication_record.data.remote.drugpermit.DefaultDrugPermitRepository
import com.example.personal_medication_record.data.remote.drugpermit.DrugPermitService
import com.example.personal_medication_record.data.remote.drugpermit.LocalDrugPermitApiKeyProvider
import com.example.personal_medication_record.domain.drug.DrugPermitApiKeyProvider
import com.example.personal_medication_record.domain.drug.DrugPermitRepository
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object DrugPermitModule {
    // 허가정보 요청에 쓸 공용 OkHttp와 Gson을 연결해 Retrofit을 구성한다.
    @Provides
    @Singleton
    fun provideDrugPermitRetrofit(client: OkHttpClient, gson: Gson): Retrofit = Retrofit.Builder()
        .baseUrl("https://apis.data.go.kr/1471000/DrugPrdtPrmsnInfoService08/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .validateEagerly(BuildConfig.DEBUG)
        .build()

    // 허가정보 Repository가 호출할 Retrofit 서비스 구현을 제공한다.
    @Provides
    @Singleton
    fun provideDrugPermitService(retrofit: Retrofit): DrugPermitService =
        retrofit.create(DrugPermitService::class.java)

    // Repository에 로컬 API 키 제공 구현을 연결한다.
    @Provides
    fun provideDrugPermitKeyProvider(provider: LocalDrugPermitApiKeyProvider): DrugPermitApiKeyProvider = provider

    // 검색 ViewModel이 사용하는 허가정보 Repository 인터페이스에 실제 구현을 연결한다.
    @Provides
    fun provideDrugPermitRepository(repository: DefaultDrugPermitRepository): DrugPermitRepository = repository
}
