package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ru.granit.diary.core.model.entity.Lesson

internal object SpbScheduleMapper {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")

    private class PendingLesson(
        val row: JsonObject,
        val date: LocalDate,
        val explicitNumber: Int?,
        val startTime: LocalTime?,
        val endTime: LocalTime?,
        val subjectId: String,
        val subjectName: String,
        val room: String?,
        val teacher: String?,
        val topic: String?,
        val rawId: String,
        val isCancelled: Boolean,
        val inputOrder: Int,
    )

    fun parseScheduleJson(
        raw: String,
        studentId: String = "",
        subjectNames: Map<String, String> = emptyMap(),
        teachersBySubject: Map<String, String> = emptyMap(),
    ): List<Lesson> {
        val items = SpbJsonHelpers.extractItems(raw)
        val pending = mutableListOf<PendingLesson>()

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
                val explicitNumber = numberRaw.toIntOrNull()?.takeIf { it > 0 }

                val startTime = SpbDateParser.parseTime(row.pickStr("datetime_from", "time_from", "start_time", "time_start"))
                val endTime = SpbDateParser.parseTime(row.pickStr("datetime_to", "time_to", "end_time", "time_end"))

                val room = row.pickStr("room_name", "office", "cabinet", "room", "place_name", "office_name", "classroom").takeIf { it.isNotBlank() }
                val teacher = row.pickStr("teacher_name", "teacher", "teachers_name", "employee_name", "teacher_fio")
                    .ifBlank { teachersBySubject[subjectId].orEmpty() }
                    .takeIf { it.isNotBlank() }
                val topic = row.pickStr("content_name", "content_description", "topic", "lesson_topic", "theme", "content")
                    .takeIf { it.isNotBlank() }

                val identityId = (row["identity"] as? JsonObject)?.pickStr("id").orEmpty()
                val rawId = row.pickStr("id", "lesson_id", "action_id").ifBlank { identityId }

                pending += PendingLesson(
                    row = row,
                    date = date,
                    explicitNumber = explicitNumber,
                    startTime = startTime,
                    endTime = endTime,
                    subjectId = subjectId,
                    subjectName = subjectName,
                    room = room,
                    teacher = teacher,
                    topic = topic,
                    rawId = rawId,
                    isCancelled = isCancelled,
                    inputOrder = idx,
                )
            }
        }

        val result = mutableListOf<Lesson>()
        for ((date, dayRows) in pending.groupBy { it.date }) {
            val usedNumbers = dayRows.mapNotNull { it.explicitNumber }.toMutableSet()
            val missingOrder = dayRows
                .filter { it.explicitNumber == null }
                .sortedWith(compareBy<PendingLesson>({ it.startTime ?: LocalTime.MAX }, { it.inputOrder }))
            val assignedNumbers = HashMap<Int, Int>(missingOrder.size)
            var candidate = 1
            for (item in missingOrder) {
                while (candidate in usedNumbers) candidate++
                assignedNumbers[item.inputOrder] = candidate
                usedNumbers.add(candidate)
            }
            for (item in dayRows) {
                val number = item.explicitNumber ?: assignedNumbers.getValue(item.inputOrder)
                val lessonId = if (item.rawId.isNotBlank() && item.rawId != "0") {
                    item.rawId
                } else {
                    SpbJsonHelpers.stableId("lsn", "$studentId|$date|$number|${item.subjectId}|${item.startTime}")
                }
                val homework = SpbHomeworkMapper.extractHomeworkForLesson(
                    item.row, studentId, lessonId, date, item.subjectId, item.subjectName,
                )
                val estimatesArr = item.row["estimates"] as? JsonArray
                val occurrences = mutableMapOf<String, Int>()
                val grades = estimatesArr?.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    SpbGradesMapper.parseGradeObject(
                        row = obj,
                        studentId = studentId,
                        fallbackSubjectId = item.subjectId,
                        fallbackSubjectName = item.subjectName,
                        fallbackLessonId = lessonId,
                        fallbackDate = date,
                        fallbackPeriodId = null,
                        occurrences = occurrences,
                    )
                }.orEmpty()

                result += Lesson(
                    id = lessonId,
                    date = date,
                    number = number,
                    startTime = item.startTime,
                    endTime = item.endTime,
                    subjectId = item.subjectId,
                    subjectName = item.subjectName,
                    teacherName = item.teacher,
                    room = item.room,
                    topic = item.topic,
                    grades = grades,
                    homework = homework,
                    isCancelled = item.isCancelled,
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
                        isCancelled = existing.isCancelled && slot.isCancelled,
                    )
                }
            }

            val dayList = dedupedActual.values.toMutableList()
            val occupiedNumbers = dayList.map { it.number }.toMutableSet()

            val dedupedTemplate = linkedMapOf<Pair<Int, String>, Lesson>()
            for (slot in template) {
                val key = slot.number to slot.subjectName.lowercase(RU_LOCALE)
                dedupedTemplate.putIfAbsent(key, slot)
            }
            for (slot in dedupedTemplate.values) {
                if (slot.number !in occupiedNumbers) {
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
