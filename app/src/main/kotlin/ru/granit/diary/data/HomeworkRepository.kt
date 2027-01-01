package ru.granit.diary.data

import androidx.room.withTransaction
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.mapper.toDomain

data class DeletedHomework(
    val task: PersonalHomeworkEntity,
    val attachments: List<PersonalAttachmentEntity>,
    val check: HomeworkCheckEntity?,
)

data class DeletedSeries(val count: Int, val paths: List<String>)

/**
 * Работа с объединённым потоком портальных и личных домашних заданий + галочек выполнения.
 */
internal class HomeworkRepository(
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
    private val attachmentsRepository: AttachmentsRepository,
) {
    fun observeAllHomework(studentId: String): Flow<List<Homework>> =
        combine(
            database.homeworkDao().observeHomeworks(studentId),
            userDatabase.userHomeworkDao().observePersonalHomeworks(studentId),
            userDatabase.userHomeworkDao().observeChecks(),
        ) { portalList, personalList, checks ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val mappedPortal = portalList.map { it.toDomain(checkMap[it.id] == true) }
            val mappedPersonal = personalList.map { it.toDomain(checkMap[it.id] == true) }
            (mappedPortal + mappedPersonal)
                .sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
        }.flowOn(Dispatchers.Default)

    suspend fun getHomeworksForDate(studentId: String, date: LocalDate): List<Homework> {
        val day = date.toEpochDay()
        val portal = database.homeworkDao().getHomeworksSnapshot(studentId, day, day)
        val personal = userDatabase.userHomeworkDao().getPersonalHomeworksForDate(studentId, day)
        val checks = userDatabase.userHomeworkDao().getAllChecks().associate { it.homeworkId to it.isCompleted }
        val combined = portal.map { it.toDomain(checks[it.id] == true) } +
            personal.map { it.toDomain(checks[it.id] == true) }
        return combined.filter { it.isMeaningful }.sortedBy { it.subjectName }
    }

    suspend fun toggleCompleted(homeworkId: String, isCompleted: Boolean) {
        userDatabase.userHomeworkDao().upsertCheck(
            HomeworkCheckEntity(
                homeworkId = homeworkId,
                isCompleted = isCompleted,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun addPersonal(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String? = null,
        isInProgress: Boolean = false,
        isHighPriority: Boolean = false,
        seriesId: String? = null,
    ) {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "personal-${UUID.randomUUID()}"
        userDatabase.userHomeworkDao().upsertPersonalHomework(
            PersonalHomeworkEntity(
                id = id,
                studentId = studentId,
                subjectId = subjectId,
                subjectName = subjectName,
                dateEpochDay = date.toEpochDay(),
                text = text.trim(),
                createdAtEpochMillis = System.currentTimeMillis(),
                isInProgress = isInProgress,
                isHighPriority = isHighPriority,
                seriesId = seriesId,
            ),
        )
    }

    suspend fun updatePersonalStatus(
        studentId: String,
        homework: Homework,
        isInProgress: Boolean,
        isHighPriority: Boolean,
    ) {
        userDatabase.userHomeworkDao().updatePersonalStatus(homework.id, studentId, isInProgress, isHighPriority)
    }

    suspend fun movePersonalToDate(homeworkId: String, newDate: LocalDate) {
        userDatabase.userHomeworkDao().movePersonalHomeworkDate(homeworkId, newDate.toEpochDay())
    }

    suspend fun deletePersonal(homeworkId: String): DeletedHomework? = userDatabase.withTransaction {
        val dao = userDatabase.userHomeworkDao()
        val task = dao.getPersonalHomework(homeworkId) ?: return@withTransaction null
        val attachments = attachmentsRepository.getForOwner("homework", homeworkId)
        val check = dao.getCheck(homeworkId)
        dao.deleteCheck(homeworkId)
        dao.deletePersonalHomework(homeworkId)
        attachmentsRepository.deleteForOwner("homework", homeworkId)
        DeletedHomework(task, attachments, check)
    }

    suspend fun restorePersonal(snapshot: DeletedHomework) = userDatabase.withTransaction {
        userDatabase.userHomeworkDao().insertPersonalHomework(snapshot.task)
        snapshot.check?.let { userDatabase.userHomeworkDao().upsertCheck(it) }
        snapshot.attachments.forEach { attachmentsRepository.restore(it) }
    }

    suspend fun deletePersonalSeries(seriesId: String): DeletedSeries = userDatabase.withTransaction {
        val dao = userDatabase.userHomeworkDao()
        val items = dao.getPersonalHomeworksBySeries(seriesId)
        val paths = items.flatMap { item ->
            val attachments = attachmentsRepository.getForOwner("homework", item.id)
            dao.deleteCheck(item.id)
            attachmentsRepository.deleteForOwner("homework", item.id)
            attachments.map { it.localPath }
        }
        dao.deletePersonalHomeworkSeries(seriesId)
        val referenced = userDatabase.personalAttachmentDao().getAll().map { it.localPath }.toSet()
        DeletedSeries(items.size, paths.distinct().filterNot { it in referenced })
    }
}
