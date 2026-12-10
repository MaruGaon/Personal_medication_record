package com.example.personal_medication_record.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.personal_medication_record.data.local.dao.MedicationDao
import com.example.personal_medication_record.data.local.entity.IntakeRecordEntity
import com.example.personal_medication_record.data.local.entity.IntakeRecordItemEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupItemEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupWeekdayEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupTimeEntity

/**
 * 개인 복약 기록을 저장하는 앱 내부 Room DB다. 약품 사전과 낱알 검색용 배포 DB는 별도로 연다.
 * [DatabaseMigrations]가 기존 사용자 설정과 완료 이력을 보존하면서 스키마를 현재 버전으로 옮긴다.
 */
@Database(
    entities = [MedicationGroupEntity::class, MedicationGroupItemEntity::class,
        MedicationGroupWeekdayEntity::class, MedicationGroupTimeEntity::class,
        IntakeRecordEntity::class, IntakeRecordItemEntity::class],
    version = 4,
    exportSchema = true,
)
abstract class MedicationDatabase : RoomDatabase() {
    // DatabaseModule이 앱 전역 MedicationDao를 제공할 때 호출한다.
    abstract fun medicationDao(): MedicationDao

    companion object {
        // 기기 내부에 생성되는 사용자 복약 SQLite 파일 이름.
        const val NAME = "medication.db"

        // DatabaseModule이 앱 내부 SQLite 파일을 열기 위해 Room 인스턴스를 구성한다. 첫 접근에서 생성 또는 버전 검증과 등록된 마이그레이션이 실행된다.
        fun create(
            // 앱 컨텍스트 (applicationContext를 Room 빌더에 전달)
            context: Context,
            // 기기 내부에 생성할 SQLite DB 파일 이름
            name: String = NAME,
        ): MedicationDatabase =
            Room.databaseBuilder(context.applicationContext, MedicationDatabase::class.java, name)
                .addMigrations(*DatabaseMigrations.ALL)
                // 미등록 마이그레이션에서 기존 데이터를 지우거나 메인 스레드에서 조회하지 않는다.
                .build()
    }
}

object DatabaseMigrations {
    // Room 스키마 버전 1에서 2로 옮기는 마이그레이션
    val MIGRATION_1_2 = object : Migration(1, 2) {
        // Room이 v1 DB를 열 때 기존 약 묶음에 총 목표 회차 열을 추가한다. 기존 행은 목표를 알 수 없어 null로 시작한다.
        override fun migrate(
            // 마이그레이션 SQL을 실행할 SQLite 데이터베이스 인스턴스
            db: SupportSQLiteDatabase,
        ) {
            // 기존 데이터에는 총 횟수가 없으므로 추측하거나 복용 기록을 변경하지 않는다.
            db.execSQL("ALTER TABLE medication_groups ADD COLUMN totalIntakeCount INTEGER")
        }
    }

    // Room 스키마 버전 2에서 3으로 옮기는 마이그레이션
    val MIGRATION_2_3 = object : Migration(2, 3) {
        // Room이 v2 DB를 열 때 복용 일수와 약품 사전 코드 열을 추가하고, 약 묶음에 연결되는 요일·시간 테이블을 생성한다.
        override fun migrate(
            // 마이그레이션 SQL을 실행할 SQLite 데이터베이스 인스턴스
            db: SupportSQLiteDatabase,
        ) {
            db.execSQL("ALTER TABLE medication_groups ADD COLUMN supplyDays INTEGER")
            db.execSQL("ALTER TABLE medication_group_items ADD COLUMN catalogItemId TEXT")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS medication_group_weekdays (
                    groupId INTEGER NOT NULL,
                    isoDay INTEGER NOT NULL,
                    PRIMARY KEY(groupId, isoDay),
                    FOREIGN KEY(groupId) REFERENCES medication_groups(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS medication_group_times (
                    groupId INTEGER NOT NULL,
                    time TEXT NOT NULL,
                    PRIMARY KEY(groupId, time),
                    FOREIGN KEY(groupId) REFERENCES medication_groups(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            // 과거의 단발성 예정으로 반복 요일·시간이나 복용 일수를 추정하지 않는다.
        }
    }

    // Room 스키마 버전 3에서 4로 옮기는 마이그레이션
    val MIGRATION_3_4 = object : Migration(3, 4) {
        // Room이 v3 DB를 열 때 최초 일정 생성 시각과 보충 회차 표시를 추가한다. 기존 회차는 기본값 0으로 유지한다.
        override fun migrate(
            // 마이그레이션 SQL을 실행할 SQLite 데이터베이스 인스턴스
            db: SupportSQLiteDatabase,
        ) {
            db.execSQL("ALTER TABLE medication_groups ADD COLUMN scheduleInitializedAt INTEGER")
            db.execSQL("ALTER TABLE intake_records ADD COLUMN isExtension INTEGER NOT NULL DEFAULT 0")
        }
    }

    // 이전 버전에서 현재 버전까지 Room이 순서대로 적용할 마이그레이션 목록.
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
}
