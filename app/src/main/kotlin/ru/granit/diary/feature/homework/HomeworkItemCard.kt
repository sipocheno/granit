package ru.granit.diary.feature.homework

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.ui.components.LinkableText

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeworkItemCard(
    homework: Homework,
    downloadingAttachmentId: String?,
    personalPhotos: List<PersonalAttachmentEntity> = emptyList(),
    onCardClick: (() -> Unit)? = null,
    onAddPhoto: () -> Unit = {},
    onOpenPhoto: (PersonalAttachmentEntity) -> Unit = {},
    onDeletePhoto: (PersonalAttachmentEntity) -> Unit = {},
    onDownloadAttachment: (Attachment) -> Unit,
    onToggle: (Boolean) -> Unit,
    onToggleInProgress: (() -> Unit)? = null,
    onToggleHighPriority: (() -> Unit)? = null,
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
                LinkableText(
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
                                label = { Text(stringResource(R.string.ui_foto)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            )
                            if (onToggleInProgress != null) {
                                AssistChip(
                                    onClick = onToggleInProgress,
                                    label = { Text(if (homework.isInProgress) "В процессе ✓" else "В процессе") },
                                )
                            }
                            if (onToggleHighPriority != null) {
                                AssistChip(
                                    onClick = onToggleHighPriority,
                                    label = { Text(if (homework.isHighPriority) "Важно ★" else "Важно") },
                                )
                            }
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
