package ru.granit.diary.data

import java.time.DayOfWeek
import java.time.LocalDate
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.ScheduleChangeEntity
import ru.granit.diary.core.storage.db.mapper.toDomain
import ru.granit.diary.core.storage.db.mapper.toEntity

/**
 * Синхронизация недельного расписания, обнаружение изменений и запись в `granit_diary.db` / `granit_user.db`.
 */
internal class ScheduleSyncService(
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
    private val isFresh: suspend (key: String, ttlMillis: Long) -> Boolean,
    private val recordSuccess: suspend (key: String) -> Unit,
    private val recordError: suspend (error: DiaryError, key: String) -> Unit,
    private val detectChanges: (previous: List<Lesson>, incoming: List<Lesson>) -> List<ScheduleChange>,
    private val ttlWeekMs: Long,
) {
    suspend fun syncWeek(
        provider: PortalProvider,
        studentId: String,
        weekStart: LocalDate,
        force: Boolean,
        detectChangesEnabled: Boolean,
    ): SyncWeekResult {
        val monday = weekStart.with(DayOfWeek.MONDAY)
        val sunday = monday.plusDays(6)
        val key = "week:$studentId:$monday"
        if (!force && isFresh(key, ttlWeekMs)) {
            val hasData = database.lessonDao().getLessonsInRange(studentId, monday.toEpochDay(), sunday.toEpochDay()).isNotEmpty()
            if (hasData) return SyncWeekResult(error = null, skippedAsFresh = true)
        }

        val previousLessons = if (detectChangesEnabled) {
            database.lessonDao().getLessonsInRange(studentId, monday.toEpochDay(), sunday.toEpochDay())
                .map { it.toDomain() }
        } else {
            emptyList()
        }

        val result = provider.remoteSource.fetchSchedule(studentId, monday, sunday)
        return when (result) {
            is DiaryResult.Success -> {
                val lessons = result.data
                val changes = if (detectChangesEnabled && previousLessons.isNotEmpty()) {
                    detectChanges(previousLessons, lessons)
                } else {
                    emptyList()
                }
                if (changes.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val providerId = provider.descriptor.id
                    userDatabase.scheduleChangeDao().insertAll(
                        changes.map { ch ->
                            ScheduleChangeEntity(
                                id = "${providerId}_${studentId}_${ch.date.toEpochDay()}_${ch.lessonNumber}_${ch.description.hashCode()}",
                                studentId = studentId,
                                dateEpochDay = ch.date.toEpochDay(),
                                lessonNumber = ch.lessonNumber,
                                subjectId = ch.subjectId,
                                subjectName = ch.subjectName,
                                description = ch.description,
                                detectedAtEpochMillis = now,
                                isRead = false,
                            )
                        },
                    )
                    userDatabase.scheduleChangeDao().deleteOlderThan(studentId, now - 14L * 24 * 60 * 60_000L)
                }
                database.lessonDao().replaceRange(
                    studentId = studentId,
                    fromEpochDay = monday.toEpochDay(),
                    toEpochDay = sunday.toEpochDay(),
                    items = lessons.map { it.toEntity(studentId) },
                )
                val nestedHomework = lessons.mapNotNull { it.homework }
                if (nestedHomework.isNotEmpty()) {
                    database.homeworkDao().insertHomeworks(
                        nestedHomework.map { it.toEntity(studentId) },
                    )
                }
                recordSuccess(key)
                SyncWeekResult(error = null, changes = changes)
            }
            is DiaryResult.Failure -> {
                recordError(result.error, key)
                SyncWeekResult(error = result.error)
            }
        }
    }
}
