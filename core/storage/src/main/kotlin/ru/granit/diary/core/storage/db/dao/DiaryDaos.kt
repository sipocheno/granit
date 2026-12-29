package ru.granit.diary.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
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

@Dao
interface StudentDao {
    @Query("SELECT * FROM students ORDER BY fullName ASC")
    fun observeStudents(): Flow<List<StudentEntity>>

    @Query("SELECT * FROM students ORDER BY fullName ASC")
    suspend fun getStudents(): List<StudentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<StudentEntity>)

    @Query("DELETE FROM students")
    suspend fun deleteAll()
}

@Dao
interface PeriodDao {
    @Query("SELECT * FROM periods WHERE studentId = :studentId ORDER BY startDateEpochDay ASC")
    fun observePeriods(studentId: String): Flow<List<PeriodEntity>>

    @Query("SELECT * FROM periods WHERE studentId = :studentId ORDER BY startDateEpochDay ASC")
    suspend fun getPeriods(studentId: String): List<PeriodEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<PeriodEntity>)

    @Query("DELETE FROM periods WHERE studentId = :studentId")
    suspend fun deleteByStudent(studentId: String)

    @Transaction
    suspend fun replaceForStudent(studentId: String, items: List<PeriodEntity>) {
        deleteByStudent(studentId)
        insertAll(items)
    }

    @Query("DELETE FROM periods")
    suspend fun deleteAll()
}

@Dao
interface LessonDao {
    @Query(
        "SELECT * FROM lessons WHERE studentId = :studentId AND dateEpochDay = :dateEpochDay ORDER BY number ASC",
    )
    fun observeLessonsForDate(studentId: String, dateEpochDay: Long): Flow<List<LessonEntity>>

    @Query(
        "SELECT * FROM lessons WHERE studentId = :studentId AND dateEpochDay = :dateEpochDay ORDER BY number ASC",
    )
    suspend fun getLessonsForDate(studentId: String, dateEpochDay: Long): List<LessonEntity>

    @Query(
        "SELECT * FROM lessons WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, number ASC, startTimeMinutes ASC, subjectName ASC",
    )
    fun observeLessonsInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): Flow<List<LessonEntity>>

    @Query(
        "SELECT * FROM lessons WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, number ASC, startTimeMinutes ASC, subjectName ASC",
    )
    suspend fun getLessonsInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): List<LessonEntity>

    @Query(
        "SELECT DISTINCT subjectId, subjectName FROM lessons WHERE studentId = :studentId ORDER BY subjectName ASC",
    )
    fun observeSubjects(studentId: String): Flow<List<SubjectTuple>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<LessonEntity>)

    @Query(
        "DELETE FROM lessons WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay",
    )
    suspend fun deleteRange(studentId: String, fromEpochDay: Long, toEpochDay: Long)

    @Transaction
    suspend fun replaceRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
        items: List<LessonEntity>,
    ) {
        deleteRange(studentId, fromEpochDay, toEpochDay)
        insertAll(items)
    }

    @Query("DELETE FROM lessons")
    suspend fun deleteAll()
}

data class SubjectTuple(
    val subjectId: String,
    val subjectName: String,
)

@Dao
interface GradeDao {
    @Query(
        "SELECT * FROM grades WHERE studentId = :studentId AND periodId = :periodId ORDER BY dateEpochDay DESC, id DESC",
    )
    fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<GradeEntity>>

    @Query(
        "SELECT * FROM grades WHERE studentId = :studentId ORDER BY dateEpochDay DESC, id DESC",
    )
    fun observeAllGrades(studentId: String): Flow<List<GradeEntity>>

    @Query(
        "SELECT * FROM grades WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, id ASC",
    )
    fun observeGradesInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): Flow<List<GradeEntity>>

    @Query(
        "SELECT * FROM grades WHERE studentId = :studentId AND subjectId = :subjectId AND (:periodId IS NULL OR periodId = :periodId) ORDER BY dateEpochDay DESC, id DESC",
    )
    fun observeGradesForSubject(
        studentId: String,
        subjectId: String,
        periodId: String?,
    ): Flow<List<GradeEntity>>

    @Query("SELECT id FROM grades WHERE studentId = :studentId AND periodId = :periodId")
    suspend fun getGradeIdsForPeriod(studentId: String, periodId: String): List<String>

    @Query(
        "SELECT * FROM grades WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, id ASC",
    )
    suspend fun getGradesInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): List<GradeEntity>

    @Query(
        "SELECT DISTINCT workType FROM grades WHERE studentId = :studentId AND workType IS NOT NULL AND TRIM(workType) != '' ORDER BY workType ASC",
    )
    fun observeDistinctWorkTypes(studentId: String): Flow<List<String>>

    @Query("SELECT * FROM final_grades WHERE studentId = :studentId AND periodId = :periodId")
    fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGradeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<GradeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFinalGrades(items: List<FinalGradeEntity>)

    @Query("DELETE FROM grades WHERE studentId = :studentId AND periodId = :periodId")
    suspend fun deleteForPeriod(studentId: String, periodId: String)

    @Query("DELETE FROM grades WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay")
    suspend fun deleteInRange(studentId: String, fromEpochDay: Long, toEpochDay: Long)

    @Query("DELETE FROM final_grades WHERE studentId = :studentId AND periodId = :periodId")
    suspend fun deleteFinalForPeriod(studentId: String, periodId: String)

    @Transaction
    suspend fun replaceForPeriod(studentId: String, periodId: String, items: List<GradeEntity>) {
        deleteForPeriod(studentId, periodId)
        insertAll(items)
    }

    @Transaction
    suspend fun replaceFinalForPeriod(
        studentId: String,
        periodId: String,
        items: List<FinalGradeEntity>,
    ) {
        deleteFinalForPeriod(studentId, periodId)
        insertFinalGrades(items)
    }

    @Query("DELETE FROM grades")
    suspend fun deleteAllGrades()

    @Query("DELETE FROM final_grades")
    suspend fun deleteAllFinalGrades()
}

@Dao
interface HomeworkDao {
    @Query(
        "SELECT * FROM homeworks WHERE studentId = :studentId ORDER BY dateEpochDay ASC, subjectName ASC",
    )
    fun observeHomeworks(studentId: String): Flow<List<HomeworkEntity>>

    @Query(
        "SELECT * FROM homeworks WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, subjectName ASC",
    )
    fun observeHomeworksInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): Flow<List<HomeworkEntity>>

    @Query("SELECT * FROM homework_checks")
    fun observeChecks(): Flow<List<HomeworkCheckEntity>>

    @Query("SELECT * FROM homework_checks")
    suspend fun getAllChecks(): List<HomeworkCheckEntity>

    @Query("SELECT * FROM homeworks WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay ORDER BY dateEpochDay ASC, subjectName ASC")
    suspend fun getHomeworksSnapshot(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
    ): List<HomeworkEntity>

    @Query("SELECT * FROM personal_homeworks WHERE studentId = :studentId ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    fun observePersonalHomeworks(studentId: String): Flow<List<PersonalHomeworkEntity>>

    @Query("SELECT * FROM personal_homeworks WHERE studentId = :studentId ORDER BY dateEpochDay ASC, createdAtEpochMillis DESC")
    suspend fun getAllPersonalHomeworks(studentId: String): List<PersonalHomeworkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheck(check: HomeworkCheckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPersonalHomework(item: PersonalHomeworkEntity)

    @Query("DELETE FROM personal_homeworks WHERE id = :id")
    suspend fun deletePersonalHomework(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHomeworks(items: List<HomeworkEntity>)

    @Query(
        "DELETE FROM homeworks WHERE studentId = :studentId AND dateEpochDay BETWEEN :fromEpochDay AND :toEpochDay",
    )
    suspend fun deleteHomeworksInRange(studentId: String, fromEpochDay: Long, toEpochDay: Long)

    @Transaction
    suspend fun replaceHomeworksInRange(
        studentId: String,
        fromEpochDay: Long,
        toEpochDay: Long,
        items: List<HomeworkEntity>,
    ) {
        deleteHomeworksInRange(studentId, fromEpochDay, toEpochDay)
        insertHomeworks(items)
    }

    @Query("DELETE FROM homeworks")
    suspend fun deleteAllHomeworks()
}

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE `key` = :key LIMIT 1")
    fun observeMeta(key: String): Flow<SyncMetaEntity?>

    @Query("SELECT * FROM sync_meta WHERE `key` = :key LIMIT 1")
    suspend fun getMeta(key: String): SyncMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_meta")
    suspend fun deleteAll()
}

@Dao
interface TeacherDao {
    @Query("SELECT * FROM teachers WHERE studentId = :studentId ORDER BY fullName ASC")
    fun observeTeachers(studentId: String): Flow<List<TeacherEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TeacherEntity>)

    @Query("DELETE FROM teachers WHERE studentId = :studentId")
    suspend fun deleteByStudent(studentId: String)

    @Transaction
    suspend fun replaceForStudent(studentId: String, items: List<TeacherEntity>) {
        deleteByStudent(studentId)
        insertAll(items)
    }

    @Query("DELETE FROM teachers")
    suspend fun deleteAll()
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
