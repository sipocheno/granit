package ru.granit.diary.data

import android.util.Log
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

/**
 * Экспорт и восстановление пользовательских данных (`granit_user.db` + настройки весов/приоритетов) в JSON.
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
        val overrides = userDatabase.gradeWeightDao().getAll()
        val bellDates = userDatabase.bellProfileDateDao().getForStudent(studentId)
        val prefs = preferencesStore.getPreferences()
        val payload = GranitBackupPayload(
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
                )
            },
            lessonNotes = notes.map {
                BackupLessonNoteItem(it.lessonId, it.text, it.updatedAtEpochMillis, it.reminderAtEpochMillis)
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
        var restored = 0
        payload.homeworkChecks.forEach {
            userDatabase.userHomeworkDao().upsertCheck(HomeworkCheckEntity(it.homeworkId, it.isCompleted, it.updatedAt))
            restored++
        }
        payload.personalHomeworks.forEach {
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
                ),
            )
            restored++
        }
        payload.lessonNotes.forEach {
            userDatabase.lessonNoteDao().upsert(LessonNoteEntity(it.lessonId, it.text, it.updatedAt, it.reminderAt))
            restored++
        }
        payload.gradeWeightOverrides.forEach {
            userDatabase.gradeWeightDao().upsert(GradeWeightOverrideEntity(it.gradeId, it.weight, it.updatedAt))
            restored++
        }
        payload.workTypeWeights.forEach { (k, v) ->
            preferencesStore.setWorkTypeWeight(k, v)
            restored++
        }
        payload.bellProfileDates.forEach {
            userDatabase.bellProfileDateDao().upsert(BellProfileDateEntity(it.dateEpochDay, it.profileId, studentId))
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
            preferencesStore.setSubjectTarget(sid, target)
            restored++
        }
        Result.success(restored)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("GranitBackup", "importBackupJson failed: ${e.javaClass.simpleName}")
        Result.failure(e)
    }
}
