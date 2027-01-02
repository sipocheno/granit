package ru.granit.diary.feature.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.ui.components.LessonCard
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.components.showAutoDismissSnackbar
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
    isWideScreen: Boolean = ru.granit.diary.ui.theme.rememberIsWideWindow(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOnResume()
    }
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(state.undoNotice) {
        val notice = state.undoNotice ?: return@LaunchedEffect
        val res = snackbarHostState.showAutoDismissSnackbar(
            message = notice,
            actionLabel = undoLabel,
        )
        if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) {
            viewModel.undoDelete()
        } else {
            viewModel.consumeUndoNotice()
        }
    }
    LaunchedEffect(state.updateStatusMessage) {
        val msg = state.updateStatusMessage ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        viewModel.consumeUpdateStatusMessage()
    }
    val liveNowTime by ru.granit.diary.data.AppClock.nowTime.collectAsStateWithLifecycle()
    val liveToday by ru.granit.diary.data.AppClock.today.collectAsStateWithLifecycle()
    var centerDate by remember { mutableStateOf(liveToday) }
    LaunchedEffect(state.selectedDate) {
        if (kotlin.math.abs(state.selectedDate.toEpochDay() - centerDate.toEpochDay()) > PAGER_CENTER_INDEX) {
            centerDate = state.selectedDate
        }
    }
    val showSunday = state.showSunday || state.selectedDate.dayOfWeek == java.time.DayOfWeek.SUNDAY
    val pageDates = remember(showSunday, centerDate) {
        val today = centerDate
        val start = if (!showSunday && today.dayOfWeek == java.time.DayOfWeek.SUNDAY) {
            today.plusDays(1)
        } else {
            today
        }
        val list = ArrayList<LocalDate>(PAGER_TOTAL_PAGES)
        val before = ArrayDeque<LocalDate>()
        var cursor = start.minusDays(1)
        while (before.size < PAGER_CENTER_INDEX) {
            if (showSunday || cursor.dayOfWeek != java.time.DayOfWeek.SUNDAY) {
                before.addFirst(cursor)
            }
            cursor = cursor.minusDays(1)
        }
        list.addAll(before)
        list.add(start)
        cursor = start.plusDays(1)
        while (list.size < PAGER_TOTAL_PAGES) {
            if (showSunday || cursor.dayOfWeek != java.time.DayOfWeek.SUNDAY) {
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
        initialPage = dateToPage[state.selectedDate] ?: PAGER_CENTER_INDEX,
        pageCount = { pageDates.size },
    )
    // Мгновенная подсветка выбранного дня в полосе сверху без ожидания settledPage.
    val visibleDate = pageDates.getOrNull(pagerState.currentPage) ?: state.selectedDate

    // Синхронизация свайпа ленты уроков → выбранной даты во ViewModel (только после остановки, чтобы не спамить запросами)
    val selectedDate by androidx.compose.runtime.rememberUpdatedState(state.selectedDate)
    LaunchedEffect(pagerState, pageDates) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page ->
                val date = pageDates.getOrNull(page) ?: return@collect
                if (date != selectedDate) {
                    viewModel.selectDate(date)
                }
            }
    }

    // Синхронизация внешнего изменения даты (кнопки «Сегодня» / «Показать завтра») → позиции пейджера
    LaunchedEffect(state.selectedDate, dateToPage) {
        val targetPage = dateToPage[state.selectedDate] ?: return@LaunchedEffect
        if (pagerState.currentPage != targetPage) {
            pagerState.scrollToPage(targetPage)
        }
    }

    var isChangesSheetOpen by remember { mutableStateOf(false) }
    var isImportantWorksOpen by remember { mutableStateOf(false) }
    var isWeekGridOpen by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                title = {
                    Column {
                        Text(
                            text = DateFormatting.monthTitle(visibleDate),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.diary_week_number,
                                DateFormatting.academicWeekNumber(visibleDate),
                            ),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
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
                                val firstName = activeStudent.shortName
                                    .ifBlank { activeStudent.fullName }
                                    .substringBefore(" ")
                                Text(
                                    text = firstName,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = studentMenuOpen,
                                onDismissRequest = { studentMenuOpen = false },
                            ) {
                                state.students.forEach { student ->
                                    val isArchived = student.extras["is_archived"] == "true"
                                    val subtitle = buildString {
                                        append(student.className)
                                        if (isArchived) {
                                            if (isNotEmpty()) append(" · ")
                                            append("архив")
                                        }
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(student.fullName, fontWeight = if (student.id == state.activeStudentId) FontWeight.Bold else FontWeight.Normal)
                                                if (subtitle.isNotBlank()) {
                                                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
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
                    if (visibleDate != state.today) {
                        TextButton(onClick = { viewModel.jumpToToday() }) {
                            Icon(Icons.Rounded.Today, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.action_today))
                        }
                    }
                    IconButton(
                        onClick = {
                            isChangesSheetOpen = true
                            viewModel.markScheduleChangesRead()
                        },
                    ) {
                        BadgedBox(
                            badge = {
                                if (state.unreadChangesCount > 0) {
                                    Badge {
                                        Text(
                                            text = state.unreadChangesCount.coerceAtMost(99).toString(),
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                        )
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = stringResource(R.string.diary_changes_title),
                            )
                        }
                    }
                    val dayLessonsForShare = state.lessonsByDate[visibleDate].orEmpty()
                    var overflowOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Ещё действия",
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shortcut_search_long)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    viewModel.openSearch()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_kontrolnye_i_vazhnye_raboty)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.EventNote, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    viewModel.loadUpcomingImportantWorks()
                                    isImportantWorksOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_setka_nedeli_pn_sb)) },
                                leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    isWeekGridOpen = true
                                },
                            )
                            if (dayLessonsForShare.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ui_podelitsya_raspisaniem)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        val text = buildString {
                                            appendLine("Расписание на ${DateFormatting.weekdayAndDate(visibleDate)}:")
                                            dayLessonsForShare.sortedBy { it.number }.forEach { l ->
                                                val time = "${DateFormatting.formatTime(l.startTime)}–${DateFormatting.formatTime(l.endTime)}"
                                                val room = l.room?.let { " (каб. $it)" }.orEmpty()
                                                val hw = l.homework?.takeIf { it.isMeaningful }?.let { " — ДЗ: ${it.text}" }.orEmpty()
                                                appendLine("${l.number}. $time · ${l.subjectName}$room$hw")
                                            }
                                        }.trim()
                                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                                        }
                                        try {
                                            context.startActivity(android.content.Intent.createChooser(share, "Поделиться расписанием"))
                                        } catch (_: Exception) {
                                        }
                                    },
                                )
                            }
                        }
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
        val monday = DateFormatting.mondayOf(visibleDate)
        val weekDates = remember(monday, state.weekDays) {
            (0 until state.weekDays).map { monday.plusDays(it.toLong()) }
        }
        val gradeDates = remember(state.indicators) {
            state.indicators.filterValues { it.hasGrades }.keys
        }
        val hwDates = remember(state.indicators) {
            state.indicators.filterValues { it.hasUndoneHomework }.keys
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ru.granit.diary.ui.components.EqualWidthWeekStrip(
                dates = weekDates,
                selectedDate = visibleDate,
                today = state.today,
                onSelectDate = viewModel::selectDate,
                primaryDotDates = gradeDates,
                secondaryDotDates = hwDates,
            )

            if (state.showTomorrowSuggestion) {
                TextButton(onClick = viewModel::jumpToNextSchoolDay) {
                    Text(stringResource(R.string.diary_next_school_day))
                }
            }

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
                sessionExpiredHint = state.sessionExpiredHint,
            )

            state.availableUpdate?.let { update ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Доступно обновление v${update.versionName}",
                                style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            val progress = state.updateDownloadProgress
                            if (progress == null) {
                                TextButton(onClick = viewModel::skipUpdate) {
                                    Text(stringResource(R.string.ui_propustit))
                                }
                                TextButton(onClick = viewModel::dismissUpdate) {
                                    Text(stringResource(R.string.ui_pozzhe))
                                }
                                TextButton(onClick = viewModel::downloadAndInstallUpdate) {
                                    Text(stringResource(R.string.ui_obnovit), fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "$progress%",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                TextButton(onClick = viewModel::cancelUpdateDownload) {
                                    Text(stringResource(R.string.action_cancel))
                                }
                            }
                        }
                        state.updateDownloadProgress?.let { progress ->
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!update.hasSha256) {
                            Text(
                                text = stringResource(R.string.ui_vnimanie_sha_256_otsutstvuet_v_reliz),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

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
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) { page ->
                            val pageDate = pageDates.getOrNull(page) ?: liveToday
                            val lessons = state.lessonsByDate[pageDate].orEmpty()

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
                                    if (pageDate == state.today) {
                                        val activeLessons = lessons.filter { !it.isCancelled }.sortedBy { it.number }
                                        val ongoingLesson = activeLessons.firstOrNull {
                                            it.isOngoingAt(liveNowTime)
                                        }
                                        val nextUpcoming = if (ongoingLesson == null) {
                                            activeLessons.firstOrNull { it.startTime?.isAfter(liveNowTime) == true }
                                        } else {
                                            null
                                        }
                                        if (ongoingLesson != null) {
                                            item(key = "live_lesson_countdown", contentType = "countdown") {
                                                LessonCountdownBanner(
                                                    lesson = ongoingLesson,
                                                    nowTime = liveNowTime,
                                                    isOngoing = true,
                                                    onClick = { viewModel.openLessonDetails(ongoingLesson) },
                                                )
                                            }
                                        } else if (nextUpcoming != null) {
                                            val minsToNext = java.time.Duration.between(liveNowTime, nextUpcoming.startTime).toMinutes()
                                            if (minsToNext in 0..45) {
                                                item(key = "next_lesson_countdown", contentType = "countdown") {
                                                    LessonCountdownBanner(
                                                        lesson = nextUpcoming,
                                                        nowTime = liveNowTime,
                                                        isOngoing = false,
                                                        onClick = { viewModel.openLessonDetails(nextUpcoming) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    val dayEpochKey = pageDate.toEpochDay()
                                    val dayNoteText = state.dayNotes[dayEpochKey].orEmpty()
                                    item(key = "day_note_$dayEpochKey", contentType = "day_note") {
                                        var showDayNoteDialog by remember(dayEpochKey) { mutableStateOf(false) }
                                        DayNoteBanner(
                                            noteText = dayNoteText,
                                            onClick = { showDayNoteDialog = true },
                                        )
                                        if (showDayNoteDialog) {
                                            DayNoteDialog(
                                                date = pageDate,
                                                initialText = dayNoteText,
                                                onSave = { newText ->
                                                    viewModel.saveDayNote(pageDate, newText)
                                                    showDayNoteDialog = false
                                                },
                                                onDismiss = { showDayNoteDialog = false },
                                            )
                                        }
                                    }
                                    items(
                                        items = lessons,
                                        key = { it.id },
                                        contentType = { "lesson" },
                                    ) { lesson ->
                                        val isCurrent = pageDate == state.today &&
                                            lesson.isOngoingAt(liveNowTime)
                                        val dayEpoch = pageDate.toEpochDay()
                                        val matchedChange = state.scheduleChanges.firstOrNull { ch ->
                                            ch.dateEpochDay == dayEpoch &&
                                                ch.lessonNumber == lesson.number &&
                                                ch.subjectId == lesson.subjectId
                                        } ?: state.scheduleChanges.firstOrNull { ch ->
                                            ch.dateEpochDay == dayEpoch &&
                                                ch.lessonNumber == lesson.number &&
                                                "замен" in ch.description.lowercase()
                                        }
                                        val changeBadge = matchedChange?.let { ch ->
                                            val desc = ch.description.lowercase()
                                            when {
                                                "замен" in desc -> "Замена"
                                                "кабинет" in desc || "перенес" in desc -> "Перенос кабинета"
                                                "нов" in desc || "добав" in desc -> "Новый урок"
                                                "отмен" in desc -> "Отмена"
                                                else -> "Изменено"
                                            }
                                        }
                                        LessonCard(
                                            lesson = lesson,
                                            isCurrentLesson = isCurrent,
                                            nowTime = liveNowTime,
                                            hasNote = !state.lessonNotes[lesson.id].isNullOrBlank(),
                                            noteText = state.lessonNotes[lesson.id],
                                            changeBadge = changeBadge,
                                            onClick = { viewModel.openLessonDetails(lesson) },
                                            onToggleHomework = viewModel::toggleHomework,
                                        )
                                    }
                                }
                            }
                        }
                        if (isWideScreen) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                                modifier = Modifier
                                    .weight(0.9f)
                                    .fillMaxHeight()
                                    .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 12.dp),
                            ) {
                                val wideLesson = state.selectedLesson
                                if (wideLesson == null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ru.granit.diary.ui.components.EmptyStateCard(
                                            title = "Выберите урок",
                                            subtitle = "Здесь отобразятся тема, оценки, ДЗ и заметка",
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = wideLesson.subjectName,
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        )
                                        Text(
                                            text = buildString {
                                                append("${DateFormatting.formatTime(wideLesson.startTime)}–${DateFormatting.formatTime(wideLesson.endTime)}")
                                                wideLesson.room?.let { append(" · каб. $it") }
                                            },
                                            style = MaterialTheme.typography.bodySmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        wideLesson.teacherName?.let {
                                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        wideLesson.topic?.let {
                                            Text(text = it, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (wideLesson.grades.isNotEmpty()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                wideLesson.grades.forEach { g ->
                                                    ru.granit.diary.ui.components.GradeBadge(
                                                        rawValue = g.rawValue,
                                                        numericValue = g.value,
                                                        size = 34.dp,
                                                    )
                                                }
                                            }
                                        }
                                        wideLesson.homework?.takeIf { it.isMeaningful }?.let { hw ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Text(
                                                        text = hw.text,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Switch(
                                                        checked = hw.isCompleted,
                                                        onCheckedChange = { viewModel.toggleHomework(hw.id, it) },
                                                    )
                                                }
                                            }
                                        }
                                        val existingNote = state.lessonNotes[wideLesson.id].orEmpty()
                                        var wideDraftNote by remember(wideLesson.id) { mutableStateOf(existingNote) }
                                        OutlinedTextField(
                                            value = wideDraftNote,
                                            onValueChange = { wideDraftNote = it },
                                            label = { Text(stringResource(R.string.ui_lichnaya_zametka)) },
                                            minLines = 2,
                                            maxLines = 5,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (wideDraftNote.trim() != existingNote.trim()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        viewModel.saveLessonNote(
                                                            wideLesson.id,
                                                            wideDraftNote,
                                                            state.lessonNoteReminders[wideLesson.id],
                                                        )
                                                    },
                                                ) {
                                                    Text(stringResource(R.string.action_save))
                                                }
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { onOpenSubject(wideLesson.subjectId, wideLesson.subjectName, state.currentPeriodId) },
                                        ) {
                                            Text(stringResource(R.string.diary_open_subject_grades))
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

    if (!isWideScreen) {
        state.selectedLesson?.let { lesson ->
            LessonDetailsSheet(
                lesson = lesson,
                noteText = state.lessonNotes[lesson.id].orEmpty(),
                reminderAtEpochMillis = state.lessonNoteReminders[lesson.id],
                downloadingAttachmentId = state.downloadingAttachmentId,
                notePhotos = state.personalAttachments[lesson.id].orEmpty(),
                onAddNotePhoto = { path, name -> viewModel.addNoteAttachment(lesson.id, path, name) },
                onOpenNotePhoto = viewModel::openPersonalAttachment,
                onDeleteNotePhoto = { photo -> viewModel.deleteNoteAttachment(photo.id, photo.localPath) },
                onSaveNote = { text, reminder -> viewModel.saveLessonNote(lesson.id, text, reminder) },
                onDownloadAttachment = viewModel::downloadAndOpenAttachment,
                onDismiss = viewModel::closeLessonDetails,
                onToggleHomework = viewModel::toggleHomework,
                onOpenSubject = { id, name -> onOpenSubject(id, name, state.currentPeriodId) },
            )
        }
    }

    val search by viewModel.searchState.collectAsStateWithLifecycle()
    if (search.isOpen && search.studentId == state.activeStudentId) {
        DiarySearchSheet(
            resultQuery = search.query,
            isSearching = search.isSearching,
            searchFailed = search.failed,
            onRetry = viewModel::retrySearch,
            results = search.results,
            onQueryChange = viewModel::updateSearchQuery,
            onSelectHit = { hit ->
                if (!hit.lessonId.isNullOrBlank() && hit.date != null) {
                    viewModel.openLessonFromSearch(hit)
                } else {
                    viewModel.closeSearch()
                    hit.date?.let { viewModel.selectDate(it) }
                    if (!hit.subjectId.isNullOrBlank()) {
                        onOpenSubject(hit.subjectId, hit.subjectName, state.currentPeriodId)
                    }
                }
            },
            onDismiss = viewModel::closeSearch,
        )
    }

    if (isImportantWorksOpen) {
        ImportantWorksSheet(
            items = state.upcomingImportantWorks,
            onSelectDate = { date ->
                isImportantWorksOpen = false
                viewModel.selectDate(date)
            },
            onScheduleDayBeforeReminder = viewModel::scheduleDayBeforeReminder,
            onDismiss = { isImportantWorksOpen = false },
        )
    }

    if (isWeekGridOpen) {
        val monday = DateFormatting.mondayOf(visibleDate)
        val weekMap = remember(state.lessonsByDate, monday) {
            val hasSunday = state.lessonsByDate[monday.plusDays(6)].orEmpty().isNotEmpty()
            val dayCount = if (hasSunday) 7 else 6
            (0 until dayCount).associate { offset ->
                val d = monday.plusDays(offset.toLong())
                d to state.lessonsByDate[d].orEmpty()
            }
        }
        val changedKeys = remember(state.scheduleChanges) {
            state.scheduleChanges.map { it.dateEpochDay to it.lessonNumber }.toSet()
        }
        PermanentScheduleSheet(
            weekLessonsByDate = weekMap,
            changedLessonKeys = changedKeys,
            onSelectDate = { date ->
                isWeekGridOpen = false
                viewModel.selectDate(date)
            },
            onDismiss = { isWeekGridOpen = false },
        )
    }

    if (isChangesSheetOpen) {
        ScheduleChangesSheet(
            changes = state.scheduleChanges,
            onSelectDate = { date ->
                isChangesSheetOpen = false
                viewModel.selectDate(date)
            },
            onDismiss = { isChangesSheetOpen = false },
        )
    }

    state.previewAttachment?.let { preview ->
        ru.granit.diary.ui.components.AttachmentPreviewDialog(
            attachment = preview,
            onDismiss = viewModel::dismissAttachmentPreview,
        )
    }

    WhatsNewDialogIfUpgraded()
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
        item(key = "weekend_card", contentType = "weekend_card") {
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
            item(key = "vacations_card", contentType = "vacations_card") {
                ru.granit.diary.ui.components.VacationListCard(
                    vacations = vacations,
                    today = today,
                )
            }
        }
    }
}
