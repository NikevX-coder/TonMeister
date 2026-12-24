package com.tonmeister.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.metadata.OnlineSettings
import com.tonmeister.domain.metadata.OnlineSettingsRepository
import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.update.ReleaseSource
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.ConfirmDialog
import com.tonmeister.ui.common.NameDialog
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.library.MusicAccess
import com.tonmeister.ui.library.PermissionCard
import com.tonmeister.ui.library.ScanBanner
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val library: LibraryRepository, private val scanner: LibraryScanner, private val online: OnlineSettingsRepository,
    private val releases: ReleaseSource,
) : ViewModel() {
    val repositoryUrl = releases.repositoryUrl
    val filter = scanner.folderFilter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolderFilter())
    val update = MutableStateFlow<UpdateState>(UpdateState.Idle)

    fun checkUpdate(installed: String) = viewModelScope.launch {
        update.value = UpdateState.Checking
        update.value = UpdateState.of(releases.releases(), installed)
    }

    val onlineSettings = online.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OnlineSettings())
    fun setEnabled(p: Provider, on: Boolean) = viewModelScope.launch { online.setEnabled(p, on) }
    fun setKey(key: String?) = viewModelScope.launch { online.setAudioDbKey(key) }
    fun clearCache() = viewModelScope.launch { online.clearCache() }
    val folders = scanner.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun removeFolder(uri: String) = viewModelScope.launch { scanner.removeFolder(uri) }
    fun clearHistory() = viewModelScope.launch { library.clearHistory() }
}

@Composable
fun SettingsScreen(app: AppViewModel, access: MusicAccess, onFolders: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val scan by app.scan.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    var enterKey by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        ScreenHeader(stringResource(R.string.nav_settings))
        if (!access.granted) PermissionCard(access)
        Group(R.string.set_library)
        ScanBanner(scan)
        ScanResult(scan)
        Item(Icons.Outlined.Refresh, stringResource(R.string.set_rescan), stringResource(R.string.set_rescan_desc)) { app.rescan() }
        Item(Icons.Outlined.RestartAlt, stringResource(R.string.set_full_rescan), stringResource(R.string.set_full_rescan_desc)) { app.rescan(full = true) }
        val filter by vm.filter.collectAsStateWithLifecycle()
        Item(
            Icons.Outlined.FolderSpecial, stringResource(R.string.folders_title),
            if (filter.active) pluralStringResource(R.plurals.folders_only, filter.selected.size, filter.selected.size) else stringResource(R.string.folders_all),
            onClick = onFolders,
        )
        Group(R.string.set_folders)
        folders.forEach { f ->
            Item(Icons.Outlined.Folder, f.name, if (f.accessible) null else stringResource(R.string.set_folder_lost), trailing = {
                IconButton({ vm.removeFolder(f.uri) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.set_remove_folder, f.name)) }
            })
        }
        Item(Icons.Outlined.CreateNewFolder, stringResource(R.string.set_add_folder), onClick = access.pickFolder)
        val net by vm.onlineSettings.collectAsStateWithLifecycle()
        Group(R.string.set_online)
        Text(stringResource(R.string.set_online_note), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
        ServiceToggle(Provider.MUSICBRAINZ, R.string.set_musicbrainz_desc, net.musicBrainz, vm)
        ServiceToggle(Provider.COVER_ART_ARCHIVE, R.string.set_caa_desc, net.coverArt, vm)
        ServiceToggle(Provider.LRCLIB, R.string.set_lrclib_desc, net.lyrics, vm)
        ServiceToggle(Provider.THEAUDIODB, R.string.set_audiodb_desc, net.audioDb, vm)
        Item(
            Icons.Outlined.Key, stringResource(R.string.set_audiodb_key),
            stringResource(if (net.hasAudioDbKey) R.string.set_audiodb_key_saved else R.string.set_audiodb_key_missing),
            trailing = if (net.hasAudioDbKey) {
                { IconButton({ vm.setKey(null) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.set_audiodb_key_remove)) } }
            } else null,
        ) { enterKey = true }
        Group(R.string.set_privacy)
        Item(Icons.Outlined.CleaningServices, stringResource(R.string.set_clear_cache)) { vm.clearCache() }
        Item(Icons.Outlined.History, stringResource(R.string.set_clear_history)) { confirmHistory = true }
        AboutSection(vm)
    }
    if (enterKey) NameDialog(stringResource(R.string.set_audiodb_key), stringResource(R.string.set_audiodb_key), onDismiss = { enterKey = false }) { vm.setKey(it); enterKey = false }
    if (confirmHistory) ConfirmDialog(stringResource(R.string.set_clear_history_confirm), stringResource(R.string.delete), { confirmHistory = false }) { vm.clearHistory() }
}

@Composable
private fun ServiceToggle(p: Provider, detail: Int, on: Boolean, vm: SettingsViewModel) = Item(
    Icons.Outlined.Cloud, p.displayName, stringResource(detail),
    trailing = { Switch(on, { vm.setEnabled(p, it) }, Modifier.semantics { contentDescription = p.displayName }) },
) { vm.setEnabled(p, !on) }

@Composable
private fun ScanResult(scan: ScanState) {
    val text = when (scan) {
        is ScanState.Finished -> with(scan.summary) {
            stringResource(R.string.scan_result, added, updated, unchanged, unavailable) +
                if (unreadable > 0) "\n" + stringResource(R.string.scan_unreadable, unreadable) else ""
        }
        is ScanState.Failed -> stringResource(R.string.scan_failed, scan.reason)
        ScanState.PermissionRequired -> stringResource(R.string.scan_permission)
        else -> return
    }
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
}

@Composable
internal fun Group(title: Int) = Text(
    stringResource(title), Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp),
    color = TmColors.Brass, style = MaterialTheme.typography.labelLarge,
)

@Composable
internal fun Item(icon: ImageVector?, title: String, detail: String? = null, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = detail?.let { { Text(it, color = TmColors.GrayText) } },
    leadingContent = icon?.let { { Icon(it, null, tint = TmColors.Silver) } },
    trailingContent = trailing,
    colors = ListItemDefaults.colors(containerColor = TmColors.Black),
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
)
