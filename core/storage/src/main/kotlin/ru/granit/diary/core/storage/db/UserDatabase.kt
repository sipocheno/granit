package ru.granit.diary.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 2,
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

    suspend fun countUnknownOwnerRows(): Long = userHomeworkDao().countUnknownOwnerRows()

    companion object {
        // Room выполняет миграцию целиком в транзакции. Тип старой отметки неизвестен.
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE new_homework_checks (
                        homeworkId TEXT NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        homeworkKind TEXT NOT NULL,
                        PRIMARY KEY (portalId, studentId, homeworkKind, homeworkId)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_homework_checks
                    SELECT homeworkId, isCompleted, updatedAtEpochMillis, '', '', '' FROM homework_checks
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE homework_checks")
                db.execSQL("ALTER TABLE new_homework_checks RENAME TO homework_checks")

                db.execSQL(
                    """
                    CREATE TABLE new_personal_homeworks (
                        id TEXT NOT NULL,
                        subjectId TEXT NOT NULL,
                        subjectName TEXT NOT NULL,
                        dateEpochDay INTEGER NOT NULL,
                        text TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        isInProgress INTEGER NOT NULL,
                        isHighPriority INTEGER NOT NULL,
                        seriesId TEXT,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        PRIMARY KEY (portalId, studentId, id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_personal_homeworks
                    SELECT id, subjectId, subjectName, dateEpochDay, text, createdAtEpochMillis, isInProgress, isHighPriority, seriesId, '', studentId, createdAtEpochMillis FROM personal_homeworks
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE personal_homeworks")
                db.execSQL("ALTER TABLE new_personal_homeworks RENAME TO personal_homeworks")
                db.execSQL("CREATE INDEX index_personal_homeworks_portalId_studentId_dateEpochDay ON personal_homeworks (portalId, studentId, dateEpochDay)")
                db.execSQL("CREATE INDEX index_personal_homeworks_portalId_studentId_seriesId ON personal_homeworks (portalId, studentId, seriesId)")

                db.execSQL(
                    """
                    CREATE TABLE new_grade_weight_overrides (
                        gradeId TEXT NOT NULL,
                        weight REAL NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        dateEpochDay INTEGER,
                        subjectId TEXT,
                        subjectName TEXT,
                        PRIMARY KEY (portalId, studentId, gradeId)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_grade_weight_overrides
                    SELECT gradeId, weight, updatedAtEpochMillis, '', '', NULL, NULL, NULL FROM grade_weight_overrides
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE grade_weight_overrides")
                db.execSQL("ALTER TABLE new_grade_weight_overrides RENAME TO grade_weight_overrides")

                db.execSQL(
                    """
                    CREATE TABLE new_lesson_notes (
                        lessonId TEXT NOT NULL,
                        text TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        reminderAtEpochMillis INTEGER,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        dateEpochDay INTEGER,
                        subjectId TEXT,
                        subjectName TEXT,
                        PRIMARY KEY (portalId, studentId, lessonId)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_lesson_notes
                    SELECT lessonId, text, updatedAtEpochMillis, reminderAtEpochMillis, '', '', NULL, NULL, NULL FROM lesson_notes
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE lesson_notes")
                db.execSQL("ALTER TABLE new_lesson_notes RENAME TO lesson_notes")
                db.execSQL("CREATE INDEX index_lesson_notes_portalId_studentId_reminderAtEpochMillis ON lesson_notes (portalId, studentId, reminderAtEpochMillis)")

                db.execSQL(
                    """
                    CREATE TABLE new_day_notes (
                        dateEpochDay INTEGER NOT NULL,
                        text TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        PRIMARY KEY (portalId, studentId, dateEpochDay)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_day_notes
                    SELECT dateEpochDay, text, updatedAtEpochMillis, '', studentId FROM day_notes
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE day_notes")
                db.execSQL("ALTER TABLE new_day_notes RENAME TO day_notes")

                db.execSQL(
                    """
                    CREATE TABLE new_grade_notes (
                        gradeId TEXT NOT NULL,
                        text TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        dateEpochDay INTEGER,
                        subjectId TEXT,
                        subjectName TEXT,
                        rawValue TEXT,
                        PRIMARY KEY (portalId, studentId, gradeId)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_grade_notes
                    SELECT gradeId, text, updatedAtEpochMillis, '', '', NULL, NULL, NULL, NULL FROM grade_notes
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE grade_notes")
                db.execSQL("ALTER TABLE new_grade_notes RENAME TO grade_notes")

                db.execSQL(
                    """
                    CREATE TABLE new_personal_attachments (
                        id TEXT NOT NULL,
                        ownerKind TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        localPath TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        PRIMARY KEY (portalId, studentId, id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_personal_attachments
                    SELECT id, ownerKind, ownerId, localPath, displayName, createdAtEpochMillis, '', '' FROM personal_attachments
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE personal_attachments")
                db.execSQL("ALTER TABLE new_personal_attachments RENAME TO personal_attachments")
                db.execSQL("CREATE INDEX index_personal_attachments_portalId_studentId_ownerKind_ownerId ON personal_attachments (portalId, studentId, ownerKind, ownerId)")

                db.execSQL(
                    """
                    CREATE TABLE new_schedule_changes (
                        id TEXT NOT NULL,
                        dateEpochDay INTEGER NOT NULL,
                        lessonNumber INTEGER NOT NULL,
                        subjectId TEXT NOT NULL,
                        subjectName TEXT NOT NULL,
                        description TEXT NOT NULL,
                        detectedAtEpochMillis INTEGER NOT NULL,
                        isRead INTEGER NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        PRIMARY KEY (portalId, studentId, id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_schedule_changes
                    SELECT id, dateEpochDay, lessonNumber, subjectId, subjectName, description, detectedAtEpochMillis, isRead, '', studentId FROM schedule_changes
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE schedule_changes")
                db.execSQL("ALTER TABLE new_schedule_changes RENAME TO schedule_changes")
                db.execSQL("CREATE INDEX index_schedule_changes_portalId_studentId_detectedAtEpochMillis ON schedule_changes (portalId, studentId, detectedAtEpochMillis)")
                db.execSQL("CREATE INDEX index_schedule_changes_portalId_studentId_isRead ON schedule_changes (portalId, studentId, isRead)")

                db.execSQL(
                    """
                    CREATE TABLE new_bell_profile_dates (
                        dateEpochDay INTEGER NOT NULL,
                        profileId TEXT NOT NULL,
                        portalId TEXT NOT NULL,
                        studentId TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        PRIMARY KEY (portalId, studentId, dateEpochDay)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO new_bell_profile_dates
                    SELECT dateEpochDay, profileId, '', studentId, 0 FROM bell_profile_dates
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE bell_profile_dates")
                db.execSQL("ALTER TABLE new_bell_profile_dates RENAME TO bell_profile_dates")
            }
        }

        const val DATABASE_NAME = "granit_user.db"

        fun create(context: Context): UserDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                UserDatabase::class.java,
                DATABASE_NAME,
            )
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
