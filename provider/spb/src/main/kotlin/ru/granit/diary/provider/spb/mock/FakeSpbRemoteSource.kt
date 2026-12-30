package ru.granit.diary.provider.spb.mock

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher

/**
 * Реалистичный демо-источник данных для разработки, превью и проверки
 * приложения без живого аккаунта ЕСИА.
 */
class FakeSpbRemoteSource(
    private val anchorDate: LocalDate = LocalDate.now(),
    private val simulatedDelayMillis: Long = 180L,
) : DiaryRemoteSource {

    private data class SubjectDef(
        val id: String,
        val name: String,
        val teacher: String,
        val room: String,
    )

    private val subjects = mapOf(
        "alg" to SubjectDef("alg", "Алгебра", "Соколова Елена Викторовна", "304"),
        "geo" to SubjectDef("geo", "Геометрия", "Соколова Елена Викторовна", "304"),
        "phy" to SubjectDef("phy", "Физика", "Морозов Андрей Сергеевич", "212"),
        "inf" to SubjectDef("inf", "Информатика", "Лебедева Анна Игоревна", "401"),
        "rus" to SubjectDef("rus", "Русский язык", "Волкова Ирина Петровна", "118"),
        "lit" to SubjectDef("lit", "Литература", "Волкова Ирина Петровна", "118"),
        "his" to SubjectDef("his", "История", "Новиков Дмитрий Алексеевич", "205"),
        "soc" to SubjectDef("soc", "Обществознание", "Новиков Дмитрий Алексеевич", "205"),
        "eng" to SubjectDef("eng", "Английский язык", "Кузнецова Мария Олеговна", "309"),
        "che" to SubjectDef("che", "Химия", "Орлова Татьяна Николаевна", "215"),
        "bio" to SubjectDef("bio", "Биология", "Смирнова Наталья Павловна", "110"),
        "geg" to SubjectDef("geg", "География", "Попов Сергей Иванович", "207"),
        "pe" to SubjectDef("pe", "Физкультура", "Зайцев Павел Викторович", "Спортзал"),
    )

    private val weeklyTemplate: Map<DayOfWeek, List<String>> = mapOf(
        DayOfWeek.MONDAY to listOf("alg", "rus", "phy", "his", "eng", "inf"),
        DayOfWeek.TUESDAY to listOf("geo", "lit", "che", "eng", "bio", "pe"),
        DayOfWeek.WEDNESDAY to listOf("alg", "phy", "inf", "rus", "geg", "soc"),
        DayOfWeek.THURSDAY to listOf("geo", "his", "eng", "lit", "che", "pe"),
        DayOfWeek.FRIDAY to listOf("alg", "rus", "phy", "bio", "inf", "eng"),
        DayOfWeek.SATURDAY to listOf("alg", "his", "lit", "geg"),
    )

    private val bellSchedule = listOf(
        LocalTime.of(9, 0) to LocalTime.of(9, 45),
        LocalTime.of(9, 55) to LocalTime.of(10, 40),
        LocalTime.of(10, 55) to LocalTime.of(11, 40),
        LocalTime.of(11, 55) to LocalTime.of(12, 40),
        LocalTime.of(13, 0) to LocalTime.of(13, 45),
        LocalTime.of(13, 55) to LocalTime.of(14, 40),
        LocalTime.of(14, 50) to LocalTime.of(15, 35),
    )

    private val students = listOf(
        Student(
            id = "demo-alexey",
            fullName = "Морозов Алексей Дмитриевич",
            shortName = "Алексей Морозов",
            className = "9 «Б»",
            schoolName = "ГБОУ Президентский ФМЛ № 239",
            providerId = PortalIds.DEMO,
        ),
        Student(
            id = "demo-darya",
            fullName = "Морозова Дарья Дмитриевна",
            shortName = "Дарья Морозова",
            className = "5 «А»",
            schoolName = "ГБОУ гимназия № 116 Санкт-Петербурга",
            providerId = PortalIds.DEMO,
        ),
    )

    private fun buildPeriods(): List<Period> {
        val yearStart = if (anchorDate.monthValue >= 9) anchorDate.year else anchorDate.year - 1
        val q1 = Period("q1", "1 четв.", "1 четверть", PeriodType.QUARTER, LocalDate.of(yearStart, 9, 1), LocalDate.of(yearStart, 10, 26))
        val q2 = Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(yearStart, 11, 5), LocalDate.of(yearStart, 12, 30))
        val q3 = Period("q3", "3 четв.", "3 четверть", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 1, 11), LocalDate.of(yearStart + 1, 3, 21))
        val q4 = Period("q4", "4 четв.", "4 четверть", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 4, 1), LocalDate.of(yearStart + 1, 5, 29))
        val h1 = Period("h1", "1 полуг.", "1 полугодие", PeriodType.SEMESTER, q1.startDate, q2.endDate)
        val h2 = Period("h2", "2 полуг.", "2 полугодие", PeriodType.SEMESTER, q3.startDate, q4.endDate)
        val yr = Period("year", "Год", "Учебный год", PeriodType.YEAR, q1.startDate, q4.endDate)
        val vacAutumn = Period("vac-autumn", "Осенние каникулы", "Осенние каникулы", PeriodType.VACATION, LocalDate.of(yearStart, 10, 27), LocalDate.of(yearStart, 11, 4))
        val vacWinter = Period("vac-winter", "Зимние каникулы", "Зимние каникулы", PeriodType.VACATION, LocalDate.of(yearStart, 12, 31), LocalDate.of(yearStart + 1, 1, 10))
        val vacSpring = Period("vac-spring", "Весенние каникулы", "Весенние каникулы", PeriodType.VACATION, LocalDate.of(yearStart + 1, 3, 22), LocalDate.of(yearStart + 1, 3, 31))

        val currentQuarter = listOf(q1, q2, q3, q4).firstOrNull { anchorDate in it.startDate..it.endDate } ?: q2
        return listOf(q1, q2, q3, q4, h1, h2, yr).map {
            it.copy(isCurrent = it.id == currentQuarter.id)
        } + listOf(vacAutumn, vacWinter, vacSpring)
    }

    override suspend fun fetchStudents(): DiaryResult<List<Student>> {
        pause()
        return DiaryResult.Success(students)
    }

    override suspend fun fetchTeachers(studentId: String): DiaryResult<List<Teacher>> {
        pause()
        val grouped = subjects.values.groupBy { it.teacher }
        return DiaryResult.Success(
            grouped.entries.mapIndexed { idx, (fio, subjList) ->
                Teacher(
                    id = "demo-teacher-$idx",
                    fullName = fio,
                    positionName = "Учитель (${subjList.first().name})",
                    subjects = subjList.map { it.name },
                )
            }.sortedBy { it.fullName },
        )
    }

    override suspend fun fetchPeriods(studentId: String): DiaryResult<List<Period>> {
        pause()
        return DiaryResult.Success(buildPeriods())
    }

    override suspend fun fetchSchedule(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Lesson>> {
        pause()
        val result = mutableListOf<Lesson>()
        val gradeIndex = buildAllGrades(studentId, currentPeriodId()).groupBy { it.date to it.subjectId }

        var date = from
        while (!date.isAfter(to)) {
            val subjectKeys = weeklyTemplate[date.dayOfWeek].orEmpty()
            subjectKeys.forEachIndexed { idx, key ->
                val subject = subjects.getValue(key)
                val (start, end) = bellSchedule[idx]
                val lessonId = "lesson-${studentId}-${date}-${idx + 1}"
                val hw = buildHomeworkForLesson(studentId, lessonId, date, subject)
                val lessonGrades = gradeIndex[date to subject.id].orEmpty().map { it.copy(lessonId = lessonId) }

                result += Lesson(
                    id = lessonId,
                    date = date,
                    number = idx + 1,
                    startTime = start,
                    endTime = end,
                    subjectId = subject.id,
                    subjectName = subject.name,
                    teacherName = subject.teacher,
                    room = subject.room,
                    topic = topicFor(key, date.dayOfYear + idx),
                    grades = lessonGrades,
                    homework = hw,
                )
            }
            date = date.plusDays(1)
        }
        return DiaryResult.Success(result)
    }

    override suspend fun fetchGrades(
        studentId: String,
        periodId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Grade>> {
        pause()
        return DiaryResult.Success(buildAllGrades(studentId, periodId))
    }

    override suspend fun fetchFinalGrades(
        studentId: String,
        periodId: String,
        from: LocalDate?,
        to: LocalDate?,
    ): DiaryResult<List<FinalGrade>> {
        pause()
        val finals = listOf(
            "alg" to 5, "geo" to 4, "phy" to 5, "inf" to 5, "rus" to 4,
            "lit" to 5, "his" to 4, "soc" to 5, "eng" to 4, "che" to 4,
            "bio" to 5, "geg" to 5, "pe" to 5,
        ).map { (key, value) ->
            val subject = subjects.getValue(key)
            FinalGrade(
                subjectId = subject.id,
                subjectName = subject.name,
                periodId = periodId,
                value = value,
                rawValue = value.toString(),
            )
        }
        return DiaryResult.Success(finals)
    }

    override suspend fun fetchYearlyFinalGrades(
        studentId: String,
    ): DiaryResult<List<FinalGrade>> {
        pause()
        val today = LocalDate.now()
        val currentYearStart = if (today.monthValue >= 9) today.year else today.year - 1
        val result = mutableListOf<FinalGrade>()
        listOf(currentYearStart - 1, currentYearStart - 2).forEachIndexed { idx, ys ->
            val endDate = LocalDate.of(ys + 1, 5, 31)
            val pId = "arch_${ys}_year"
            listOf("alg" to 5, "geo" to (5 - idx), "phy" to 5, "rus" to 4, "lit" to 5, "his" to (4 + (idx % 2)), "eng" to 5).forEach { (key, valNum) ->
                val subj = subjects.getValue(key)
                result += FinalGrade(
                    subjectId = subj.id,
                    subjectName = subj.name,
                    periodId = pId,
                    value = valNum,
                    rawValue = valNum.toString(),
                    date = endDate,
                    estimateTypeCode = "3011",
                    estimateTypeName = "Годовая",
                )
            }
        }
        return DiaryResult.Success(result)
    }

    override suspend fun fetchHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Homework>> {
        pause()
        val list = mutableListOf<Homework>()
        var date = from
        while (!date.isAfter(to)) {
            val subjectKeys = weeklyTemplate[date.dayOfWeek].orEmpty()
            subjectKeys.forEachIndexed { idx, key ->
                val subject = subjects.getValue(key)
                val lessonId = "lesson-${studentId}-${date}-${idx + 1}"
                buildHomeworkForLesson(studentId, lessonId, date, subject)?.let { list += it }
            }
            date = date.plusDays(1)
        }
        return DiaryResult.Success(list)
    }

    private fun currentPeriodId(): String =
        buildPeriods().firstOrNull { it.isCurrent }?.id ?: "q2"

    private fun buildAllGrades(studentId: String, periodId: String): List<Grade> {
        val seedOffset = if (studentId == "demo-darya") 1 else 0
        val gradeSets: Map<String, List<Triple<Int, String, String?>>> = mapOf(
            // Специально подобраны и уверенные пятёрки, и пограничные значения (±0.15)
            "alg" to listOf(
                Triple(5, "Контрольная работа", "Отличное решение систем уравнений"),
                Triple(4, "Самостоятельная работа", "Опечатка в последнем шаге"),
                Triple(5, "Устный ответ", null),
                Triple(4, "Работа у доски", null),
                Triple(5, "Проверочная работа", "Хорошая аккуратная работа"),
                Triple(4, "Домашняя работа", null),
            ), // 4.50 — пограничная 5
            "geo" to listOf(
                Triple(4, "Самостоятельная работа", "Не хватило обоснования признака подобия"),
                Triple(5, "Теоретический опрос", null),
                Triple(4, "Контрольная работа", null),
                Triple(4, "Работа на уроке", null),
                Triple(5, "Задача у доски", "Красивое дополнительное построение"),
            ), // 4.40 — шанс на 5!
            "phy" to listOf(
                Triple(5, "Лабораторная работа", "Точный расчёт погрешностей"),
                Triple(5, "Контрольная работа", "Задачи повышенной сложности решены верно"),
                Triple(5, "Устный ответ", null),
                Triple(4, "Тест", "Повторить формулу КПД"),
                Triple(5, "Работа на уроке", null),
            ), // уверенная 5
            "inf" to listOf(
                Triple(5, "Практическая работа", "Чистый код и все тесты пройдены"),
                Triple(5, "Контрольная работа", null),
                Triple(5, "Проект", "Отличная защита алгоритма"),
                Triple(5, "Тест", null),
            ), // уверенная 5
            "rus" to listOf(
                Triple(4, "Диктант", "Две пунктуационные ошибки"),
                Triple(4, "Сочинение", "Хорошая аргументация, есть речевые недочёты"),
                Triple(3, "Самостоятельная работа", "Повторить чередующиеся гласные в корне"),
                Triple(5, "Тест", null),
                Triple(4, "Устный ответ", null),
            ), // 4.00
            "lit" to listOf(
                Triple(5, "Устный ответ", "Глубокий анализ образа героя"),
                Triple(5, "Сочинение", null),
                Triple(4, "Наизусть", "Небольшая пауза в третьей строфе"),
                Triple(5, "Работа на уроке", null),
            ),
            "his" to listOf(
                Triple(4, "Контрольная работа", "Хорошее знание хронологии"),
                Triple(5, "Доклад", "Интересный разбор источников"),
                Triple(3, "Работа с картой", "Перепутал даты двух походов"),
                Triple(4, "Устный ответ", null),
            ),
            "soc" to listOf(
                Triple(5, "Тест", null),
                Triple(4, "Эссе", "Убедительная позиция"),
                Triple(5, "Устный ответ", null),
            ),
            "eng" to listOf(
                Triple(4, "Аудирование", null),
                Triple(5, "Диалог", "Свободная речь без ошибок"),
                Triple(4, "Словарный диктант", null),
                Triple(5, "Чтение и перевод", null),
                Triple(4, "Грамматический тест", "Обратить внимание на Present Perfect"),
            ),
            "che" to listOf(
                Triple(4, "Практическая работа", null),
                Triple(3, "Самостоятельная работа", "Ошибки в коэффициентах ОВР"),
                Triple(4, "Устный ответ", null),
                Triple(5, "Лабораторная работа", "Аккуратное оформление протокола"),
            ),
            "bio" to listOf(
                Triple(5, "Тест", null),
                Triple(4, "Работа на уроке", null),
                Triple(5, "Презентация", null),
            ),
            "geg" to listOf(
                Triple(5, "Контурные карты", null),
                Triple(5, "Устный ответ", null),
                Triple(4, "Тест", null),
            ),
            "pe" to listOf(
                Triple(5, "Норматив", "Отличный результат"),
                Triple(5, "Работа на уроке", null),
            ),
        )

        val grades = mutableListOf<Grade>()
        val today = anchorDate
        gradeSets.entries.forEachIndexed { sIdx, (key, entries) ->
            val subject = subjects.getValue(key)
            entries.forEachIndexed { gIdx, (baseValue, workType, comment) ->
                val adjustedValue = when {
                    seedOffset == 0 -> baseValue
                    gIdx % 3 == 0 && baseValue < 5 -> baseValue + 1
                    else -> baseValue
                }
                val daysBack = ((entries.size - gIdx) * 3 + (sIdx % 3)) % 24
                val gradeDate = adjustToSchoolDay(today.minusDays(daysBack.toLong()))
                val weight = when (workType) {
                    "Контрольная работа" -> 2.0
                    "Лабораторная работа", "Диктант", "Самостоятельная работа", "Проверочная работа" -> 1.5
                    else -> 1.0
                }
                grades += Grade(
                    id = "grade-$studentId-$periodId-$key-$gIdx",
                    subjectId = subject.id,
                    subjectName = subject.name,
                    lessonId = null,
                    date = gradeDate,
                    value = adjustedValue,
                    rawValue = adjustedValue.toString(),
                    weight = weight,
                    workType = workType,
                    comment = comment,
                    periodId = periodId,
                    isAttendanceMark = false,
                )
            }
        }

        // Пара отметок посещаемости (не влияют на средний балл)
        val absentDate = adjustToSchoolDay(today.minusDays(5))
        grades += Grade(
            id = "att-$studentId-$periodId-1",
            subjectId = "phy",
            subjectName = subjects.getValue("phy").name,
            date = absentDate,
            value = null,
            rawValue = "н",
            weight = 1.0,
            workType = "Посещаемость",
            comment = "Неявка на урок",
            periodId = periodId,
            isAttendanceMark = true,
        )
        grades += Grade(
            id = "att-$studentId-$periodId-2",
            subjectId = "rus",
            subjectName = subjects.getValue("rus").name,
            date = adjustToSchoolDay(today.minusDays(11)),
            value = null,
            rawValue = "б",
            weight = 1.0,
            workType = "Посещаемость",
            comment = "По болезни (справка предоставлена)",
            periodId = periodId,
            isAttendanceMark = true,
        )

        return grades.sortedWith(compareByDescending<Grade> { it.date }.thenBy { it.subjectName })
    }

    private fun buildHomeworkForLesson(
        studentId: String,
        lessonId: String,
        date: LocalDate,
        subject: SubjectDef,
    ): Homework? {
        if (subject.id == "pe") return null
        val text = when (subject.id) {
            "alg" -> "Учебник: № 412 (а, б), № 415, № 418. Повторить формулы квадратного трёхчлена."
            "geo" -> "Пункт 62, выучить доказательство теоремы, задачи № 552, № 556 с чертежом."
            "phy" -> "§ 28–29, решить задачи 14.3 и 14.7 из сборника Лукашика. Подготовиться к краткому тесту."
            "inf" -> "Решить 3 задачи на динамическое программирование на платформе: https://informatics.msk.ru"
            "rus" -> "Упражнение 248 (списать, расставить знаки препинания, выделить грамматические основы)."
            "lit" -> "Прочитать главы IV–V, выписать 5 ключевых цитат для характеристики главного героя."
            "his" -> "§ 17, заполнить таблицу реформ в тетради. Повторить даты для проверочной работы."
            "soc" -> "§ 11, ответить письменно на вопросы 2 и 4 после параграфа."
            "eng" -> "Workbook: p. 44 ex. 1–3, выучить новые слова из модуля 5b."
            "che" -> "§ 22, уравнять 4 реакции из файла с заданием методом электронного баланса."
            "bio" -> "§ 19, зарисовать схему строения клетки и подписать органоиды."
            "geg" -> "Нанести на контурную карту крупные промышленные центры Северо-Запада РФ."
            else -> "Повторить конспект предыдущего урока."
        }
        val attachments = when (subject.id) {
            "che" -> listOf(
                Attachment("att-che-1", "Варианты_ОВР_9кл.pdf", "https://dnevnik2.petersburgedu.ru/files/ovr_9.pdf", 248_320L),
            )
            "inf" -> listOf(
                Attachment("att-inf-1", "Разбор_задач_ДП.pdf", "https://dnevnik2.petersburgedu.ru/files/dp_notes.pdf", 512_000L),
                Attachment("att-inf-2", "Тесты_ввод_вывод.zip", "https://dnevnik2.petersburgedu.ru/files/tests_dp.zip", 84_500L),
            )
            "his" -> listOf(
                Attachment("att-his-1", "Шаблон_таблицы_реформ.docx", "https://dnevnik2.petersburgedu.ru/files/reforms.docx", 42_100L),
            )
            else -> emptyList()
        }
        return Homework(
            id = "hw-$studentId-$date-${subject.id}",
            subjectId = subject.id,
            subjectName = subject.name,
            lessonId = lessonId,
            date = date,
            text = text,
            attachments = attachments,
            isCompleted = false,
            isPersonal = false,
        )
    }

    private fun topicFor(subjectKey: String, seed: Int): String = when (subjectKey) {
        "alg" -> listOf("Квадратные неравенства", "Метод интервалов", "Системы уравнений второй степени")[seed % 3]
        "geo" -> listOf("Подобные треугольники", "Средняя линия треугольника", "Пропорциональные отрезки")[seed % 3]
        "phy" -> listOf("Закон сохранения импульса", "Работа и мощность", "Реактивное движение")[seed % 3]
        "inf" -> listOf("Динамическое программирование", "Поиск в ширину (BFS)", "Структуры данных: стек и очередь")[seed % 3]
        "rus" -> listOf("Сложноподчинённые предложения", "Тире в бессоюзном предложении", "Знаки препинания при вводных словах")[seed % 3]
        "lit" -> listOf("Образ Петербурга в лирике", "Анализ ключевой сцены", "Творческий замысел романа")[seed % 3]
        "his" -> listOf("Великие реформы XIX века", "Внешняя политика Российской империи", "Общественные движения")[seed % 3]
        "soc" -> listOf("Политические режимы", "Правовое государство", "Избирательные системы")[seed % 3]
        "eng" -> listOf("Present Perfect Continuous", "Technology and Science", "Reading & Discussion")[seed % 3]
        "che" -> listOf("Окислительно-восстановительные реакции", "Электролитическая диссоциация", "Свойства серной кислоты")[seed % 3]
        "bio" -> listOf("Деление клетки. Митоз", "Строение ДНК", "Основы генетики")[seed % 3]
        "geg" -> listOf("Северо-Западный экономический район", "Транспортный комплекс России", "Топливная промышленность")[seed % 3]
        "pe" -> listOf("Волейбол: приём и подача", "Лёгкая атлетика: эстафета", "Общая физическая подготовка")[seed % 3]
        else -> "Обобщающий урок"
    }

    private fun adjustToSchoolDay(date: LocalDate): LocalDate = when (date.dayOfWeek) {
        DayOfWeek.SUNDAY -> date.minusDays(2)
        else -> date
    }

    private suspend fun pause() {
        if (simulatedDelayMillis > 0) delay(simulatedDelayMillis)
    }
}
