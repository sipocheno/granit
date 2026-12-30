package ru.granit.diary.widget

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.WidgetInstanceConfig

@RunWith(AndroidJUnit4::class)
class GlanceWidgetsInstrumentedTest {

    @Test
    fun stableWidgetItemId_isDeterministicAndDistinct() {
        val id1 = stableWidgetItemId("grade_2026_12_30_math_1")
        val id2 = stableWidgetItemId("grade_2026_12_30_math_1")
        val id3 = stableWidgetItemId("grade_2026_12_30_math_2")
        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
    }

    @Test
    fun widgetGradeColors_resolvesAll11RolesAcrossSchemesAndThemes() {
        val marks = listOf(
            "5" to 5,
            "4" to 4,
            "3" to 3,
            "2" to 2,
            "1" to 1,
            "!" to null,
            "н" to null,
            "о" to null,
            "зач" to null,
            "незач" to null,
            "осв" to null,
        )
        for (scheme in GradeColorScheme.entries) {
            for (dark in listOf(false, true)) {
                for ((raw, num) in marks) {
                    val (bg, fg) = widgetGradeColors(raw, num, scheme, dark)
                    assertNotEquals(bg, fg)
                }
            }
        }
    }

    @Test
    fun widgetClassesAndSnapshots_instantiateAndWorkOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertNotNull(NextLessonWidget())
        assertNotNull(LessonCountdownWidget())
        assertNotNull(DayScheduleWidget())
        assertNotNull(AverageGradesWidget())
        assertNotNull(HomeworkWidget())

        val hwToday = HomeworkWidgetSnapshot(
            headerTitle = "Сегодня",
            items = listOf(
                Homework("h1", "alg", "Алгебра", date = LocalDate.now(), text = "№ 101"),
            ),
            dayOffset = 0,
            toggleLabel = "Завтра ›",
        )
        val hwTomorrow = hwToday.copy(headerTitle = "Завтра", dayOffset = 1, toggleLabel = "‹ Сегодня")
        assertNotEquals(hwToday.dayOffset, hwTomorrow.dayOffset)

        val avgSnap = AverageGradesSnapshot(
            averageText = "4,35",
            periodTitle = "Последние",
            recentGrades = listOf(
                Grade("g1", "alg", "Алгебра", date = LocalDate.now(), value = 5, rawValue = "5"),
                Grade("g2", "phy", "Физика", date = LocalDate.now(), value = null, rawValue = "!", isAttendanceMark = true),
                Grade("g3", "his", "История", date = LocalDate.now(), value = null, rawValue = "н", isAttendanceMark = true),
            ),
            periodId = "q2",
        )
        assertEquals(3, avgSnap.recentGrades.size)
        assertEquals(WidgetInstanceConfig.MODE_GRADES_RECENT, WidgetInstanceConfig().gradesWidgetMode)
        assertEquals("ru.granit.diary", context.packageName)

        val lessonSnap = DayScheduleSnapshot(
            headerTitle = "Сегодня",
            lessons = listOf(
                Lesson(
                    id = "l1",
                    date = LocalDate.now(),
                    number = 1,
                    startTime = LocalTime.of(8, 30),
                    endTime = LocalTime.of(9, 15),
                    subjectId = "alg",
                    subjectName = "Алгебра",
                ),
            ),
            periodId = "q2",
        )
        assertEquals(1, lessonSnap.lessons.size)
    }
}
