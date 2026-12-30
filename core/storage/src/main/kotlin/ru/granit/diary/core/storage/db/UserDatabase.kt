package ru.granit.diary.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import ru.granit.diary.core.storage.db.dao.BellProfileDateDao
import ru.granit.diary.core.storage.db.dao.DayNoteDao
import ru.granit.diary.core.storage.db.dao.GradeNoteDao
import ru.granit.diary.core.storage.db.dao.GradeWeightDao
import ru.granit.diary.core.storage.db.dao.LessonNoteDao
import ru.granit.diary.core.storage.db.dao.PersonalAttachmentDao
import ru.granit.diary.core.storage.db.dao.ScheduleChangeDao
import ru.granit.diary.core.storage.db.dao.UserHomeworkDao
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.ScheduleChangeEntity

/**
 * Отдельная база пользовательских данных (`granit_user.db`).
 * Не сбрасывается при очистке кэша портала или смене схемы [DiaryDatabase].
 */
@Database(
    entities = [
        HomeworkCheckEntity::class,
        PersonalHomeworkEntity::class,
        GradeWeightOverrideEntity::class,
        LessonNoteEntity::class,
        DayNoteEntity::class,
        GradeNoteEntity::class,
        PersonalAttachmentEntity::class,
        ScheduleChangeEntity::class,
        BellProfileDateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun userHomeworkDao(): UserHomeworkDao
    abstract fun gradeWeightDao(): GradeWeightDao
    abstract fun lessonNoteDao(): LessonNoteDao
    abstract fun dayNoteDao(): DayNoteDao
    abstract fun gradeNoteDao(): GradeNoteDao
    abstract fun personalAttachmentDao(): PersonalAttachmentDao
    abstract fun scheduleChangeDao(): ScheduleChangeDao
    abstract fun bellProfileDateDao(): BellProfileDateDao

    companion object {
        const val DATABASE_NAME = "granit_user.db"

        fun create(context: Context): UserDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                UserDatabase::class.java,
                DATABASE_NAME,
            )
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
