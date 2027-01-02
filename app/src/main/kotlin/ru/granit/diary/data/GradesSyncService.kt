package ru.granit.diary.data

import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.mapper.toEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

/**
 * Синхронизация текущих и годовых итоговых оценок за период с учётом индивидуальных весов.
 */
internal class GradesSyncService(
    private val appStateStore: ru.granit.diary.core.storage.prefs.AppStateStore,
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
    private val preferencesStore: UserPreferencesStore,
    private val isFresh: suspend (key: String, ttlMillis: Long) -> Boolean,
    private val recordSuccess: suspend (key: String) -> Unit,
    private val recordError: suspend (error: DiaryError, key: String) -> Unit,
    private val applyWeights: (ru.granit.diary.core.model.entity.Grade, Map<String, Double>, Map<String, Double>, Boolean) -> ru.granit.diary.core.model.entity.Grade,
    private val ttlGradesMs: Long,
    private val ttlYearlyFinalsMs: Long,
) {
    suspend fun syncGrades(
        provider: PortalProvider,
        studentId: String,
        period: Period,
        detectNewGrades: Boolean,
        force: Boolean,
    ): SyncGradesResult {
        val key = "grades:$studentId:${period.id}"
        if (!force && isFresh(key, ttlGradesMs)) {
            return SyncGradesResult(error = null, newGrades = emptyList(), skippedAsFresh = true)
        }
        val source = provider.remoteSource
        val from = period.startDate.toEpochDay()
        val to = period.endDate.toEpochDay()
        val initialized = appStateStore.hasLoadedGrades(studentId, from, to)
        val previousIds = if (detectNewGrades) {
            database.gradeDao().getGradeIdsInRange(
                studentId, from, to,
            ).toSet()
        } else {
            emptySet()
        }

        val result = source.fetchGrades(studentId, period.id, period.startDate, period.endDate)
        return when (result) {
            is DiaryResult.Success -> {
                val incoming = result.data.filter { it.date.toEpochDay() in from..to }
                val prefs = preferencesStore.getPreferences()
                val overrides = userDatabase.gradeWeightDao().getAll(provider.descriptor.id, studentId).associate { it.gradeId to it.weight }
                val weightedIncoming = incoming.map { applyWeights(it, overrides, prefs.workTypeWeights, prefs.useDefaultTypeWeights) }
                val newNumeric = if (detectNewGrades && (initialized || previousIds.isNotEmpty())) {
                    weightedIncoming.filter { it.id !in previousIds && it.isNumeric }
                } else {
                    emptyList()
                }
                val newRemarks = if (detectNewGrades && (initialized || previousIds.isNotEmpty())) {
                    weightedIncoming.filter { it.id !in previousIds && it.isRemark }
                } else {
                    emptyList()
                }
                database.gradeDao().replaceInRange(
                    studentId = studentId,
                    fromEpochDay = from,
                    toEpochDay = to,
                    items = incoming.map { it.toEntity(studentId, fallbackPeriodId = period.id) },
                )
                if (!initialized) appStateStore.markGradesLoaded(studentId, from, to)
                if (provider.descriptor.capabilities.supportsFinalGrades && !period.id.startsWith("arch_")) {
                    val finalsResult = source.fetchFinalGrades(
                        studentId = studentId,
                        periodId = period.id,
                        from = period.startDate,
                        to = period.endDate,
                    )
                    if (finalsResult is DiaryResult.Failure) {
                        recordError(finalsResult.error, key)
                        return SyncGradesResult(finalsResult.error, newNumeric, newRemarks)
                    }
                    if (finalsResult is DiaryResult.Success) {
                        database.gradeDao().replaceFinalForPeriod(
                            studentId = studentId,
                            periodId = period.id,
                            items = finalsResult.data.map { it.toEntity(studentId) },
                        )
                    }
                }
                recordSuccess(key)
                SyncGradesResult(error = null, newGrades = newNumeric, newRemarks = newRemarks)
            }
            is DiaryResult.Failure -> {
                recordError(result.error, key)
                SyncGradesResult(error = result.error, newGrades = emptyList())
            }
        }
    }

    suspend fun syncYearlyFinalGrades(
        provider: PortalProvider,
        studentId: String,
        force: Boolean,
    ): DiaryResult<List<FinalGrade>> {
        val key = "yearly_finals:$studentId"
        if (!force && isFresh(key, ttlYearlyFinalsMs)) {
            return DiaryResult.Success(emptyList())
        }
        if (!provider.descriptor.capabilities.supportsFinalGrades) {
            return DiaryResult.Success(emptyList())
        }
        val result = provider.remoteSource.fetchYearlyFinalGrades(studentId)
        if (result is DiaryResult.Success) {
            database.gradeDao().replaceYearlyFinalGrades(
                studentId = studentId,
                items = result.data.map { it.toEntity(studentId) },
            )
            recordSuccess(key)
        } else if (result is DiaryResult.Failure) {
            recordError(result.error, key)
        }
        return result
    }
}
