package ru.granit.diary.provider.spb.mapper

import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.provider.spb.SpbExtraKeys
import ru.granit.diary.provider.spb.api.SpbEndpoints
import ru.granit.diary.provider.spb.session.SpbSessionConfig

/**
 * Толерантный парсер реальных ответов JSON API дневника СПб (dnevnik2.petersburgedu.ru).
 * Корректно обрабатывает различия в именах полей, вложенные объекты и отсутствие numeric id,
 * генерируя стабильные детерминированные ID для исключения коллизий в Room.
 */
internal object SpbMappers {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")
    private val DMY_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE)
    private val DMY_SHORT_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yy", RU_LOCALE)
    private val ISO_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME_HM = DateTimeFormatter.ofPattern("HH:mm", RU_LOCALE)
    private val TIME_HMS = DateTimeFormatter.ofPattern("HH:mm:ss", RU_LOCALE)
    private val FINAL_KEYWORDS = listOf("итогов", "четверт", "полугод", "годов", "триместр", "экзамен", "за год")

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun parseStudentsJson(raw: String): List<Student> {
        val items = extractItems(raw)
        val result = mutableListOf<Student>()
        val seenIds = mutableSetOf<String>()

        for (child in items) {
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
            if (educations != null && educations.isNotEmpty()) {
                for (eduEl in educations) {
                    val edu = eduEl as? JsonObject ?: continue
                    val eduId = edu.pickStr("education_id", "id")
                    if (eduId.isBlank() || !seenIds.add(eduId)) continue
                    val groupId = edu.pickStr("group_id")
                    val groupName = edu.pickStr("group_name", "class_name", "classname")
                    val instName = edu.pickStr("institution_name", "school_name", "short_name")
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
        return result
    }

    fun parseSubjectsMapJson(raw: String): Map<String, String> {
        val items = extractItems(raw)
        val map = mutableMapOf<String, String>()
        for (item in items) {
            val identityId = (item["identity"] as? JsonObject)?.pickStr("id").orEmpty()
            val id = item.pickStr("id", "subject_id").ifBlank { identityId }
            val name = item.pickStr("name", "subject_name", "title")
            if (id.isNotBlank() && name.isNotBlank()) {
                map[id] = name
            }
        }
        return map
    }

    fun extractTotalPages(raw: String): Int {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return 1
        val dataNode = (root as? JsonObject)?.get("data") as? JsonObject ?: return 1
        return dataNode.pickStr("total_pages", "last").toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    fun parsePeriodsJson(raw: String): List<Period> {
        val items = extractItems(raw)
        val today = LocalDate.now()
        val rawParsed = mutableListOf<Period>()

        for (item in items) {
            val name = item.pickStr("name", "title", "period_name")
            val lower = name.lowercase(RU_LOCALE)
            val isVacation = "каникул" in lower || "праздн" in lower || "выходн" in lower
            val start = parseDate(item.pickStr("date_from", "date_start", "start_date", "datetime_from")) ?: continue
            val end = parseDate(item.pickStr("date_to", "date_end", "end_date", "datetime_to")) ?: continue
            if (name.isBlank() || start.isAfter(end)) continue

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

        // Расширяем конец полугодия/четверти на разрыв перед следующим периодом ТОГО ЖЕ типа,
        // чтобы четверти и полугодия не конфликтовали друг с другом. Каникулы не участвуют.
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
        val items = extractItems(raw)
        return items.mapIndexedNotNull { idx, item ->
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
        }.sortedBy { it.fullName }
    }

    fun parseTeachersBySubjectJson(raw: String): Map<String, String> {
        val items = extractItems(raw)
        val map = mutableMapOf<String, String>()
        for (item in items) {
            val fio = listOf(
                item.pickStr("surname", "last_name"),
                item.pickStr("firstname", "first_name"),
                item.pickStr("middlename", "middle_name"),
            ).filter { it.isNotBlank() }.joinToString(" ")
            if (fio.isBlank()) continue
            val subjectsArr = item["subjects"] as? JsonArray ?: continue
            for (el in subjectsArr) {
                val subj = el as? JsonObject ?: continue
                val subjId = subj.pickStr("id", "subject_id")
                if (subjId.isNotBlank()) {
                    map.putIfAbsent(subjId, fio)
                }
            }
        }
        return map
    }

    fun parseScheduleJson(
        raw: String,
        studentId: String = "",
        subjectNames: Map<String, String> = emptyMap(),
        teachersBySubject: Map<String, String> = emptyMap(),
    ): List<Lesson> {
        val items = extractItems(raw)
        val result = mutableListOf<Lesson>()

        items.forEachIndexed { idx, row ->
            val isCancelled = row.pickBool("is_cancelled", "cancelled", "is_canceled", "canceled") == true
            // Фильтруем чужие подгруппы по education_ids, если поле присутствует в ответе
            val eduIds = row["education_ids"] as? JsonArray
            if (studentId.isNotBlank() && eduIds != null && eduIds.isNotEmpty()) {
                val containsStudent = eduIds.any { unwrapScalar(it) == studentId }
                if (!containsStudent) return@forEachIndexed
            }

            val dateRaw = row.pickStr("date", "datetime_from", "datetime", "lesson_date", "date_from")
            val date = parseDate(dateRaw) ?: return@forEachIndexed
            val rawSubjectId = row.pickStr("subject_id")
            val subjectName = row.pickStr("subject_name", "subject", "name")
                .ifBlank { subjectNames[rawSubjectId].orEmpty() }
                .ifBlank { "Предмет" }
            val subjectId = rawSubjectId.ifBlank { stableId("subj", subjectName) }
            val numberRaw = row.pickStr("number", "lesson_number", "order", "position")
            val number = numberRaw.toIntOrNull()?.takeIf { it > 0 } ?: (idx + 1)

            val startTime = parseTime(row.pickStr("datetime_from", "time_from", "start_time", "time_start"))
                ?: defaultStartTime(number)
            val endTime = parseTime(row.pickStr("datetime_to", "time_to", "end_time", "time_end"))
                ?: startTime.plusMinutes(45)

            val room = row.pickStr("room_name", "office", "cabinet", "room", "place_name", "office_name", "classroom").takeIf { it.isNotBlank() }
            val teacher = row.pickStr("teacher_name", "teacher", "teachers_name", "employee_name", "teacher_fio")
                .ifBlank { teachersBySubject[subjectId].orEmpty() }
                .takeIf { it.isNotBlank() }
            val topic = row.pickStr("content_name", "content_description", "topic", "lesson_topic", "theme", "content")
                .takeIf { it.isNotBlank() }

            val identityId = (row["identity"] as? JsonObject)?.pickStr("id").orEmpty()
            val rawId = row.pickStr("id", "lesson_id", "action_id").ifBlank { identityId }
            val lessonId = if (rawId.isNotBlank() && rawId != "0") {
                rawId
            } else {
                stableId("lsn", "$studentId|$date|$number|$subjectId|$startTime")
            }

            val homework = extractHomeworkForLesson(row, studentId, lessonId, date, subjectId, subjectName)

            val estimatesArr = row["estimates"] as? JsonArray
            val grades = estimatesArr?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                parseGradeObject(
                    row = obj,
                    studentId = studentId,
                    fallbackSubjectId = subjectId,
                    fallbackSubjectName = subjectName,
                    fallbackLessonId = lessonId,
                    fallbackDate = date,
                    fallbackPeriodId = null,
                    index = 0,
                )
            }.orEmpty()

            result += Lesson(
                id = lessonId,
                date = date,
                number = number,
                startTime = startTime,
                endTime = endTime,
                subjectId = subjectId,
                subjectName = subjectName,
                teacherName = teacher,
                room = room,
                topic = topic,
                grades = grades,
                homework = homework,
                isCancelled = isCancelled,
            )
        }
        return result.sortedWith(compareBy<Lesson> { it.date }.thenBy { it.number }.thenBy { it.startTime })
    }

    /**
     * Объединяет фактические уроки (lesson/list-by-dates + lesson/list-by-education,
     * уже отфильтрованные по education_ids) и шаблон расписания (schedule/list-by-education).
     * Без эвристик D-7: добавляем слот из шаблона только если его номер отсутствует в фактических уроках
     * и этот же предмет не стоит уже на этом дне в фактических уроках под другим номером.
     */
    fun mergeScheduleAndLessons(
        schedule: List<Lesson>,
        lessons: List<Lesson>,
    ): List<Lesson> {
        val scheduleByDate = schedule.groupBy { it.date }
        val lessonsByDate = lessons.groupBy { it.date }
        val allDates = (scheduleByDate.keys + lessonsByDate.keys).sorted()
        val result = mutableListOf<Lesson>()

        for (date in allDates) {
            val actual = lessonsByDate[date].orEmpty()
            val template = scheduleByDate[date].orEmpty()

            // Дедупликация фактических уроков по (number, subjectName)
            val dedupedActual = linkedMapOf<Pair<Int, String>, Lesson>()
            for (slot in actual) {
                val key = slot.number to slot.subjectName.lowercase(RU_LOCALE)
                val existing = dedupedActual[key]
                if (existing == null) {
                    val enrich = template.firstOrNull {
                        it.number == slot.number && it.subjectName.equals(slot.subjectName, ignoreCase = true)
                    } ?: template.firstOrNull { it.subjectName.equals(slot.subjectName, ignoreCase = true) }
                    dedupedActual[key] = slot.copy(
                        room = slot.room ?: enrich?.room,
                        teacherName = slot.teacherName ?: enrich?.teacherName,
                    )
                } else {
                    dedupedActual[key] = existing.copy(
                        room = existing.room ?: slot.room,
                        teacherName = existing.teacherName ?: slot.teacherName,
                        topic = existing.topic ?: slot.topic,
                        homework = existing.homework ?: slot.homework,
                        grades = (existing.grades + slot.grades).distinctBy { it.id },
                    )
                }
            }

            val dayList = dedupedActual.values.toMutableList()
            val occupiedNumbers = dayList.map { it.number }.toMutableSet()
            val actualSubjects = dayList.map { it.subjectName.lowercase(RU_LOCALE) }.toSet()

            // Добавляем из шаблона только незанятые слоты (и без дублирования сдвинутых предметов)
            val dedupedTemplate = linkedMapOf<Pair<Int, String>, Lesson>()
            for (slot in template) {
                val key = slot.number to slot.subjectName.lowercase(RU_LOCALE)
                dedupedTemplate.putIfAbsent(key, slot)
            }
            for (slot in dedupedTemplate.values) {
                val subjKey = slot.subjectName.lowercase(RU_LOCALE)
                if (slot.number !in occupiedNumbers && subjKey !in actualSubjects) {
                    dayList += slot
                }
            }

            result += dayList.sortedWith(
                compareBy<Lesson> { it.number }.thenBy { it.startTime }.thenBy { it.subjectName },
            )
        }
        return result
    }

    fun parseGradesJson(
        raw: String,
        fallbackPeriodId: String? = null,
        studentId: String = "",
    ): List<Grade> {
        val items = extractItems(raw)
        return items.mapIndexedNotNull { idx, row ->
            parseGradeObject(
                row = row,
                studentId = studentId,
                fallbackSubjectId = "",
                fallbackSubjectName = "",
                fallbackLessonId = null,
                fallbackDate = null,
                fallbackPeriodId = fallbackPeriodId,
                index = idx,
            )
        }
    }

    fun parseFinalGradesJson(raw: String, fallbackPeriodId: String): List<FinalGrade> {
        val items = extractItems(raw)
        val result = mutableListOf<FinalGrade>()
        for (row in items) {
            val code = row.pickStr("estimate_type_code", "type_code")
            val workType = row.pickStr("estimate_type_name", "type_name", "work_type", "type")
            val isFinal = code in SpbEndpoints.FINAL_ESTIMATE_TYPE_CODES ||
                (workType.isNotBlank() && FINAL_KEYWORDS.any { it in workType.lowercase(RU_LOCALE) })
            val hasExplicitFinal = row.containsKey("period_id") && !row.containsKey("estimate_type_name")
            if (!isFinal && !hasExplicitFinal) continue

            val rawValue = row.pickStr("estimate_value_name", "value_name", "value", "mark")
            if (rawValue.isBlank()) continue
            val subjectName = row.pickStr("subject_name", "subject").ifBlank { "Предмет" }
            val subjectId = row.pickStr("subject_id").ifBlank { stableId("subj", subjectName) }
            val numeric = parseNumericGrade(rawValue)
            val pId = row.pickStr("period_id").ifBlank { fallbackPeriodId }
            result += FinalGrade(
                subjectId = subjectId,
                subjectName = subjectName,
                periodId = pId,
                value = numeric,
                rawValue = normalizeRawMark(rawValue, numeric),
            )
        }
        return result
    }

    /**
     * Извлекает домашние задания из ответа /api/journal/lesson/list-by-education
     * (поддерживает и массив tasks[], и плоские поля task/homework/task_name).
     */
    fun parseHomeworkJson(raw: String, studentId: String = ""): List<Homework> {
        val items = extractItems(raw)
        val result = mutableListOf<Homework>()
        val seen = mutableSetOf<String>()

        items.forEachIndexed { idx, row ->
            val date = parseDate(row.pickStr("date_to", "date", "datetime_from", "lesson_date", "date_from"))
                ?: return@forEachIndexed
            val subjectName = row.pickStr("subject_name", "subject", "name").ifBlank { "Предмет" }
            val subjectId = row.pickStr("subject_id").ifBlank { stableId("subj", subjectName) }
            val rawLessonId = row.pickStr("lesson_id", "id")
            val lessonId = rawLessonId.takeIf { it.isNotBlank() && it != "0" }

            val tasksArr = row["tasks"] as? JsonArray
            if (tasksArr != null && tasksArr.isNotEmpty()) {
                for (taskEl in tasksArr) {
                    val taskObj = taskEl as? JsonObject ?: continue
                    val hw = buildHomeworkFromTaskObject(taskObj, studentId, lessonId, date, subjectId, subjectName)
                    if (hw != null && seen.add(hw.id)) {
                        result += hw
                    }
                }
            } else {
                val hw = buildHomeworkFromTaskObject(row, studentId, lessonId, date, subjectId, subjectName)
                if (hw != null && seen.add(hw.id)) {
                    result += hw
                }
            }
        }
        return result.sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
    }

    private fun extractHomeworkForLesson(
        row: JsonObject,
        studentId: String,
        lessonId: String,
        date: LocalDate,
        subjectId: String,
        subjectName: String,
    ): Homework? {
        val tasksArr = row["tasks"] as? JsonArray
        if (tasksArr != null && tasksArr.isNotEmpty()) {
            val parts = mutableListOf<String>()
            val allFiles = mutableListOf<Attachment>()
            var firstTaskId = ""
            for (el in tasksArr) {
                val taskObj = el as? JsonObject ?: continue
                if (firstTaskId.isBlank()) {
                    firstTaskId = taskObj.pickStr("id").takeIf { it != "0" }.orEmpty()
                }
                val text = pickHomeworkText(taskObj)
                if (text.isNotBlank()) parts += text
                allFiles += extractAttachments(taskObj)
            }
            if (parts.isEmpty() && allFiles.isEmpty()) return null
            val combinedText = parts.joinToString("\n").ifBlank { "Файлы к заданию" }
            val id = if (firstTaskId.isNotBlank()) firstTaskId else stableId("hw", "$studentId|$date|$subjectId|$combinedText")
            return Homework(
                id = id,
                subjectId = subjectId,
                subjectName = subjectName,
                lessonId = lessonId,
                date = date,
                text = combinedText,
                attachments = allFiles,
                isCompleted = false,
                isPersonal = false,
            )
        }
        return buildHomeworkFromTaskObject(row, studentId, lessonId, date, subjectId, subjectName)
    }

    private fun buildHomeworkFromTaskObject(
        obj: JsonObject,
        studentId: String,
        lessonId: String?,
        date: LocalDate,
        subjectId: String,
        subjectName: String,
    ): Homework? {
        val text = pickHomeworkText(obj)
        val attachments = extractAttachments(obj)
        if (text.isBlank() && attachments.isEmpty()) return null

        val rawId = obj.pickStr("id")
        val finalText = text.ifBlank { "Файлы к заданию" }
        val hwId = if (rawId.isNotBlank() && rawId != "0" && rawId != lessonId) {
            rawId
        } else {
            stableId("hw", "$studentId|$date|$subjectId|$finalText")
        }
        return Homework(
            id = hwId,
            subjectId = subjectId,
            subjectName = subjectName,
            lessonId = lessonId,
            date = date,
            text = finalText,
            attachments = attachments,
            isCompleted = false,
            isPersonal = false,
        )
    }

    private fun pickHomeworkText(obj: JsonObject): String {
        val candidates = listOf(
            "task_description",
            "description",
            "text",
            "task_text",
            "comment",
            "homework",
            "hometask",
            "lesson_task",
            "task",
            "task_name",
        ).map { obj.pickStr(it) }.filter { it.isNotBlank() }
        // Предпочитаем содержательный текст, а не общую заглушку «Домашнее задание»
        return candidates.firstOrNull { !it.equals("домашнее задание", ignoreCase = true) }
            ?: candidates.firstOrNull().orEmpty()
    }

    private fun extractAttachments(obj: JsonObject): List<Attachment> {
        val filesArr = obj["files"] as? JsonArray ?: obj["attachments"] as? JsonArray ?: return emptyList()
        return filesArr.mapIndexedNotNull { idx, el ->
            val fileObj = el as? JsonObject ?: return@mapIndexedNotNull null
            val name = fileObj.pickStr("file_name", "name", "title", "original_name")
            val uuid = fileObj.pickStr("uuid", "file_uuid", "p_uuid")
            val rawUrl = fileObj.pickStr("url", "link", "download_url")
            val url = when {
                rawUrl.startsWith("http") -> rawUrl
                rawUrl.isNotBlank() -> "${SpbSessionConfig.BASE_URL}${if (rawUrl.startsWith("/")) "" else "/"}$rawUrl"
                uuid.isNotBlank() -> "${SpbSessionConfig.BASE_URL}${SpbEndpoints.FILEKIT_DOWNLOAD}?p_uuid=$uuid"
                else -> return@mapIndexedNotNull null
            }
            val fileId = fileObj.pickStr("id", "uuid").ifBlank { stableId("att", "$url|$idx") }
            val size = fileObj.pickStr("size", "size_bytes").toLongOrNull()
            Attachment(
                id = fileId,
                title = name.ifBlank { "Файл ${idx + 1}" },
                url = url,
                sizeBytes = size,
            )
        }
    }

    private fun parseGradeObject(
        row: JsonObject,
        studentId: String,
        fallbackSubjectId: String,
        fallbackSubjectName: String,
        fallbackLessonId: String?,
        fallbackDate: LocalDate?,
        fallbackPeriodId: String?,
        index: Int,
    ): Grade? {
        val code = row.pickStr("estimate_type_code", "type_code", "estimate_value_code", "estimate_code", "code")
        val rawValueInput = row.pickStr("estimate_value_name", "value_name", "value", "mark", "estimate_value")
        val date = parseDate(row.pickStr("date", "date_estimate", "lesson_date")) ?: fallbackDate ?: return null
        val subjectName = row.pickStr("subject_name", "subject").ifBlank { fallbackSubjectName }.ifBlank { "Предмет" }
        val subjectId = row.pickStr("subject_id").ifBlank { fallbackSubjectId }.ifBlank { stableId("subj", subjectName) }
        val workType = row.pickStr(
            "estimate_type_name",
            "control_work_type_name",
            "type_name",
            "work_type",
            "work_type_name",
            "type",
        ).takeIf { it.isNotBlank() }
        val comment = row.pickStr("estimate_comment", "comment", "note", "teacher_comment", "remark").takeIf { it.isNotBlank() }
        val rawLessonId = row.pickStr("lesson_id").takeIf { it.isNotBlank() && it != "0" } ?: fallbackLessonId
        val weight = row.pickStr("weight", "estimate_weight", "rate", "coefficient")
            .replace(',', '.')
            .toDoubleOrNull()
            ?.takeIf { it > 0.0 }
            ?: 1.0
        val periodId = row.pickStr("period_id").takeIf { it.isNotBlank() && it != "0" } ?: fallbackPeriodId

        // Итоговые оценки (коды 3002..3013, 5544 или по названию типа) сохраняем только в final_grades
        val isFinalCode = code in SpbEndpoints.FINAL_ESTIMATE_TYPE_CODES
        if (isFinalCode || (workType != null && FINAL_KEYWORDS.any { it in workType.lowercase(RU_LOCALE) })) {
            return null
        }

        val (numeric, rawDisplay, isAttendance) = when (code) {
            SpbEndpoints.ABSENCE_CODE -> Triple(null, "н", true)
            SpbEndpoints.LATE_CODE -> Triple(null, "о", true)
            else -> {
                val lowerRaw = rawValueInput.trim().lowercase(RU_LOCALE)
                val lowerType = workType?.lowercase(RU_LOCALE).orEmpty()
                val lowerComment = comment?.lowercase(RU_LOCALE).orEmpty()
                when {
                    lowerRaw.startsWith("замечан") || lowerRaw == "!" || lowerType.startsWith("замечан") ->
                        Triple(null, "!", true)
                    lowerRaw in setOf("б", "болезнь", "бол") || lowerRaw.startsWith("по болезн") || "болезн" in lowerComment && lowerRaw == "н" ->
                        Triple(null, "б", true)
                    lowerRaw in setOf("уп", "у/п", "ув", "уваж") || "уважительн" in lowerRaw || ("уважительн" in lowerComment && lowerRaw == "н") ->
                        Triple(null, "уп", true)
                    lowerRaw in setOf("о", "оп", "опозд", "опоздание") ->
                        Triple(null, "о", true)
                    lowerRaw in setOf("н", "н/б", "нб", "неявка", "отсутств") ->
                        Triple(null, "н", true)
                    rawValueInput.isBlank() -> return null
                    else -> {
                        val num = parseNumericGrade(rawValueInput)
                        Triple(num, normalizeRawMark(rawValueInput, num), num == null)
                    }
                }
            }
        }

        val rawId = row.pickStr("id", "estimate_id")
        val gradeId = if (rawId.isNotBlank() && rawId != "0") {
            rawId
        } else {
            stableId("grd", "$studentId|$date|$subjectId|$rawDisplay|$workType|$index")
        }

        return Grade(
            id = gradeId,
            subjectId = subjectId,
            subjectName = subjectName,
            lessonId = rawLessonId,
            date = date,
            value = numeric,
            rawValue = rawDisplay,
            weight = weight,
            workType = workType,
            comment = comment,
            periodId = periodId,
            isAttendanceMark = isAttendance,
        )
    }

    private fun extractItems(raw: String): List<JsonObject> {
        val root = json.parseToJsonElement(raw)
        val dataNode = (root as? JsonObject)?.get("data") ?: root
        val arrayNode: JsonArray? = when (dataNode) {
            is JsonArray -> dataNode
            is JsonObject -> (dataNode["items"] as? JsonArray) ?: (dataNode["list"] as? JsonArray)
            else -> null
        }
        return arrayNode?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    private fun JsonObject.pickStr(vararg keys: String): String {
        for (key in keys) {
            val value = unwrapScalar(this[key])
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun JsonObject.pickBool(vararg keys: String): Boolean? {
        for (key in keys) {
            val el = this[key] ?: continue
            if (el is JsonPrimitive) {
                el.booleanOrNull?.let { return it }
                if (el.content == "1" || el.content.equals("true", true)) return true
                if (el.content == "0" || el.content.equals("false", true)) return false
            }
        }
        return null
    }

    private fun unwrapScalar(el: JsonElement?): String = when (el) {
        null, JsonNull -> ""
        is JsonPrimitive -> el.content.trim()
        is JsonObject -> {
            val candidate = el["name"] ?: el["title"] ?: el["value"] ?: el["id"]
            if (candidate is JsonPrimitive) candidate.content.trim() else ""
        }
        else -> ""
    }

    private fun stableId(prefix: String, seed: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(seed.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "$prefix-$hex"
    }

    internal fun parseDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().substringBefore(" ").substringBefore("T")
        return runCatching { LocalDate.parse(cleaned, DMY_FORMAT) }.getOrNull()
            ?: runCatching { LocalDate.parse(cleaned, ISO_FORMAT) }.getOrNull()
            ?: runCatching { LocalDate.parse(cleaned, DMY_SHORT_FORMAT) }.getOrNull()
    }

    internal fun parseTime(raw: String?): LocalTime? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace("T", " ")
        val timePart = if (" " in cleaned) cleaned.substringAfterLast(" ") else cleaned
        val parts = timePart.split(":")
        if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                return LocalTime.of(h, m)
            }
        }
        return runCatching { LocalTime.parse(timePart.take(5), TIME_HM) }.getOrNull()
            ?: runCatching { LocalTime.parse(timePart.take(8), TIME_HMS) }.getOrNull()
    }

    private fun parseNumericGrade(raw: String): Int? =
        raw.trim().toIntOrNull()?.takeIf { it in 2..5 }

    private fun normalizeRawMark(raw: String, numeric: Int?): String =
        numeric?.toString() ?: raw.trim().lowercase(RU_LOCALE)

    private fun inferWeight(workType: String?): Double {
        val lower = workType?.lowercase(RU_LOCALE).orEmpty()
        return when {
            "контрольн" in lower || "итогов" in lower || "экзамен" in lower -> 2.0
            "лабораторн" in lower || "самостоятельн" in lower || "проверочн" in lower || "диктант" in lower -> 1.5
            else -> 1.0
        }
    }

    private fun defaultStartTime(lessonNumber: Int): LocalTime = when (lessonNumber) {
        1 -> LocalTime.of(9, 0)
        2 -> LocalTime.of(9, 55)
        3 -> LocalTime.of(10, 55)
        4 -> LocalTime.of(11, 55)
        5 -> LocalTime.of(13, 0)
        6 -> LocalTime.of(13, 55)
        7 -> LocalTime.of(14, 50)
        else -> LocalTime.of(15, 45)
    }
}
