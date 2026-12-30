package ru.granit.diary.data

import android.util.Log
import androidx.room.withTransaction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

/**
 * Экспорт и атомарное (транзакционное) восстановление пользовательских данных
 * (`granit_user.db` + настройки весов/приоритетов) в JSON с проверкой `version`.
 */
object DiaryBackupManager {
    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportJson(
        userDatabase: UserDatabase,
        preferencesStore: UserPreferencesStore,
        studentId: String,
    ): String {
        val checks = userDatabase.userHomeworkDao().getAllChecks()
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId)
        val notes = userDatabase.lessonNoteDao().getAll()
        val dayNotes = userDatabase.dayNoteDao().getAll().filter { it.studentId == studentId }
        val gradeNotes = userDatabase.gradeNoteDao().getAll()
        val overrides = userDatabase.gradeWeightDao().getAll()
        val bellDates = userDatabase.bellProfileDateDao().getForStudent(studentId)
        val prefs = preferencesStore.getPreferences()
        val payload = GranitBackupPayload(
            version = GranitBackupPayload.CURRENT_SCHEMA_VERSION,
            homeworkChecks = checks.map { BackupCheckItem(it.homeworkId, it.isCompleted, it.updatedAtEpochMillis) },
            personalHomeworks = personal.map {
                BackupPersonalHwItem(
                    it.id,
                    it.subjectId,
                    it.subjectName,
                    it.dateEpochDay,
                    it.text,
                    it.createdAtEpochMillis,
                    it.isInProgress,
                    it.isHighPriority,
                    it.seriesId,
                )
            },
            lessonNotes = notes.map {
                BackupLessonNoteItem(it.lessonId, it.text, it.updatedAtEpochMillis, it.reminderAtEpochMillis)
            },
            dayNotes = dayNotes.map {
                BackupDayNoteItem(it.dateEpochDay, it.text, it.updatedAtEpochMillis)
            },
            gradeNotes = gradeNotes.map {
                BackupGradeNoteItem(it.gradeId, it.text, it.updatedAtEpochMillis)
            },
            gradeWeightOverrides = overrides.map {
                BackupWeightItem(it.gradeId, it.weight, it.updatedAtEpochMillis)
            },
            workTypeWeights = prefs.workTypeWeights,
            bellProfileDates = bellDates.map { BackupBellProfileDateItem(it.dateEpochDay, it.profileId) },
            prioritySubjects = prefs.prioritySubjects,
            subjectNotificationSounds = prefs.subjectNotificationSounds,
            subjectTargets = prefs.subjectTargets,
        )
        return backupJson.encodeToString(payload)
    }

    suspend fun importJson(
        userDatabase: UserDatabase,
        preferencesStore: UserPreferencesStore,
        studentId: String,
        rawJson: String,
    ): Result<Int> = try {
        val payload = backupJson.decodeFromString<GranitBackupPayload>(rawJson)
        require(payload.version in 1..GranitBackupPayload.CURRENT_SCHEMA_VERSION) {
            "Неподдерживаемая версия бэкапа: ${payload.version}"
        }
        val validWeights = payload.workTypeWeights.filterValues { it.isFinite() && it in 0.5..5.0 }
        val validOverrides = payload.gradeWeightOverrides.filter { it.gradeId.isNotBlank() && it.weight.isFinite() && it.weight in 0.5..5.0 }
        val validChecks = payload.homeworkChecks.filter { it.homeworkId.isNotBlank() }
        val validPersonal = payload.personalHomeworks.filter { it.id.isNotBlank() && it.text.isNotBlank() }
        val validLessonNotes = payload.lessonNotes.filter { it.lessonId.isNotBlank() }
        val validDayNotes = payload.dayNotes.filter { it.text.isNotBlank() }
        val validGradeNotes = payload.gradeNotes.filter { it.gradeId.isNotBlank() && it.text.isNotBlank() }
        val validBellDates = payload.bellProfileDates.filter { it.profileId.isNotBlank() }

        var restored = 0
        userDatabase.withTransaction {
            validChecks.forEach {
                userDatabase.userHomeworkDao().upsertCheck(HomeworkCheckEntity(it.homeworkId, it.isCompleted, it.updatedAt))
                restored++
            }
            validPersonal.forEach {
                userDatabase.userHomeworkDao().upsertPersonalHomework(
                    PersonalHomeworkEntity(
                        it.id,
                        studentId,
                        it.subjectId,
                        it.subjectName,
                        it.dateEpochDay,
                        it.text,
                        it.createdAt,
                        it.isInProgress,
                        it.isHighPriority,
                        it.seriesId,
                    ),
                )
                restored++
            }
            validLessonNotes.forEach {
                userDatabase.lessonNoteDao().upsert(LessonNoteEntity(it.lessonId, it.text, it.updatedAt, it.reminderAt))
                restored++
            }
            validDayNotes.forEach {
                userDatabase.dayNoteDao().upsert(DayNoteEntity(studentId, it.dateEpochDay, it.text, it.updatedAt))
                restored++
            }
            validGradeNotes.forEach {
                userDatabase.gradeNoteDao().upsert(GradeNoteEntity(it.gradeId, it.text, it.updatedAt))
                restored++
            }
            validOverrides.forEach {
                userDatabase.gradeWeightDao().upsert(GradeWeightOverrideEntity(it.gradeId, it.weight, it.updatedAt))
                restored++
            }
            validBellDates.forEach {
                userDatabase.bellProfileDateDao().upsert(BellProfileDateEntity(it.dateEpochDay, it.profileId, studentId))
                restored++
            }
        }

        validWeights.forEach { (k, v) ->
            preferencesStore.setWorkTypeWeight(k, v)
            restored++
        }
        if (payload.prioritySubjects.isNotEmpty()) {
            preferencesStore.setPrioritySubjects(payload.prioritySubjects)
            restored += payload.prioritySubjects.size
        }
        payload.subjectNotificationSounds.forEach { (sid, uri) ->
            preferencesStore.setSubjectNotificationSound(sid, uri)
            restored++
        }
        payload.subjectTargets.forEach { (sid, target) ->
            if (target in 2..5) {
                preferencesStore.setSubjectTarget(sid, target)
                restored++
            }
        }
        Result.success(restored)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("GranitBackup", "importBackupJson failed: ${e.javaClass.simpleName}")
        Result.failure(e)
    }
}
