package ru.granit.diary.core.model.entity

import ru.granit.diary.core.model.contract.PortalIds

/**
 * Профиль ученика, полученный из подключённого портала электронного дневника.
 * Специфичные идентификаторы провайдера (например, `group_id` в СПб) хранятся в [extras].
 */
data class Student(
    val id: String,
    val fullName: String,
    val shortName: String,
    val className: String,
    val schoolName: String,
    val providerId: String = PortalIds.SPB,
    val extras: Map<String, String> = emptyMap(),
)
