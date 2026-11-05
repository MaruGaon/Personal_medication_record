package com.example.personal_medication_record.di

import com.example.personal_medication_record.BuildConfig
import com.example.personal_medication_record.data.remote.ApiDebugLoggingInterceptor
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    // 네트워크 응답 DTO를 변환하는 공용 Gson을 제공한다.
    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    // API와 낱알 이미지 요청이 공유하는 OkHttp 클라이언트를 제공한다.
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            // 요청
            val request = chain.request()
            if (!request.url.isHttps) throw IOException("API 요청에는 HTTPS 주소가 필요합니다.")
            chain.proceed(request)
        }
        .apply { if (BuildConfig.DEBUG) addInterceptor(ApiDebugLoggingInterceptor()) }
        .build()
}
