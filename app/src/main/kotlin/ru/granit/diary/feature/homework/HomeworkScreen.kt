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
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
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
import androidx.compose.runtime.LaunchedEffect
import ru.granit.diary.ui.theme.LocalGradePalette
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
import androidx.compose.ui.text.font.FontWeight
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
    var subjectMenuExpanded by remember { mutableStateOf(false) }
    var focusHomework by remember { mutableStateOf<Homework?>(null) }
    var photoTargetHomeworkId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.deletedHomeworkNotice) {
        val msg = state.deletedHomeworkNotice ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(message = msg, actionLabel = "Отменить")
        if (res == SnackbarResult.ActionPerformed) {
            viewModel.undoDeletePersonalHomework()
        }
        viewModel.consumeDeletedNotice()
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val hwId = photoTargetHomeworkId
        photoTargetHomeworkId = null
        if (uri != null && hwId != null) {
            coroutineScope.launch {
                val saved = LocalPhotoStore.copyFromUriAsync(context, uri)
                if (saved != null) {
                    viewModel.addHomeworkAttachment(hwId, saved.first, saved.second)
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
                    if (state.groupedByDate.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val text = buildString {
                                    appendLine("Домашние задания:")
                                    state.groupedByDate.forEach { (date, list) ->
                                        appendLine()
                                        appendLine(DateFormatting.homeworkSectionHeader(date))
                                        list.forEach { hw ->
                                            val mark = if (hw.isCompleted) "✓" else "•"
                                            appendLine("$mark ${hw.subjectName}: ${hw.text}")
                                        }
                                    }
                                }.trim()
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                try {
                                    context.startActivity(Intent.createChooser(share, "Поделиться домашкой"))
                                } catch (_: Exception) {
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Поделиться домашкой")
                        }
                    }
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) viewModel.updateSearchQuery("")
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
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text("Поиск по предмету или тексту ДЗ") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.dayStripDates.isNotEmpty()) {
                val today = remember { LocalDate.now() }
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
                                    items(items, key = { it.id }, contentType = { "homework" }) { hw ->
                                        @Suppress("DEPRECATION")
                                        val dismissState = rememberSwipeToDismissBoxState(
                                            confirmValueChange = { value ->
                                                when (value) {
                                                    SwipeToDismissBoxValue.StartToEnd -> {
                                                        viewModel.toggleCompleted(hw.id, !hw.isCompleted)
                                                        false
                                                    }
                                                    SwipeToDismissBoxValue.EndToStart -> {
                                                        if (hw.isPersonal) {
                                                            viewModel.moveToTomorrow(hw)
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
                                                personalPhotos = state.personalAttachments[hw.id].orEmpty(),
                                                onCardClick = if (isWide) ({ wideSelectedHwId = hw.id }) else null,
                                                onAddPhoto = {
                                                    photoTargetHomeworkId = hw.id
                                                    photoPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                                    )
                                                },
                                                onOpenPhoto = viewModel::openPersonalAttachment,
                                                onDeletePhoto = { photo -> viewModel.deleteHomeworkAttachment(photo.id, photo.localPath) },
                                                onDownloadAttachment = viewModel::downloadAndOpenAttachment,
                                                onToggle = { checked -> viewModel.toggleCompleted(hw.id, checked) },
                                                onFocusTimer = if (!hw.isCompleted) {
                                                    { focusHomework = hw }
                                                } else {
                                                    null
                                                },
                                                onDelete = if (hw.isPersonal) {
                                                    { viewModel.deletePersonalHomework(hw) }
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
                        val selectedHw = allVisible.firstOrNull { it.id == wideSelectedHwId } ?: allVisible.firstOrNull()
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
                                    val photos = state.personalAttachments[selectedHw.id].orEmpty()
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
                                        onClick = { viewModel.toggleCompleted(selectedHw.id, !selectedHw.isCompleted) },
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

    focusHomework?.let { hw ->
        PomodoroDialog(
            homework = hw,
            onComplete = {
                viewModel.toggleCompleted(hw.id, true)
                focusHomework = null
            },
            onDismiss = { focusHomework = null },
        )
    }

    state.previewAttachment?.let { preview ->
        ru.granit.diary.ui.components.AttachmentPreviewDialog(
            attachment = preview,
            onDismiss = viewModel::dismissAttachmentPreview,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeworkItemCard(
    homework: Homework,
    downloadingAttachmentId: String?,
    personalPhotos: List<PersonalAttachmentEntity> = emptyList(),
    onCardClick: (() -> Unit)? = null,
    onAddPhoto: () -> Unit = {},
    onOpenPhoto: (PersonalAttachmentEntity) -> Unit = {},
    onDeletePhoto: (PersonalAttachmentEntity) -> Unit = {},
    onDownloadAttachment: (ru.granit.diary.core.model.entity.Attachment) -> Unit,
    onToggle: (Boolean) -> Unit,
    onFocusTimer: (() -> Unit)? = null,
    onDelete: (() -> Unit)?,
) {
    val alpha by animateFloatAsState(
        targetValue = if (homework.isCompleted) 0.56f else 1f,
        label = "hwAlpha",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onCardClick ?: {},
        enabled = onCardClick != null,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                checked = homework.isCompleted,
                onCheckedChange = onToggle,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = homework.subjectName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (homework.isPersonal) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.homework_personal_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                    if (homework.attachments.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                ru.granit.diary.ui.components.LinkableText(
                    text = homework.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (homework.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (homework.isPersonal || personalPhotos.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (homework.isPersonal) {
                            AssistChip(
                                onClick = onAddPhoto,
                                label = { Text("Фото") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            )
                        }
                        personalPhotos.forEach { photo ->
                            AssistChip(
                                onClick = { onOpenPhoto(photo) },
                                label = { Text(photo.displayName, maxLines = 1) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { onDeletePhoto(photo) },
                                        modifier = Modifier.size(18.dp),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Удалить фото", modifier = Modifier.size(13.dp))
                                    }
                                },
                            )
                        }
                    }
                }
                if (homework.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    homework.attachments.forEach { file ->
                        val loading = downloadingAttachmentId == file.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = { onDownloadAttachment(file) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = if (loading) "Загрузка: ${file.title}" else file.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (onFocusTimer != null) {
                IconButton(onClick = onFocusTimer) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = "Режим фокуса",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPersonalHomeworkSheet(
    subjects: List<SubjectOption>,
    onDismiss: () -> Unit,
    onSave: (SubjectOption, LocalDate, String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedSubject by remember { mutableStateOf(subjects.first()) }
    var subjectMenuOpen by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var text by remember { mutableStateOf("") }
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            text = if (text.isBlank()) spoken else "${text.trim()} $spoken"
        }
    }

    val quickDates = remember {
        val today = LocalDate.now()
        (0..4).map { today.plusDays(it.toLong()) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.homework_add_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )

            Box {
                OutlinedButton(
                    onClick = { subjectMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(selectedSubject.name, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = subjectMenuOpen,
                    onDismissRequest = { subjectMenuOpen = false },
                ) {
                    subjects.forEach { subject ->
                        DropdownMenuItem(
                            text = { Text(subject.name) },
                            onClick = {
                                selectedSubject = subject
                                subjectMenuOpen = false
                            },
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickDates) { date ->
                    FilterChip(
                        selected = date == selectedDate,
                        onClick = { selectedDate = date },
                        label = { Text(DateFormatting.weekdayAndDate(date)) },
                    )
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.homework_add_text)) },
                placeholder = { Text(stringResource(R.string.homework_add_text_hint)) },
                trailingIcon = {
                    val ctx = LocalContext.current
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Надиктуйте задание")
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (_: Exception) {
                                Toast.makeText(ctx, "Голосовой ввод недоступен", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Голосовой ввод")
                    }
                },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSave(selectedSubject, selectedDate, text) },
                enabled = text.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

@Composable
private fun PomodoroDialog(
    homework: Homework,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var totalSeconds by remember(homework.id) { mutableIntStateOf(25 * 60) }
    var remainingSeconds by remember(homework.id) { mutableIntStateOf(25 * 60) }
    var running by remember(homework.id) { mutableStateOf(false) }

    LaunchedEffect(running) {
        while (running && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            if (remainingSeconds == 0) {
                running = false
                onComplete()
            }
        }
    }

    val mm = (remainingSeconds / 60).toString().padStart(2, '0')
    val ss = (remainingSeconds % 60).toString().padStart(2, '0')

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Фокус: ${homework.subjectName}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "$mm:$ss",
                    style = MaterialTheme.typography.displayMedium.tabular().copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = homework.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 40).forEach { mins ->
                        FilterChip(
                            selected = totalSeconds == mins * 60,
                            onClick = {
                                running = false
                                totalSeconds = mins * 60
                                remainingSeconds = mins * 60
                            },
                            label = { Text("$mins мин") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { running = !running }) {
                Text(if (running) "Пауза" else "Старт")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(onClick = onComplete) {
                    Text("Готово")
                }
            }
        },
    )
}
