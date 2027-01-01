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

@Dao
interface UserHomeworkDao {
    @Query("SELECT * FROM homework_checks")
    fun observeChecks(): Flow<List<HomeworkCheckEntity>>

    @Query("SELECT * FROM homework_checks")
    suspend fun getAllChecks(): List<HomeworkCheckEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheck(check: HomeworkCheckEntity)

    @Query("SELECT * FROM homework_checks WHERE homeworkId = :id")
    suspend fun getCheck(id: String): HomeworkCheckEntity?

    @Query("DELETE FROM homework_checks WHERE homeworkId = :id")
    suspend fun deleteCheck(id: String)

    @Query("SELECT * FROM personal_homeworks WHERE studentId = :studentId ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    fun observePersonalHomeworks(studentId: String): Flow<List<PersonalHomeworkEntity>>

    @Query("SELECT * FROM personal_homeworks WHERE studentId = :studentId ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    suspend fun getAllPersonalHomeworks(studentId: String): List<PersonalHomeworkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPersonalHomework(item: PersonalHomeworkEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPersonalHomework(item: PersonalHomeworkEntity)

    @Query("SELECT * FROM personal_homeworks WHERE studentId = :studentId AND dateEpochDay = :day ORDER BY createdAtEpochMillis DESC")
    suspend fun getPersonalHomeworksForDate(studentId: String, day: Long): List<PersonalHomeworkEntity>

    @Query("UPDATE personal_homeworks SET isInProgress = :inProgress, isHighPriority = :highPriority WHERE id = :id AND studentId = :studentId")
    suspend fun updatePersonalStatus(id: String, studentId: String, inProgress: Boolean, highPriority: Boolean)

    @Query("SELECT * FROM personal_homeworks WHERE id = :id")
    suspend fun getPersonalHomework(id: String): PersonalHomeworkEntity?

    @Query("DELETE FROM personal_homeworks WHERE id = :id")
    suspend fun deletePersonalHomework(id: String)

    @Query("DELETE FROM personal_homeworks WHERE seriesId = :seriesId")
    suspend fun deletePersonalHomeworkSeries(seriesId: String)

    @Query("SELECT * FROM personal_homeworks WHERE seriesId = :seriesId")
    suspend fun getPersonalHomeworksBySeries(seriesId: String): List<PersonalHomeworkEntity>

    @Query("UPDATE personal_homeworks SET dateEpochDay = :newDateEpochDay WHERE id = :id")
    suspend fun movePersonalHomeworkDate(id: String, newDateEpochDay: Long)
}

@Dao
interface GradeWeightDao {
    @Query("SELECT * FROM grade_weight_overrides")
    fun observeAll(): Flow<List<GradeWeightOverrideEntity>>

    @Query("SELECT * FROM grade_weight_overrides")
    suspend fun getAll(): List<GradeWeightOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: GradeWeightOverrideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<GradeWeightOverrideEntity>)

    @Query("DELETE FROM grade_weight_overrides WHERE gradeId = :gradeId")
    suspend fun delete(gradeId: String)

    @Query("DELETE FROM grade_weight_overrides")
    suspend fun deleteAll()
}

@Dao
interface LessonNoteDao {
    @Query("SELECT * FROM lesson_notes")
    fun observeAll(): Flow<List<LessonNoteEntity>>

    @Query("SELECT * FROM lesson_notes")
    suspend fun getAll(): List<LessonNoteEntity>

    @Query("SELECT * FROM lesson_notes WHERE reminderAtEpochMillis IS NOT NULL")
    suspend fun getNotesWithReminders(): List<LessonNoteEntity>

    @Query("SELECT * FROM lesson_notes WHERE lessonId = :lessonId LIMIT 1")
    fun observeForLesson(lessonId: String): Flow<LessonNoteEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LessonNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<LessonNoteEntity>)

    @Query("DELETE FROM lesson_notes WHERE lessonId = :lessonId")
    suspend fun delete(lessonId: String)
}

@Dao
interface DayNoteDao {
    @Query("SELECT * FROM day_notes WHERE studentId = :studentId")
    fun observeForStudent(studentId: String): Flow<List<DayNoteEntity>>

    @Query("SELECT * FROM day_notes")
    suspend fun getAll(): List<DayNoteEntity>

    @Query("SELECT * FROM day_notes WHERE studentId = :studentId")
    suspend fun getAllForStudent(studentId: String): List<DayNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DayNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DayNoteEntity>)

    @Query("DELETE FROM day_notes WHERE studentId = :studentId AND dateEpochDay = :dateEpochDay")
    suspend fun delete(studentId: String, dateEpochDay: Long)
}

@Dao
interface GradeNoteDao {
    @Query("SELECT * FROM grade_notes")
    fun observeAll(): Flow<List<GradeNoteEntity>>

    @Query("SELECT * FROM grade_notes")
    suspend fun getAll(): List<GradeNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: GradeNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<GradeNoteEntity>)

    @Query("DELETE FROM grade_notes WHERE gradeId = :gradeId")
    suspend fun delete(gradeId: String)
}

@Dao
interface PersonalAttachmentDao {
    @Query("SELECT * FROM personal_attachments WHERE ownerKind = :ownerKind AND ownerId = :ownerId ORDER BY createdAtEpochMillis ASC")
    fun observeForOwner(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>>

    @Query("SELECT * FROM personal_attachments")
    suspend fun getAll(): List<PersonalAttachmentEntity>

    @Query("SELECT * FROM personal_attachments")
    fun observeAll(): Flow<List<PersonalAttachmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PersonalAttachmentEntity)

    @Query("DELETE FROM personal_attachments WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM personal_attachments WHERE ownerKind = :ownerKind AND ownerId = :ownerId ORDER BY createdAtEpochMillis ASC")
    suspend fun getForOwner(ownerKind: String, ownerId: String): List<PersonalAttachmentEntity>

    @Query("DELETE FROM personal_attachments WHERE ownerKind = :ownerKind AND ownerId = :ownerId")
    suspend fun deleteForOwner(ownerKind: String, ownerId: String)
}

@Dao
interface ScheduleChangeDao {
    @Query("SELECT * FROM schedule_changes WHERE studentId = :studentId ORDER BY detectedAtEpochMillis DESC LIMIT 100")
    fun observeChanges(studentId: String): Flow<List<ScheduleChangeEntity>>

    @Query("SELECT COUNT(*) FROM schedule_changes WHERE studentId = :studentId AND isRead = 0")
    fun observeUnreadCount(studentId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ScheduleChangeEntity>)

    @Query("UPDATE schedule_changes SET isRead = 1 WHERE studentId = :studentId AND isRead = 0")
    suspend fun markAllRead(studentId: String)

    @Query("DELETE FROM schedule_changes WHERE studentId = :studentId AND detectedAtEpochMillis < :olderThanMillis")
    suspend fun deleteOlderThan(studentId: String, olderThanMillis: Long)
}

@Dao
interface BellProfileDateDao {
    @Query("SELECT * FROM bell_profile_dates WHERE studentId = :studentId ORDER BY dateEpochDay ASC")
    fun observeForStudent(studentId: String): Flow<List<BellProfileDateEntity>>

    @Query("SELECT * FROM bell_profile_dates WHERE studentId = :studentId ORDER BY dateEpochDay ASC")
    suspend fun getForStudent(studentId: String): List<BellProfileDateEntity>

    @Query("SELECT * FROM bell_profile_dates ORDER BY dateEpochDay ASC")
    fun observeAll(): Flow<List<BellProfileDateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BellProfileDateEntity)

    @Query("DELETE FROM bell_profile_dates WHERE studentId = :studentId AND dateEpochDay = :dateEpochDay")
    suspend fun deleteForStudent(studentId: String, dateEpochDay: Long)

    @Query("DELETE FROM bell_profile_dates WHERE dateEpochDay = :dateEpochDay")
    suspend fun delete(dateEpochDay: Long)
}
