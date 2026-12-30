package ru.granit.diary.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.navigation.granitSharedBounds
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.components.PeriodChipsRow
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    viewModel: GradesViewModel,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenSubject: (subjectId: String, subjectName: String, periodId: String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isSearchVisible by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = stringResource(R.string.grades_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                actions = {
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) viewModel.updateSearchQuery("")
                        },
                    ) {
                        Icon(
                            imageVector = if (isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Поиск оценок",
                        )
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
            if (isSearchVisible) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text(stringResource(R.string.ui_poisk_po_predmetu_rabote_ili_komment)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.availableArchiveYears.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = state.selectedArchiveYearStart == null,
                        onClick = { viewModel.selectArchiveYear(null) },
                        label = { Text("Текущий год", maxLines = 1) },
                    )
                    state.availableArchiveYears.forEach { ys ->
                        FilterChip(
                            selected = state.selectedArchiveYearStart == ys,
                            onClick = { viewModel.selectArchiveYear(ys) },
                            label = { Text("$ys/${ys + 1}", style = MaterialTheme.typography.labelMedium.tabular(), maxLines = 1) },
                        )
                    }
                }
            }
            val showingArchiveFinalsOnly = state.isArchiveYear && state.hasArchiveFinals && state.subjects.isEmpty()
            if (!showingArchiveFinalsOnly) {
                PeriodChipsRow(
                    periods = state.periods,
                    selectedPeriodId = state.selectedPeriodId,
                    onSelect = viewModel::selectPeriod,
                )
            }

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
            )

            if (!showingArchiveFinalsOnly) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    SegmentedButton(
                        selected = state.viewMode == GradesViewMode.BY_SUBJECT,
                        onClick = { viewModel.selectViewMode(GradesViewMode.BY_SUBJECT) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    ) {
                        Text(stringResource(R.string.grades_view_subjects), maxLines = 1)
                    }
                    SegmentedButton(
                        selected = state.viewMode == GradesViewMode.FEED,
                        onClick = { viewModel.selectViewMode(GradesViewMode.FEED) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    ) {
                        Text(stringResource(R.string.grades_view_feed), maxLines = 1)
                    }
                    SegmentedButton(
                        selected = state.viewMode == GradesViewMode.ATTENDANCE,
                        onClick = { viewModel.selectViewMode(GradesViewMode.ATTENDANCE) },
                        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    ) {
                        Text(stringResource(R.string.grades_view_attendance), maxLines = 1)
                    }
                }
            }

            val isWide = ru.granit.diary.ui.theme.rememberIsWideWindow()
            var wideSelectedSubjectId by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (showingArchiveFinalsOnly) {
                            item(key = "summary") {
                                GradesSummaryCard(
                                    average = state.overallAverage,
                                    threshold = state.roundingThreshold,
                                    distribution = state.distribution,
                                )
                            }
                            if (state.archiveFinalRows.isEmpty()) {
                                item(key = "empty_arch_search") {
                                    EmptyGradesPlaceholder(isArchiveYear = false, isRefreshing = state.isRefreshing)
                                }
                            } else {
                                items(state.archiveFinalRows, key = { "${it.subjectId}_${it.subjectName}" }, contentType = { "archive_final" }) { row ->
                                    ArchiveFinalRowCard(row = row)
                                }
                            }
                        } else when (state.viewMode) {
                            GradesViewMode.BY_SUBJECT -> {
                                item(key = "summary") {
                                    GradesSummaryCard(
                                        average = state.overallAverage,
                                        threshold = state.roundingThreshold,
                                        distribution = state.distribution,
                                    )
                                }
                                if (state.honorRollForecast.totalSubjects > 0) {
                                    item(key = "honor_forecast") {
                                        HonorRollForecastCard(forecast = state.honorRollForecast)
                                    }
                                }
                                if (state.subjects.isEmpty()) {
                                    item(key = "empty") { EmptyGradesPlaceholder(isArchiveYear = state.isArchiveYear, isRefreshing = state.isRefreshing) }
                                } else {
                                    items(state.subjects, key = { it.subjectId }, contentType = { "subject_row" }) { row ->
                                        SubjectRowCard(
                                            row = row,
                                            threshold = state.roundingThreshold,
                                            onClick = {
                                                if (isWide) {
                                                    wideSelectedSubjectId = row.subjectId
                                                } else {
                                                    onOpenSubject(row.subjectId, row.subjectName, state.selectedPeriodId)
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                        GradesViewMode.FEED -> {
                            item(key = "summary") {
                                GradesSummaryCard(
                                    average = state.overallAverage,
                                    threshold = state.roundingThreshold,
                                    distribution = state.distribution,
                                )
                            }
                            item(key = "feed_filters") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                ) {
                                    FilterChip(
                                        selected = state.feedFilter == GradesFeedFilter.ALL,
                                        onClick = { viewModel.selectFeedFilter(GradesFeedFilter.ALL) },
                                        label = { Text(stringResource(R.string.attendance_filter_all)) },
                                    )
                                    FilterChip(
                                        selected = state.feedFilter == GradesFeedFilter.WEIGHTED,
                                        onClick = { viewModel.selectFeedFilter(GradesFeedFilter.WEIGHTED) },
                                        label = { Text(stringResource(R.string.ui_s_vesom_1)) },
                                    )
                                    FilterChip(
                                        selected = state.feedFilter == GradesFeedFilter.SPECIAL,
                                        onClick = { viewModel.selectFeedFilter(GradesFeedFilter.SPECIAL) },
                                        label = { Text(stringResource(R.string.attendance_filter_special)) },
                                    )
                                }
                            }
                            if (state.feed.isEmpty()) {
                                item(key = "empty_feed") { EmptyGradesPlaceholder(isArchiveYear = state.isArchiveYear, isRefreshing = state.isRefreshing) }
                            } else {
                                items(state.feed, key = { it.id }, contentType = { "grade_feed" }) { grade ->
                                    GradeFeedCard(
                                        grade = grade,
                                        onClick = {
                                            onOpenSubject(grade.subjectId, grade.subjectName, state.selectedPeriodId)
                                        },
                                    )
                                }
                            }
                        }

                        GradesViewMode.ATTENDANCE -> {
                            item(key = "att_summary") {
                                AttendanceSummaryCard(
                                    absences = state.absencesCount,
                                    lates = state.latesCount,
                                    remarks = state.remarksCount,
                                )
                            }
                            item(key = "att_filters") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = state.attendanceFilter == AttendanceFilter.ALL,
                                        onClick = { viewModel.selectAttendanceFilter(AttendanceFilter.ALL) },
                                        label = { Text(stringResource(R.string.attendance_filter_all)) },
                                    )
                                    FilterChip(
                                        selected = state.attendanceFilter == AttendanceFilter.ABSENCES,
                                        onClick = { viewModel.selectAttendanceFilter(AttendanceFilter.ABSENCES) },
                                        label = { Text(stringResource(R.string.attendance_absences)) },
                                    )
                                    FilterChip(
                                        selected = state.attendanceFilter == AttendanceFilter.REMARKS,
                                        onClick = { viewModel.selectAttendanceFilter(AttendanceFilter.REMARKS) },
                                        label = { Text(stringResource(R.string.attendance_remarks)) },
                                    )
                                    FilterChip(
                                        selected = state.attendanceFilter == AttendanceFilter.SPECIAL,
                                        onClick = { viewModel.selectAttendanceFilter(AttendanceFilter.SPECIAL) },
                                        label = { Text(stringResource(R.string.attendance_filter_special)) },
                                    )
                                }
                            }
                            if (state.attendanceItems.isEmpty()) {
                                item(key = "att_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 40.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.attendance_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                items(state.attendanceItems, key = { it.id }, contentType = { "attendance_item" }) { item ->
                                    GradeFeedCard(
                                        grade = item,
                                        onClick = {
                                            onOpenSubject(item.subjectId, item.subjectName, state.selectedPeriodId)
                                        },
                                    )
                                }
                            }
                        }
                        }
                    }

                    if (isWide && state.viewMode == GradesViewMode.BY_SUBJECT) {
                        val wideSubject = state.subjects.firstOrNull { it.subjectId == wideSelectedSubjectId }
                            ?: state.subjects.firstOrNull()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxSize()
                                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 16.dp),
                        ) {
                            if (wideSubject == null) {
                                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    ru.granit.diary.ui.components.EmptyStateCard(
                                        title = "Выберите предмет",
                                        subtitle = "Здесь отобразятся оценки и переход в калькулятор",
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = wideSubject.subjectName,
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.weight(1f),
                                        )
                                        AverageBadge(average = wideSubject.average, threshold = state.roundingThreshold)
                                    }
                                    wideSubject.projectedFinal?.let { proj ->
                                        Text(
                                            text = stringResource(R.string.subject_projected_final, proj),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        wideSubject.grades.take(10).forEach { g ->
                                            GradeBadge(rawValue = g.rawValue, numericValue = g.value, size = 32.dp)
                                        }
                                    }
                                    androidx.compose.material3.Button(
                                        onClick = {
                                            onOpenSubject(wideSubject.subjectId, wideSubject.subjectName, state.selectedPeriodId)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Text(stringResource(R.string.ui_otkryt_kalkulyator_otsenok))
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
private fun HonorRollForecastCard(
    forecast: HonorRollForecast,
) {
    val palette = LocalGradePalette.current
    val (headline, badgeColor) = when {
        forecast.isExcellentTrack -> "Идёте на отличника" to palette.five
        forecast.isGoodTrack -> "Идёте на хорошиста" to palette.four
        forecast.borderlineToFour > 0 -> "Есть шанс выйти без троек" to palette.three
        else -> "Прогноз четверти по предметам" to palette.neutral
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = badgeColor.content,
                )
                Text(
                    text = "${forecast.totalSubjects} предм.",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "5: ${forecast.projectedFives}",
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                    color = palette.five.content,
                )
                Text(
                    text = "4: ${forecast.projectedFours}",
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                    color = palette.four.content,
                )
                if (forecast.projectedThreesOrLess > 0) {
                    Text(
                        text = "≤3: ${forecast.projectedThreesOrLess}",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = palette.three.content,
                    )
                }
            }
            val hint = buildList {
                if (forecast.borderlineToFive > 0) add("рядом с «5»: ${forecast.borderlineToFive}")
                if (forecast.borderlineToFour > 0) add("рядом с «4»: ${forecast.borderlineToFour}")
            }.joinToString(" · ")
            if (hint.isNotBlank()) {
                Text(
                    text = "На границе — $hint",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GradesSummaryCard(
    average: Double?,
    threshold: Double,
    distribution: GradeDistribution,
) {
    val palette = LocalGradePalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.grades_average_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (average != null) DateFormatting.formatAverage(average) else "—",
                        style = MaterialTheme.typography.headlineLarge.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(average, threshold).content,
                    )
                }
                Text(
                    text = RussianPlural.grades(distribution.total),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (distribution.total > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val segments = buildList {
                        add(distribution.count5 to palette.five.content)
                        add(distribution.count4 to palette.four.content)
                        add(distribution.count3 to palette.three.content)
                        add(distribution.count2 to palette.two.content)
                        if (distribution.count1 > 0) add(distribution.count1 to palette.one.content)
                    }
                    segments.forEach { (count, color) ->
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(count.toFloat())
                                    .fillMaxHeight()
                                    .background(color),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DistributionLegend("5", distribution.count5, palette.five.content)
                    DistributionLegend("4", distribution.count4, palette.four.content)
                    DistributionLegend("3", distribution.count3, palette.three.content)
                    DistributionLegend("2", distribution.count2, palette.two.content)
                    if (distribution.count1 > 0) {
                        DistributionLegend("1", distribution.count1, palette.one.content)
                    }
                }
            }
        }
    }
}

@Composable
private fun DistributionLegend(label: String, count: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SubjectRowCard(
    row: SubjectGradeRow,
    threshold: Double,
    onClick: () -> Unit,
) {
    val palette = LocalGradePalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = row.subjectName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.granitSharedBounds("subject_${row.subjectId}"),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.grades.forEach { grade ->
                        MiniGradeChip(
                            rawValue = grade.rawValue,
                            numericValue = grade.value,
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.finalGrade?.let { final ->
                    val finalPair = palette.forGrade(final.value)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(finalPair.container.copy(alpha = 0.7f))
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Итог ${final.rawValue}",
                            style = MaterialTheme.typography.labelSmall.tabular().copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = finalPair.content,
                            maxLines = 1,
                        )
                    }
                }
                when (row.borderStatus) {
                    BorderStatus.CHANCE_UP -> Icon(
                        imageVector = Icons.Rounded.ArrowDropUp,
                        contentDescription = stringResource(R.string.grades_chance_desc),
                        tint = palette.five.content,
                        modifier = Modifier.size(20.dp),
                    )
                    BorderStatus.RISK_DOWN -> Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = stringResource(R.string.grades_risk_desc),
                        tint = palette.three.content,
                        modifier = Modifier.size(20.dp),
                    )
                    BorderStatus.STABLE -> Unit
                }
                AverageBadge(
                    average = row.average,
                    threshold = threshold,
                )
            }
        }
    }
}

@Composable
private fun GradeFeedCard(
    grade: Grade,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GradeBadge(
                rawValue = grade.rawValue,
                numericValue = grade.value,
                size = 36.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = grade.subjectName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = grade.workType ?: grade.attendanceLabel ?: "Оценка",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                grade.comment?.let { comment ->
                    Text(
                        text = comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = DateFormatting.dayMonthShort(grade.date),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (grade.isNumeric && grade.weight > 1.0) {
                    Text(
                        text = ru.granit.diary.core.model.calculator.WorkTypeWeights.formatWeight(grade.weight),
                        style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniGradeChip(
    rawValue: String,
    numericValue: Int?,
) {
    val palette = LocalGradePalette.current
    val pair = palette.forRawGrade(rawValue, numericValue)
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(pair.container),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = rawValue,
            style = MaterialTheme.typography.labelSmall.tabular().copy(
                fontWeight = FontWeight.Bold,
            ),
            color = pair.content,
            maxLines = 1,
        )
    }
}

@Composable
private fun AttendanceSummaryCard(
    absences: Int,
    lates: Int,
    remarks: Int,
) {
    val palette = LocalGradePalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttendanceCounter(
                label = stringResource(R.string.attendance_absences),
                count = absences,
                color = palette.absence.content,
            )
            AttendanceCounter(
                label = stringResource(R.string.attendance_lates),
                count = lates,
                color = palette.late.content,
            )
            AttendanceCounter(
                label = stringResource(R.string.attendance_remarks),
                count = remarks,
                color = palette.remark.content,
            )
        }
    }
}

@Composable
private fun AttendanceCounter(
    label: String,
    count: Int,
    color: androidx.compose.ui.graphics.Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.headlineMedium.tabular().copy(fontWeight = FontWeight.Bold),
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ArchiveFinalRowCard(row: ArchiveSubjectFinalRow) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = row.subjectName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.finals.forEach { fg ->
                    val shortLabel = when (fg.estimateTypeCode) {
                        "3011" -> if (row.finals.size > 1) "Год" else null
                        "3012" -> "Экз"
                        "5544" -> "Квал"
                        "3013" -> "Итог"
                        else -> fg.estimateTypeName?.take(4)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (shortLabel != null) {
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        ru.granit.diary.ui.components.GradeBadge(
                            rawValue = fg.rawValue,
                            numericValue = fg.value,
                            size = 34.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyGradesPlaceholder(
    isArchiveYear: Boolean = false,
    isRefreshing: Boolean = false,
) {
    if (isRefreshing) {
        ru.granit.diary.ui.components.EmptyStateCard(
            title = "Загрузка оценок…",
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }
    ru.granit.diary.ui.components.EmptyStateCard(
        title = stringResource(if (isArchiveYear) R.string.grades_archive_empty else R.string.grades_empty),
        modifier = Modifier.padding(vertical = 24.dp),
    )
}
