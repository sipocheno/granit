package ru.granit.diary.data

import java.time.LocalDate
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase

/**
 * Локальный полнотекстовый поиск по темам уроков, ДЗ, комментариям к оценкам и личным заметкам.
 */
object DiarySearchEngine {
    suspend fun search(
        database: DiaryDatabase,
        userDatabase: UserDatabase,
        studentId: String,
        query: String,
    ): List<DiarySearchHit> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val hits = mutableListOf<DiarySearchHit>()
        val today = LocalDate.now()
        val lessons = database.lessonDao().getLessonsInRange(studentId, today.minusDays(180).toEpochDay(), today.plusDays(60).toEpochDay())
        lessons.forEach { l ->
            val topic = l.topic
            if (!topic.isNullOrBlank() && q in topic.lowercase()) {
                hits += DiarySearchHit("topic-${l.id}", SearchHitKind.TOPIC, l.subjectId, l.subjectName, LocalDate.ofEpochDay(l.dateEpochDay), l.id, topic)
            }
        }
        val homeworks = database.homeworkDao().observeHomeworks(studentId).firstOrNull().orEmpty()
        homeworks.forEach { hw ->
            if (q in hw.text.lowercase() || q in hw.subjectName.lowercase()) {
                hits += DiarySearchHit("hw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), hw.lessonId, hw.text)
            }
        }
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId)
        personal.forEach { hw ->
            if (q in hw.text.lowercase() || q in hw.subjectName.lowercase()) {
                hits += DiarySearchHit("phw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), null, hw.text)
            }
        }
        val grades = database.gradeDao().observeAllGrades(studentId).firstOrNull().orEmpty()
        grades.forEach { g ->
            val comment = g.comment
            if (!comment.isNullOrBlank() && q in comment.lowercase()) {
                hits += DiarySearchHit("grd-${g.id}", SearchHitKind.COMMENT, g.subjectId, g.subjectName, LocalDate.ofEpochDay(g.dateEpochDay), g.lessonId, "${g.rawValue}: $comment")
            }
        }
        val lessonById = lessons.associateBy { it.id }
        val notes = userDatabase.lessonNoteDao().getAll()
        notes.forEach { n ->
            if (q in n.text.lowercase()) {
                val l = lessonById[n.lessonId]
                hits += DiarySearchHit(
                    id = "note-${n.lessonId}",
                    kind = SearchHitKind.NOTE,
                    subjectId = l?.subjectId,
                    subjectName = l?.subjectName ?: "Урок",
                    date = l?.let { LocalDate.ofEpochDay(it.dateEpochDay) },
                    lessonId = n.lessonId,
                    snippet = n.text,
                )
            }
        }
        return hits.sortedByDescending { it.date ?: LocalDate.MIN }.take(50)
    }
}
