package com.safar.browser.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safar.browser.R
import com.safar.browser.data.AppThemeMode
import com.safar.browser.data.SafarBackupPayload
import com.safar.browser.data.SearchEngine
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    searchEngine: SearchEngine,
    addressAtBottom: Boolean,
    themeMode: AppThemeMode,
    savedCredentialsCount: Int,
    onBack: () -> Unit,
    onOpenPasswords: () -> Unit,
    onSearchEngineSelected: (SearchEngine) -> Unit,
    onAddressPositionSelected: (Boolean) -> Unit,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onClearHistory: () -> Unit,
    onExportBackup: (Uri, (Boolean) -> Unit) -> Unit,
    onParseBackup: (Uri, (SafarBackupPayload?) -> Unit) -> Unit,
    onApplyBackup: (SafarBackupPayload) -> Unit
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var pendingRestorePayload by remember { mutableStateOf<SafarBackupPayload?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val clearedMessage = stringResource(R.string.msg_history_cleared)
    val backupSavedMessage = stringResource(R.string.msg_backup_saved)
    val backupSaveFailedMessage = stringResource(R.string.msg_backup_save_failed)
    val backupRestoredMessage = stringResource(R.string.msg_backup_restored)
    val backupInvalidMessage = stringResource(R.string.msg_backup_invalid)

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportBackup(uri) { success ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (success) backupSavedMessage else backupSaveFailedMessage
                    )
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onParseBackup(uri) { payload ->
                if (payload == null) {
                    scope.launch {
                        snackbarHostState.showSnackbar(backupInvalidMessage)
                    }
                } else {
                    pendingRestorePayload = payload
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_up)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            SectionHeader(stringResource(R.string.settings_search_engine))
            Spacer(modifier = Modifier.height(6.dp))
            SearchEngine.entries.forEach { engine ->
                RadioOptionRow(
                    label = engine.label,
                    selected = searchEngine == engine,
                    testTag = "settings_engine_${engine.label}",
                    onClick = { onSearchEngineSelected(engine) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            SectionHeader(stringResource(R.string.settings_address_position))
            RadioOptionRow(
                label = stringResource(R.string.settings_address_bottom),
                selected = addressAtBottom,
                testTag = "settings_address_bottom",
                onClick = { onAddressPositionSelected(true) }
            )
            RadioOptionRow(
                label = stringResource(R.string.settings_address_top),
                selected = !addressAtBottom,
                testTag = "settings_address_top",
                onClick = { onAddressPositionSelected(false) }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            SectionHeader(stringResource(R.string.settings_theme))
            val themeEntries = listOf(
                AppThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                AppThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                AppThemeMode.DARK to stringResource(R.string.settings_theme_dark)
            )
            themeEntries.forEach { (mode, label) ->
                RadioOptionRow(
                    label = label,
                    selected = themeMode == mode,
                    testTag = "settings_theme_${mode.key}",
                    onClick = { onThemeModeSelected(mode) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            SectionHeader(stringResource(R.string.settings_backup_section))
            ListItem(
                leadingContent = {
                    Icon(Icons.Outlined.Backup, contentDescription = null)
                },
                headlineContent = { Text(stringResource(R.string.settings_backup_create)) },
                supportingContent = { Text(stringResource(R.string.settings_backup_create_subtitle)) },
                modifier = Modifier
                    .clickable { createBackupLauncher.launch("safar-backup.json") }
                    .testTag("settings_backup_create")
            )
            ListItem(
                leadingContent = {
                    Icon(Icons.Outlined.SettingsBackupRestore, contentDescription = null)
                },
                headlineContent = { Text(stringResource(R.string.settings_backup_restore)) },
                supportingContent = { Text(stringResource(R.string.settings_backup_restore_subtitle)) },
                modifier = Modifier
                    .clickable {
                        openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                    .testTag("settings_backup_restore")
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            SectionHeader(stringResource(R.string.settings_personal_data_section))
            ListItem(
                leadingContent = {
                    Icon(Icons.Outlined.Key, contentDescription = null)
                },
                headlineContent = { Text(stringResource(R.string.personal_data_title)) },
                supportingContent = {
                    Text(stringResource(R.string.personal_data_subtitle, savedCredentialsCount))
                },
                modifier = Modifier
                    .clickable(onClick = onOpenPasswords)
                    .testTag("settings_personal_data")
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

            SectionHeader(stringResource(R.string.settings_privacy))
            ListItem(
                leadingContent = {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null)
                },
                headlineContent = { Text(stringResource(R.string.settings_clear_history)) },
                supportingContent = { Text(stringResource(R.string.settings_clear_history_subtitle)) },
                modifier = Modifier
                    .clickable { showClearDialog = true }
                    .testTag("settings_clear_history")
            )
            ListItem(
                leadingContent = {
                    Icon(Icons.Outlined.Info, contentDescription = null)
                },
                headlineContent = { Text(stringResource(R.string.settings_site_permissions)) },
                supportingContent = { Text(stringResource(R.string.settings_site_permissions_subtitle)) }
            )

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.settings_privacy_disclaimer),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.dialog_clear_all_title)) },
            text = { Text(stringResource(R.string.dialog_clear_all_body)) },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                        scope.launch {
                            snackbarHostState.showSnackbar(clearedMessage)
                        }
                    },
                    modifier = Modifier.testTag("settings_confirm_clear_history")
                ) {
                    Text(stringResource(R.string.delete_button))
                }
            }
        )
    }

    pendingRestorePayload?.let { payload ->
        AlertDialog(
            onDismissRequest = { pendingRestorePayload = null },
            title = { Text(stringResource(R.string.dialog_restore_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.dialog_restore_body,
                        payload.bookmarks.size,
                        payload.history.size,
                        payload.savedPages.size,
                        payload.quickAccess.size
                    )
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingRestorePayload = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestorePayload = null
                        onApplyBackup(payload)
                        scope.launch {
                            snackbarHostState.showSnackbar(backupRestoredMessage)
                        }
                    },
                    modifier = Modifier.testTag("settings_confirm_restore")
                ) {
                    Text(stringResource(R.string.restore_button))
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun RadioOptionRow(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag)
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}
