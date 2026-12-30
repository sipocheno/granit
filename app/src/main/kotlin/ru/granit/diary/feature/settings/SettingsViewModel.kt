package ru.granit.diary.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellSlot
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.BuildConfig
import ru.granit.diary.data.AppUpdateInfo
import ru.granit.diary.data.BackupZipHelper
import ru.granit.diary.data.ConfigExchangeHelper
import ru.granit.diary.data.CrashReporter
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.LocalPhotoStore
import ru.granit.diary.data.NotesMarkdownExporter
import ru.granit.diary.data.PdfSubjectRow
import ru.granit.diary.data.ScheduleImageOrientation
import ru.granit.diary.data.SchedulePdfExporter
import ru.granit.diary.data.SessionBackupCrypto
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.data.UpdateManager
import ru.granit.diary.data.WallpaperOptions
import ru.granit.diary.data.WallpaperTheme
import java.io.File
import ru.granit.diary.sync.EveningDigestScheduler
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SyncScheduler
import ru.granit.diary.widget.WidgetDataReader
import ru.granit.diary.widget.WidgetUpdater

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val activeStudent: Student? = null,
    val subjects: List<SubjectOption> = emptyList(),
    val bellProfileDates: Map<Long, String> = emptyMap(),
    val workTypes: List<String> = WorkTypeWeights.DEFAULT_WORK_TYPES,
    val isDemoMode: Boolean = false,
    val sessionExpired: Boolean = false,
    val cacheClearedSignal: Boolean = false,
    val loggedOutSignal: Boolean = false,
    val statusMessage: String? = null,
    val pendingExport: ExportedFile? = null,
    val exportingKey: String? = null,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val updateDownloadProgress: Int? = null,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val photoStorageCount: Int = 0,
    val photoStorageBytes: Long = 0L,
    val backupZipProgress: Int? = null,
    val lastCrashPreview: String? = null,
    val activePortal: PortalDescriptor? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val updateManager: UpdateManager,
) : ViewModel() {

    private val _cacheCleared = MutableStateFlow(false)
    private val _loggedOut = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _pendingExport = MutableStateFlow<ExportedFile?>(null)
    private val _exportingKey = MutableStateFlow<String?>(null)
    private val _backupZipProgress = MutableStateFlow<Int?>(null)
    private val _photoStats = MutableStateFlow(LocalPhotoStore.storageSummary(appContext))
    private val _lastCrashPreview = MutableStateFlow<String?>(null)
    private val _activePortal = MutableStateFlow<PortalDescriptor?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _lastCrashPreview.value = CrashReporter.readLastCrash(appContext)
        }
        viewModelScope.launch {
            repository.sessionFlow.collect {
                _activePortal.value = repository.activePortalDescriptor()
            }
        }
    }

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)
    private val workTypesFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeDistinctWorkTypes(sid)
    }
    private val subjectsFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeSubjects(sid)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesStore.preferencesFlow,
        repository.sessionFlow,
        combine(repository.observeStudents(), subjectsFlow, repository.observeBellProfileDates()) { st, sb, bd ->
            Triple(st, sb, bd)
        },
        workTypesFlow,
        combine(
            repository.observeSyncStatus(),
            combine(_cacheCleared, _loggedOut) { c, l -> c to l },
            combine(_statusMessage, _pendingExport, _exportingKey, _photoStats, _backupZipProgress) { m, exp, ek, ps, zp ->
                Quint(m, exp, ek, ps, zp)
            },
            combine(updateManager.state, _lastCrashPreview, _activePortal) { u, cr, portal -> Triple(u, cr, portal) },
        ) { sync, (c, l), q, (upd, crash, portal) ->
            SettingsSignals(
                sessionExpired = sync.lastError is DiaryError.SessionExpired,
                cacheCleared = c,
                loggedOut = l,
                statusMessage = q.first ?: upd.statusMessage,
                pendingExport = q.second,
                exportingKey = q.third,
                photoStats = q.fourth,
                backupZipProgress = q.fifth,
                isCheckingUpdate = upd.isChecking,
                availableUpdate = upd.availableUpdate,
                updateDownloadProgress = upd.downloadProgress,
                lastCrashPreview = crash,
                activePortal = portal,
            )
        },
    ) { prefs, session, (students, subjects, bellDates), discoveredTypes, signals ->
        val activeStudent = students.firstOrNull { it.id == session?.selectedStudentId }
            ?: students.firstOrNull()
        SettingsUiState(
            preferences = prefs,
            activeStudent = activeStudent,
            subjects = subjects,
            bellProfileDates = bellDates,
            workTypes = WorkTypeWeights.mergeWorkTypeNames(discoveredTypes),
            isDemoMode = session?.isDemoMode == true,
            sessionExpired = signals.sessionExpired,
            cacheClearedSignal = signals.cacheCleared,
            loggedOutSignal = signals.loggedOut,
            statusMessage = signals.statusMessage,
            pendingExport = signals.pendingExport,
            exportingKey = signals.exportingKey,
            isCheckingUpdate = signals.isCheckingUpdate,
            availableUpdate = signals.availableUpdate,
            updateDownloadProgress = signals.updateDownloadProgress,
            photoStorageCount = signals.photoStats.first,
            photoStorageBytes = signals.photoStats.second,
            backupZipProgress = signals.backupZipProgress,
            lastCrashPreview = signals.lastCrashPreview,
            activePortal = signals.activePortal,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesStore.setThemeMode(mode)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setDynamicColorEnabled(enabled) }
    }

    fun setGradeColorScheme(scheme: GradeColorScheme) {
        viewModelScope.launch {
            preferencesStore.setGradeColorScheme(scheme)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setColorblindShapes(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setColorblindShapesEnabled(enabled)
        }
    }

    fun setRoundingThreshold(threshold: Double) {
        viewModelScope.launch { preferencesStore.setRoundingThreshold(threshold.coerceIn(4.01, 4.99)) }
    }

    fun sendTestNotification() {
        val ok = NotificationHelper(appContext).showTestNotification()
        _statusMessage.value = if (ok) {
            "Тестовое уведомление отправлено"
        } else {
            "Нет разрешения на уведомления — включите его в настройках системы"
        }
    }

    fun openBatteryOptimizationSettings() {
        val pkgUri = "package:${appContext.packageName}".toUri()
        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(intent)
        } catch (_: Exception) {
            _statusMessage.value = "Не удалось открыть настройки приложения"
        }
    }

    fun setWeekLength(days: Int) {
        viewModelScope.launch {
            preferencesStore.setShowSunday(days == 7)
            preferencesStore.setWeekDays(if (days >= 6) 6 else 5)
        }
    }

    fun setAutoSwitchMinutes(minutes: Int) {
        viewModelScope.launch { preferencesStore.setAutoSwitchTomorrowMinutes(minutes) }
    }

    fun setAdvancedMode(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAdvancedModeEnabled(enabled) }
    }

    fun setWorkTypeWeight(workType: String, weight: Double?) {
        viewModelScope.launch {
            preferencesStore.setWorkTypeWeight(workType, weight)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun resetWorkTypeWeights() {
        viewModelScope.launch {
            preferencesStore.resetWorkTypeWeights()
            WidgetUpdater.refreshAll(appContext)
            _statusMessage.value = "Коэффициенты по типам работ сброшены"
        }
    }

    fun setCustomBellsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setCustomBellsEnabled(enabled)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun applyBellPreset(slots: List<BellSlot>) {
        viewModelScope.launch {
            preferencesStore.setCustomBells(slots)
            preferencesStore.setCustomBellsEnabled(true)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun shiftBellSlot(number: Int, deltaMinutes: Int) {
        viewModelScope.launch {
            val current = preferencesStore.getPreferences().customBells.toMutableList()
            val idx = current.indexOfFirst { it.number == number }
            if (idx < 0) return@launch
            val slot = current[idx]
            val duration = (slot.endMinutes - slot.startMinutes).coerceIn(25, 60)
            val newStart = (slot.startMinutes + deltaMinutes).coerceIn(7 * 60, 22 * 60)
            current[idx] = slot.copy(startMinutes = newStart, endMinutes = (newStart + duration).coerceAtMost(23 * 60))
            preferencesStore.setCustomBells(current)
            preferencesStore.setCustomBellsEnabled(true)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setNotificationsEnabled(enabled)
            val interval = preferencesStore.getPreferences().syncIntervalMinutes
            SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = interval)
        }
    }

    fun setNotifyNewGrades(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyNewGrades(enabled) }
    }

    fun setNotifyGradeMaxValue(maxValue: Int?) {
        viewModelScope.launch { preferencesStore.setNotifyGradeMaxValue(maxValue) }
    }

    fun setBellDurations(lessonMinutes: Int, breakMinutes: Int) {
        viewModelScope.launch {
            val prefs = preferencesStore.getPreferences()
            val firstStart = prefs.customBells.firstOrNull()?.startMinutes ?: (9 * 60)
            val safeLesson = lessonMinutes.coerceIn(25, 60)
            val safeBreak = breakMinutes.coerceIn(5, 30)
            val generated = BellPresets.generate(
                firstStartMinutes = firstStart,
                lessonDurationMinutes = safeLesson,
                breakDurationMinutes = safeBreak,
                count = prefs.customBells.size.coerceAtLeast(8),
            )
            preferencesStore.setCustomBellDurations(safeLesson, safeBreak)
            preferencesStore.setCustomBells(generated)
            preferencesStore.setCustomBellsEnabled(true)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun setQuietHours(startMinutes: Int, endMinutes: Int) {
        viewModelScope.launch { preferencesStore.setQuietHours(startMinutes, endMinutes) }
    }

    fun setWidgetShowOnlyUndoneHomework(onlyUndone: Boolean) {
        viewModelScope.launch {
            preferencesStore.setWidgetShowOnlyUndoneHomework(onlyUndone)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setNotifyRemarks(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyRemarks(enabled) }
    }

    fun setNotifyNewHomework(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyNewHomework(enabled) }
    }

    fun setNotifyScheduleChanges(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyScheduleChanges(enabled) }
    }

    fun setEveningDigest(enabled: Boolean, minutes: Int? = null) {
        viewModelScope.launch {
            preferencesStore.setEveningDigest(enabled, minutes)
            val prefs = preferencesStore.getPreferences()
            EveningDigestScheduler.schedule(appContext, prefs.eveningDigestEnabled, prefs.eveningDigestMinutes)
        }
    }

    fun setLessonTimerAccentArgb(argb: Int) {
        viewModelScope.launch {
            preferencesStore.setLessonTimerAccentArgb(argb)
            val prefs = preferencesStore.getPreferences()
            if (prefs.liveLessonTimerEnabled) {
                val snap = WidgetDataReader.loadNextLesson()
                val progress = WidgetDataReader.computeCurrentLessonProgressPercent()
                if (snap.isInProgress || progress != null) {
                    NotificationHelper(appContext).updateLessonTimerNotification(snap, progress, argb)
                }
            }
        }
    }

    fun setLiveLessonTimer(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setLiveLessonTimerEnabled(enabled)
            val helper = NotificationHelper(appContext)
            if (enabled) {
                val snap = WidgetDataReader.loadNextLesson()
                val progress = WidgetDataReader.computeCurrentLessonProgressPercent()
                if (snap.isInProgress || progress != null) {
                    val accent = preferencesStore.getPreferences().lessonTimerAccentArgb
                    helper.updateLessonTimerNotification(snap, progress, accent)
                } else {
                    helper.cancelLessonTimerNotification()
                    _statusMessage.value = "Таймер включён — появится во время урока"
                }
                LessonAlarmScheduler.scheduleNext(appContext)
            } else {
                helper.cancelLessonTimerNotification()
            }
        }
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesStore.setSyncIntervalMinutes(minutes)
            val enabled = preferencesStore.getPreferences().notificationsEnabled
            SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = minutes)
        }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setQuietHoursEnabled(enabled) }
    }

    fun setQuietDuringLessons(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setQuietDuringLessonsEnabled(enabled) }
    }

    fun exportBackupZip() {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _exportingKey.value = "zip"
            _backupZipProgress.value = 0
            val exported = withContext(Dispatchers.IO) {
                val json = repository.exportBackupJson(studentId)
                BackupZipHelper.exportZip(appContext, json) { pct ->
                    _backupZipProgress.value = pct
                }
            }
            _backupZipProgress.value = null
            _exportingKey.value = null
            _pendingExport.value = exported
        }
    }

    fun importBackupZipFromUri(uri: Uri) {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _exportingKey.value = "zip_import"
            _backupZipProgress.value = 0
            val (jsonText, photosRestored) = withContext(Dispatchers.IO) {
                try {
                    BackupZipHelper.extractZip(appContext, uri) { pct ->
                        _backupZipProgress.value = pct
                    }
                } catch (_: Exception) {
                    null to 0
                }
            }
            _backupZipProgress.value = null
            _exportingKey.value = null
            if (jsonText.isNullOrBlank()) {
                _statusMessage.value = "Архив не содержит backup.json или повреждён"
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                repository.importBackupJson(studentId, jsonText)
            }
            _photoStats.value = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
            _statusMessage.value = res.fold(
                onSuccess = { count -> "Восстановлено записей: $count · фото: $photosRestored" },
                onFailure = { "Файл бэкапа повреждён или имеет неверный формат" },
            )
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun importNotesMarkdownFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                NotesMarkdownExporter.readFromUri(appContext, uri)
            }
            res.fold(
                onSuccess = { notes ->
                    if (notes.isEmpty()) {
                        _statusMessage.value = "В файле Markdown не найдено заметок"
                    } else {
                        repository.importLessonNotes(notes)
                        _statusMessage.value = "Импортировано заметок: ${notes.size}"
                    }
                },
                onFailure = {
                    _statusMessage.value = "Не удалось прочитать файл заметок Markdown"
                },
            )
        }
    }

    fun cleanupOrphanedPhotos() {
        viewModelScope.launch {
            val referenced = repository.observeAllPersonalAttachments()
                .firstOrNull().orEmpty()
                .map { it.localPath }
                .toSet()
            val removed = withContext(Dispatchers.IO) {
                LocalPhotoStore.deleteOrphanedPhotos(appContext, referenced)
            }
            _photoStats.value = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
            _statusMessage.value = if (removed > 0) {
                "Удалено неиспользуемых фото: $removed"
            } else {
                "Лишних файлов не найдено"
            }
        }
    }

    fun exportGradesPdf() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = "pdf"
            val exported = withContext(Dispatchers.IO) {
                val prefs = preferencesStore.getPreferences()
                val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
                val explicit = repository.selectedPeriodIdFlow.value
                val active = periods.firstOrNull { it.id == explicit }
                    ?: periods.firstOrNull { it.isCurrent }
                    ?: periods.firstOrNull()
                    ?: return@withContext null
                val grades = repository.observeGradesInRange(studentId, active.startDate, active.endDate)
                    .firstOrNull().orEmpty()
                if (grades.isEmpty()) return@withContext null
                val summary = GradeCalculator.summarize(grades, prefs.roundingThreshold)
                val rows = grades
                    .groupBy { it.subjectId }
                    .values
                    .map { list ->
                        val subjName = list.first().subjectName
                        val s = GradeCalculator.summarize(list, prefs.roundingThreshold)
                        val gText = list.filter { it.isNumeric }
                            .sortedBy { it.date }
                            .joinToString(" ") { it.rawValue }
                        PdfSubjectRow(subjName, s.average, s.projectedFinal, gText)
                    }
                    .sortedBy { it.subjectName }
                ExportManager.exportGradesPdf(
                    context = appContext,
                    studentName = student.shortName,
                    periodTitle = active.fullTitle,
                    overallAverage = summary.average,
                    roundingThreshold = prefs.roundingThreshold,
                    distribution = summary.distribution,
                    rows = rows,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет оценок за выбранный период для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportGradeCard(darkTheme: Boolean) {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = if (darkTheme) "card_dark" else "card_light"
            val exported = withContext(Dispatchers.IO) {
                val prefs = preferencesStore.getPreferences()
                val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
                val explicit = repository.selectedPeriodIdFlow.value
                val active = periods.firstOrNull { it.id == explicit }
                    ?: periods.firstOrNull { it.isCurrent }
                    ?: periods.firstOrNull()
                    ?: return@withContext null
                val grades = repository.observeGradesInRange(studentId, active.startDate, active.endDate)
                    .firstOrNull().orEmpty()
                if (grades.isEmpty()) return@withContext null
                val summary = GradeCalculator.summarize(grades, prefs.roundingThreshold)
                val rows = grades
                    .groupBy { it.subjectId }
                    .values
                    .map { list ->
                        val subjName = list.first().subjectName
                        val s = GradeCalculator.summarize(list, prefs.roundingThreshold)
                        PdfSubjectRow(subjName, s.average, s.projectedFinal, "")
                    }
                    .sortedBy { it.subjectName }
                ExportManager.exportGradeCardPng(
                    context = appContext,
                    studentName = student.shortName,
                    periodTitle = active.fullTitle,
                    overallAverage = summary.average,
                    rows = rows,
                    darkTheme = darkTheme,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет оценок за выбранный период для карточки"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportScheduleImage(orientation: ScheduleImageOrientation) {
        exportScheduleWallpaper(WallpaperOptions(orientation = orientation))
    }

    fun exportScheduleWallpaper(options: WallpaperOptions) {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = if (options.orientation == ScheduleImageOrientation.VERTICAL) "wp_v" else "wp_h"
            val exported = withContext(Dispatchers.IO) {
                val (byDate, weekLabel) = loadWeekLessonsForExport(studentId, options.useNextWeek)
                    ?: return@withContext null
                ExportManager.exportScheduleImagePng(
                    context = appContext,
                    lessonsByDate = byDate,
                    studentName = student.shortName,
                    weekLabel = weekLabel,
                    options = options,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = if (options.useNextWeek) {
                    "Нет уроков на следующей неделе для экспорта"
                } else {
                    "Нет уроков за текущую неделю для экспорта"
                }
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    /**
     * Загружает уроки на всю неделю (Пн–Вс) и автоматически включает субботу (и воскресенье),
     * если на них есть уроки — даже если в настройках выбран 5-дневный режим.
     */
    private suspend fun loadWeekLessonsForExport(
        studentId: String,
        useNextWeek: Boolean,
    ): Pair<LinkedHashMap<LocalDate, List<ru.granit.diary.core.model.entity.Lesson>>, String>? {
        val prefs = preferencesStore.getPreferences()
        val today = LocalDate.now()
        val baseMonday = DateFormatting.mondayOf(today).let { m ->
            if (today.dayOfWeek == java.time.DayOfWeek.SUNDAY) m.plusWeeks(1) else m
        }
        val monday = if (useNextWeek) baseMonday.plusWeeks(1) else baseMonday
        val sunday = monday.plusDays(6)
        val lessons = repository.getLessonsInRange(studentId, monday, sunday)
        if (lessons.isEmpty()) return null
        val saturday = monday.plusDays(5)
        val hasSaturdayLessons = lessons.any { it.date == saturday }
        val hasSundayLessons = lessons.any { it.date == sunday }
        val daysCount = when {
            prefs.showSunday || hasSundayLessons -> 7
            prefs.weekDays == 6 || hasSaturdayLessons -> 6
            else -> 5
        }
        val endDay = monday.plusDays((daysCount - 1).toLong())
        val byDate = linkedMapOf<LocalDate, List<ru.granit.diary.core.model.entity.Lesson>>()
        (0 until daysCount).forEach { offset ->
            val d = monday.plusDays(offset.toLong())
            byDate[d] = lessons.filter { it.date == d }.sortedBy { it.number }
        }
        val weekLabel = "${DateFormatting.dayMonthShort(monday)} — ${DateFormatting.dayMonthShort(endDay)}"
        return byDate to weekLabel
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setAutoCheckUpdatesEnabled(enabled)
        }
    }

    fun checkForUpdates() = updateManager.checkNow()

    fun downloadAndInstallUpdate() = updateManager.downloadAndInstall()

    fun cancelUpdateDownload() = updateManager.cancelDownload()

    fun skipAvailableUpdate() = updateManager.skipCurrentVersion()

    fun exportEncryptedSession(password: String) {
        viewModelScope.launch {
            val session = repository.getSession()
            if (session == null || !session.isAuthorized || session.isDemoMode) {
                _statusMessage.value = "Нет активной сессии портала для экспорта"
                return@launch
            }
            if (password.length < 4) {
                _statusMessage.value = "Пароль должен содержать минимум 4 символа"
                return@launch
            }
            val exported = withContext(Dispatchers.IO) {
                try {
                    val encrypted = SessionBackupCrypto.encrypt(session, password)
                    val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, "granit_session_${LocalDate.now()}.granit-session")
                    file.writeText(encrypted, Charsets.UTF_8)
                    val uri = androidx.core.content.FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
                    ExportManager.exportedFromUri(file, uri, "application/octet-stream", "Зашифрованная сессия")
                } catch (_: Exception) {
                    null
                }
            }
            if (exported == null) {
                _statusMessage.value = "Не удалось зашифровать и сохранить файл сессии"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun importEncryptedSession(uri: Uri, password: String) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (raw.isNullOrBlank()) {
                _statusMessage.value = "Не удалось прочитать файл сессии"
                return@launch
            }
            val decrypted = SessionBackupCrypto.decrypt(raw, password)
            decrypted.fold(
                onSuccess = { creds ->
                    repository.saveSession(creds)
                    creds.selectedStudentId?.let { sid ->
                        repository.bootstrapStudent(sid, force = true)
                    }
                    _statusMessage.value = "Сессия восстановлена — повторный вход не нужен"
                },
                onFailure = {
                    _statusMessage.value = "Неверный пароль или повреждённый файл сессии"
                },
            )
        }
    }

    fun setPendingExportAsWallpaper(flags: Int) {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                ExportManager.setWallpaperFromUri(appContext, exported.uri, flags)
            }
            _statusMessage.value = res.fold(
                onSuccess = { "Обои установлены" },
                onFailure = { "Не удалось установить обои" },
            )
        }
    }

    fun setMorningBriefing(enabled: Boolean, minutesBefore: Int? = null) {
        viewModelScope.launch {
            preferencesStore.setMorningBriefing(enabled, minutesBefore)
        }
    }

    fun setSaturdayProfileId(profileId: String?) {
        viewModelScope.launch {
            preferencesStore.setSaturdayProfileId(profileId)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    private var lastRemovedBellDate: Pair<LocalDate, String>? = null

    fun setBellProfileForDate(date: LocalDate, profileId: String?) {
        viewModelScope.launch {
            if (profileId == null) {
                val previous = uiState.value.bellProfileDates[date.toEpochDay()]
                if (previous != null) lastRemovedBellDate = date to previous
            }
            repository.setBellProfileForDate(date, profileId)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
            _statusMessage.value = if (profileId == null) {
                "Удалён профиль на ${DateFormatting.dayMonthShort(date)}"
            } else {
                "Профиль применён на ${DateFormatting.dayMonthShort(date)}"
            }
        }
    }

    fun undoRemoveBellProfileDate(): Boolean {
        val (date, profileId) = lastRemovedBellDate ?: return false
        lastRemovedBellDate = null
        setBellProfileForDate(date, profileId)
        return true
    }

    fun consumeRemovedBellProfileUndo(): Boolean = lastRemovedBellDate != null

    fun setBellProfileForToday(profileId: String?) = setBellProfileForDate(LocalDate.now(), profileId)

    fun togglePrioritySubject(subjectId: String) {
        viewModelScope.launch {
            preferencesStore.togglePrioritySubject(subjectId)
        }
    }

    fun setSubjectNotificationSound(subjectId: String, soundUri: String?) {
        viewModelScope.launch {
            preferencesStore.setSubjectNotificationSound(subjectId, soundUri)
            _statusMessage.value = if (soundUri.isNullOrBlank()) {
                "Восстановлен стандартный звук уведомлений"
            } else {
                "Звук уведомлений для предмета обновлён"
            }
        }
    }

    suspend fun renderWallpaperPreview(options: WallpaperOptions): android.graphics.Bitmap? =
        withContext(Dispatchers.IO) {
            val student = uiState.value.activeStudent ?: return@withContext null
            val (byDate, weekLabel) = loadWeekLessonsForExport(student.id, options.useNextWeek)
                ?: return@withContext null
            ExportManager.renderScheduleWallpaperBitmap(
                lessonsByDate = byDate,
                studentName = student.shortName,
                weekLabel = weekLabel,
                options = options,
            )
        }

    fun exportSchedulePdf() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = "sched_pdf"
            val exported = withContext(Dispatchers.IO) {
                val (byDate, weekLabel) = loadWeekLessonsForExport(studentId, useNextWeek = false)
                    ?: return@withContext null
                SchedulePdfExporter.exportToFile(appContext, byDate, student.shortName, weekLabel)
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет уроков за текущую неделю для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportSchoolConfig() {
        viewModelScope.launch {
            val exported = withContext(Dispatchers.IO) {
                val prefs = preferencesStore.getPreferences()
                ConfigExchangeHelper.exportToFile(appContext, prefs)
            }
            _pendingExport.value = exported
        }
    }

    fun importSchoolConfigFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                ConfigExchangeHelper.readFromUri(appContext, uri)
            }
            applyImportedSchoolConfig(res)
        }
    }

    suspend fun generateSchoolConfigQr(): Result<android.graphics.Bitmap> =
        withContext(Dispatchers.Default) {
            val prefs = preferencesStore.getPreferences()
            ru.granit.diary.data.ConfigQrHelper.renderQrBitmap(prefs)
        }

    fun importSchoolConfigFromQrUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                ru.granit.diary.data.ConfigQrHelper.decodeFromUri(appContext, uri)
            }
            applyImportedSchoolConfig(res, errorText = "QR-код с настройками школы не распознан")
        }
    }

    fun importSchoolConfigFromQrBitmap(bitmap: android.graphics.Bitmap) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                ru.granit.diary.data.ConfigQrHelper.decodeFromBitmap(bitmap)
            }
            applyImportedSchoolConfig(res, errorText = "QR-код с настройками школы не распознан")
        }
    }

    private suspend fun applyImportedSchoolConfig(
        res: Result<ru.granit.diary.data.SharedSchoolConfig>,
        errorText: String = "Не удалось прочитать файл настроек школы",
    ) {
        res.fold(
            onSuccess = { cfg ->
                if (cfg.roundingThreshold.isFinite()) {
                    preferencesStore.setRoundingThreshold(cfg.roundingThreshold.coerceIn(4.01, 4.99))
                }
                preferencesStore.resetWorkTypeWeights()
                cfg.workTypeWeights.forEach { (k, v) ->
                    if (v.isFinite() && v > 0.0) {
                        preferencesStore.setWorkTypeWeight(k, v)
                    }
                }
                if (cfg.bellProfiles.isNotEmpty()) {
                    preferencesStore.saveBellProfiles(cfg.bellProfiles)
                }
                if (cfg.customBells.isNotEmpty()) {
                    preferencesStore.setCustomBells(cfg.customBells)
                }
                preferencesStore.setCustomBellsEnabled(cfg.customBellsEnabled)
                preferencesStore.setCustomBellDurations(cfg.customBellDurationMinutes, cfg.customBreakDurationMinutes)
                preferencesStore.setSaturdayProfileId(cfg.saturdayProfileId)
                WidgetUpdater.refreshAll(appContext)
                LessonAlarmScheduler.scheduleNext(appContext)
                _statusMessage.value = "Настройки звонков и весов импортированы"
            },
            onFailure = {
                _statusMessage.value = errorText
            },
        )
    }

    fun exportNotesMarkdown() {
        viewModelScope.launch {
            val exported = withContext(Dispatchers.IO) {
                val notes = repository.observeLessonNoteEntities().firstOrNull().orEmpty()
                NotesMarkdownExporter.exportToFile(appContext, notes)
            }
            _pendingExport.value = exported
        }
    }

    fun exportScheduleIcs() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            val exported = withContext(Dispatchers.IO) {
                val monday = DateFormatting.mondayOf(LocalDate.now())
                val lessons = repository.getLessonsInRange(studentId, monday.minusWeeks(1), monday.plusWeeks(2).plusDays(6))
                if (lessons.isEmpty()) return@withContext null
                ExportManager.exportScheduleToIcs(appContext, lessons, student.shortName)
            }
            if (exported == null) {
                _statusMessage.value = "Нет уроков для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportBackupJson() {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            val exported = withContext(Dispatchers.IO) {
                val json = repository.exportBackupJson(studentId)
                ExportManager.exportBackupJson(appContext, json)
            }
            _pendingExport.value = exported
        }
    }

    fun savePendingExportLocally() {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                ExportManager.saveToDevice(appContext, exported)
            }
            _statusMessage.value = if (savedPath != null) {
                if (exported.isImage) "Сохранено в галерею: $savedPath" else "Сохранено: $savedPath"
            } else {
                "Не удалось сохранить файл на устройство"
            }
        }
    }

    fun sharePendingExport() {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        ExportManager.shareUri(appContext, exported.uri, exported.mimeType, exported.title)
    }

    fun dismissPendingExport() {
        _pendingExport.value = null
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            val text = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (text.isNullOrBlank()) {
                _statusMessage.value = "Не удалось прочитать файл бэкапа"
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                repository.importBackupJson(studentId, text)
            }
            _statusMessage.value = res.fold(
                onSuccess = { count -> "Восстановлено записей: $count" },
                onFailure = { "Файл бэкапа повреждён или имеет неверный формат" },
            )
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun copyDiagnosticReport() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId
            val baseReport = repository.buildDiagnosticReport(studentId)
            val lastCrash = withContext(Dispatchers.IO) { CrashReporter.readLastCrash(appContext) }
            val report = if (lastCrash != null) {
                "$baseReport\n--- Последний сбой ---\n${lastCrash.take(3_000)}"
            } else {
                baseReport
            }
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Гранит — диагностика", report))
            Toast.makeText(
                appContext,
                "Диагностический отчёт скопирован",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun reportIssueOnGithub() {
        viewModelScope.launch {
            val url = withContext(Dispatchers.IO) { CrashReporter.buildGithubIssueUrl(appContext) }
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                url.toUri(),
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
            } catch (_: Exception) {
                _statusMessage.value = "Не удалось открыть браузер"
            }
        }
    }

    fun clearCrashLog() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CrashReporter.clearLastCrash(appContext) }
            _lastCrashPreview.value = null
            _statusMessage.value = "Журнал сбоев очищен"
        }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
        updateManager.consumeStatusMessage()
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearCacheOnly()
            _cacheCleared.value = true
        }
    }

    fun consumeCacheCleared() {
        _cacheCleared.value = false
    }

    fun logout() {
        viewModelScope.launch {
            repository.clearSessionAndCache()
            clearWebViewData()
            _loggedOut.value = true
        }
    }

    private fun clearWebViewData() {
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()
            WebView(appContext).apply {
                clearCache(true)
                clearHistory()
                destroy()
            }
        } catch (_: Exception) {
            // На некоторых устройствах без WebViewProvider игнорируем ошибку очистки
        }
    }

    fun consumeLogout() {
        _loggedOut.value = false
    }
}

private data class Quint<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

private data class SettingsSignals(
    val sessionExpired: Boolean,
    val cacheCleared: Boolean,
    val loggedOut: Boolean,
    val statusMessage: String?,
    val pendingExport: ExportedFile?,
    val exportingKey: String?,
    val photoStats: Pair<Int, Long>,
    val backupZipProgress: Int?,
    val isCheckingUpdate: Boolean,
    val availableUpdate: AppUpdateInfo?,
    val updateDownloadProgress: Int?,
    val lastCrashPreview: String?,
    val activePortal: PortalDescriptor?,
)
