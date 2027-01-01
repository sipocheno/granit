package ru.granit.diary.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.ScheduleChangeEntity
import ru.granit.diary.core.storage.db.entity.UserOwner

private const val OWNER = "portalId = :portalId AND studentId = :studentId AND portalId != '' AND studentId != ''"

@Dao
abstract class UserHomeworkDao {
    @Query("""
        SELECT SUM(total) FROM (
            SELECT COUNT(*) AS total FROM homework_checks WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM personal_homeworks WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM grade_weight_overrides WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM lesson_notes WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM day_notes WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM grade_notes WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM personal_attachments WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM schedule_changes WHERE portalId = '' OR studentId = '' UNION ALL
            SELECT COUNT(*) AS total FROM bell_profile_dates WHERE portalId = '' OR studentId = ''
        )
    """)
    abstract suspend fun countUnknownOwnerRows(): Long

    @Query("SELECT * FROM homework_checks WHERE $OWNER")
    abstract fun observeChecks(portalId: String, studentId: String): Flow<List<HomeworkCheckEntity>>

    @Query("SELECT * FROM homework_checks WHERE $OWNER")
    abstract suspend fun getAllChecks(portalId: String, studentId: String): List<HomeworkCheckEntity>

    suspend fun upsertCheck(check: HomeworkCheckEntity) {
        UserOwner(check.portalId, check.studentId)
        require(check.homeworkKind == "personal" || check.homeworkKind == "portal")
        insertCheck(check)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertCheck(check: HomeworkCheckEntity)

    @Query("SELECT * FROM homework_checks WHERE $OWNER AND homeworkKind = :homeworkKind AND homeworkId = :id")
    abstract suspend fun getCheck(portalId: String, studentId: String, homeworkKind: String, id: String): HomeworkCheckEntity?

    @Query("DELETE FROM homework_checks WHERE $OWNER AND homeworkKind = :homeworkKind AND homeworkId = :id")
    abstract suspend fun deleteCheck(portalId: String, studentId: String, homeworkKind: String, id: String)

    @Query("SELECT * FROM personal_homeworks WHERE $OWNER ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    abstract fun observePersonalHomeworks(portalId: String, studentId: String): Flow<List<PersonalHomeworkEntity>>

    @Query("SELECT * FROM personal_homeworks WHERE $OWNER ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    abstract suspend fun getAllPersonalHomeworks(portalId: String, studentId: String): List<PersonalHomeworkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertPersonalHomework(item: PersonalHomeworkEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPersonalHomework(item: PersonalHomeworkEntity)

    @Query("SELECT * FROM personal_homeworks WHERE $OWNER AND dateEpochDay = :day ORDER BY createdAtEpochMillis DESC")
    abstract suspend fun getPersonalHomeworksForDate(portalId: String, studentId: String, day: Long): List<PersonalHomeworkEntity>

    @Query(
        "UPDATE personal_homeworks SET updatedAtEpochMillis = :updatedAt, isInProgress = :inProgress, isHighPriority = :highPriority " +
            "WHERE $OWNER AND id = :id",
    )
    abstract suspend fun updatePersonalStatus(
        portalId: String, studentId: String, id: String, inProgress: Boolean, highPriority: Boolean, updatedAt: Long,
    )

    @Query("SELECT * FROM personal_homeworks WHERE $OWNER AND id = :id")
    abstract suspend fun getPersonalHomework(portalId: String, studentId: String, id: String): PersonalHomeworkEntity?

    @Query("DELETE FROM personal_homeworks WHERE $OWNER AND id = :id")
    abstract suspend fun deletePersonalHomework(portalId: String, studentId: String, id: String)

    @Query("DELETE FROM personal_homeworks WHERE $OWNER AND seriesId = :seriesId")
    abstract suspend fun deletePersonalHomeworkSeries(portalId: String, studentId: String, seriesId: String)

    @Query("SELECT * FROM personal_homeworks WHERE $OWNER AND seriesId = :seriesId")
    abstract suspend fun getPersonalHomeworksBySeries(portalId: String, studentId: String, seriesId: String): List<PersonalHomeworkEntity>

    @Query(
        "UPDATE personal_homeworks SET updatedAtEpochMillis = :updatedAt, dateEpochDay = :newDateEpochDay " +
            "WHERE $OWNER AND id = :id",
    )
    abstract suspend fun movePersonalHomeworkDate(
        portalId: String, studentId: String, id: String, newDateEpochDay: Long, updatedAt: Long,
    )
}

@Dao
interface GradeWeightDao {
    @Query("SELECT * FROM grade_weight_overrides WHERE $OWNER")
    fun observeAll(portalId: String, studentId: String): Flow<List<GradeWeightOverrideEntity>>

    @Query("SELECT * FROM grade_weight_overrides WHERE $OWNER")
    suspend fun getAll(portalId: String, studentId: String): List<GradeWeightOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: GradeWeightOverrideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<GradeWeightOverrideEntity>)

    @Query("DELETE FROM grade_weight_overrides WHERE $OWNER AND gradeId = :gradeId")
    suspend fun delete(portalId: String, studentId: String, gradeId: String)

    @Query("DELETE FROM grade_weight_overrides WHERE $OWNER")
    suspend fun deleteAll(portalId: String, studentId: String)
}

@Dao
abstract class LessonNoteDao {
    @Query("SELECT * FROM lesson_notes WHERE $OWNER")
    abstract fun observeAll(portalId: String, studentId: String): Flow<List<LessonNoteEntity>>

    @Query("SELECT * FROM lesson_notes WHERE $OWNER")
    abstract suspend fun getAll(portalId: String, studentId: String): List<LessonNoteEntity>

    @Query("SELECT * FROM lesson_notes WHERE $OWNER AND reminderAtEpochMillis IS NOT NULL")
    abstract suspend fun getNotesWithReminders(portalId: String, studentId: String): List<LessonNoteEntity>

    @Query("SELECT * FROM lesson_notes WHERE $OWNER AND lessonId = :lessonId")
    abstract suspend fun getForLesson(portalId: String, studentId: String, lessonId: String): LessonNoteEntity?

    @Query("SELECT * FROM lesson_notes WHERE $OWNER AND lessonId = :lessonId LIMIT 1")
    abstract fun observeForLesson(portalId: String, studentId: String, lessonId: String): Flow<LessonNoteEntity?>

    suspend fun upsert(item: LessonNoteEntity) = upsertAll(listOf(item))

    suspend fun upsertAll(items: List<LessonNoteEntity>) {
        items.forEach { UserOwner(it.portalId, it.studentId) }
        insertNotes(items)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertNotes(items: List<LessonNoteEntity>)

    @Query("DELETE FROM lesson_notes WHERE $OWNER AND lessonId = :lessonId")
    abstract suspend fun delete(portalId: String, studentId: String, lessonId: String)
}

@Dao
interface DayNoteDao {
    @Query("SELECT * FROM day_notes WHERE $OWNER")
    fun observeForStudent(portalId: String, studentId: String): Flow<List<DayNoteEntity>>

    @Query("SELECT * FROM day_notes WHERE $OWNER")
    suspend fun getAll(portalId: String, studentId: String): List<DayNoteEntity>

    @Query("SELECT * FROM day_notes WHERE $OWNER")
    suspend fun getAllForStudent(portalId: String, studentId: String): List<DayNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DayNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DayNoteEntity>)

    @Query("DELETE FROM day_notes WHERE $OWNER AND dateEpochDay = :dateEpochDay")
    suspend fun delete(portalId: String, studentId: String, dateEpochDay: Long)
}

@Dao
interface GradeNoteDao {
    @Query("SELECT * FROM grade_notes WHERE $OWNER")
    fun observeAll(portalId: String, studentId: String): Flow<List<GradeNoteEntity>>

    @Query("SELECT * FROM grade_notes WHERE $OWNER AND gradeId = :gradeId")
    suspend fun getForGrade(portalId: String, studentId: String, gradeId: String): GradeNoteEntity?

    @Query("SELECT * FROM grade_notes WHERE $OWNER")
    suspend fun getAll(portalId: String, studentId: String): List<GradeNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: GradeNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<GradeNoteEntity>)

    @Query("DELETE FROM grade_notes WHERE $OWNER AND gradeId = :gradeId")
    suspend fun delete(portalId: String, studentId: String, gradeId: String)
}

@Dao
interface PersonalAttachmentDao {
    @Query(
        "SELECT * FROM personal_attachments " +
            "WHERE $OWNER AND ownerKind = :ownerKind AND ownerId = :ownerId " +
            "ORDER BY createdAtEpochMillis ASC",
    )
    fun observeForOwner(portalId: String, studentId: String, ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>>

    // Только для защиты файлов от удаления, включая вложения с неизвестным владельцем.
    @Query("SELECT localPath FROM personal_attachments")
    suspend fun getReferencedPaths(): List<String>

    @Query("SELECT * FROM personal_attachments WHERE $OWNER")
    suspend fun getAll(portalId: String, studentId: String): List<PersonalAttachmentEntity>

    @Query("SELECT * FROM personal_attachments WHERE $OWNER")
    fun observeAll(portalId: String, studentId: String): Flow<List<PersonalAttachmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PersonalAttachmentEntity)

    @Query("DELETE FROM personal_attachments WHERE $OWNER AND id = :id")
    suspend fun delete(portalId: String, studentId: String, id: String)

    @Query(
        "SELECT * FROM personal_attachments " +
            "WHERE $OWNER AND ownerKind = :ownerKind AND ownerId = :ownerId " +
            "ORDER BY createdAtEpochMillis ASC",
    )
    suspend fun getForOwner(portalId: String, studentId: String, ownerKind: String, ownerId: String): List<PersonalAttachmentEntity>

    @Query("DELETE FROM personal_attachments WHERE $OWNER AND ownerKind = :ownerKind AND ownerId = :ownerId")
    suspend fun deleteForOwner(portalId: String, studentId: String, ownerKind: String, ownerId: String)
}

@Dao
interface ScheduleChangeDao {
    @Query("SELECT * FROM schedule_changes WHERE $OWNER ORDER BY detectedAtEpochMillis DESC LIMIT 100")
    fun observeChanges(portalId: String, studentId: String): Flow<List<ScheduleChangeEntity>>

    @Query("SELECT COUNT(*) FROM schedule_changes WHERE $OWNER AND isRead = 0")
    fun observeUnreadCount(portalId: String, studentId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ScheduleChangeEntity>)

    @Query("UPDATE schedule_changes SET isRead = 1 WHERE $OWNER AND isRead = 0")
    suspend fun markAllRead(portalId: String, studentId: String)

    @Query("DELETE FROM schedule_changes WHERE $OWNER AND detectedAtEpochMillis < :olderThanMillis")
    suspend fun deleteOlderThan(portalId: String, studentId: String, olderThanMillis: Long)
}

@Dao
interface BellProfileDateDao {
    @Query("SELECT * FROM bell_profile_dates WHERE $OWNER ORDER BY dateEpochDay ASC")
    fun observeForStudent(portalId: String, studentId: String): Flow<List<BellProfileDateEntity>>

    @Query("SELECT * FROM bell_profile_dates WHERE $OWNER ORDER BY dateEpochDay ASC")
    suspend fun getForStudent(portalId: String, studentId: String): List<BellProfileDateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BellProfileDateEntity)

    @Query("DELETE FROM bell_profile_dates WHERE $OWNER AND dateEpochDay = :dateEpochDay")
    suspend fun deleteForStudent(portalId: String, studentId: String, dateEpochDay: Long)

    @Query("DELETE FROM bell_profile_dates WHERE $OWNER AND dateEpochDay = :dateEpochDay")
    suspend fun delete(portalId: String, studentId: String, dateEpochDay: Long)
}
