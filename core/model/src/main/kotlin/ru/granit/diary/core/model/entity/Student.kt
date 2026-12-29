package ru.granit.diary.core.model.entity

/**
 * Профиль ученика, полученный из портала СПб (dnevnik2.petersburgedu.ru).
 */
data class Student(
    val id: String,
    val fullName: String,
    val shortName: String,
    val className: String,
    val schoolName: String,
    val educationId: String = id,
    val groupId: String = "",
)
