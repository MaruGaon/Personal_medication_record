package com.example.personal_medication_record.di

import android.content.Context
import com.example.personal_medication_record.data.local.MedicationDatabase
import com.example.personal_medication_record.data.catalog.DrugCatalogRepository
import com.example.personal_medication_record.domain.catalog.MedicationNameSearch
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // Room 인스턴스를 앱 범위에서 한 개 제공한다.
    @Provides
    @Singleton
    fun provideDatabase(
        // Room 데이터베이스 생성에 사용할 애플리케이션 컨텍스트
        @ApplicationContext context: Context,
    ): MedicationDatabase = MedicationDatabase.create(context)

    // Repository와 알림 스케줄러에서 사용할 Room DAO를 제공한다.
    @Provides
    fun provideMedicationDao(
        // DAO를 꺼낼 앱 전역 Room 데이터베이스 인스턴스
        database: MedicationDatabase,
    ) = database.medicationDao()

    // 약 이름 자동완성 ViewModel에 약품 카탈로그 검색 구현을 제공한다.
    @Provides
    fun provideMedicationNameSearch(
        // 검색 인터페이스로 바인딩할 약품 카탈로그 저장소 구현체
        repository: DrugCatalogRepository,
    ): MedicationNameSearch = repository
}
