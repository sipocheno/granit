package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import ru.granit.diary.R
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.entity.Student

/**
 * Секция «Аккаунт и данные» в настройках приложения.
 */
@Composable
internal fun AccountSection(
    activeStudent: Student?,
    activePortal: PortalDescriptor?,
    isDemoMode: Boolean,
    sessionExpired: Boolean,
    hasLastCrash: Boolean,
    onOpenReLogin: () -> Unit,
    onOpenSwitchStudent: () -> Unit,
    onExportSession: () -> Unit,
    onImportSession: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onPreviewCrash: () -> Unit,
    onClearCrash: () -> Unit,
    onReportGithub: () -> Unit,
    onClearCache: () -> Unit,
    onLogout: () -> Unit,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_section_account)) {
        activeStudent?.let { student ->
            Column {
                Text(
                    text = student.shortName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = "${student.className} · ${student.schoolName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val statusLabel = when {
            isDemoMode -> stringResource(R.string.settings_session_demo)
            sessionExpired -> activePortal?.sessionExpiredHint
                ?: stringResource(R.string.settings_session_expired)
            else -> activePortal?.displayName?.let { "Сессия «$it» активна" }
                ?: stringResource(R.string.settings_session_active)
        }
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelMedium,
            color = if (sessionExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        TextButton(onClick = onOpenReLogin, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = activePortal?.authButtonLabel ?: stringResource(R.string.settings_refresh_esia),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TextButton(onClick = onOpenSwitchStudent, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_switch_student), modifier = Modifier.fillMaxWidth())
        }
        if (!isDemoMode) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Text(
                text = stringResource(R.string.ui_obnovlenie_poverh_sohranyaet_vhod_na),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onExportSession, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_eksportirovat_sessiyu_s_parolem), modifier = Modifier.fillMaxWidth())
            }
        }
        TextButton(onClick = onImportSession, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_vosstanovit_sessiyu_iz_fayla_2), modifier = Modifier.fillMaxWidth())
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        TextButton(onClick = onCopyDiagnostics, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_skopirovat_diagnosticheskiy_otchet), modifier = Modifier.fillMaxWidth())
        }
        if (hasLastCrash) {
            TextButton(onClick = onPreviewCrash, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_predprosmotr_poslednego_sboya), modifier = Modifier.fillMaxWidth())
            }
            TextButton(onClick = onClearCrash, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_ochistit_zhurnal_sboev), modifier = Modifier.fillMaxWidth())
            }
        }
        TextButton(onClick = onReportGithub, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_soobschit_ob_oshibke_github), modifier = Modifier.fillMaxWidth())
        }
        TextButton(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_clear_cache), modifier = Modifier.fillMaxWidth())
        }
        TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.settings_logout),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
