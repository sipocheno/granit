package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.provider.spb.api.SpbEndpoints
import ru.granit.diary.provider.spb.session.SpbSessionConfig

internal object SpbHomeworkMapper {

    fun parseHomeworkJson(raw: String, studentId: String = ""): List<Homework> {
        val items = SpbJsonHelpers.extractItems(raw)
        val result = mutableListOf<Homework>()
        val seen = mutableSetOf<String>()

        items.forEachIndexed { idx, row ->
            with(SpbJsonHelpers) {
                val date = SpbDateParser.parseDate(row.pickStr("date_to", "date", "datetime_from", "lesson_date", "date_from"))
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
        }
        return result.sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
    }

    fun extractHomeworkForLesson(
        row: JsonObject,
        studentId: String,
        lessonId: String,
        date: LocalDate,
        subjectId: String,
        subjectName: String,
    ): Homework? = with(SpbJsonHelpers) {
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
    ): Homework? = with(SpbJsonHelpers) {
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

    private fun pickHomeworkText(obj: JsonObject): String = with(SpbJsonHelpers) {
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
        return candidates.firstOrNull { !it.equals("домашнее задание", ignoreCase = true) }
            ?: candidates.firstOrNull().orEmpty()
    }

    private fun extractAttachments(obj: JsonObject): List<Attachment> = with(SpbJsonHelpers) {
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
}
