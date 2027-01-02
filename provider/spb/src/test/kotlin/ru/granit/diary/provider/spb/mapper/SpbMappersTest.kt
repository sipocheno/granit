package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.granit.diary.core.model.entity.PeriodType

class SpbMappersTest {

    @Test
    fun `anonymous grades keep identity across pages and unrelated rows`() {
        val row = """{"date":"2026-03-01","subject_id":"1","value":"5"}"""
        val other = row.replace("5", "4")
        val occurrences = mutableMapOf<String, Int>()
        val first = SpbGradesMapper.parseGradesJson("[$row]", occurrences = occurrences).single()
        val second = SpbGradesMapper.parseGradesJson("[$row]", occurrences = occurrences).single()
        val reordered = SpbGradesMapper.parseGradesJson("[$other,$row,$row]")
        assertEquals(listOf(first.id, second.id), reordered.drop(1).map { it.id })
        assertTrue(first.id != second.id)
    }

    @Test
    fun `missing lesson times stay unknown`() {
        val raw = """[{"date":"2026-03-01","number":"8","subject_name":"Физика"}]"""
        val lesson = SpbMappers.parseScheduleJson(raw).single()
        assertNull(lesson.startTime)
        assertNull(lesson.endTime)
        assertTrue(!lesson.isOngoingAt(LocalTime.NOON))
    }

    private fun readFixture(name: String): String =
        requireNotNull(javaClass.classLoader.getResource("fixtures/$name")) {
            "Missing fixture: $name"
        }.readText(Charsets.UTF_8)

    @Test
    fun `parses students fixture accurately`() {
        val students = SpbMappers.parseStudentsJson(readFixture("students.json"))
        assertEquals(1, students.size)
        val student = students.first()
        assertEquals("554433", student.id)
        assertEquals("Соколов Иван Андреевич", student.fullName)
        assertEquals("Иван Соколов", student.shortName)
        assertEquals("9 Б", student.className)
        assertEquals("ГБОУ лицей № 239", student.schoolName)
    }

    @Test
    fun `parses periods fixture with types and current flag`() {
        val periods = SpbMappers.parsePeriodsJson(readFixture("periods.json"))
        assertEquals(2, periods.size)
        assertEquals(PeriodType.QUARTER, periods[0].type)
        assertEquals("2 четв.", periods[0].title)
        assertTrue(periods[0].isCurrent)
        assertEquals(LocalDate.of(2026, 11, 5), periods[0].startDate)
        assertEquals(PeriodType.SEMESTER, periods[1].type)
        assertEquals("1 полуг.", periods[1].title)
    }

    @Test
    fun `parses schedule fixture with nested grade and homework attachment`() {
        val lessons = SpbMappers.parseScheduleJson(readFixture("schedule.json"))
        assertEquals(1, lessons.size)
        val lesson = lessons.first()
        assertEquals("9001", lesson.id)
        assertEquals(LocalDate.of(2026, 12, 14), lesson.date)
        assertEquals(LocalTime.of(9, 0), lesson.startTime)
        assertEquals(LocalTime.of(9, 45), lesson.endTime)
        assertEquals("Алгебра", lesson.subjectName)
        assertEquals("304", lesson.room)
        assertEquals(1, lesson.grades.size)
        assertEquals(5, lesson.grades.first().value)
        assertEquals(1.0, lesson.grades.first().weight)

        val hw = lesson.homework
        assertNotNull(hw)
        assertEquals("№ 412, 415", hw.text)
        assertEquals(1, hw.attachments.size)
        assertEquals("https://dnevnik2.petersburgedu.ru/files/listok.pdf", hw.attachments.first().url)
    }

    @Test
    fun `parses numeric and attendance marks with inferred weights`() {
        val grades = SpbMappers.parseGradesJson(readFixture("grades.json"), fallbackPeriodId = "201")
        assertEquals(2, grades.size)
        assertEquals(4, grades[0].value)
        assertEquals(1.0, grades[0].weight)
        assertEquals("201", grades[0].periodId)

        assertNull(grades[1].value)
        assertTrue(grades[1].isAttendanceMark)
        assertEquals("н", grades[1].rawValue)
    }

    @Test
    fun `generates unique stable ids when portal omits lesson and homework id`() {
        val raw = """
            {
              "data": {
                "items": [
                  {
                    "date": "16.12.2026",
                    "datetime_from": "16.12.2026 09:00:00",
                    "number": 1,
                    "subject_id": 10,
                    "subject_name": "Алгебра",
                    "task_name": "№ 101"
                  },
                  {
                    "date": "16.12.2026",
                    "datetime_from": "16.12.2026 09:55:00",
                    "number": 2,
                    "subject_id": 11,
                    "subject_name": "Физика",
                    "task_name": "§ 14"
                  }
                ]
              }
            }
        """.trimIndent()

        val lessons = SpbMappers.parseScheduleJson(raw, studentId = "192908")
        assertEquals(2, lessons.size)
        assertTrue(lessons[0].id != lessons[1].id)
        assertTrue(lessons[0].homework!!.id != lessons[1].homework!!.id)

        val homeworks = SpbMappers.parseHomeworkJson(raw, studentId = "192908")
        assertEquals(2, homeworks.size)
        assertTrue(homeworks[0].id != homeworks[1].id)
    }

    @Test
    fun `parses group_id from student and attendance codes 30000 and 30001`() {
        val studentRaw = """
            {
              "data": {
                "items": [
                  {
                    "surname": "Иванов",
                    "firstname": "Максим",
                    "educations": [
                      {
                        "education_id": 192908,
                        "group_id": 7711,
                        "group_name": "10 в",
                        "institution_name": "ГБОУ Лицей №554"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val student = SpbMappers.parseStudentsJson(studentRaw).first()
        assertEquals("7711", student.extras[ru.granit.diary.provider.spb.SpbExtraKeys.GROUP_ID])

        val gradesRaw = """
            {
              "data": {
                "items": [
                  { "subject_name": "Физика", "date": "16.12.2026", "estimate_type_code": 30000, "estimate_value_name": "" },
                  { "subject_name": "Физика", "date": "17.12.2026", "estimate_type_code": 30001, "estimate_value_name": "" }
                ]
              }
            }
        """.trimIndent()
        val grades = SpbMappers.parseGradesJson(gradesRaw, fallbackPeriodId = "q2", studentId = "192908")
        assertEquals(2, grades.size)
        assertEquals("н", grades[0].rawValue)
        assertEquals("о", grades[1].rawValue)
        assertTrue(grades[0].id != grades[1].id)
    }

    @Test
    fun `classifies vacation periods separately and picks informative homework text`() {
        val periodsRaw = """
            {
              "data": {
                "items": [
                  { "name": "I полугодие", "date_from": "01.09.2026", "date_to": "30.12.2026" },
                  { "name": "Каникулы", "date_from": "26.10.2026", "date_to": "03.11.2026" },
                  { "name": "II полугодие", "date_from": "11.01.2027", "date_to": "26.05.2027" }
                ]
              }
            }
        """.trimIndent()
        val periods = SpbMappers.parsePeriodsJson(periodsRaw)
        assertEquals(3, periods.size)
        assertEquals(2, periods.count { !it.isVacation })
        assertEquals(1, periods.count { it.isVacation })
        assertTrue(periods.none { it.isVacation && it.isCurrent })

        val hwRaw = """
            {
              "data": {
                "items": [
                  {
                    "date": "29.12.2026",
                    "subject_name": "Английский язык",
                    "tasks": [
                      { "task_name": "Домашнее задание", "description": "Workbook p. 45 ex. 2" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val hw = SpbMappers.parseHomeworkJson(hwRaw, studentId = "192908")
        assertEquals(1, hw.size)
        assertEquals("Workbook p. 45 ex. 2", hw.first().text)
    }

    @Test
    fun `parses excused absence reasons and remark comments`() {
        val raw = """
            {
              "data": {
                "items": [
                  { "subject_name": "Физика", "date": "18.12.2026", "estimate_value_name": "б", "comment": "Справка" },
                  { "subject_name": "Алгебра", "date": "19.12.2026", "estimate_value_name": "уп", "comment": "Соревнования" },
                  { "subject_name": "История", "date": "20.12.2026", "estimate_value_name": "н", "comment": "По болезни" },
                  { "subject_name": "Химия", "date": "21.12.2026", "estimate_value_name": "Замечание", "teacher_comment": "Без тетради" }
                ]
              }
            }
        """.trimIndent()
        val grades = SpbMappers.parseGradesJson(raw, fallbackPeriodId = "q2", studentId = "192908")
        assertEquals(4, grades.size)
        assertEquals("б", grades[0].rawValue)
        assertTrue(grades[0].isExcusedAbsence)
        assertEquals("уп", grades[1].rawValue)
        assertTrue(grades[1].isExcusedAbsence)
        assertEquals("б", grades[2].rawValue)
        assertEquals("!", grades[3].rawValue)
        assertEquals("Без тетради", grades[3].comment)
    }

    @Test
    fun `preserves cancelled lessons with flag`() {
        val raw = """
            {
              "data": {
                "items": [
                  {
                    "id": 901,
                    "date": "29.12.2026",
                    "number": 3,
                    "subject_name": "Физика",
                    "is_cancelled": true
                  }
                ]
              }
            }
        """.trimIndent()
        val lessons = SpbMappers.parseScheduleJson(raw, studentId = "192908")
        assertEquals(1, lessons.size)
        assertTrue(lessons.first().isCancelled)
    }

    @Test
    fun `maps teacher remarks to exclamation mark and separates final grades`() {
        val raw = """
            {
              "data": {
                "items": [
                  { "subject_name": "Геометрия", "date": "16.12.2026", "estimate_value_name": "Замечание", "estimate_type_name": "Работа на уроке" },
                  { "subject_name": "Геометрия", "date": "28.12.2026", "estimate_value_name": "4", "estimate_type_name": "1 полугодие" },
                  { "subject_name": "Геометрия", "date": "20.12.2026", "estimate_value_name": "5", "estimate_type_name": "Работа на уроке" }
                ]
              }
            }
        """.trimIndent()
        val grades = SpbMappers.parseGradesJson(raw, fallbackPeriodId = "h1", studentId = "192908")
        assertEquals(2, grades.size)
        assertEquals("!", grades[0].rawValue)
        assertNull(grades[0].value)
        assertEquals(5, grades[1].value)

        val finals = SpbMappers.parseFinalGradesJson(raw, fallbackPeriodId = "h1")
        assertEquals(1, finals.size)
        assertEquals(4, finals.first().value)
        assertEquals("Геометрия", finals.first().subjectName)
    }

    @Test
    fun `mergeScheduleAndLessons prefers conducted lessons and deduplicates subgroups`() {
        val schedRaw = """
            {
              "data": {
                "items": [
                  { "date": "22.12.2026", "number": 3, "datetime_from": "22.12.2026 10:50:00", "datetime_to": "22.12.2026 11:30:00", "subject_name": "Физика", "room": "212" }
                ]
              }
            }
        """.trimIndent()
        val lsnRaw = """
            {
              "data": {
                "items": [
                  { "identity": { "id": 1001 }, "date": "22.12.2026", "number": 1, "datetime_from": "22.12.2026 09:00:00", "datetime_to": "22.12.2026 09:40:00", "subject_name": "Информатика" },
                  { "identity": { "id": 1002 }, "date": "22.12.2026", "number": 3, "datetime_from": "22.12.2026 10:50:00", "datetime_to": "22.12.2026 11:30:00", "subject_name": "Физика", "task_name": "§ 10" },
                  { "identity": { "id": 1003 }, "date": "22.12.2026", "number": 5, "datetime_from": "22.12.2026 12:45:00", "datetime_to": "22.12.2026 13:25:00", "subject_name": "Английский" },
                  { "identity": { "id": 1004 }, "date": "22.12.2026", "number": 5, "datetime_from": "22.12.2026 12:45:00", "datetime_to": "22.12.2026 13:25:00", "subject_name": "Английский" }
                ]
              }
            }
        """.trimIndent()
        val merged = SpbMappers.mergeScheduleAndLessons(
            SpbMappers.parseScheduleJson(schedRaw, "1"),
            SpbMappers.parseScheduleJson(lsnRaw, "1"),
        )
        assertEquals(3, merged.size)
        assertEquals("Информатика", merged[0].subjectName)
        assertEquals("Физика", merged[1].subjectName)
        assertEquals("212", merged[1].room)
        assertEquals("§ 10", merged[1].homework?.text)
        assertEquals("Английский", merged[2].subjectName)
    }

    @Test
    fun `parses period identity id and filters lessons by education_ids`() {
        val periodsRaw = """
            {
              "data": {
                "items": [
                  {
                    "identity": { "id": 161355 },
                    "name": "I полугодие",
                    "date_from": "01.09.2026",
                    "date_to": "24.10.2026"
                  },
                  {
                    "identity": { "id": 161356 },
                    "name": "II полугодие",
                    "date_from": "11.01.2027",
                    "date_to": "26.05.2027"
                  }
                ]
              }
            }
        """.trimIndent()
        val periods = SpbMappers.parsePeriodsJson(periodsRaw)
        assertEquals("161355", periods[0].id)
        assertEquals("161356", periods[1].id)

        val subjectsRaw = """
            {
              "data": {
                "items": [
                  { "identity": { "id": 113117 }, "name": "Английский язык" },
                  { "identity": { "id": 69066 }, "name": "Обществознание" }
                ]
              }
            }
        """.trimIndent()
        val subjectMap = SpbMappers.parseSubjectsMapJson(subjectsRaw)

        val lessonsByDatesRaw = """
            {
              "data": {
                "total_pages": 4,
                "items": [
                  {
                    "identity": { "id": 100 },
                    "number": 1,
                    "datetime_from": "30.12.2026 09:00:00",
                    "datetime_to": "30.12.2026 09:40:00",
                    "subject_id": 113117,
                    "education_ids": [192908, 192907]
                  },
                  {
                    "identity": { "id": 101 },
                    "number": 1,
                    "datetime_from": "30.12.2026 09:00:00",
                    "datetime_to": "30.12.2026 09:40:00",
                    "subject_id": 69066,
                    "education_ids": [999999, 888888]
                  }
                ]
              }
            }
        """.trimIndent()
        assertEquals(4, SpbMappers.extractTotalPages(lessonsByDatesRaw))
        val parsed = SpbMappers.parseScheduleJson(
            raw = lessonsByDatesRaw,
            studentId = "192908",
            subjectNames = subjectMap,
        )
        assertEquals(1, parsed.size)
        assertEquals("Английский язык", parsed.first().subjectName)
        assertEquals("100", parsed.first().id)
    }

    @Test
    fun `parseFinalGradesJson preserves date, estimateTypeCode, name and infers archive year`() {
        val raw = """
            {
              "data": {
                "items": [
                  {
                    "subject_id": 10,
                    "subject_name": "Алгебра",
                    "estimate_type_code": "3011",
                    "estimate_type_name": "Годовая",
                    "estimate_value_name": "5",
                    "date": "28.05.2024"
                  },
                  {
                    "subject_id": 10,
                    "subject_name": "Алгебра",
                    "estimate_type_code": "3012",
                    "estimate_type_name": "Экзамен",
                    "estimate_value_name": "4",
                    "date": "10.06.2024",
                    "period_id": 0
                  },
                  {
                    "subject_id": 11,
                    "subject_name": "Физика",
                    "estimate_type_code": "3013",
                    "estimate_type_name": "Итоговая",
                    "estimate_value_name": "5",
                    "date": "15.06.2024",
                    "period_id": "999"
                  }
                ]
              }
            }
        """.trimIndent()
        val finals = SpbMappers.parseFinalGradesJson(raw, fallbackPeriodId = "arch_unknown_year")
        assertEquals(3, finals.size)
        assertEquals("arch_2023_year", finals[0].periodId)
        assertEquals(LocalDate.of(2024, 5, 28), finals[0].date)
        assertEquals("3011", finals[0].estimateTypeCode)
        assertEquals("Годовая", finals[0].estimateTypeName)
        assertEquals("arch_2023_year", finals[1].periodId)
        assertEquals("3012", finals[1].estimateTypeCode)
        assertEquals("999", finals[2].periodId)
        assertEquals("3013", finals[2].estimateTypeCode)
    }

    @Test
    fun `keeps regular works with final-like names and resolves absence comment for code 30000`() {
        val raw = """
            {
              "data": {
                "items": [
                  { "subject_name": "Алгебра", "date": "16.12.2026", "estimate_type_code": "1001", "estimate_type_name": "Итоговая контрольная работа", "estimate_value_name": "5" },
                  { "subject_name": "Физика", "date": "17.12.2026", "estimate_type_name": "Пробный экзамен", "estimate_value_name": "4" },
                  { "subject_name": "История", "date": "18.12.2026", "estimate_type_code": "30000", "estimate_value_name": "", "comment": "по болезни" },
                  { "subject_name": "Химия", "date": "19.12.2026", "estimate_type_code": "30000", "estimate_value_name": "", "comment": "уважительная причина" }
                ]
              }
            }
        """.trimIndent()
        val grades = SpbGradesMapper.parseGradesJson(raw, fallbackPeriodId = "q2", studentId = "1")
        assertEquals(4, grades.size)
        assertEquals(5, grades[0].value)
        assertEquals(4, grades[1].value)
        assertEquals("б", grades[2].rawValue)
        assertTrue(grades[2].isAttendanceMark)
        assertEquals("уп", grades[3].rawValue)
        assertTrue(grades[3].isAttendanceMark)
        assertTrue(SpbGradesMapper.parseFinalGradesJson(raw, fallbackPeriodId = "q2").isEmpty())
    }

    @Test
    fun `falls back to default weight when portal weight is Infinity`() {
        val raw = """[{"subject_name":"Алгебра","date":"20.12.2026","estimate_value_name":"5","weight":"Infinity"}]"""
        val grade = SpbGradesMapper.parseGradesJson(raw, fallbackPeriodId = "q2", studentId = "1").single()
        assertEquals(1.0, grade.weight)
    }
}
