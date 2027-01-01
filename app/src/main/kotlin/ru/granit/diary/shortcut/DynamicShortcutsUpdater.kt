package ru.granit.diary.shortcut

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java.time.LocalTime
import ru.granit.diary.MainActivity
import ru.granit.diary.R
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.widget.activeWidgetStudentId

/**
 * Обновляет динамические App Shortcuts (долгий тап по иконке приложения):
 * 2 ближайших урока + быстрый доступ к «Оценкам» и «Домашке».
 */
object DynamicShortcutsUpdater {

    suspend fun refresh(context: Context, repository: DiaryRepository) {
        val shortcuts = mutableListOf<ShortcutInfoCompat>()
        val studentId = repository.activeWidgetStudentId()
        val today = AppClock.today.value
        val now = LocalTime.now()

        if (!studentId.isNullOrBlank()) {
            val upcoming = repository.getLessonsForDate(studentId, today)
                .filter { !it.isCancelled && it.endTime?.isAfter(now) == true }
                .sortedBy { it.number }
                .take(2)
            upcoming.forEachIndexed { idx, lesson ->
                val intent = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_ID, lesson.subjectId)
                    putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, lesson.subjectName)
                }
                shortcuts += ShortcutInfoCompat.Builder(context, "next_lesson_${idx}_${lesson.subjectId}")
                    .setShortLabel(lesson.subjectName.take(18))
                    .setLongLabel("${lesson.number} урок: ${lesson.subjectName}")
                    .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_next_lesson))
                    .setIntent(intent)
                    .build()
            }
        }

        shortcuts += ShortcutInfoCompat.Builder(context, "dyn_grades")
            .setShortLabel("Оценки")
            .setLongLabel("Открыть оценки")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_next_lesson))
            .setIntent(
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_GRADES)
                },
            )
            .build()

        shortcuts += ShortcutInfoCompat.Builder(context, "dyn_homework")
            .setShortLabel("Домашка")
            .setLongLabel("Открыть домашние задания")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_next_lesson))
            .setIntent(
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_HOMEWORK)
                },
            )
            .build()

        try {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            shortcuts.take(4).forEach { ShortcutManagerCompat.pushDynamicShortcut(context, it) }
        } catch (_: Exception) {
        }
    }
}
