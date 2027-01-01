package ru.granit.diary.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.UserOwner
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity

/**
 * Работа с локальными пользовательскими вложениями (фото к ДЗ и заметкам) в `granit_user.db`.
 */
internal class AttachmentsRepository(
    private val userDatabase: UserDatabase,
) {
    fun observeForOwner(owner: UserOwner, ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeForOwner(owner.portalId, owner.studentId, ownerKind, ownerId)

    fun observeAll(owner: UserOwner): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeAll(owner.portalId, owner.studentId)

    suspend fun getForOwner(owner: UserOwner, ownerKind: String, ownerId: String): List<PersonalAttachmentEntity> =
        userDatabase.personalAttachmentDao().getForOwner(owner.portalId, owner.studentId, ownerKind, ownerId)

    suspend fun pruneMissingFiles(owner: UserOwner): Int = withContext(Dispatchers.IO) {
        val all = userDatabase.personalAttachmentDao().getAll(owner.portalId, owner.studentId)
        var removed = 0
        all.forEach { entity ->
            if (!File(entity.localPath).exists()) {
                userDatabase.personalAttachmentDao().delete(owner.portalId, owner.studentId, entity.id)
                removed++
            }
        }
        removed
    }

    suspend fun add(
        owner: UserOwner,
        ownerKind: String,
        ownerId: String,
        localPath: String,
        displayName: String,
    ) {
        require(ownerKind in setOf("homework", "portal_homework", "lesson_note"))
        userDatabase.personalAttachmentDao().upsert(
            PersonalAttachmentEntity(
                portalId = owner.portalId,
                studentId = owner.studentId,
                id = "patt-${UUID.randomUUID()}",
                ownerKind = ownerKind,
                ownerId = ownerId,
                localPath = localPath,
                displayName = displayName,
                createdAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun restore(entity: PersonalAttachmentEntity) {
        userDatabase.personalAttachmentDao().upsert(entity)
    }

    suspend fun delete(owner: UserOwner, id: String) {
        userDatabase.personalAttachmentDao().delete(owner.portalId, owner.studentId, id)
    }

    suspend fun deleteForOwner(owner: UserOwner, ownerKind: String, ownerId: String) {
        userDatabase.personalAttachmentDao().deleteForOwner(owner.portalId, owner.studentId, ownerKind, ownerId)
    }
}
