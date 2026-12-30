package ru.granit.diary.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity

/**
 * Работа с локальными пользовательскими вложениями (фото к ДЗ и заметкам) в `granit_user.db`.
 */
internal class AttachmentsRepository(
    private val userDatabase: UserDatabase,
) {
    fun observeForOwner(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeForOwner(ownerKind, ownerId)

    fun observeAll(): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeAll()

    suspend fun getForOwner(ownerKind: String, ownerId: String): List<PersonalAttachmentEntity> =
        userDatabase.personalAttachmentDao().getForOwner(ownerKind, ownerId)

    suspend fun pruneMissingFiles(): Int {
        val all = userDatabase.personalAttachmentDao().observeAll().firstOrNull().orEmpty()
        var removed = 0
        all.forEach { entity ->
            if (!File(entity.localPath).exists()) {
                userDatabase.personalAttachmentDao().delete(entity.id)
                removed++
            }
        }
        return removed
    }

    suspend fun add(
        ownerKind: String,
        ownerId: String,
        localPath: String,
        displayName: String,
    ) {
        userDatabase.personalAttachmentDao().upsert(
            PersonalAttachmentEntity(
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

    suspend fun delete(id: String) {
        userDatabase.personalAttachmentDao().delete(id)
    }

    suspend fun deleteForOwner(ownerKind: String, ownerId: String) {
        userDatabase.personalAttachmentDao().deleteForOwner(ownerKind, ownerId)
    }
}
