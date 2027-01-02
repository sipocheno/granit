package ru.granit.diary.feature.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.PeriodChipsRow
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.components.showAutoDismissSnackbar
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    viewModel: AnalyticsViewModel,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenSubject: (subjectId: String, subjectName: String, periodId: String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalGradePalette.current
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingSummaryExport by remember { mutableStateOf<ru.granit.diary.data.ExportedFile?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = stringResource(R.string.analytics_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                actions = {
                    if (state.report != null) {
                        IconButton(
                            onClick = {
                                val report = state.report ?: return@IconButton
                                val periodTitle = state.periods.firstOrNull { it.id == state.selectedPeriodId }?.fullTitle ?: "Период"
                                shareScope.launch {
                                    val exported = withContext(Dispatchers.IO) {
                                        ru.granit.diary.data.ExportManager.exportSummaryCardPng(
                                            context = context,
                                            title = "Итоги учёбы",
                                            subtitle = periodTitle,
                                            averageText = report.overallAverage?.let(DateFormatting::formatAverage) ?: "—",
                                            qualityText = report.weightedQualityPercent?.let { "${it.roundToInt()}%" } ?: "—",
                                            streakText = RussianPlural.grades(report.bestGoodStreak),
                                            distribution = report.distribution,
                                        )
                                    }
                                    pendingSummaryExport = exported
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Поделиться итогами")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PeriodChipsRow(
                periods = state.periods,
                selectedPeriodId = state.selectedPeriodId,
                onSelect = viewModel::selectPeriod,
            )

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
            )

            val visibleSections = if (state.advancedModeEnabled) {
                AnalyticsSection.entries
            } else {
                listOf(AnalyticsSection.OVERVIEW, AnalyticsSection.SUBJECTS)
            }
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                visibleSections.forEachIndexed { idx, section ->
                    SegmentedButton(
                        selected = state.selectedSection == section,
                        onClick = { viewModel.selectSection(section) },
                        shape = SegmentedButtonDefaults.itemShape(idx, visibleSections.size),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                val report = state.report
                if (report == null || (report.totalNumericGrades == 0 && report.absencesCount == 0 && report.remarksCount == 0 && report.totalLessons == 0)) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.calendar?.let { cal ->
                            item(key = "calendar_empty", contentType = "calendar") {
                                ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                            }
                        }
                        item(key = "empty", contentType = "empty") {
                            ru.granit.diary.ui.components.EmptyStateCard(
                                title = stringResource(R.string.analytics_empty),
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (state.selectedSection) {
                            AnalyticsSection.OVERVIEW -> {
                                // 1. Главные KPI
                                item(key = "kpi", contentType = "kpi") {
                                    KpiOverviewSection(report = report, threshold = state.roundingThreshold)
                                }

                                // 2. Стрики и рекорды
                                if (report.bestGoodStreak > 0 || report.periodBestDayCount > 0 || report.busiestWeekday != null) {
                                    item(key = "streaks", contentType = "streaks") {
                                        StreaksCard(report = report)
                                    }
                                }

                                // 3. Распределение оценок (кольцо + столбики)
                                if (report.distribution.total > 0) {
                                    item(key = "distribution", contentType = "distribution") {
                                        DistributionCard(
                                            title = "Распределение оценок",
                                            distribution = report.distribution,
                                        )
                                    }
                                }

                                // 4. Динамика среднего балла
                                if (report.runningAverages.size >= 2) {
                                    item(key = "trend", contentType = "trend") {
                                        InteractiveTrendCard(
                                            points = report.runningAverages,
                                            threshold = 4.0 + GradeCalculator.normalizeOffset(state.roundingThreshold),
                                        )
                                    }
                                }

                                // В обычном режиме показываем компактную шкалу учебного года прямо в Обзоре
                                if (!state.advancedModeEnabled) {
                                    state.calendar?.let { cal ->
                                        item(key = "calendar_compact", contentType = "calendar") {
                                            ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                                        }
                                    }
                                }

                                // 5. Сравнение взвешенного и простого среднего
                                val overallAvg = report.overallAverage
                                val unweightedAvg = report.unweightedAverage
                                if (overallAvg != null && unweightedAvg != null &&
                                    abs(overallAvg - unweightedAvg) >= 0.005
                                ) {
                                    item(key = "weighted_vs_simple", contentType = "weighted_vs_simple") {
                                        WeightedVsSimpleCard(
                                            weighted = overallAvg,
                                            simple = unweightedAvg,
                                            threshold = state.roundingThreshold,
                                        )
                                    }
                                }
                            }

                            AnalyticsSection.SUBJECTS -> {
                                if (report.upgradeLevers.isNotEmpty()) {
                                    item(key = "levers", contentType = "levers") {
                                        UpgradeLeversCard(
                                            levers = report.upgradeLevers,
                                            threshold = state.roundingThreshold,
                                            onClick = { l -> onOpenSubject(l.subjectId, l.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                if (report.subjectTrends.size >= 2) {
                                    item(key = "compare_subjects", contentType = "compare_subjects") {
                                        SubjectComparisonCard(
                                            series = report.subjectTrends,
                                            threshold = 4.0 + GradeCalculator.normalizeOffset(state.roundingThreshold),
                                        )
                                    }
                                }
                                if (report.bestSubjects.isNotEmpty()) {
                                    item(key = "best_subjects", contentType = "subject_ranking") {
                                        SubjectRankingCard(
                                            title = "Лучшие предметы",
                                            items = report.bestSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                if (report.borderlineSubjects.isNotEmpty()) {
                                    item(key = "borderline", contentType = "borderline") {
                                        BorderlineSubjectsCard(
                                            items = report.borderlineSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                val sameSubjects = report.focusSubjects.map { it.subjectId }.toSet() ==
                                    report.bestSubjects.map { it.subjectId }.toSet()
                                if (report.focusSubjects.isNotEmpty() && !sameSubjects) {
                                    item(key = "focus_subjects", contentType = "subject_ranking") {
                                        SubjectRankingCard(
                                            title = "Зоны роста (самые низкие)",
                                            items = report.focusSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                report.finalSummary?.let { finals ->
                                    item(key = "finals", contentType = "finals") {
                                        AnalyticsCard(title = "Итоговые оценки") {
                                            DistributionBarsOnly(distribution = finals.distribution)
                                            if (finals.matchingProjected + finals.higherThanProjected + finals.lowerThanProjected > 0) {
                                                Text(
                                                    text = "Совпадает с прогнозом: ${finals.matchingProjected} · Выше: ${finals.higherThanProjected} · Ниже: ${finals.lowerThanProjected}",
                                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AnalyticsSection.TIME -> {
                                state.calendar?.let { cal ->
                                    item(key = "calendar", contentType = "calendar") {
                                        ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                                    }
                                }
                                if (report.dailyActivity.isNotEmpty()) {
                                    item(key = "heatmap", contentType = "heatmap") {
                                        ActivityHeatmapCard(activity = report.dailyActivity)
                                    }
                                }
                                if (report.borderlineSubjects.isNotEmpty() || report.focusSubjects.any { it.gradesCount <= 2 }) {
                                    item(key = "weekly_attention", contentType = "weekly_attention") {
                                        val attention = (report.borderlineSubjects + report.focusSubjects.filter { it.gradesCount <= 2 })
                                            .distinctBy { it.subjectId }
                                            .take(5)
                                        AnalyticsCard(title = "Внимание на этой неделе") {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                attention.forEach { subj ->
                                                    val reason = when {
                                                        subj.borderStatus == ru.granit.diary.core.model.calculator.BorderStatus.CHANCE_UP -> "близко к следующей оценке"
                                                        subj.borderStatus == ru.granit.diary.core.model.calculator.BorderStatus.RISK_DOWN -> "риск снижения балла"
                                                        else -> "мало оценок (${subj.gradesCount})"
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = subj.subjectName,
                                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                            )
                                                            Text(
                                                                text = reason,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                        subj.average?.let { avg ->
                                                            ru.granit.diary.ui.components.AverageBadge(
                                                                average = avg,
                                                                threshold = state.roundingThreshold,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (report.weekdays.any { it.gradesCount > 0 || it.lessonsCount > 0 || it.absencesCount > 0 }) {
                                    item(key = "weekdays", contentType = "weekdays") {
                                        WeekdaysCard(weekdays = report.weekdays, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.months.isNotEmpty()) {
                                    item(key = "months", contentType = "months") {
                                        MonthsCard(months = report.months, threshold = state.roundingThreshold)
                                    }
                                }
                            }

                            AnalyticsSection.STUDY -> {
                                item(key = "attendance", contentType = "attendance") {
                                    AttendanceAnalyticsCard(report = report)
                                }
                                report.attendanceCorrelation?.let { corr ->
                                    item(key = "correlation", contentType = "correlation") {
                                        AttendanceCorrelationCard(corr = corr, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.workTypes.isNotEmpty()) {
                                    item(key = "work_types", contentType = "work_types") {
                                        WorkTypesCard(items = report.workTypes, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.topAbsenceSubjects.isNotEmpty()) {
                                    item(key = "top_absences", contentType = "count_by_subject") {
                                        CountBySubjectCard(
                                            title = "Больше всего пропусков",
                                            items = report.topAbsenceSubjects.map { it.subjectName to it.absencesCount },
                                            barColor = palette.absence.content,
                                            bgColor = palette.absence.container,
                                        )
                                    }
                                }
                                if (report.topRemarkSubjects.isNotEmpty()) {
                                    item(key = "top_remarks", contentType = "count_by_subject") {
                                        CountBySubjectCard(
                                            title = "Больше всего замечаний",
                                            items = report.topRemarkSubjects.map { it.subjectName to it.remarksCount },
                                            barColor = palette.remark.content,
                                            bgColor = palette.remark.container,
                                        )
                                    }
                                }
                                if (report.totalHomework > 0) {
                                    item(key = "homework", contentType = "homework") {
                                        HomeworkAnalyticsCard(report = report)
                                    }
                                }
                                item(key = "meta", contentType = "meta") {
                                    AnalyticsCard(title = "Сводка по учёбе") {
                                        MetaRow("Всего уроков в кэше", RussianPlural.lessons(report.totalLessons))
                                        report.avgLessonsPerDay?.let {
                                            MetaRow("В среднем уроков в день", String.format(RU, "%.1f", it))
                                        }
                                        report.busiestWeekday?.let {
                                            MetaRow("Самый загруженный день", "${it.shortLabel} (${RussianPlural.lessons(it.lessonsCount)})")
                                        }
                                        MetaRow("Сумма весов оценок", String.format(RU, "%.1f", report.totalWeightSum))
                                        if (report.excusedAbsencesCount > 0) {
                                            MetaRow("Уважительные пропуски (б/уп)", report.excusedAbsencesCount.toString())
                                        }
                                        if (report.totalTeachers > 0) {
                                            MetaRow("Учителей в списке", report.totalTeachers.toString())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingSummaryExport?.let { pending ->
        ru.granit.diary.ui.components.ExportActionDialog(
            exported = pending,
            onSave = {
                pendingSummaryExport = null
                shareScope.launch {
                    val savedPath = withContext(Dispatchers.IO) {
                        ru.granit.diary.data.ExportManager.saveToDevice(context, pending)
                    }
                    snackbarHostState.showAutoDismissSnackbar(
                        if (savedPath != null) "Сохранено в галерею: $savedPath"
                        else "Не удалось сохранить изображение",
                    )
                }
            },
            onShare = {
                pendingSummaryExport = null
                ru.granit.diary.data.ExportManager.shareUri(
                    context = context,
                    uri = pending.uri,
                    mimeType = pending.mimeType,
                    chooserTitle = pending.title,
                )
            },
            onDismiss = { pendingSummaryExport = null },
        )
    }
}


