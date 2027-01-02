package ru.granit.diary.feature.homework

import androidx.compose.animation.core.animateFloatAsState
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.data.attachmentKind
import ru.granit.diary.data.homeworkKind
import ru.granit.diary.data.LocalPhotoStore
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.components.showAutoDismissSnackbar
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeworkScreen(
    viewModel: HomeworkViewModel,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var isSearchVisible by remember { mutableStateOf(false) }
    var searchInput by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.searchQuery, TextRange(state.searchQuery.length)))
    }
    var subjectMenuExpanded by remember { mutableStateOf(false) }
    var focusHomeworkId by rememberSaveable { mutableStateOf<String?>(null) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showArchiveSheet by remember { mutableStateOf(false) }
    var seriesDeleteCandidate by remember { mutableStateOf<Homework?>(null) }
    var photoTargetHomeworkId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    var photoTargetKind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(state.deletedHomeworkNotice) {
        val msg = state.deletedHomeworkNotice ?: return@LaunchedEffect
        val res = snackbarHostState.showAutoDismissSnackbar(message = msg, actionLabel = undoLabel)
        viewModel.finishDeletion(res == SnackbarResult.ActionPerformed)
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val hwId = photoTargetHomeworkId
        val ownerKind = photoTargetKind
        photoTargetKind = null
        photoTargetHomeworkId = null
        if (uri != null && hwId != null && ownerKind != null) {
            coroutineScope.launch {
                val saved = LocalPhotoStore.copyFromUriAsync(context, uri)
                if (saved != null) {
                    viewModel.addHomeworkAttachment(ownerKind, hwId, saved.first, saved.second)
                } else {
                    Toast.makeText(context, "Не удалось сохранить фото", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = stringResource(R.string.homework_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                actions = {
                    IconButton(onClick = { showArchiveSheet = true }) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Rounded.Schedule,
                            contentDescription = "Архив личных ДЗ",
                        )
                    }
                    if (state.groupedByDate.isNotEmpty()) {
                        IconButton(onClick = { showShareSheet = true }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Поделиться домашкой")
                        }
                    }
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
                            contentDescription = "Поиск по ДЗ",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = viewModel::openAddDialog,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.homework_add_title))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Общая полоса прокрутки по дням
            if (isSearchVisible) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { value ->
                        searchInput = value
                        viewModel.updateSearchQuery(value.text)
                    },
                    placeholder = { Text(stringResource(R.string.ui_poisk_po_predmetu_ili_tekstu_dz)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.dayStripDates.isNotEmpty()) {
                val today by ru.granit.diary.data.AppClock.today.collectAsStateWithLifecycle()
                ru.granit.diary.ui.components.HorizontalDayStrip(
                    dates = state.dayStripDates,
                    selectedDate = state.selectedDate,
                    today = today,
                    onSelectDate = viewModel::selectDate,
                    secondaryDotDates = state.datesWithUndoneHomework,
                    autoScrollToTarget = today,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.ACTIVE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.ACTIVE) },
                        label = { Text(stringResource(R.string.homework_filter_active)) },
                    )
                }
                item {
                    val overdueLabel = if (state.overdueCount > 0) {
                        "Просроченные (${state.overdueCount})"
                    } else {
                        "Просроченные"
                    }
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.OVERDUE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.OVERDUE) },
                        label = { Text(overdueLabel) },
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.DONE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.DONE) },
                        label = { Text(stringResource(R.string.homework_filter_done)) },
                    )
                }
                item {
                    Box {
                        val selectedLabel = state.subjects
                            .firstOrNull { it.id == state.selectedSubjectId }?.name
                            ?: stringResource(R.string.homework_filter_subject)
                        FilterChip(
                            selected = state.selectedSubjectId != null,
                            onClick = { subjectMenuExpanded = true },
                            label = { Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = {
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(
                            expanded = subjectMenuExpanded,
                            onDismissRequest = { subjectMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.homework_all_subjects)) },
                                onClick = {
                                    viewModel.selectSubject(null)
                                    subjectMenuExpanded = false
                                },
                            )
                            state.subjects.forEach { subject ->
                                DropdownMenuItem(
                                    text = { Text(subject.name) },
                                    onClick = {
                                        viewModel.selectSubject(subject.id)
                                        subjectMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
            )

            val isWide = ru.granit.diary.ui.theme.rememberIsWideWindow()
            var wideSelectedHwId by remember { mutableStateOf<String?>(null) }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        if (state.groupedByDate.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ru.granit.diary.ui.components.EmptyStateCard(
                                    title = stringResource(R.string.homework_empty),
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                state.groupedByDate.forEach { (date, items) ->
                                    stickyHeader(key = "header-$date") {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = DateFormatting.homeworkSectionHeader(date),
                                                style = MaterialTheme.typography.labelLarge.tabular().copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(vertical = 8.dp),
                                            )
                                        }
                                    }
                                    items(items, key = { it.homeworkKind + ":" + it.id }, contentType = { "homework" }) { hw ->
                                        val currentHw by androidx.compose.runtime.rememberUpdatedState(hw)
                                        @Suppress("DEPRECATION")
                                        val dismissState = rememberSwipeToDismissBoxState(
                                            confirmValueChange = { value ->
                                                when (value) {
                                                    SwipeToDismissBoxValue.StartToEnd -> {
                                                        viewModel.toggleCompleted(currentHw, !currentHw.isCompleted)
                                                        false
                                                    }
                                                    SwipeToDismissBoxValue.EndToStart -> {
                                                        if (currentHw.isPersonal) {
                                                            viewModel.moveToTomorrow(currentHw)
                                                        }
                                                        false
                                                    }
                                                    SwipeToDismissBoxValue.Settled -> false
                                                }
                                            },
                                        )
                                        SwipeToDismissBox(
                                            state = dismissState,
                                            enableDismissFromEndToStart = hw.isPersonal,
                                            backgroundContent = {
                                                val isStart = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
                                                val bg = if (isStart) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(18.dp))
                                                        .background(bg)
                                                        .padding(horizontal = 20.dp),
                                                    contentAlignment = if (isStart) Alignment.CenterStart else Alignment.CenterEnd,
                                                ) {
                                                    Icon(
                                                        imageVector = if (isStart) Icons.Rounded.Check else Icons.Rounded.Schedule,
                                                        contentDescription = null,
                                                    )
                                                }
                                            },
                                        ) {
                                            HomeworkItemCard(
                                                homework = hw,
                                                downloadingAttachmentId = state.downloadingAttachmentId,
                                                personalPhotos = state.personalAttachments[hw.attachmentKind to hw.id].orEmpty(),
                                                onCardClick = if (isWide) ({ wideSelectedHwId = hw.homeworkKind + ":" + hw.id }) else null,
                                                onAddPhoto = {
                                                    photoTargetHomeworkId = hw.id
                                                    photoTargetKind = hw.attachmentKind
                                                    photoPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                                    )
                                                },
                                                onOpenPhoto = viewModel::openPersonalAttachment,
                                                onDeletePhoto = { photo -> viewModel.deleteHomeworkAttachment(photo.id, photo.localPath) },
                                                onDownloadAttachment = viewModel::downloadAndOpenAttachment,
                                                onToggle = { checked -> viewModel.toggleCompleted(hw, checked) },
                                                onToggleInProgress = if (hw.isPersonal) {
                                                    { viewModel.togglePersonalInProgress(hw) }
                                                } else {
                                                    null
                                                },
                                                onToggleHighPriority = if (hw.isPersonal) {
                                                    { viewModel.togglePersonalHighPriority(hw) }
                                                } else {
                                                    null
                                                },
                                                onFocusTimer = if (!hw.isCompleted) {
                                                    { focusHomeworkId = hw.homeworkKind + ":" + hw.id }
                                                } else {
                                                    null
                                                },
                                                onDelete = if (hw.isPersonal) {
                                                    {
                                                        if (hw.seriesId != null) {
                                                            seriesDeleteCandidate = hw
                                                        } else {
                                                            viewModel.deletePersonalHomework(hw)
                                                        }
                                                    }
                                                } else {
                                                    null
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isWide) {
                        val allVisible = state.groupedByDate.values.flatten()
                        val selectedHw = allVisible.firstOrNull { it.homeworkKind + ":" + it.id == wideSelectedHwId } ?: allVisible.firstOrNull()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxSize()
                                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 16.dp),
                        ) {
                            if (selectedHw == null) {
                                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    ru.granit.diary.ui.components.EmptyStateCard(
                                        title = "Выберите задание",
                                        subtitle = "Здесь отобразится текст и вложения",
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = selectedHw.subjectName,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Text(
                                        text = DateFormatting.weekdayAndDate(selectedHw.date),
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    ru.granit.diary.ui.components.LinkableText(
                                        text = selectedHw.text,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    val photos = state.personalAttachments[selectedHw.attachmentKind to selectedHw.id].orEmpty()
                                    photos.forEach { photo ->
                                        AssistChip(
                                            onClick = { viewModel.openPersonalAttachment(photo) },
                                            label = { Text(photo.displayName, maxLines = 1) },
                                        )
                                    }
                                    selectedHw.attachments.forEach { att ->
                                        AssistChip(
                                            onClick = { viewModel.downloadAndOpenAttachment(att) },
                                            label = { Text(att.title, maxLines = 1) },
                                            leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.toggleCompleted(selectedHw, !selectedHw.isCompleted) },
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Text(if (selectedHw.isCompleted) "Отметить невыполненным" else stringResource(R.string.action_done))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.isAddDialogOpen) {
        AddPersonalHomeworkSheet(
            subjects = state.subjects.ifEmpty {
                listOf(SubjectOption("other", "Общее"))
            },
            onDismiss = viewModel::closeAddDialog,
            onSave = viewModel::addPersonalHomework,
        )
    }

    val focusHomework = focusHomeworkId?.let { id ->
        state.groupedByDate.values.flatten().firstOrNull { it.homeworkKind + ":" + it.id == id }
    }
    focusHomework?.let { hw ->
        PomodoroDialog(
            homework = hw,
            onComplete = {
                viewModel.toggleCompleted(hw, true)
                focusHomeworkId = null
            },
            onDismiss = { focusHomeworkId = null },
        )
    }

    if (showShareSheet) {
        ShareHomeworkSheet(
            groupedByDate = state.groupedByDate,
            onDismiss = { showShareSheet = false },
        )
    }

    if (showArchiveSheet) {
        PersonalHomeworkArchiveSheet(
            items = state.completedPersonalHomeworks,
            onRestore = { hw -> viewModel.toggleCompleted(hw, false) },
            onCopyToTomorrow = { hw -> viewModel.copyPersonalHomeworkToTomorrow(hw) },
            onDismiss = { showArchiveSheet = false },
        )
    }

    seriesDeleteCandidate?.let { hw ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { seriesDeleteCandidate = null },
            title = { Text("Удалить повторяющееся задание?") },
            text = {
                Text("«${hw.subjectName}»: удалить только это задание или всю серию?")
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val sid = hw.seriesId
                        seriesDeleteCandidate = null
                        if (sid != null) {
                            viewModel.deletePersonalHomeworkSeries(sid, hw.subjectName)
                        } else {
                            viewModel.deletePersonalHomework(hw)
                        }
                    },
                ) {
                    Text("Всю серию")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        seriesDeleteCandidate = null
                        viewModel.deletePersonalHomework(hw)
                    },
                ) {
                    Text("Только это")
                }
            },
        )
    }

    state.previewAttachment?.let { preview ->
        ru.granit.diary.ui.components.AttachmentPreviewDialog(
            attachment = preview,
            onDismiss = viewModel::dismissAttachmentPreview,
        )
    }
}

