package ru.granit.diary.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ru.granit.diary.core.storage.db.dao.GradeDao
import ru.granit.diary.core.storage.db.dao.HomeworkDao
import ru.granit.diary.core.storage.db.dao.LessonDao
import ru.granit.diary.core.storage.db.dao.PeriodDao
import ru.granit.diary.core.storage.db.dao.StudentDao
import ru.granit.diary.core.storage.db.dao.SyncMetaDao
import ru.granit.diary.core.storage.db.dao.TeacherDao
import ru.granit.diary.core.storage.db.entity.FinalGradeEntity
import ru.granit.diary.core.storage.db.entity.GradeEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.HomeworkEntity
import ru.granit.diary.core.storage.db.entity.LessonEntity
import ru.granit.diary.core.storage.db.entity.PeriodEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.StudentEntity
import ru.granit.diary.core.storage.db.entity.SyncMetaEntity
import ru.granit.diary.core.storage.db.entity.TeacherEntity

@Database(
    entities = [
        StudentEntity::class,
        PeriodEntity::class,
        LessonEntity::class,
        GradeEntity::class,
        FinalGradeEntity::class,
        HomeworkEntity::class,
        HomeworkCheckEntity::class,
        PersonalHomeworkEntity::class,
        SyncMetaEntity::class,
        TeacherEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun studentDao(): StudentDao
    abstract fun periodDao(): PeriodDao
    abstract fun lessonDao(): LessonDao
    abstract fun gradeDao(): GradeDao
    abstract fun homeworkDao(): HomeworkDao
    abstract fun syncMetaDao(): SyncMetaDao
    abstract fun teacherDao(): TeacherDao

    suspend fun clearCachedPortalData() {
        studentDao().deleteAll()
        periodDao().deleteAll()
        lessonDao().deleteAll()
        gradeDao().deleteAllGrades()
        gradeDao().deleteAllFinalGrades()
        homeworkDao().deleteAllHomeworks()
        teacherDao().deleteAll()
        syncMetaDao().deleteAll()
    }

    companion object {
        const val DATABASE_NAME = "granit_diary.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE students ADD COLUMN groupId TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `teachers` (
                        `id` TEXT NOT NULL,
                        `studentId` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `positionName` TEXT,
                        `subjectsJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun create(context: Context): DiaryDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DiaryDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
