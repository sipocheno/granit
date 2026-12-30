package ru.granit.diary.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

/**
 * Экспорт личных заметок к урокам в читаемый Markdown (`.md`).
 */
object NotesMarkdownExporter {
    fun buildMarkdown(notes: Map<String, LessonNoteEntity>): String = buildString {
        appendLine("# Заметки к урокам — Гранит")
        appendLine()
        appendLine("Экспортировано: ${DateFormatting.weekdayAndDate(AppClock.today.value)}")
        appendLine()
        val nonEmpty = notes.values.filter { it.text.isNotBlank() }.sortedByDescending { it.updatedAtEpochMillis }
        if (nonEmpty.isEmpty()) {
            appendLine("_Заметок пока нет._")
        } else {
            nonEmpty.forEach { note ->
                appendLine("## ${note.lessonId}")
                appendLine()
                appendLine(note.text.trim())
                note.reminderAtEpochMillis?.let {
                    appendLine()
                    appendLine("> Напоминание: ${DateFormatting.formatEpochMillisTime(it)}")
                }
                appendLine()
                appendLine("---")
                appendLine()
            }
        }
    }

    fun exportToFile(context: Context, notes: Map<String, LessonNoteEntity>): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_notes_${AppClock.today.value}.md")
        file.writeText(buildMarkdown(notes), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "text/markdown", "Заметки (Markdown)")
    }

    /**
     * Разбирает Markdown, сформированный [buildMarkdown], обратно в список заметок.
     */
    fun parseMarkdown(rawMarkdown: String, nowEpochMillis: Long = System.currentTimeMillis()): List<LessonNoteEntity> {
        val result = mutableListOf<LessonNoteEntity>()
        var currentLessonId: String? = null
        val buffer = mutableListOf<String>()

        fun flush() {
            val id = currentLessonId?.trim()?.takeIf { it.isNotBlank() } ?: return
            val cleaned = buffer
                .dropLastWhile { it.isBlank() || it.trim() == "---" }
                .filterNot { it.trimStart().startsWith("> Напоминание:") }
                .joinToString("\n")
                .trim()
            if (cleaned.isNotBlank()) {
                result += LessonNoteEntity(
                    lessonId = id,
                    text = cleaned,
                    updatedAtEpochMillis = nowEpochMillis,
                    reminderAtEpochMillis = null,
                )
            }
            buffer.clear()
            currentLessonId = null
        }

        rawMarkdown.lineSequence().forEach { line ->
            if (line.startsWith("## ")) {
                flush()
                currentLessonId = line.removePrefix("## ").trim()
            } else if (line.trim() == "---") {
                flush()
            } else if (currentLessonId != null) {
                buffer += line
            }
        }
        flush()
        return result
    }

    fun readFromUri(context: Context, uri: Uri): Result<List<LessonNoteEntity>> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Пустой файл")
        parseMarkdown(text)
    }
}
