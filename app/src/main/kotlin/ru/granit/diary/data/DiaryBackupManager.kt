package ru.granit.diary.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import androidx.room.withTransaction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

/** Снимок данных выбранного ученика и восстановление без замены более новых записей. */
object DiaryBackupManager {
    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportJson(
        database: DiaryDatabase,
        userDatabase: UserDatabase,
        preferencesStore: UserPreferencesStore,
        studentId: String,
        providerId: String,
        includePhotos: Boolean,
    ): String {
        require(studentId.isNotBlank() && providerId.isNotBlank())
        val lessonIds = database.lessonDao().getLessonIds(studentId).toSet()
        val gradeIds = database.gradeDao().getGradeIds(studentId).toSet()
        val homeworkIds = database.homeworkDao().getHomeworkIds(studentId).toSet()
        val prefs = preferencesStore.getPreferences()
        val payload = userDatabase.withTransaction {
            val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(providerId, studentId)
            // В v4 тип ДЗ определяется по наличию ID в personalHomeworks.
            val personalIds = personal.map { it.id }.toSet()
            val checks = userDatabase.userHomeworkDao().getAllChecks(providerId, studentId).filter {
                when (it.homeworkKind) {
                    "personal" -> it.homeworkId in personalIds
                    "portal" -> it.homeworkId in homeworkIds && it.homeworkId !in personalIds
                    else -> false
                }
            }
            val notes = userDatabase.lessonNoteDao().getAll(providerId, studentId).filter { it.lessonId in lessonIds }
            val dayNotes = userDatabase.dayNoteDao().getAllForStudent(providerId, studentId)
            val gradeNotes = userDatabase.gradeNoteDao().getAll(providerId, studentId).filter { it.gradeId in gradeIds }
            val overrides = userDatabase.gradeWeightDao().getAll(providerId, studentId).filter { it.gradeId in gradeIds }
            val bellDates = userDatabase.bellProfileDateDao().getForStudent(providerId, studentId)
            val photos = if (includePhotos) {
                userDatabase.personalAttachmentDao().getAll(providerId, studentId).filter {
                    when (it.ownerKind) {
                        "homework" -> it.ownerId in personalIds
                        "portal_homework" -> it.ownerId in homeworkIds && it.ownerId !in personalIds
                        "lesson_note" -> it.ownerId in lessonIds
                        else -> false
                    }
                }.map {
                    val kind = if (it.ownerKind == "portal_homework") "homework" else it.ownerKind
                    BackupPhoto(it.id, kind, it.ownerId, File(it.localPath).name, it.displayName, it.createdAtEpochMillis)
                }
            } else {
                emptyList()
            }
            GranitBackupPayload(
                studentId = studentId,
                providerId = providerId,
                photos = photos,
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
        }
        return backupJson.encodeToString(payload)
    }

    internal fun decode(rawJson: String): GranitBackupPayload {
        val payload = backupJson.decodeFromString<GranitBackupPayload>(rawJson)
        require(payload.version == GranitBackupPayload.CURRENT_SCHEMA_VERSION)
        require(payload.studentId.isNotBlank() && payload.providerId.isNotBlank())
        require(payload.workTypeWeights.values.all { it.isFinite() && it in 0.5..5.0 })
        require(payload.gradeWeightOverrides.all { it.gradeId.isNotBlank() && it.weight.isFinite() && it.weight in 0.5..5.0 })
        require(payload.homeworkChecks.all { it.homeworkId.isNotBlank() })
        require(payload.personalHomeworks.all { it.id.isNotBlank() && it.text.isNotBlank() })
        require(payload.lessonNotes.all { it.lessonId.isNotBlank() })
        require(payload.dayNotes.all { it.text.isNotBlank() })
        require(payload.gradeNotes.all { it.gradeId.isNotBlank() && it.text.isNotBlank() })
        require(payload.bellProfileDates.all { it.profileId.isNotBlank() })
        require(payload.subjectTargets.values.all { it in 3..5 })
        payload.personalHomeworks.forEach { LocalDate.ofEpochDay(it.dateEpochDay) }
        payload.dayNotes.forEach { LocalDate.ofEpochDay(it.dateEpochDay) }
        payload.bellProfileDates.forEach { LocalDate.ofEpochDay(it.dateEpochDay) }
        require(payload.homeworkChecks.distinctBy { it.homeworkId }.size == payload.homeworkChecks.size)
        require(payload.personalHomeworks.distinctBy { it.id }.size == payload.personalHomeworks.size)
        require(payload.lessonNotes.distinctBy { it.lessonId }.size == payload.lessonNotes.size)
        require(payload.dayNotes.distinctBy { it.dateEpochDay }.size == payload.dayNotes.size)
        require(payload.gradeNotes.distinctBy { it.gradeId }.size == payload.gradeNotes.size)
        require(payload.gradeWeightOverrides.distinctBy { it.gradeId }.size == payload.gradeWeightOverrides.size)
        require(payload.bellProfileDates.distinctBy { it.dateEpochDay }.size == payload.bellProfileDates.size)
        require(payload.photos.distinctBy { it.id }.size == payload.photos.size)
        require(payload.photos.distinctBy { it.fileName }.size == payload.photos.size)
        require(payload.photos.all {
            it.id.isNotBlank() && it.ownerId.isNotBlank() && it.ownerKind in setOf("homework", "lesson_note")
        })
        return payload
    }

    suspend fun importJson(
        userDatabase: UserDatabase,
        preferencesStore: UserPreferencesStore,
        studentId: String,
        providerId: String,
        rawJson: String,
        stagedPhotos: Map<String, File>,
        photoDir: File?,
    ): Result<BackupImportResult> = try {
        val payload = decode(rawJson)
        require(payload.studentId == studentId && payload.providerId == providerId)
        require(payload.photos.map { it.fileName }.toSet() == stagedPhotos.keys)
        val published = mutableListOf<File>()
        var restored = 0
        var skipped = 0
        try {
            userDatabase.withTransaction {
                val homeworkDao = userDatabase.userHomeworkDao()
                val checks = homeworkDao.getAllChecks(providerId, studentId)
                    .associateBy { it.homeworkKind to it.homeworkId }
                val personalIds = payload.personalHomeworks.map { it.id }.toSet()
                val lessonNotes = userDatabase.lessonNoteDao().getAll(providerId, studentId).associateBy { it.lessonId }
                val dayNotes = userDatabase.dayNoteDao().getAllForStudent(providerId, studentId).associateBy { it.dateEpochDay }
                val gradeNotes = userDatabase.gradeNoteDao().getAll(providerId, studentId).associateBy { it.gradeId }
                val overrides = userDatabase.gradeWeightDao().getAll(providerId, studentId).associateBy { it.gradeId }
                val bellDates = userDatabase.bellProfileDateDao().getForStudent(providerId, studentId).map { it.dateEpochDay }.toSet()
                for (item in payload.homeworkChecks) {
                    val kind = if (item.homeworkId in personalIds) "personal" else "portal"
                    if ((checks[kind to item.homeworkId]?.updatedAtEpochMillis ?: Long.MIN_VALUE) >= item.updatedAt) {
                        skipped++
                        continue
                    }
                    homeworkDao.upsertCheck(HomeworkCheckEntity(item.homeworkId, item.isCompleted, item.updatedAt, providerId, studentId, kind))
                    restored++
                }
                for (item in payload.personalHomeworks) {
                    if (homeworkDao.getPersonalHomework(providerId, studentId, item.id) != null) {
                        skipped++
                        continue
                    }
                    homeworkDao.insertPersonalHomework(
                        PersonalHomeworkEntity(
                            item.id, item.subjectId, item.subjectName, item.dateEpochDay, item.text,
                            item.createdAt, item.isInProgress, item.isHighPriority, item.seriesId,
                            providerId, studentId, item.createdAt,
                        ),
                    )
                    restored++
                }
                for (item in payload.lessonNotes) {
                    if ((lessonNotes[item.lessonId]?.updatedAtEpochMillis ?: Long.MIN_VALUE) >= item.updatedAt) {
                        skipped++
                        continue
                    }
                    userDatabase.lessonNoteDao().upsert(LessonNoteEntity(item.lessonId, item.text, item.updatedAt, item.reminderAt, providerId, studentId))
                    restored++
                }
                for (item in payload.dayNotes) {
                    if ((dayNotes[item.dateEpochDay]?.updatedAtEpochMillis ?: Long.MIN_VALUE) >= item.updatedAt) {
                        skipped++
                        continue
                    }
                    userDatabase.dayNoteDao().upsert(DayNoteEntity(item.dateEpochDay, item.text, item.updatedAt, providerId, studentId))
                    restored++
                }
                for (item in payload.gradeNotes) {
                    if ((gradeNotes[item.gradeId]?.updatedAtEpochMillis ?: Long.MIN_VALUE) >= item.updatedAt) {
                        skipped++
                        continue
                    }
                    userDatabase.gradeNoteDao().upsert(GradeNoteEntity(item.gradeId, item.text, item.updatedAt, providerId, studentId))
                    restored++
                }
                for (item in payload.gradeWeightOverrides) {
                    if ((overrides[item.gradeId]?.updatedAtEpochMillis ?: Long.MIN_VALUE) >= item.updatedAt) {
                        skipped++
                        continue
                    }
                    userDatabase.gradeWeightDao().upsert(GradeWeightOverrideEntity(item.gradeId, item.weight, item.updatedAt, providerId, studentId))
                    restored++
                }
                for (item in payload.bellProfileDates) {
                    if (item.dateEpochDay in bellDates) {
                        skipped++
                        continue
                    }
                    userDatabase.bellProfileDateDao().upsert(BellProfileDateEntity(item.dateEpochDay, item.profileId, providerId, studentId, System.currentTimeMillis()))
                    restored++
                }
                val attachments = userDatabase.personalAttachmentDao()
                val existing = attachments.getAll(providerId, studentId).associateBy { it.id }
                for (photo in payload.photos) {
                    val ownerKind = if (photo.ownerKind == "homework" && photo.ownerId !in personalIds) {
                        "portal_homework"
                    } else {
                        photo.ownerKind
                    }
                    val current = existing[photo.id]
                    if (current != null) {
                        require(current.ownerKind == ownerKind && current.ownerId == photo.ownerId)
                        if (File(current.localPath).isFile) {
                            skipped++
                            continue
                        }
                    }
                    val source = stagedPhotos.getValue(photo.fileName)
                    val target = File.createTempFile("photo-", ".${source.extension}", requireNotNull(photoDir))
                    published += target
                    check(source.renameTo(target)) { "Не удалось восстановить фото" }
                    attachments.upsert(PersonalAttachmentEntity(
                        photo.id, ownerKind, photo.ownerId, target.absolutePath, photo.displayName, photo.createdAt,
                        providerId, studentId,
                    ))
                }
            }
        } catch (e: Exception) {
            published.forEach { it.delete() }
            throw e
        }
        val settingsRestored = try {
            skipped += preferencesStore.restoreBackupSettings(
                payload.workTypeWeights, payload.prioritySubjects, payload.subjectNotificationSounds, payload.subjectTargets,
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        Result.success(BackupImportResult(restored, published.size, settingsRestored, skipped))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
