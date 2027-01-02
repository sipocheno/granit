package ru.granit.diary.feature.grades

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.components.PeriodChipsRow
import ru.granit.diary.ui.components.StatusBanner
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
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    var searchInput by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.searchQuery, TextRange(state.searchQuery.length)))
    }
    var showAllYearsMatrix by remember { mutableStateOf(false) }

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
                            if (!isSearchVisible) {
                                searchInput = TextFieldValue("")
                                viewModel.updateSearchQuery("")
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.grades_search),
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
                    value = searchInput,
                    onValueChange = { value ->
                        searchInput = value
                        viewModel.updateSearchQuery(value.text)
                    },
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
                        label = { Text(stringResource(R.string.grades_current_year), maxLines = 1) },
                    )
                    state.availableArchiveYears.forEach { ys ->
                        FilterChip(
                            selected = state.selectedArchiveYearStart == ys,
                            onClick = { viewModel.selectArchiveYear(ys) },
                            label = { Text("$ys/${ys + 1}", style = MaterialTheme.typography.labelMedium.tabular(), maxLines = 1) },
                        )
                    }
                    if (state.allYearsMatrix.isNotEmpty()) {
                        FilterChip(
                            selected = showAllYearsMatrix,
                            onClick = { showAllYearsMatrix = true },
                            label = { Text(stringResource(R.string.grades_all_years), maxLines = 1) },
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
                            item(key = "summary", contentType = "summary") {
                                GradesSummaryCard(
                                    average = state.overallAverage,
                                    threshold = state.roundingThreshold,
                                    distribution = state.distribution,
                                )
                            }
                            val certResult = ru.granit.diary.core.model.calculator.HonorCertificateCalculator.evaluate(
                                state.allArchiveFinalRows.associate { it.subjectName to it.finals },
                            )
                            if (certResult.status != ru.granit.diary.core.model.calculator.CertificateStatus.NO_DATA) {
                                item(key = "honor_certificate", contentType = "honor_certificate") {
                                    val ys = state.selectedArchiveYearStart
                                    HonorCertificateCard(
                                        result = certResult,
                                        yearLabel = ys?.let { "$it/${it + 1}" },
                                        rows = state.allArchiveFinalRows,
                                    )
                                }
                            }
                            if (state.archiveFinalRows.isEmpty()) {
                                item(key = "empty_arch_search", contentType = "empty") {
                                    EmptyGradesPlaceholder(isArchiveYear = false, isRefreshing = state.isRefreshing)
                                }
                            } else {
                                items(state.archiveFinalRows, key = { "${it.subjectId}_${it.subjectName}" }, contentType = { "archive_final" }) { row ->
                                    ArchiveFinalRowCard(row = row)
                                }
                            }
                        } else when (state.viewMode) {
                            GradesViewMode.BY_SUBJECT -> {
                                item(key = "summary", contentType = "summary") {
                                    GradesSummaryCard(
                                        average = state.overallAverage,
                                        threshold = state.roundingThreshold,
                                        distribution = state.distribution,
                                    )
                                }
                                if (state.honorRollForecast.totalSubjects > 0) {
                                    item(key = "honor_forecast", contentType = "honor_forecast") {
                                        HonorRollForecastCard(forecast = state.honorRollForecast)
                                    }
                                }
                                if (state.subjects.isEmpty()) {
                                    item(key = "empty", contentType = "empty") { EmptyGradesPlaceholder(isArchiveYear = state.isArchiveYear, isRefreshing = state.isRefreshing) }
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
                            item(key = "summary", contentType = "summary") {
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
                                        selected = state.feedFilter == GradesFeedFilter.SPECIAL,
                                        onClick = { viewModel.selectFeedFilter(GradesFeedFilter.SPECIAL) },
                                        label = { Text(stringResource(R.string.attendance_filter_special)) },
                                    )
                                }
                            }
                            if (state.feed.isEmpty()) {
                                item(key = "empty_feed", contentType = "empty") { EmptyGradesPlaceholder(isArchiveYear = state.isArchiveYear, isRefreshing = state.isRefreshing) }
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
                            item(key = "att_summary", contentType = "att_summary") {
                                AttendanceSummaryCard(
                                    absences = state.absencesCount,
                                    lates = state.latesCount,
                                    remarks = state.remarksCount,
                                )
                            }
                            item(key = "att_filters", contentType = "att_filters") {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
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
                                        title = stringResource(R.string.grades_select_subject),
                                        subtitle = stringResource(R.string.grades_select_subject_hint),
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

    if (showAllYearsMatrix) {
        AllYearsMatrixSheet(
            years = state.availableArchiveYears,
            rows = state.allYearsMatrix,
            onDismiss = { showAllYearsMatrix = false },
        )
    }
}

