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
import ru.granit.diary.core.storage.db.entity.UserOwner
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.mapper.toDomain

val Homework.homeworkKind: String
    get() = if (isPersonal) "personal" else "portal"

val Homework.attachmentKind: String
    get() = if (isPersonal) "homework" else "portal_homework"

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
    fun observeAllHomework(owner: UserOwner): Flow<List<Homework>> =
        combine(
            database.homeworkDao().observeHomeworks(owner.studentId),
            userDatabase.userHomeworkDao().observePersonalHomeworks(owner.portalId, owner.studentId),
            userDatabase.userHomeworkDao().observeChecks(owner.portalId, owner.studentId),
        ) { portalList, personalList, checks ->
            val checkMap = checks.associate { (it.homeworkKind to it.homeworkId) to it.isCompleted }
            val mappedPortal = portalList.map { it.toDomain(checkMap["portal" to it.id] == true) }
            val mappedPersonal = personalList.map { it.toDomain(checkMap["personal" to it.id] == true) }
            (mappedPortal + mappedPersonal)
                .sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
        }.flowOn(Dispatchers.Default)

    suspend fun getHomeworksForDate(owner: UserOwner, date: LocalDate): List<Homework> {
        val day = date.toEpochDay()
        val portal = database.homeworkDao().getHomeworksSnapshot(owner.studentId, day, day)
        val personal = userDatabase.userHomeworkDao().getPersonalHomeworksForDate(owner.portalId, owner.studentId, day)
        val checks = userDatabase.userHomeworkDao().getAllChecks(owner.portalId, owner.studentId)
            .associate { (it.homeworkKind to it.homeworkId) to it.isCompleted }
        val combined = portal.map { it.toDomain(checks["portal" to it.id] == true) } +
            personal.map { it.toDomain(checks["personal" to it.id] == true) }
        return combined.filter { it.isMeaningful }.sortedBy { it.subjectName }
    }

    suspend fun toggleCompleted(owner: UserOwner, homeworkId: String, isCompleted: Boolean, homeworkKind: String) {
        userDatabase.userHomeworkDao().upsertCheck(
            HomeworkCheckEntity(
                portalId = owner.portalId,
                studentId = owner.studentId,
                homeworkKind = homeworkKind,
                homeworkId = homeworkId,
                isCompleted = isCompleted,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun addPersonal(
        owner: UserOwner,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String? = null,
        isInProgress: Boolean = false,
        isHighPriority: Boolean = false,
        seriesId: String? = null,
    ) = userDatabase.withTransaction {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "personal-${UUID.randomUUID()}"
        val dao = userDatabase.userHomeworkDao()
        val previous = dao.getPersonalHomework(owner.portalId, owner.studentId, id)
        val now = System.currentTimeMillis()
        dao.upsertPersonalHomework(
            PersonalHomeworkEntity(
                id = id,
                portalId = owner.portalId,
                studentId = owner.studentId,
                subjectId = subjectId,
                subjectName = subjectName,
                dateEpochDay = date.toEpochDay(),
                text = text.trim(),
                createdAtEpochMillis = previous?.createdAtEpochMillis ?: now,
                updatedAtEpochMillis = now,
                isInProgress = isInProgress,
                isHighPriority = isHighPriority,
                seriesId = seriesId,
            ),
        )
    }

    suspend fun updatePersonalStatus(
        owner: UserOwner,
        homework: Homework,
        isInProgress: Boolean,
        isHighPriority: Boolean,
    ) {
        userDatabase.userHomeworkDao().updatePersonalStatus(
            owner.portalId, owner.studentId, homework.id, isInProgress, isHighPriority, System.currentTimeMillis(),
        )
    }

    suspend fun movePersonalToDate(owner: UserOwner, homeworkId: String, newDate: LocalDate) {
        userDatabase.userHomeworkDao().movePersonalHomeworkDate(
            owner.portalId, owner.studentId, homeworkId, newDate.toEpochDay(), System.currentTimeMillis(),
        )
    }

    suspend fun deletePersonal(owner: UserOwner, homeworkId: String): DeletedHomework? = userDatabase.withTransaction {
        val dao = userDatabase.userHomeworkDao()
        val task = dao.getPersonalHomework(owner.portalId, owner.studentId, homeworkId) ?: return@withTransaction null
        val attachments = attachmentsRepository.getForOwner(owner, "homework", homeworkId)
        val check = dao.getCheck(owner.portalId, owner.studentId, "personal", homeworkId)
        dao.deleteCheck(owner.portalId, owner.studentId, "personal", homeworkId)
        dao.deletePersonalHomework(owner.portalId, owner.studentId, homeworkId)
        attachmentsRepository.deleteForOwner(owner, "homework", homeworkId)
        DeletedHomework(task, attachments, check)
    }

    suspend fun restorePersonal(snapshot: DeletedHomework) = userDatabase.withTransaction {
        userDatabase.userHomeworkDao().insertPersonalHomework(snapshot.task)
        snapshot.check?.let { userDatabase.userHomeworkDao().upsertCheck(it) }
        snapshot.attachments.forEach { attachmentsRepository.restore(it) }
    }

    suspend fun deletePersonalSeries(owner: UserOwner, seriesId: String): DeletedSeries = userDatabase.withTransaction {
        val dao = userDatabase.userHomeworkDao()
        val items = dao.getPersonalHomeworksBySeries(owner.portalId, owner.studentId, seriesId)
        val paths = items.flatMap { item ->
            val attachments = attachmentsRepository.getForOwner(owner, "homework", item.id)
            dao.deleteCheck(owner.portalId, owner.studentId, "personal", item.id)
            attachmentsRepository.deleteForOwner(owner, "homework", item.id)
            attachments.map { it.localPath }
        }
        dao.deletePersonalHomeworkSeries(owner.portalId, owner.studentId, seriesId)
        val referenced = userDatabase.personalAttachmentDao().getReferencedPaths().toSet()
        DeletedSeries(items.size, paths.distinct().filterNot { it in referenced })
    }
}
