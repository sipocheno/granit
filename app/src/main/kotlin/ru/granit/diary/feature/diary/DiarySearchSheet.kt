package ru.granit.diary.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiarySearchHit
import ru.granit.diary.ui.components.EmptyStateCard
import ru.granit.diary.ui.theme.tabular
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiarySearchSheet(
    query: String,
    results: List<DiarySearchHit>,
    onQueryChange: (String) -> Unit,
    onSelectHit: (DiarySearchHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.shortcut_search_long),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.ui_temy_dz_zametki_kommentarii)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (query.trim().length < 2) {
                EmptyStateCard(
                    title = "Введите минимум 2 символа",
                    subtitle = "Ищем по темам уроков, ДЗ, заметкам и комментариям учителей",
                )
            } else if (results.isEmpty()) {
                EmptyStateCard(title = "Ничего не найдено")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(results, key = { it.id }, contentType = { "search_hit" }) { hit ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectHit(hit) },
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${hit.subjectName} · ${hit.kind.label}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    hit.date?.let { d ->
                                        Text(
                                            text = DateFormatting.dayMonthShort(d),
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                val highlightBg = MaterialTheme.colorScheme.primaryContainer
                                val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                                val q = query.trim()
                                val annotated = if (q.length >= 2) {
                                    buildAnnotatedString {
                                        append(hit.snippet)
                                        val lowerText = hit.snippet.lowercase()
                                        val lowerQ = q.lowercase()
                                        var idx = lowerText.indexOf(lowerQ)
                                        while (idx >= 0) {
                                            addStyle(
                                                SpanStyle(
                                                    background = highlightBg,
                                                    color = highlightFg,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                start = idx,
                                                end = (idx + lowerQ.length).coerceAtMost(hit.snippet.length),
                                            )
                                            idx = lowerText.indexOf(lowerQ, startIndex = idx + lowerQ.length)
                                        }
                                    }
                                } else {
                                    buildAnnotatedString { append(hit.snippet) }
                                }
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
