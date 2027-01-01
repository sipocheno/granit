package ru.granit.diary.data

import java.time.LocalDate
import kotlinx.coroutines.flow.firstOrNull
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase

/**
 * Локальный полнотекстовый поиск по темам уроков, ДЗ, комментариям к оценкам и личным заметкам.
 */
object DiarySearchEngine {
    suspend fun load(
        database: DiaryDatabase,
        userDatabase: UserDatabase,
        studentId: String,
    ): DiarySearchIndex {
        val hits = mutableListOf<DiarySearchHit>()
        val today = AppClock.today.value
        val lessons = database.lessonDao().getLessonsInRange(studentId, today.minusDays(180).toEpochDay(), today.plusDays(60).toEpochDay())
        lessons.forEach { l ->
            val topic = l.topic
            if (!topic.isNullOrBlank()) {
                hits += DiarySearchHit("topic-${l.id}", SearchHitKind.TOPIC, l.subjectId, l.subjectName, LocalDate.ofEpochDay(l.dateEpochDay), l.id, topic)
            }
        }
        val homeworks = database.homeworkDao().observeHomeworks(studentId).firstOrNull().orEmpty()
        homeworks.forEach { hw ->
            hits += DiarySearchHit("hw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), hw.lessonId, hw.text)
        }
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId)
        personal.forEach { hw ->
            hits += DiarySearchHit("phw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), null, hw.text)
        }
        val grades = database.gradeDao().observeAllGrades(studentId).firstOrNull().orEmpty()
        grades.forEach { g ->
            val comment = g.comment
            if (!comment.isNullOrBlank()) {
                hits += DiarySearchHit("grd-${g.id}", SearchHitKind.COMMENT, g.subjectId, g.subjectName, LocalDate.ofEpochDay(g.dateEpochDay), g.lessonId, "${g.rawValue}: $comment")
            }
        }
        val lessonById = lessons.associateByTo(mutableMapOf()) { it.id }
        val notes = userDatabase.lessonNoteDao().getAll()
        // Заметки могут относиться к урокам за пределами периода поиска по темам.
        val missingIds = notes.mapNotNull { it.lessonId.takeUnless(lessonById::containsKey) }
        for (ids in missingIds.chunked(900)) {
            database.lessonDao().getLessonsByIds(studentId, ids).associateByTo(lessonById) { it.id }
        }
        notes.forEach { n ->
            val lesson = lessonById[n.lessonId] ?: return@forEach
            hits += DiarySearchHit(
                id = "note-${n.lessonId}",
                kind = SearchHitKind.NOTE,
                subjectId = lesson.subjectId,
                subjectName = lesson.subjectName,
                date = LocalDate.ofEpochDay(lesson.dateEpochDay),
                lessonId = lesson.id,
                snippet = n.text,
            )
        }
        val dayNotes = userDatabase.dayNoteDao().getAllForStudent(studentId)
        dayNotes.forEach { dn ->
            val date = LocalDate.ofEpochDay(dn.dateEpochDay)
            hits += DiarySearchHit(
                id = "daynote-${dn.dateEpochDay}",
                kind = SearchHitKind.NOTE,
                subjectId = null,
                subjectName = "Заметка на день",
                date = date,
                lessonId = null,
                snippet = dn.text,
            )
        }
        val gradeById = grades.associateBy { it.id }
        val gradeNotes = userDatabase.gradeNoteDao().getAll()
        gradeNotes.forEach { gn ->
            val g = gradeById[gn.gradeId] ?: return@forEach
            hits += DiarySearchHit(
                id = "gradenote-${gn.gradeId}",
                kind = SearchHitKind.NOTE,
                subjectId = g.subjectId,
                subjectName = g.subjectName,
                date = LocalDate.ofEpochDay(g.dateEpochDay),
                lessonId = g.lessonId,
                snippet = gn.text,
            )
        }
        return DiarySearchIndex(hits.sortedByDescending { it.date ?: LocalDate.MIN })
    }
}

class DiarySearchIndex internal constructor(private val hits: List<DiarySearchHit>) {
    fun search(query: String): List<DiarySearchHit> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return hits.asSequence()
            .filter { hit ->
                hit.snippet.contains(q, ignoreCase = true) ||
                    (hit.kind == SearchHitKind.HOMEWORK && hit.subjectName.contains(q, ignoreCase = true))
            }
            .take(50)
            .toList()
    }
}
