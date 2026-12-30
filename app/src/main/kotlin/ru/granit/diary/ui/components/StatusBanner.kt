package ru.granit.diary.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.KeyOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

/**
 * Ненавязчивый баннер статуса. Скрыт, когда проблем нет.
 */
@Composable
fun StatusBanner(
    error: DiaryError?,
    lastSyncEpochMillis: Long?,
    onReLogin: () -> Unit,
    modifier: Modifier = Modifier,
    sessionExpiredHint: String? = null,
) {
    AnimatedVisibility(visible = error != null, modifier = modifier) {
        if (error == null) return@AnimatedVisibility
        val isSessionExpired = error is DiaryError.SessionExpired
        val icon = when (error) {
            DiaryError.SessionExpired -> Icons.Rounded.KeyOff
            DiaryError.NetworkUnavailable -> Icons.Rounded.CloudOff
            else -> Icons.Rounded.WarningAmber
        }
        val bgColor = if (isSessionExpired) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
        val fgColor = if (isSessionExpired) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        }

        val message = when (error) {
            DiaryError.SessionExpired -> sessionExpiredHint ?: stringResource(R.string.status_session_expired)
            DiaryError.NetworkUnavailable -> {
                val base = stringResource(R.string.status_offline)
                if (lastSyncEpochMillis != null) {
                    val time = DateFormatting.formatEpochMillisTime(lastSyncEpochMillis)
                    "$base · ${stringResource(R.string.status_updated_at, time)}"
                } else {
                    base
                }
            }
            DiaryError.PortalMaintenance -> stringResource(R.string.status_portal_maintenance)
            is DiaryError.ParseError -> stringResource(R.string.status_parse_error)
            is DiaryError.Unknown -> error.message ?: stringResource(R.string.status_portal_maintenance)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
                .padding(start = 14.dp, end = if (isSessionExpired) 6.dp else 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = fgColor,
                modifier = Modifier.weight(1f),
            )
            if (isSessionExpired) {
                TextButton(onClick = onReLogin) {
                    Text(
                        text = stringResource(R.string.action_login),
                        color = fgColor,
                    )
                }
            }
        }
    }
}
