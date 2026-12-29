package ru.granit.diary.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import ru.granit.diary.core.storage.db.dao.GradeDao
import ru.granit.diary.core.storage.db.dao.GradeWeightDao
import ru.granit.diary.core.storage.db.dao.HomeworkDao
import ru.granit.diary.core.storage.db.dao.LessonDao
import ru.granit.diary.core.storage.db.dao.LessonNoteDao
import ru.granit.diary.core.storage.db.dao.PeriodDao
import ru.granit.diary.core.storage.db.dao.StudentDao
import ru.granit.diary.core.storage.db.dao.SyncMetaDao
import ru.granit.diary.core.storage.db.dao.TeacherDao
import ru.granit.diary.core.storage.db.entity.FinalGradeEntity
import ru.granit.diary.core.storage.db.entity.GradeEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.HomeworkEntity
import ru.granit.diary.core.storage.db.entity.LessonEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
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
        GradeWeightOverrideEntity::class,
        LessonNoteEntity::class,
    ],
    version = 1,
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
    abstract fun gradeWeightDao(): GradeWeightDao
    abstract fun lessonNoteDao(): LessonNoteDao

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

        fun create(context: Context): DiaryDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DiaryDatabase::class.java,
                DATABASE_NAME,
            )
                .openHelperFactory(SelfHealingOpenHelperFactory(context.applicationContext))
                .fallbackToDestructiveMigration(dropAllTables = true)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}

/**
 * При разработке с фиксированной `version = 1` изменение полей сущностей меняет identity hash,
 * но не запускает fallbackToDestructiveMigration. Эта обёртка пересоздаёт только файл БД,
 * не затрагивая зашифрованную сессию ЕСИА и настройки DataStore.
 */
private class SelfHealingOpenHelperFactory(
    private val context: Context,
    private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val helper = delegate.create(configuration)
        return object : SupportSQLiteOpenHelper by helper {
            override val writableDatabase: SupportSQLiteDatabase
                get() = openWithReset { helper.writableDatabase }

            override val readableDatabase: SupportSQLiteDatabase
                get() = openWithReset { helper.readableDatabase }

            private fun openWithReset(block: () -> SupportSQLiteDatabase): SupportSQLiteDatabase = try {
                block()
            } catch (e: IllegalStateException) {
                if (e.message?.contains("Room cannot verify the data integrity") == true) {
                    try {
                        helper.close()
                    } catch (_: Exception) {
                    }
                    context.deleteDatabase(DiaryDatabase.DATABASE_NAME)
                    block()
                } else {
                    throw e
                }
            }
        }
    }
}
