package ru.granit.diary.feature.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.AnalyticsReport
import ru.granit.diary.core.model.calculator.AttendanceCorrelation
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.DailyActivityPoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.calculator.HomeworkSubjectLoad
import ru.granit.diary.core.model.calculator.MonthAnalytics
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.calculator.SubjectAnalytics
import ru.granit.diary.core.model.calculator.SubjectTrendSeries
import ru.granit.diary.core.model.calculator.UpgradeLever
import ru.granit.diary.core.model.calculator.WeekdayAnalytics
import ru.granit.diary.core.model.calculator.WorkTypeAnalytics
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.components.PeriodChipsRow
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

private val RU = Locale.forLanguageTag("ru-RU")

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

    Scaffold(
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
                                    val uri = withContext(Dispatchers.IO) {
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
                                    ru.granit.diary.data.ExportManager.shareUri(context, uri, "image/png", "Поделиться итогами")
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
                    ) {
                        Text(section.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            item(key = "calendar_empty") {
                                ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                            }
                        }
                        item(key = "empty") {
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
                                item(key = "kpi") {
                                    KpiOverviewSection(report = report, threshold = state.roundingThreshold)
                                }

                                // 2. Стрики и рекорды
                                if (report.bestGoodStreak > 0 || report.periodBestDayCount > 0 || report.busiestWeekday != null) {
                                    item(key = "streaks") {
                                        StreaksCard(report = report)
                                    }
                                }

                                // 3. Распределение оценок (кольцо + столбики)
                                if (report.distribution.total > 0) {
                                    item(key = "distribution") {
                                        DistributionCard(
                                            title = "Распределение оценок",
                                            distribution = report.distribution,
                                        )
                                    }
                                }

                                // 4. Динамика среднего балла
                                if (report.runningAverages.size >= 2) {
                                    item(key = "trend") {
                                        InteractiveTrendCard(
                                            points = report.runningAverages,
                                            threshold = 4.0 + GradeCalculator.normalizeOffset(state.roundingThreshold),
                                        )
                                    }
                                }

                                // В обычном режиме показываем компактную шкалу учебного года прямо в Обзоре
                                if (!state.advancedModeEnabled) {
                                    state.calendar?.let { cal ->
                                        item(key = "calendar_compact") {
                                            ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                                        }
                                    }
                                }

                                // 5. Сравнение взвешенного и простого среднего
                                if (report.overallAverage != null && report.unweightedAverage != null &&
                                    abs(report.overallAverage!! - report.unweightedAverage!!) >= 0.005
                                ) {
                                    item(key = "weighted_vs_simple") {
                                        WeightedVsSimpleCard(
                                            weighted = report.overallAverage!!,
                                            simple = report.unweightedAverage!!,
                                            threshold = state.roundingThreshold,
                                        )
                                    }
                                }
                            }

                            AnalyticsSection.SUBJECTS -> {
                                if (report.upgradeLevers.isNotEmpty()) {
                                    item(key = "levers") {
                                        UpgradeLeversCard(
                                            levers = report.upgradeLevers,
                                            threshold = state.roundingThreshold,
                                            onClick = { l -> onOpenSubject(l.subjectId, l.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                if (report.subjectTrends.size >= 2) {
                                    item(key = "compare_subjects") {
                                        SubjectComparisonCard(
                                            series = report.subjectTrends,
                                            threshold = 4.0 + GradeCalculator.normalizeOffset(state.roundingThreshold),
                                        )
                                    }
                                }
                                if (report.bestSubjects.isNotEmpty()) {
                                    item(key = "best_subjects") {
                                        SubjectRankingCard(
                                            title = "Лучшие предметы",
                                            items = report.bestSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                if (report.borderlineSubjects.isNotEmpty()) {
                                    item(key = "borderline") {
                                        BorderlineSubjectsCard(
                                            items = report.borderlineSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                if (report.focusSubjects.isNotEmpty() && report.focusSubjects != report.bestSubjects) {
                                    item(key = "focus_subjects") {
                                        SubjectRankingCard(
                                            title = "Зоны роста (самые низкие)",
                                            items = report.focusSubjects,
                                            threshold = state.roundingThreshold,
                                            onClick = { s -> onOpenSubject(s.subjectId, s.subjectName, state.selectedPeriodId) },
                                        )
                                    }
                                }
                                report.finalSummary?.let { finals ->
                                    item(key = "finals") {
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
                                    item(key = "calendar") {
                                        ru.granit.diary.ui.components.AcademicCalendarCard(calendar = cal)
                                    }
                                }
                                if (report.dailyActivity.isNotEmpty()) {
                                    item(key = "heatmap") {
                                        ActivityHeatmapCard(activity = report.dailyActivity)
                                    }
                                }
                                if (report.weekdays.any { it.gradesCount > 0 || it.lessonsCount > 0 || it.absencesCount > 0 }) {
                                    item(key = "weekdays") {
                                        WeekdaysCard(weekdays = report.weekdays, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.months.isNotEmpty()) {
                                    item(key = "months") {
                                        MonthsCard(months = report.months, threshold = state.roundingThreshold)
                                    }
                                }
                            }

                            AnalyticsSection.STUDY -> {
                                item(key = "attendance") {
                                    AttendanceAnalyticsCard(report = report)
                                }
                                report.attendanceCorrelation?.let { corr ->
                                    item(key = "correlation") {
                                        AttendanceCorrelationCard(corr = corr, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.workTypes.isNotEmpty()) {
                                    item(key = "work_types") {
                                        WorkTypesCard(items = report.workTypes, threshold = state.roundingThreshold)
                                    }
                                }
                                if (report.topAbsenceSubjects.isNotEmpty()) {
                                    item(key = "top_absences") {
                                        CountBySubjectCard(
                                            title = "Больше всего пропусков",
                                            items = report.topAbsenceSubjects.map { it.subjectName to it.absencesCount },
                                            barColor = palette.absence.content,
                                            bgColor = palette.absence.container,
                                        )
                                    }
                                }
                                if (report.topRemarkSubjects.isNotEmpty()) {
                                    item(key = "top_remarks") {
                                        CountBySubjectCard(
                                            title = "Больше всего замечаний",
                                            items = report.topRemarkSubjects.map { it.subjectName to it.remarksCount },
                                            barColor = palette.remark.content,
                                            bgColor = palette.remark.container,
                                        )
                                    }
                                }
                                if (report.totalHomework > 0) {
                                    item(key = "homework") {
                                        HomeworkAnalyticsCard(report = report)
                                    }
                                }
                                item(key = "meta") {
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
}

@Composable
private fun AnalyticsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            content()
        }
    }
}

@Composable
private fun KpiOverviewSection(
    report: AnalyticsReport,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Главная карточка среднего балла + дельта к прошлому периоду
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Средний балл за период",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = report.overallAverage?.let(DateFormatting::formatAverage) ?: "—",
                        style = MaterialTheme.typography.displaySmall.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(report.overallAverage, threshold).content,
                    )
                    Text(
                        text = RussianPlural.grades(report.totalNumericGrades),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                report.averageDeltaVsPrevious?.let { delta ->
                    val up = delta >= 0.0
                    val bg = if (up) palette.five.container else palette.two.container
                    val fg = if (up) palette.five.content else palette.two.content
                    Surface(shape = RoundedCornerShape(14.dp), color = bg) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (up) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = signed(delta),
                                    style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                    color = fg,
                                )
                            }
                            report.previousPeriodLabel?.let { label ->
                                Text(
                                    text = "к $label",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fg.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Сетка 2×2 мини-KPI
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MiniKpiTile(
                label = "Качество знаний",
                value = formatPercent(report.weightedQualityPercent),
                subtitle = "доля 4 и 5",
                accentColor = palette.five.content,
                modifier = Modifier.weight(1f),
            )
            MiniKpiTile(
                label = "Успеваемость",
                value = formatPercent(report.successPercent),
                subtitle = "без двоек",
                accentColor = palette.four.content,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MiniKpiTile(
                label = "Посещаемость",
                value = formatPercent(report.attendancePercent),
                subtitle = RussianPlural.absences(report.absencesCount),
                accentColor = palette.absence.content,
                modifier = Modifier.weight(1f),
            )
            MiniKpiTile(
                label = "Выполнение ДЗ",
                value = formatPercent(report.homeworkCompletionPercent),
                subtitle = "${report.completedHomework} из ${report.totalHomework}",
                accentColor = palette.remark.content,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiniKpiTile(
    label: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                color = accentColor,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StreaksCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Серии и рекорды") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.five.container.copy(alpha = 0.65f),
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = palette.five.content, modifier = Modifier.size(16.dp))
                        Text("Текущая серия 4–5", style = MaterialTheme.typography.labelSmall, color = palette.five.content)
                    }
                    Text(
                        text = RussianPlural.grades(report.currentGoodStreak),
                        style = MaterialTheme.typography.titleMedium.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.five.content,
                    )
                    Text(
                        text = "Рекорд: ${report.bestGoodStreak}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.five.content.copy(alpha = 0.85f),
                    )
                }
            }
            report.periodBestDayLabel?.let { dayLabel ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.four.container.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Лучший день", style = MaterialTheme.typography.labelSmall, color = palette.four.content)
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.four.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.fives(report.periodBestDayCount),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.four.content.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DistributionCard(
    title: String,
    distribution: GradeDistribution,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = title) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 16.dp.toPx()
                    val total = distribution.total.coerceAtLeast(1).toFloat()
                    val segments = listOf(
                        distribution.count5 to palette.five.content,
                        distribution.count4 to palette.four.content,
                        distribution.count3 to palette.three.content,
                        distribution.count2 to palette.two.content,
                    )
                    var start = -90f
                    segments.forEach { (count, color) ->
                        if (count > 0) {
                            val sweep = count / total * 360f
                            drawArc(
                                color = color,
                                startAngle = start,
                                sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Butt),
                                topLeft = Offset(stroke / 2, stroke / 2),
                                size = Size(size.width - stroke, size.height - stroke),
                            )
                            start += sweep
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = distribution.total.toString(),
                        style = MaterialTheme.typography.titleLarge.tabular().copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "всего",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DistributionBarsOnly(distribution)
            }
        }
    }
}

@Composable
private fun DistributionBarsOnly(distribution: GradeDistribution) {
    val palette = LocalGradePalette.current
    val total = distribution.total.coerceAtLeast(1).toFloat()
    val rows = listOf(
        Triple("5", distribution.count5, palette.five.content),
        Triple("4", distribution.count4, palette.four.content),
        Triple("3", distribution.count3, palette.three.content),
        Triple("2", distribution.count2, palette.two.content),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (label, count, color) ->
            val pct = if (distribution.total > 0) count * 100f / total else 0f
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                    color = color,
                    modifier = Modifier.width(14.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((count / total).coerceIn(0.03f, 1f))
                                .clip(CircleShape)
                                .background(color),
                        )
                    }
                }
                Text(
                    text = "$count (${pct.roundToInt()}%)",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(56.dp),
                )
            }
        }
    }
}

@Composable
private fun AttendanceAnalyticsCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Посещаемость и замечания") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttendanceMetric("Пропуски", report.absencesCount, palette.absence.content)
            AttendanceMetric("Опоздания", report.latesCount, palette.late.content)
            AttendanceMetric("Замечания", report.remarksCount, palette.remark.content)
        }
    }
}

@Composable
private fun AttendanceMetric(label: String, count: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.headlineMedium.tabular().copy(fontWeight = FontWeight.Bold),
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WeekdaysCard(
    weekdays: List<WeekdayAnalytics>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val maxLessons = (weekdays.maxOfOrNull { it.lessonsCount } ?: 1).coerceAtLeast(1)
    AnalyticsCard(title = "По дням недели") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            weekdays.forEach { day ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = day.shortLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.width(30.dp),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        if (day.lessonsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((day.lessonsCount.toFloat() / maxLessons).coerceIn(0.05f, 1f))
                                    .clip(CircleShape)
                                    .background(palette.forAverage(day.averageGrade, threshold).content.copy(alpha = 0.85f)),
                            )
                        }
                    }
                    Text(
                        text = day.averageGrade?.let(DateFormatting::formatAverage) ?: "—",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(day.averageGrade, threshold).content,
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        text = "н:${day.absencesCount}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.absence.content,
                        modifier = Modifier.width(34.dp),
                    )
                    Text(
                        text = "!:${day.remarksCount}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.remark.content,
                        modifier = Modifier.width(30.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthsCard(
    months: List<MonthAnalytics>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "По месяцам") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            months.forEach { month ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = month.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = RussianPlural.grades(month.gradesCount),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (month.absencesCount > 0) {
                        Text(
                            text = "н:${month.absencesCount}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.absence.content,
                        )
                    }
                    AverageBadge(average = month.average, threshold = threshold)
                }
            }
        }
    }
}

@Composable
private fun SubjectRankingCard(
    title: String,
    items: List<SubjectAnalytics>,
    threshold: Double,
    onClick: (SubjectAnalytics) -> Unit,
) {
    AnalyticsCard(title = title) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(item) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${index + 1}.",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.grades(item.gradesCount),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AverageBadge(average = item.average, threshold = threshold)
                }
            }
        }
    }
}

@Composable
private fun BorderlineSubjectsCard(
    items: List<SubjectAnalytics>,
    threshold: Double,
    onClick: (SubjectAnalytics) -> Unit,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Пограничные предметы") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                val isChance = item.borderStatus == BorderStatus.CHANCE_UP
                val color = if (isChance) palette.five.content else palette.two.content
                val statusLabel = if (isChance) "Шанс выше" else "Риск ниже"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(item) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (isChance) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$statusLabel · до порога ${item.deltaToThreshold?.let { String.format(RU, "%.2f", it) } ?: "—"}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = color,
                        )
                    }
                    AverageBadge(average = item.average, threshold = threshold)
                }
            }
        }
    }
}

@Composable
private fun WorkTypesCard(
    items: List<WorkTypeAnalytics>,
    threshold: Double,
) {
    AnalyticsCard(title = "По типам работ") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.workType,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.grades(item.count),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AverageBadge(average = item.average, threshold = threshold)
                }
            }
        }
    }
}

@Composable
private fun CountBySubjectCard(
    title: String,
    items: List<Pair<String, Int>>,
    barColor: Color,
    bgColor: Color,
) {
    val maxCount = (items.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    AnalyticsCard(title = title) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (name, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                            color = barColor,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(bgColor.copy(alpha = 0.55f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((count.toFloat() / maxCount).coerceIn(0.04f, 1f))
                                .clip(CircleShape)
                                .background(barColor),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeworkAnalyticsCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Домашние задания") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttendanceMetric("Всего", report.totalHomework, MaterialTheme.colorScheme.onSurface)
            AttendanceMetric("Сделано", report.completedHomework, palette.five.content)
            AttendanceMetric("Личных", report.personalHomeworkCount, palette.four.content)
        }
        if (report.topHomeworkSubjects.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Самые нагруженные предметы",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            report.topHomeworkSubjects.forEach { hw -> HomeworkLoadRow(hw) }
        }
    }
}

@Composable
private fun HomeworkLoadRow(hw: HomeworkSubjectLoad) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = hw.subjectName,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${hw.completed}/${hw.total}",
            style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall.tabular().copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun UpgradeLeversCard(
    levers: List<UpgradeLever>,
    threshold: Double,
    onClick: (UpgradeLever) -> Unit,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Быстрее всего поднять итог") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            levers.forEach { lever ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(lever) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lever.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "До ${lever.targetGrade}: +${RussianPlural.fives(lever.neededFives)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.five.content,
                        )
                    }
                    AverageBadge(average = lever.currentAverage, threshold = threshold)
                }
            }
        }
    }
}

@Composable
private fun SubjectComparisonCard(
    series: List<SubjectTrendSeries>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val paletteColors = listOf(palette.five.content, palette.four.content, palette.remark.content)
    var selectedIds by remember(series) {
        mutableStateOf(series.take(2).map { it.subjectId })
    }
    val activeSeries = series.filter { it.subjectId in selectedIds }

    AnalyticsCard(title = "Сравнение предметов") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(series.take(10), key = { it.subjectId }) { s ->
                val idx = selectedIds.indexOf(s.subjectId)
                val isSelected = idx >= 0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        selectedIds = if (isSelected) {
                            selectedIds - s.subjectId
                        } else if (selectedIds.size < 3) {
                            selectedIds + s.subjectId
                        } else {
                            selectedIds.drop(1) + s.subjectId
                        }
                    },
                    label = { Text(s.subjectName.take(18), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        val thresholdColor = palette.five.content.copy(alpha = 0.35f)
        if (activeSeries.isNotEmpty()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                val w = size.width
                val h = size.height
                val minY = 2.0f
                val maxY = 5.0f
                val padH = 10.dp.toPx()
                val usableH = h - padH * 2
                fun yFor(v: Double): Float {
                    val norm = ((v.toFloat() - minY) / (maxY - minY)).coerceIn(0f, 1f)
                    return padH + (1f - norm) * usableH
                }
                listOf(2.0, 3.0, 4.0, 5.0).forEach { level ->
                    drawLine(gridColor, Offset(0f, yFor(level)), Offset(w, yFor(level)), strokeWidth = 1.dp.toPx())
                }
                drawLine(
                    thresholdColor,
                    Offset(0f, yFor(threshold)),
                    Offset(w, yFor(threshold)),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                )
                activeSeries.forEachIndexed { sIdx, item ->
                    val color = paletteColors[sIdx % paletteColors.size]
                    val pts = item.points
                    val stepX = if (pts.size > 1) w / (pts.size - 1) else 0f
                    val path = Path()
                    pts.forEachIndexed { i, p ->
                        val x = i * stepX
                        val y = yFor(p.average)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                activeSeries.forEachIndexed { sIdx, item ->
                    val color = paletteColors[sIdx % paletteColors.size]
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
                        Text(
                            text = "${item.subjectName}: ${DateFormatting.formatAverage(item.points.last().average)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttendanceCorrelationCard(
    corr: AttendanceCorrelation,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Влияние пропусков на оценки") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = corr.avgAfterAbsence?.let(DateFormatting::formatAverage) ?: "—",
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(corr.avgAfterAbsence, threshold).content,
                )
                Text("После пропуска", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(RussianPlural.grades(corr.countAfterAbsence), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = corr.avgWithoutAbsence?.let(DateFormatting::formatAverage) ?: "—",
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(corr.avgWithoutAbsence, threshold).content,
                )
                Text("Без пропуска", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(RussianPlural.grades(corr.countWithoutAbsence), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WeightedVsSimpleCard(
    weighted: Double,
    simple: Double,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val diff = weighted - simple
    AnalyticsCard(title = "Влияние коэффициентов") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DateFormatting.formatAverage(weighted),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(weighted, threshold).content,
                )
                Text("С весами", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DateFormatting.formatAverage(simple),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(simple, threshold).content,
                )
                Text("Без весов", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = signed(diff),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = if (diff >= 0.0) palette.five.content else palette.two.content,
                )
                Text("Разница", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private enum class HeatmapMode(val label: String) {
    GRADES("Оценки"),
    ABSENCES("Пропуски"),
    REMARKS("Замечания"),
}

@Composable
private fun ActivityHeatmapCard(activity: List<DailyActivityPoint>) {
    val palette = LocalGradePalette.current
    var mode by remember { mutableStateOf(HeatmapMode.GRADES) }
    val activityByDate = remember(activity) { activity.associateBy { it.date } }
    val startMonday = remember(activity) {
        val minDate = activity.minOf { it.date }
        DateFormatting.mondayOf(minDate)
    }
    val endDate = remember(activity) { activity.maxOf { it.date } }
    val weeks = remember(startMonday, endDate) {
        val list = mutableListOf<java.time.LocalDate>()
        var w = startMonday
        while (!w.isAfter(endDate)) {
            list.add(w)
            w = w.plusWeeks(1)
        }
        list
    }
    val accent = when (mode) {
        HeatmapMode.GRADES -> palette.five.content
        HeatmapMode.ABSENCES -> palette.absence.content
        HeatmapMode.REMARKS -> palette.remark.content
    }
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest
    var selectedDate by remember { mutableStateOf<java.time.LocalDate?>(null) }

    AnalyticsCard(title = "Тепловая карта активности") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HeatmapMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = {
                        mode = m
                        selectedDate = null
                    },
                    label = { Text(m.label, maxLines = 1) },
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(weeks, key = { it.toEpochDay() }) { monday ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (dayOffset in 0..5) {
                        val date = monday.plusDays(dayOffset.toLong())
                        val pt = activityByDate[date]
                        val value = when (mode) {
                            HeatmapMode.GRADES -> pt?.gradesCount ?: 0
                            HeatmapMode.ABSENCES -> pt?.absencesCount ?: 0
                            HeatmapMode.REMARKS -> pt?.remarksCount ?: 0
                        }
                        val cellColor = when {
                            date.isAfter(endDate) -> Color.Transparent
                            value <= 0 -> emptyColor
                            value == 1 -> accent.copy(alpha = 0.35f)
                            value == 2 -> accent.copy(alpha = 0.58f)
                            value == 3 -> accent.copy(alpha = 0.80f)
                            else -> accent
                        }
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(cellColor)
                                .then(
                                    if (!date.isAfter(endDate)) {
                                        Modifier.clickable { selectedDate = date }
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }
        }
        val selPt = selectedDate?.let { activityByDate[it] }
        val infoText = if (selectedDate != null) {
            val count = when (mode) {
                HeatmapMode.GRADES -> RussianPlural.grades(selPt?.gradesCount ?: 0)
                HeatmapMode.ABSENCES -> RussianPlural.absences(selPt?.absencesCount ?: 0)
                HeatmapMode.REMARKS -> RussianPlural.remarks(selPt?.remarksCount ?: 0)
            }
            "${DateFormatting.dayMonthShort(selectedDate!!)}: $count"
        } else {
            "Нажмите на клетку, чтобы увидеть день"
        }
        Text(
            text = infoText,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InteractiveTrendCard(
    points: List<AveragePoint>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val activePoint = selectedIndex?.let { points.getOrNull(it) }

    AnalyticsCard(title = "Динамика среднего балла") {
        val headerText = if (activePoint != null) {
            "${DateFormatting.dayMonthShort(activePoint.date)} · оценка ${activePoint.gradeValue} · средний ${DateFormatting.formatAverage(activePoint.average)}"
        } else {
            "Нажмите или проведите по графику для деталей"
        }
        Text(
            text = headerText,
            style = MaterialTheme.typography.labelMedium.tabular().copy(
                fontWeight = if (activePoint != null) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (activePoint != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        TrendLineChart(
            points = points,
            selectedIndex = selectedIndex,
            onSelectIndex = { selectedIndex = it },
            lineColor = MaterialTheme.colorScheme.primary,
            threshold = threshold,
            thresholdColor = palette.five.content.copy(alpha = 0.5f),
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        )
        val first = points.first().average
        val last = points.last().average
        val diff = last - first
        Text(
            text = "Старт: ${DateFormatting.formatAverage(first)}  →  Сейчас: ${DateFormatting.formatAverage(last)}  (${signed(diff)})",
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendLineChart(
    points: List<AveragePoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    lineColor: Color,
    threshold: Double,
    thresholdColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    Canvas(
        modifier = modifier
            .pointerInput(points) {
                fun pick(x: Float) {
                    if (points.size < 2) return
                    val stepX = size.width.toFloat() / (points.size - 1)
                    val idx = (x / stepX).roundToInt().coerceIn(0, points.lastIndex)
                    onSelectIndex(idx)
                }
                detectTapGestures { offset -> pick(offset.x) }
            }
            .pointerInput(points) {
                detectHorizontalDragGestures { change, _ ->
                    if (points.size < 2) return@detectHorizontalDragGestures
                    val stepX = size.width.toFloat() / (points.size - 1)
                    val idx = (change.position.x / stepX).roundToInt().coerceIn(0, points.lastIndex)
                    onSelectIndex(idx)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val minY = 2.0f
        val maxY = 5.0f
        val padH = 12.dp.toPx()
        val usableH = h - padH * 2

        fun yFor(v: Double): Float {
            val norm = ((v.toFloat() - minY) / (maxY - minY)).coerceIn(0f, 1f)
            return padH + (1f - norm) * usableH
        }

        // Сетка 2..5
        listOf(2.0, 3.0, 4.0, 5.0).forEach { level ->
            val y = yFor(level)
            drawLine(color = gridColor, start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        // Пунктирная линия порога пятёрки
        val ty = yFor(threshold)
        drawLine(
            color = thresholdColor,
            start = Offset(0f, ty),
            end = Offset(w, ty),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        )

        val stepX = if (points.size > 1) w / (points.size - 1) else 0f
        val path = Path()
        points.forEachIndexed { idx, pt ->
            val x = idx * stepX
            val y = yFor(pt.average)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

        if (points.size <= 35) {
            points.forEachIndexed { idx, pt ->
                drawCircle(color = lineColor, radius = 3.dp.toPx(), center = Offset(idx * stepX, yFor(pt.average)))
            }
        }

        selectedIndex?.let { idx ->
            val pt = points.getOrNull(idx) ?: return@let
            val sx = idx * stepX
            val sy = yFor(pt.average)
            drawLine(
                color = lineColor.copy(alpha = 0.45f),
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
            )
            drawCircle(color = lineColor, radius = 6.dp.toPx(), center = Offset(sx, sy))
            drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = Offset(sx, sy))
        }
    }
}

private fun formatPercent(value: Double?): String =
    if (value == null) "—" else String.format(RU, "%.0f%%", value)

private fun signed(value: Double): String {
    val prefix = if (value > 0.0) "+" else if (value < 0.0) "−" else ""
    return "$prefix${String.format(RU, "%.2f", abs(value))}"
}
