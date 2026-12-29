package ru.granit.diary.feature.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Weekend
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.LessonCard
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

private const val PAGER_CENTER_INDEX = 300
private const val PAGER_TOTAL_PAGES = 601

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryScreen(
    viewModel: DiaryViewModel,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenSubject: (subjectId: String, subjectName: String, periodId: String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOnResume()
    }
    val pageDates = remember(state.showSunday) {
        val today = LocalDate.now()
        val start = if (!state.showSunday && today.dayOfWeek == java.time.DayOfWeek.SUNDAY) {
            today.plusDays(1)
        } else {
            today
        }
        val list = ArrayList<LocalDate>(PAGER_TOTAL_PAGES)
        val before = ArrayDeque<LocalDate>()
        var cursor = start.minusDays(1)
        while (before.size < PAGER_CENTER_INDEX) {
            if (state.showSunday || cursor.dayOfWeek != java.time.DayOfWeek.SUNDAY) {
                before.addFirst(cursor)
            }
            cursor = cursor.minusDays(1)
        }
        list.addAll(before)
        list.add(start)
        cursor = start.plusDays(1)
        while (list.size < PAGER_TOTAL_PAGES) {
            if (state.showSunday || cursor.dayOfWeek != java.time.DayOfWeek.SUNDAY) {
                list.add(cursor)
            }
            cursor = cursor.plusDays(1)
        }
        list
    }
    val dateToPage = remember(pageDates) {
        pageDates.withIndex().associate { (idx, d) -> d to idx }
    }
    val pagerState = rememberPagerState(
        initialPage = PAGER_CENTER_INDEX,
        pageCount = { pageDates.size },
    )
    val coroutineScope = rememberCoroutineScope()

    // Синхронизация свайпа ленты уроков → выбранной даты (без обратного animateScrollToPage)
    LaunchedEffect(pagerState, pageDates) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val date = pageDates.getOrNull(page) ?: return@collect
                if (date != state.selectedDate) {
                    viewModel.selectDate(date)
                }
            }
    }

    // Синхронизация внешнего изменения даты (кнопки «Сегодня» / «Показать завтра») → позиции пейджера
    LaunchedEffect(state.selectedDate, dateToPage) {
        val targetPage = dateToPage[state.selectedDate] ?: return@LaunchedEffect
        if (!pagerState.isScrollInProgress && pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                title = {
                    Column {
                        Text(
                            text = DateFormatting.monthTitle(state.selectedDate),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = stringResource(
                                R.string.diary_week_number,
                                DateFormatting.academicWeekNumber(state.selectedDate),
                            ),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (state.students.size > 1) {
                        var studentMenuOpen by remember { mutableStateOf(false) }
                        val activeStudent = state.students.firstOrNull { it.id == state.activeStudentId }
                            ?: state.students.first()
                        Box {
                            TextButton(onClick = { studentMenuOpen = true }) {
                                Text(activeStudent.shortName.ifBlank { activeStudent.fullName.substringBefore(" ") }, maxLines = 1)
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = studentMenuOpen,
                                onDismissRequest = { studentMenuOpen = false },
                            ) {
                                state.students.forEach { student ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(student.fullName, fontWeight = if (student.id == state.activeStudentId) FontWeight.Bold else FontWeight.Normal)
                                                Text(student.className, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        },
                                        onClick = {
                                            studentMenuOpen = false
                                            viewModel.selectStudent(student.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (state.selectedDate != state.today) {
                        TextButton(onClick = { viewModel.jumpToToday() }) {
                            Icon(Icons.Rounded.Today, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.action_today))
                        }
                    }
                    IconButton(onClick = viewModel::openSearch) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Поиск",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                        )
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
            WeekStrip(
                selectedDate = state.selectedDate,
                today = state.today,
                weekDays = state.weekDays,
                indicators = state.indicators,
                onSelectDate = { date ->
                    viewModel.selectDate(date)
                    val targetPage = dateToPage[date]
                    if (targetPage != null) {
                        coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
                    }
                },
            )

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
            )

            state.scheduleHint?.let { hint ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val pageDate = pageDates.getOrNull(page) ?: LocalDate.now()
                    val lessons = state.lessonsByDate[pageDate].orEmpty()
                    val nowTime = remember { LocalTime.now() }

                    if (lessons.isEmpty()) {
                        WeekendCard(
                            nextSchoolDay = state.nextSchoolDayDate,
                            vacations = state.vacations,
                            today = state.today,
                            onNextSchoolDay = { viewModel.jumpToNextSchoolDay() },
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                items = lessons,
                                key = { it.id },
                                contentType = { "lesson" },
                            ) { lesson ->
                                val isCurrent = pageDate == state.today &&
                                    !nowTime.isBefore(lesson.startTime) &&
                                    nowTime.isBefore(lesson.endTime)
                                LessonCard(
                                    lesson = lesson,
                                    isCurrentLesson = isCurrent,
                                    nowTime = nowTime,
                                    hasNote = !state.lessonNotes[lesson.id].isNullOrBlank(),
                                    onClick = { viewModel.openLessonDetails(lesson) },
                                    onToggleHomework = viewModel::toggleHomework,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedLesson?.let { lesson ->
        LessonDetailsSheet(
            lesson = lesson,
            noteText = state.lessonNotes[lesson.id].orEmpty(),
            reminderAtEpochMillis = state.lessonNoteReminders[lesson.id],
            downloadingAttachmentId = state.downloadingAttachmentId,
            onSaveNote = { text, reminder -> viewModel.saveLessonNote(lesson.id, text, reminder) },
            onDownloadAttachment = viewModel::downloadAndOpenAttachment,
            onDismiss = viewModel::closeLessonDetails,
            onToggleHomework = viewModel::toggleHomework,
            onOpenSubject = { id, name -> onOpenSubject(id, name, state.currentPeriodId) },
        )
    }

    if (state.isSearchOpen) {
        DiarySearchSheet(
            query = state.searchQuery,
            results = state.searchResults,
            onQueryChange = viewModel::updateSearchQuery,
            onSelectHit = { hit ->
                viewModel.closeSearch()
                hit.date?.let { viewModel.selectDate(it) }
                if (!hit.subjectId.isNullOrBlank()) {
                    onOpenSubject(hit.subjectId, hit.subjectName, state.currentPeriodId)
                }
            },
            onDismiss = viewModel::closeSearch,
        )
    }

    state.previewAttachment?.let { preview ->
        ru.granit.diary.ui.components.AttachmentPreviewDialog(
            attachment = preview,
            onDismiss = viewModel::dismissAttachmentPreview,
        )
    }
}

@Composable
private fun WeekStrip(
    selectedDate: LocalDate,
    today: LocalDate,
    weekDays: Int,
    indicators: Map<LocalDate, DayIndicator>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val monday = DateFormatting.mondayOf(selectedDate)
    val dates = (0 until weekDays).map { monday.plusDays(it.toLong()) }
    val gradePalette = LocalGradePalette.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        dates.forEach { date ->
            val isSelected = date == selectedDate
            val isToday = date == today
            val indicator = indicators[date]

            val bgColor = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            }
            val fgColor = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgColor)
                    .clickable { onSelectDate(date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = DateFormatting.shortWeekday(date),
                    style = MaterialTheme.typography.labelSmall,
                    color = fgColor.copy(alpha = if (isSelected) 0.85f else 0.7f),
                )
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.tabular().copy(
                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = fgColor,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.height(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (indicator?.hasGrades == true) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) fgColor else gradePalette.five.content),
                        )
                    }
                    if (indicator?.hasUndoneHomework == true) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) fgColor.copy(alpha = 0.75f) else gradePalette.three.content),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekendCard(
    nextSchoolDay: LocalDate?,
    vacations: List<ru.granit.diary.core.model.entity.Period>,
    today: LocalDate,
    onNextSchoolDay: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ru.granit.diary.ui.components.EmptyStateCard(
                title = stringResource(R.string.diary_weekend_title),
                subtitle = stringResource(R.string.diary_weekend_subtitle),
                icon = Icons.Rounded.Weekend,
                action = {
                    FilledTonalButton(onClick = onNextSchoolDay) {
                        Text(
                            text = if (nextSchoolDay != null) {
                                "К учебному дню · ${DateFormatting.dayMonthShort(nextSchoolDay)}"
                            } else {
                                stringResource(R.string.diary_next_school_day)
                            },
                        )
                    }
                },
            )
        }
        if (vacations.isNotEmpty()) {
            item {
                ru.granit.diary.ui.components.VacationListCard(
                    vacations = vacations,
                    today = today,
                )
            }
        }
    }
}
