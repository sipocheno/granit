package ru.granit.diary.feature.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import kotlinx.coroutines.delay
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
    val context = androidx.compose.ui.platform.LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOnResume()
    }
    LaunchedEffect(state.updateStatusMessage) {
        val msg = state.updateStatusMessage ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        viewModel.consumeUpdateStatusMessage()
    }
    val liveNowTime by produceState(initialValue = LocalTime.now()) {
        while (true) {
            delay(30_000L)
            value = LocalTime.now()
        }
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
    // Мгновенная подсветка выбранного дня в полосе сверху без ожидания settledPage.
    val visibleDate = pageDates.getOrNull(pagerState.currentPage) ?: state.selectedDate

    // Синхронизация свайпа ленты уроков → выбранной даты во ViewModel (только после остановки, чтобы не спамить запросами)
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

    var isChangesSheetOpen by remember { mutableStateOf(false) }

    Scaffold(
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
                        )
                        Text(
                            text = stringResource(
                                R.string.diary_week_number,
                                DateFormatting.academicWeekNumber(visibleDate),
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
                    if (dayLessonsForShare.isNotEmpty()) {
                        IconButton(
                            onClick = {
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
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Поделиться расписанием")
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
                onSelectDate = { date ->
                    viewModel.selectDate(date)
                    val targetPage = dateToPage[date]
                    if (targetPage != null) {
                        coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
                    }
                },
                primaryDotDates = gradeDates,
                secondaryDotDates = hwDates,
            )

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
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
                                    Text("Пропустить")
                                }
                                TextButton(onClick = viewModel::dismissUpdate) {
                                    Text("Позже")
                                }
                                TextButton(onClick = viewModel::downloadAndInstallUpdate) {
                                    Text("Обновить", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "$progress%",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                TextButton(onClick = viewModel::cancelUpdateDownload) {
                                    Text("Отмена")
                                }
                            }
                        }
                        state.updateDownloadProgress?.let { progress ->
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth(),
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
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 840.dp
                    Row(modifier = Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) { page ->
                            val pageDate = pageDates.getOrNull(page) ?: LocalDate.now()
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
                                    items(
                                        items = lessons,
                                        key = { it.id },
                                        contentType = { "lesson" },
                                    ) { lesson ->
                                        val isCurrent = pageDate == state.today &&
                                            !liveNowTime.isBefore(lesson.startTime) &&
                                            liveNowTime.isBefore(lesson.endTime)
                                        LessonCard(
                                            lesson = lesson,
                                            isCurrentLesson = isCurrent,
                                            nowTime = liveNowTime,
                                            hasNote = !state.lessonNotes[lesson.id].isNullOrBlank(),
                                            onClick = { viewModel.openLessonDetails(lesson) },
                                            onToggleHomework = viewModel::toggleHomework,
                                        )
                                    }
                                }
                            }
                        }
                        if (isWide) {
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
                                        var wideDraftNote by remember(wideLesson.id, existingNote) { mutableStateOf(existingNote) }
                                        OutlinedTextField(
                                            value = wideDraftNote,
                                            onValueChange = { wideDraftNote = it },
                                            label = { Text("Личная заметка") },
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

    val isWideScreen = ru.granit.diary.ui.theme.rememberIsWideWindow()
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

    if (state.isSearchOpen) {
        DiarySearchSheet(
            query = state.searchQuery,
            results = state.searchResults,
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

    if (isChangesSheetOpen) {
        val changesSheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { isChangesSheetOpen = false },
            sheetState = changesSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.diary_changes_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                if (state.scheduleChanges.isEmpty()) {
                    ru.granit.diary.ui.components.EmptyStateCard(
                        title = stringResource(R.string.diary_changes_empty),
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(state.scheduleChanges, key = { it.id }, contentType = { "schedule_change" }) { change ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    isChangesSheetOpen = false
                                    viewModel.selectDate(LocalDate.ofEpochDay(change.dateEpochDay))
                                },
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "${DateFormatting.weekdayAndDate(LocalDate.ofEpochDay(change.dateEpochDay))} · ${change.lessonNumber}-й урок",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = change.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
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
private fun WhatsNewDialogIfUpgraded() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentVersion = ru.granit.diary.BuildConfig.VERSION_NAME
    var visible by remember {
        val sp = context.getSharedPreferences("granit_whats_new", android.content.Context.MODE_PRIVATE)
        val lastSeen = sp.getString("last_seen_version", null)
        if (lastSeen == null) {
            sp.edit { putString("last_seen_version", currentVersion) }
            mutableStateOf(false)
        } else {
            mutableStateOf(lastSeen != currentVersion)
        }
    }
    if (!visible) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {
            context.getSharedPreferences("granit_whats_new", android.content.Context.MODE_PRIVATE)
                .edit { putString("last_seen_version", currentVersion) }
            visible = false
        },
        title = { Text("Что нового в v$currentVersion") },
        text = {
            Text(
                text = buildString {
                    appendLine("• Автопроверка и установка обновлений с проверкой SHA-256")
                    appendLine("• Экспорт и восстановление сессии с паролем (AES-256-GCM)")
                    appendLine("• Сохранение состояния вкладок и NavigationRail на планшетах")
                    appendLine("• Расписание в PDF, подсветка контрольных и кнопка «В календарь»")
                    appendLine("• Обмен конфигом звонков/весов, заметки в Markdown и ZIP-бэкап с фото")
                    appendLine("• Поиск в ДЗ и оценках, undo удаления, шаринг дня и прогресс в виджете")
                    appendLine("• Темы обоев Gruvbox, тихие часы на уроках и тестовое уведомление")
                }.trim(),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    context.getSharedPreferences("granit_whats_new", android.content.Context.MODE_PRIVATE)
                        .edit { putString("last_seen_version", currentVersion) }
                    visible = false
                },
            ) { Text("Понятно") }
        },
    )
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
