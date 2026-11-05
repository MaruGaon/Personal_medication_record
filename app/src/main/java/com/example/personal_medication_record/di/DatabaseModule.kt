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
    fun provideDatabase(@ApplicationContext context: Context): MedicationDatabase = MedicationDatabase.create(context)

    // Repository와 알림 스케줄러에서 사용할 Room DAO를 제공한다.
    @Provides
    fun provideMedicationDao(database: MedicationDatabase) = database.medicationDao()

    // 약 이름 자동완성 ViewModel에 약품 카탈로그 검색 구현을 제공한다.
    @Provides
    fun provideMedicationNameSearch(repository: DrugCatalogRepository): MedicationNameSearch = repository
}
