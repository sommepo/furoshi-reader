package moe.antimony.hoshi.features.statistics

import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import moe.antimony.hoshi.LocalHoshiUiDependencies
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.StatisticsArchiveSummary
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.reader.ReaderSettings
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.DisposableEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.ui.asString

@Composable
internal fun StatisticsSettingsView(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatisticsSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = StatisticsLifecycleReloader(viewModel::reload)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsDetailScaffold(
        state = state.loadState,
        title = stringResource(R.string.reader_statistics),
        onClose = onClose,
        modifier = modifier,
        onRetry = viewModel::retryLoad,
    ) { innerPadding, values ->
        StatisticsSettingsContent(
            settings = values.settings,
            archiveSummary = values.archiveSummary,
            isWorking = state.isWorking,
            onSettingsChange = viewModel::update,
            onClearArchive = viewModel::clearArchive,
            contentPadding = innerPadding,
        )
    }
    state.error?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            text = { ErrorDetailsText(error.asString()) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatisticsSettingsContent(
    settings: ReaderSettings,
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    archiveSummary: StatisticsArchiveSummary,
    isWorking: Boolean,
    onClearArchive: () -> Unit,
    contentPadding: PaddingValues,
) {
    val archivedBookCount = archiveSummary.bookCount
    var showClearArchiveConfirmation by remember { mutableStateOf(false) }
    var showResetTimePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val resetTimeText = remember(settings.statisticsResetMinutes, locale, is24Hour) {
        val pattern = DateFormat.getBestDateTimePattern(
            locale,
            if (is24Hour) "Hm" else "hm",
        )
        LocalTime.of(
            settings.statisticsResetMinutes / 60,
            settings.statisticsResetMinutes % 60,
        ).format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    val colorScheme = MaterialTheme.colorScheme
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "autostart") {
            StatisticsSettingsSection(footer = stringResource(R.string.reader_statistics_settings_hint)) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = {
                        Text(stringResource(R.string.reader_statistics_autostart_on_book_open))
                    },
                    trailingContent = {
                        Switch(
                            checked = settings.statisticsAutostartOnBookOpen,
                            onCheckedChange = {
                                onSettingsChange { current -> current.copy(statisticsAutostartOnBookOpen = it) }
                            },
                        )
                    },
                )
                StatisticsSettingsDivider()
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = {
                        Text(stringResource(R.string.reader_statistics_autostart_on_page_turn))
                    },
                    trailingContent = {
                        Switch(
                            checked = settings.statisticsAutostartOnPageTurn,
                            onCheckedChange = {
                                onSettingsChange { current -> current.copy(statisticsAutostartOnPageTurn = it) }
                            },
                        )
                    },
                )
            }
        }
        item(key = "reset_time") {
            StatisticsSettingsSection {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(stringResource(R.string.reader_statistics_reset_time)) },
                    trailingContent = {
                        TextButton(onClick = { showResetTimePicker = true }) {
                            Text(resetTimeText)
                        }
                    },
                    modifier = Modifier.clickable { showResetTimePicker = true },
                )
            }
        }
        item(key = "study_tracker_jiten") {
            StudyTrackerAndJitenSettingsSection()
        }
        if (archiveSummary.hasArchivedData) {
            item(key = "archive") {
                StatisticsSettingsSection(
                    title = stringResource(R.string.statistics_archive_heading),
                    footer = listOfNotNull(
                        pluralStringResource(R.plurals.statistics_archived_book_count, archivedBookCount, archivedBookCount),
                        stringResource(R.string.statistics_partial_unavailable).takeIf { archiveSummary.readErrors.isNotEmpty() },
                    ).joinToString("\n"),
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.statistics_clear_archive)) },
                        modifier = Modifier.clickable(enabled = !isWorking) { showClearArchiveConfirmation = true },
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent,
                            headlineColor = colorScheme.error,
                        ),
                    )
                }
            }
        }
    }
    if (showClearArchiveConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearArchiveConfirmation = false },
            title = { Text(stringResource(R.string.statistics_clear_archive)) },
            text = { Text(stringResource(R.string.statistics_clear_archive_confirmation, archiveSummary.totalBookCount)) },
            confirmButton = {
                TextButton(enabled = !isWorking, onClick = {
                    showClearArchiveConfirmation = false
                    onClearArchive()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearArchiveConfirmation = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (showResetTimePicker) {
        StatisticsResetTimePickerDialog(
            resetMinutes = settings.statisticsResetMinutes,
            onConfirm = { resetMinutes ->
                showResetTimePicker = false
                onSettingsChange { current -> current.copy(statisticsResetMinutes = resetMinutes) }
            },
            onDismiss = { showResetTimePicker = false },
        )
    }
}

@Composable
private fun StudyTrackerAndJitenSettingsSection() {
    val deps = LocalHoshiUiDependencies.current
    val scope = rememberCoroutineScope()
    val savedTrackerUrl by deps.bookJitenStore.studyTrackerUrl.collectAsStateWithLifecycle(initialValue = "")
    val savedJitenKey by deps.bookJitenStore.jitenApiKey.collectAsStateWithLifecycle(initialValue = "")
    val savedSaveSyncUrl by deps.bookJitenStore.saveSyncUrl.collectAsStateWithLifecycle(initialValue = "")
    val savedSaveSyncCode by deps.bookJitenStore.saveSyncCode.collectAsStateWithLifecycle(initialValue = "")
    var trackerDraft by remember(savedTrackerUrl) { mutableStateOf(savedTrackerUrl) }
    var jitenKeyDraft by remember(savedJitenKey) { mutableStateOf(savedJitenKey) }
    var saveSyncUrlDraft by remember(savedSaveSyncUrl) { mutableStateOf(savedSaveSyncUrl) }
    var saveSyncCodeDraft by remember(savedSaveSyncCode) { mutableStateOf(savedSaveSyncCode) }
    var statusText by remember { mutableStateOf<String?>(null) }

    StatisticsSettingsSection(
        title = stringResource(R.string.study_tracker_settings_heading),
        footer = stringResource(R.string.study_tracker_settings_footer),
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = saveSyncUrlDraft,
                onValueChange = { saveSyncUrlDraft = it },
                label = { Text(stringResource(R.string.save_sync_url_label)) },
                placeholder = { Text("http://100.72.163.64:8642") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = saveSyncCodeDraft,
                onValueChange = { saveSyncCodeDraft = it },
                label = { Text(stringResource(R.string.save_sync_code_label)) },
                placeholder = { Text("XXXX-XXXX-XXXX") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = trackerDraft,
                onValueChange = { trackerDraft = it },
                label = { Text(stringResource(R.string.study_tracker_url_label)) },
                placeholder = { Text("https://ser9.tail50cb7d.ts.net:8788") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = jitenKeyDraft,
                onValueChange = { jitenKeyDraft = it },
                label = { Text(stringResource(R.string.jiten_api_key_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        scope.launch {
                            deps.bookJitenStore.setSaveSyncConfig(saveSyncUrlDraft, saveSyncCodeDraft)
                            deps.bookJitenStore.setStudyTrackerUrl(trackerDraft)
                            deps.bookJitenStore.setJitenApiKey(jitenKeyDraft)
                            val ok = deps.studyTrackerSyncRepository.pushSaveSyncNow()
                            statusText = if (ok) "Synced to Reader Save Sync" else "Saved"
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
            statusText?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatisticsResetTimePickerDialog(
    resetMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val timePickerState = rememberTimePickerState(
        initialHour = resetMinutes / 60,
        initialMinute = resetMinutes % 60,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(timePickerState.hour * 60 + timePickerState.minute) }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        text = { TimePicker(state = timePickerState) },
    )
}

@Composable
private fun StatisticsSettingsSection(
    title: String? = null,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { StatisticsSectionHeading(it, Modifier.padding(horizontal = 16.dp)) }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = hoshiSurfaces.group,
            border = hoshiContainerBorder(),
            tonalElevation = 0.dp,
        ) {
            Column(content = { content() })
        }
        footer?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun StatisticsSettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}
