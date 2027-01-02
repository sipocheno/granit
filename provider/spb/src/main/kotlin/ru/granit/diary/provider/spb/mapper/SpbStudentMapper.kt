package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ru.granit.diary.core.model.contract.ParseDiagnostics
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.provider.spb.SpbExtraKeys

internal object SpbStudentMapper {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")

    fun parseStudentsJson(raw: String): List<Student> {
        val items = SpbJsonHelpers.extractItems(raw)
        val result = mutableListOf<Student>()
        val seenIds = mutableSetOf<String>()

        for (child in items) {
            with(SpbJsonHelpers) {
                val surname = child.pickStr("surname", "last_name", "lastname")
                val firstname = child.pickStr("firstname", "first_name", "name")
                val middlename = child.pickStr("middlename", "middle_name")
                val fullName = listOf(surname, firstname, middlename)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { "Ученик" }
                val shortName = listOf(firstname, surname)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { fullName }

                val educations = child["educations"] as? JsonArray
                val personKey = fullName.trim().lowercase(RU_LOCALE).replace(Regex("\\s+"), " ")
                if (educations != null && educations.isNotEmpty()) {
                    val hasMultipleYears = educations.size > 1
                    for (eduEl in educations) {
                        val edu = eduEl as? JsonObject ?: continue
                        val eduId = edu.pickStr("education_id", "id")
                        if (eduId.isBlank() || !seenIds.add(eduId)) continue
                        val groupId = edu.pickStr("group_id")
                        val groupName = edu.pickStr("group_name", "class_name", "classname")
                        val instName = edu.pickStr("institution_name", "school_name", "short_name")
                        val isArchivedEdu = edu.pickBool("is_archived", "archived") == true
                        result += Student(
                            id = eduId,
                            fullName = fullName,
                            shortName = shortName,
                            className = groupName,
                            schoolName = instName,
                            providerId = PortalIds.SPB,
                            extras = buildMap {
                                put(SpbExtraKeys.EDUCATION_ID, eduId)
                                if (groupId.isNotBlank()) put(SpbExtraKeys.GROUP_ID, groupId)
                                if (hasMultipleYears) put("person_key", personKey)
                                if (isArchivedEdu) put("is_archived", "true")
                            },
                        )
                    }
                } else {
                    val eduId = child.pickStr("education_id", "id")
                    val groupId = child.pickStr("group_id")
                    if (eduId.isNotBlank() && seenIds.add(eduId)) {
                        result += Student(
                            id = eduId,
                            fullName = fullName,
                            shortName = shortName,
                            className = child.pickStr("group_name", "class_name"),
                            schoolName = child.pickStr("institution_name", "school_name"),
                            providerId = PortalIds.SPB,
                            extras = buildMap {
                                put(SpbExtraKeys.EDUCATION_ID, eduId)
                                if (groupId.isNotBlank()) put(SpbExtraKeys.GROUP_ID, groupId)
                            },
                        )
                    }
                }
            }
        }
        return result
    }

    fun parseSubjectsMapJson(raw: String): Map<String, String> {
        val items = SpbJsonHelpers.extractItems(raw)
        val map = mutableMapOf<String, String>()
        for (item in items) {
            with(SpbJsonHelpers) {
                val identityId = (item["identity"] as? JsonObject)?.pickStr("id").orEmpty()
                val id = item.pickStr("id", "subject_id").ifBlank { identityId }
                val name = item.pickStr("name", "subject_name", "title")
                if (id.isNotBlank() && name.isNotBlank()) {
                    map[id] = name
                }
            }
        }
        return map
    }

    fun extractTotalPages(raw: String): Int {
        val root = runCatching { SpbMappers.json.parseToJsonElement(raw) }
            .onFailure { ParseDiagnostics.report("SpbMappers", "totalPages.json", it) }
            .getOrNull() ?: return 1
        val dataNode = (root as? JsonObject)?.get("data") as? JsonObject ?: return 1
        return with(SpbJsonHelpers) {
            if ("total_pages" !in dataNode && "last" !in dataNode) return 1
            requireNotNull(dataNode.pickStr("total_pages", "last").toIntOrNull()?.takeIf { it >= 0 }) {
                "Некорректное число страниц"
            }.coerceAtLeast(1)
        }
    }

    fun parsePeriodsJson(raw: String): List<Period> {
        val items = SpbJsonHelpers.extractItems(raw)
        val today = LocalDate.now(ru.granit.diary.provider.spb.session.SpbSessionConfig.MOSCOW_ZONE)
        val rawParsed = mutableListOf<Period>()

        for (item in items) {
            with(SpbJsonHelpers) {
                val name = item.pickStr("name", "title", "period_name")
                val lower = name.lowercase(RU_LOCALE)
                val isVacation = "каникул" in lower || "праздн" in lower || "выходн" in lower
                val start = SpbDateParser.parseDate(item.pickStr("date_from", "date_start", "start_date", "datetime_from")) ?: return@with
                val end = SpbDateParser.parseDate(item.pickStr("date_to", "date_end", "end_date", "datetime_to")) ?: return@with
                if (name.isBlank() || start.isAfter(end)) return@with

                val durationDays = (end.toEpochDay() - start.toEpochDay()).toInt()
                val type = when {
                    isVacation -> PeriodType.VACATION
                    durationDays >= 200 || ("год" in lower && "полугод" !in lower) -> PeriodType.YEAR
                    "четверт" in lower || "триместр" in lower -> PeriodType.QUARTER
                    "полугод" in lower || "семестр" in lower -> PeriodType.SEMESTER
                    durationDays >= 100 -> PeriodType.SEMESTER
                    else -> PeriodType.QUARTER
                }
                val identityId = (item["identity"] as? JsonObject)?.pickStr("id").orEmpty()
                val rawId = item.pickStr("id", "period_id").ifBlank { identityId }
                val id = if (rawId.isNotBlank() && rawId != "0") {
                    rawId
                } else {
                    stableId("period", "$name|$start|$end")
                }
                val shortTitle = name
                    .replace("четверть", "четв.", ignoreCase = true)
                    .replace("полугодие", "полуг.", ignoreCase = true)
                    .trim()
                val explicitCurrent = !isVacation && item.pickBool("is_current") == true
                rawParsed += Period(
                    id = id,
                    title = shortTitle,
                    fullTitle = name.trim(),
                    type = type,
                    startDate = start,
                    endDate = end,
                    isCurrent = explicitCurrent,
                )
            }
        }

        val academicOnly = rawParsed.filter { it.type != PeriodType.VACATION }
        val expandedById = mutableMapOf<String, Period>()
        academicOnly
            .filter { it.type != PeriodType.YEAR }
            .groupBy { it.type }
            .values
            .forEach { group ->
                val sorted = group.sortedBy { it.startDate }
                sorted.forEachIndexed { idx, period ->
                    val nextStart = sorted.getOrNull(idx + 1)?.startDate
                    val extendedEnd = if (nextStart != null && nextStart.minusDays(1).isAfter(period.endDate)) {
                        nextStart.minusDays(1)
                    } else {
                        period.endDate
                    }
                    expandedById[period.id] = period.copy(endDate = extendedEnd)
                }
            }
        val parsed = rawParsed.map { expandedById[it.id] ?: it }

        if (parsed.any { it.type != PeriodType.VACATION } && parsed.none { it.isCurrent && it.type != PeriodType.VACATION }) {
            val subYear = parsed
                .filter { it.type != PeriodType.YEAR && it.type != PeriodType.VACATION }
                .ifEmpty { parsed.filter { it.type != PeriodType.VACATION } }
            val active = subYear
                .filter { !today.isBefore(it.startDate) && !today.isAfter(it.endDate) }
                .minByOrNull { it.endDate.toEpochDay() - it.startDate.toEpochDay() }
                ?: subYear.filter { it.endDate.isBefore(today) }.maxByOrNull { it.endDate }
                ?: subYear.minByOrNull { it.startDate }
            if (active != null) {
                return parsed
                    .map { it.copy(isCurrent = it.id == active.id) }
                    .sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id })
            }
        }
        return parsed.sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id })
    }

    fun parseTeachersListJson(raw: String): List<Teacher> {
        val items = SpbJsonHelpers.extractItems(raw)
        return items.mapIndexedNotNull { idx, item ->
            with(SpbJsonHelpers) {
                val fio = listOf(
                    item.pickStr("surname", "last_name"),
                    item.pickStr("firstname", "first_name"),
                    item.pickStr("middlename", "middle_name"),
                ).filter { it.isNotBlank() }.joinToString(" ")
                if (fio.isBlank()) return@mapIndexedNotNull null
                val identityId = (item["identity"] as? JsonObject)?.pickStr("id").orEmpty()
                val rawId = item.pickStr("id").ifBlank { identityId }
                val id = if (rawId.isNotBlank() && rawId != "0") rawId else stableId("tchr", "$fio|$idx")
                val position = item.pickStr("position_name", "position").takeIf { it.isNotBlank() }
                val subjectsArr = item["subjects"] as? JsonArray
                val subjects = subjectsArr?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    obj.pickStr("name", "subject_name").takeIf { it.isNotBlank() }
                }.orEmpty().distinct()
                Teacher(
                    id = id,
                    fullName = fio,
                    positionName = position,
                    subjects = subjects,
                )
            }
        }.sortedBy { it.fullName }
    }

    fun parseTeachersBySubjectJson(raw: String): Map<String, String> {
        val items = SpbJsonHelpers.extractItems(raw)
        val map = mutableMapOf<String, String>()
        for (item in items) {
            with(SpbJsonHelpers) {
                val fio = listOf(
                    item.pickStr("surname", "last_name"),
                    item.pickStr("firstname", "first_name"),
                    item.pickStr("middlename", "middle_name"),
                ).filter { it.isNotBlank() }.joinToString(" ")
                if (fio.isBlank()) return@with
                val subjectsArr = item["subjects"] as? JsonArray ?: return@with
                for (el in subjectsArr) {
                    val subj = el as? JsonObject ?: continue
                    val subjId = subj.pickStr("id", "subject_id")
                    if (subjId.isNotBlank()) {
                        map.putIfAbsent(subjId, fio)
                    }
                }
            }
        }
        return map
    }
}
