package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.provider.spb.api.SpbEndpoints

internal object SpbGradesMapper {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")
    private val FINAL_KEYWORDS = listOf("итогов", "четверт", "полугод", "годов", "триместр", "экзамен", "за год")
    private val NON_FINAL_WORK_KEYWORDS = listOf("контрольн", "тест", "пробн", "подготовк", "самостоятельн", "проверочн", "диктант")

    private fun isFinalEstimate(typeCode: String, workType: String?): Boolean {
        if (typeCode.isNotBlank()) return typeCode in SpbEndpoints.FINAL_ESTIMATE_TYPE_CODES
        val lower = workType?.lowercase(RU_LOCALE).orEmpty()
        if (lower.isBlank()) return false
        if (NON_FINAL_WORK_KEYWORDS.any { it in lower }) return false
        return FINAL_KEYWORDS.any { it in lower }
    }

    fun parseGradesJson(
        raw: String,
        fallbackPeriodId: String? = null,
        studentId: String = "",
        occurrences: MutableMap<String, Int> = mutableMapOf(),
    ): List<Grade> {
        val items = SpbJsonHelpers.extractItems(raw)
        return items.mapNotNull { row ->
            parseGradeObject(
                row = row,
                studentId = studentId,
                fallbackSubjectId = "",
                fallbackSubjectName = "",
                fallbackLessonId = null,
                fallbackDate = null,
                fallbackPeriodId = fallbackPeriodId,
                occurrences = occurrences,
            )
        }
    }

    fun parseFinalGradesJson(raw: String, fallbackPeriodId: String): List<FinalGrade> {
        val items = SpbJsonHelpers.extractItems(raw)
        val result = mutableListOf<FinalGrade>()
        for (row in items) {
            with(SpbJsonHelpers) {
                val code = row.pickStr("estimate_type_code", "type_code")
                val workType = row.pickStr("estimate_type_name", "type_name", "work_type", "type")
                val isFinal = isFinalEstimate(code, workType)
                val hasExplicitFinal = row.containsKey("period_id") && !row.containsKey("estimate_type_name")
                if (!isFinal && !hasExplicitFinal) return@with

                val rawValue = row.pickStr("estimate_value_name", "value_name", "value", "mark")
                if (rawValue.isBlank()) return@with
                val subjectName = row.pickStr("subject_name", "subject").ifBlank { "Предмет" }
                val subjectId = row.pickStr("subject_id").ifBlank { stableId("subj", subjectName) }
                val numeric = parseNumericGrade(rawValue)
                val date = SpbDateParser.parseDate(row.pickStr("date", "date_estimate"))
                val explicitPeriodId = row.pickStr("period_id").takeIf { it.isNotBlank() && it != "0" }
                val isYearlyType = code in SpbEndpoints.YEARLY_FINAL_ESTIMATE_TYPE_CODES
                val pId = when {
                    explicitPeriodId != null -> explicitPeriodId
                    isYearlyType && date != null -> {
                        val endYear = if (date.monthValue >= 9) date.year + 1 else date.year
                        "arch_${endYear - 1}_year"
                    }
                    else -> fallbackPeriodId
                }
                result += FinalGrade(
                    subjectId = subjectId,
                    subjectName = subjectName,
                    periodId = pId,
                    value = numeric,
                    rawValue = normalizeRawMark(rawValue, numeric),
                    date = date,
                    estimateTypeCode = code.takeIf { it.isNotBlank() },
                    estimateTypeName = workType.takeIf { it.isNotBlank() },
                )
            }
        }
        return result
    }

    fun parseGradeObject(
        row: JsonObject,
        studentId: String,
        fallbackSubjectId: String,
        fallbackSubjectName: String,
        fallbackLessonId: String?,
        fallbackDate: LocalDate?,
        fallbackPeriodId: String?,
        occurrences: MutableMap<String, Int>,
    ): Grade? = with(SpbJsonHelpers) {
        val typeCode = row.pickStr("estimate_type_code", "type_code")
        val code = typeCode.ifBlank { row.pickStr("estimate_value_code", "estimate_code", "code") }
        val rawValueInput = row.pickStr("estimate_value_name", "value_name", "value", "mark", "estimate_value")
        val date = SpbDateParser.parseDate(row.pickStr("date", "date_estimate", "lesson_date")) ?: fallbackDate ?: return null
        val subjectName = row.pickStr("subject_name", "subject").ifBlank { fallbackSubjectName }.ifBlank { "Предмет" }
        val subjectId = row.pickStr("subject_id").ifBlank { fallbackSubjectId }.ifBlank { stableId("subj", subjectName) }
        val workType = row.pickStr(
            "estimate_type_name",
            "control_work_type_name",
            "type_name",
            "work_type",
            "work_type_name",
            "type",
        ).takeIf { it.isNotBlank() }
        val comment = row.pickStr("estimate_comment", "comment", "note", "teacher_comment", "remark").takeIf { it.isNotBlank() }
        val rawLessonId = row.pickStr("lesson_id").takeIf { it.isNotBlank() && it != "0" } ?: fallbackLessonId
        val weight = row.pickStr("weight", "estimate_weight", "rate", "coefficient")
            .replace(',', '.')
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: 1.0
        val periodId = row.pickStr("period_id").takeIf { it.isNotBlank() && it != "0" } ?: fallbackPeriodId

        if (isFinalEstimate(typeCode, workType)) {
            return null
        }

        val lowerComment = comment?.lowercase(RU_LOCALE).orEmpty()
        val (numeric, rawDisplay, isAttendance) = when (code) {
            SpbEndpoints.ABSENCE_CODE -> {
                val mark = when {
                    "болезн" in lowerComment -> "б"
                    "уважительн" in lowerComment -> "уп"
                    else -> "н"
                }
                Triple(null, mark, true)
            }
            SpbEndpoints.LATE_CODE -> Triple(null, "о", true)
            else -> {
                val lowerRaw = rawValueInput.trim().lowercase(RU_LOCALE)
                val lowerType = workType?.lowercase(RU_LOCALE).orEmpty()
                when {
                    lowerRaw.startsWith("замечан") || lowerRaw == "!" || lowerType.startsWith("замечан") ->
                        Triple(null, "!", true)
                    lowerRaw in setOf("б", "болезнь", "бол") || lowerRaw.startsWith("по болезн") || "болезн" in lowerComment && lowerRaw == "н" ->
                        Triple(null, "б", true)
                    lowerRaw in setOf("уп", "у/п", "ув", "уваж") || "уважительн" in lowerRaw || ("уважительн" in lowerComment && lowerRaw == "н") ->
                        Triple(null, "уп", true)
                    lowerRaw in setOf("о", "оп", "опозд", "опоздание") ->
                        Triple(null, "о", true)
                    lowerRaw in setOf("н", "н/б", "нб", "неявка", "отсутств") ->
                        Triple(null, "н", true)
                    rawValueInput.isBlank() -> return null
                    else -> {
                        val num = parseNumericGrade(rawValueInput)
                        Triple(num, normalizeRawMark(rawValueInput, num), num == null)
                    }
                }
            }
        }

        val rawId = row.pickStr("id", "estimate_id")
        val gradeId = if (rawId.isNotBlank() && rawId != "0") {
            rawId
        } else {
            val seed = "$studentId|$date|$subjectId|$rawLessonId|$rawDisplay|$workType"
            val occurrence = occurrences.getOrDefault(seed, 0)
            occurrences[seed] = occurrence + 1
            stableId("grd", "$seed|$occurrence")
        }

        return Grade(
            id = gradeId,
            subjectId = subjectId,
            subjectName = subjectName,
            lessonId = rawLessonId,
            date = date,
            value = numeric,
            rawValue = rawDisplay,
            weight = weight,
            workType = workType,
            comment = comment,
            periodId = periodId,
            isAttendanceMark = isAttendance,
        )
    }
}
