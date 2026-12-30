package ru.granit.diary.provider.spb.mapper

import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ru.granit.diary.core.model.entity.Lesson

internal object SpbScheduleMapper {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")

    fun parseScheduleJson(
        raw: String,
        studentId: String = "",
        subjectNames: Map<String, String> = emptyMap(),
        teachersBySubject: Map<String, String> = emptyMap(),
    ): List<Lesson> {
        val items = SpbJsonHelpers.extractItems(raw)
        val result = mutableListOf<Lesson>()

        items.forEachIndexed { idx, row ->
            with(SpbJsonHelpers) {
                val isCancelled = row.pickBool("is_cancelled", "cancelled", "is_canceled", "canceled") == true
                val eduIds = row["education_ids"] as? JsonArray
                if (studentId.isNotBlank() && eduIds != null && eduIds.isNotEmpty()) {
                    val containsStudent = eduIds.any { unwrapScalar(it) == studentId }
                    if (!containsStudent) return@forEachIndexed
                }

                val dateRaw = row.pickStr("date", "datetime_from", "datetime", "lesson_date", "date_from")
                val date = SpbDateParser.parseDate(dateRaw) ?: return@forEachIndexed
                val rawSubjectId = row.pickStr("subject_id")
                val subjectName = row.pickStr("subject_name", "subject", "name")
                    .ifBlank { subjectNames[rawSubjectId].orEmpty() }
                    .ifBlank { "Предмет" }
                val subjectId = rawSubjectId.ifBlank { stableId("subj", subjectName) }
                val numberRaw = row.pickStr("number", "lesson_number", "order", "position")
                val number = numberRaw.toIntOrNull()?.takeIf { it > 0 } ?: (idx + 1)

                val startTime = SpbDateParser.parseTime(row.pickStr("datetime_from", "time_from", "start_time", "time_start"))
                    ?: SpbDateParser.defaultStartTime(number)
                val endTime = SpbDateParser.parseTime(row.pickStr("datetime_to", "time_to", "end_time", "time_end"))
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

                val homework = SpbHomeworkMapper.extractHomeworkForLesson(row, studentId, lessonId, date, subjectId, subjectName)

                val estimatesArr = row["estimates"] as? JsonArray
                val grades = estimatesArr?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    SpbGradesMapper.parseGradeObject(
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
        }
        return result.sortedWith(compareBy<Lesson> { it.date }.thenBy { it.number }.thenBy { it.startTime })
    }

    /**
     * Объединяет фактические уроки и шаблон расписания без эвристик D-7.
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
}
