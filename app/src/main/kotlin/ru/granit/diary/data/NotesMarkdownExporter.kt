package ru.granit.diary.data

import android.content.Context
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
        appendLine("Экспортировано: ${DateFormatting.weekdayAndDate(LocalDate.now())}")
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
        val file = File(dir, "granit_notes_${LocalDate.now()}.md")
        file.writeText(buildMarkdown(notes), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "text/markdown", "Заметки (Markdown)")
    }
}
