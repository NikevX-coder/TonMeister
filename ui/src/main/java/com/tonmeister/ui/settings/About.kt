package com.tonmeister.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.update.AppRelease
import com.tonmeister.domain.update.AppVersion
import com.tonmeister.domain.update.newerThan
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Wordmark
import com.tonmeister.ui.metadata.remoteMessage
import com.tonmeister.ui.theme.TmColors

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    /** El repositorio no existe, es privado o todavía no publicó ningún APK. */
    data object NoReleases : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Failed(val reason: Remote.Reason) : UpdateState

    companion object {
        fun of(result: Remote<List<AppRelease>>, installed: String): UpdateState = when (result) {
            is Remote.Failure -> Failed(result.reason)
            Remote.NotFound -> NoReleases
            is Remote.Success -> {
                val version = AppVersion.parse(installed)
                when {
                    version == null -> Failed(Remote.Reason.INVALID_RESPONSE)
                    result.value.isEmpty() -> NoReleases
                    else -> result.value.newerThan(version)?.let(::Available) ?: UpToDate
                }
            }
        }
    }
}

@Composable
internal fun AboutSection(vm: SettingsViewModel) {
    val context = LocalContext.current
    val uris = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val update by vm.update.collectAsStateWithLifecycle()
    var noBrowser by remember { mutableStateOf(false) }
    fun open(url: String) { noBrowser = try { uris.openUri(url); false } catch (_: IllegalArgumentException) { true } }
    val detail = when (val u = update) {
        UpdateState.Idle -> stringResource(R.string.update_desc)
        UpdateState.Checking -> stringResource(R.string.update_checking)
        UpdateState.UpToDate -> stringResource(R.string.update_none)
        UpdateState.NoReleases -> stringResource(R.string.update_no_releases)
        is UpdateState.Available -> stringResource(R.string.update_available, u.release.version.toString(), version)
        is UpdateState.Failed -> remoteMessage(u.reason)
    }

    Panel(R.string.update_group) {
        val check: (() -> Unit)? = if (update == UpdateState.Checking) null else { { vm.checkUpdate(version) } }
        Item(
            Icons.Outlined.SystemUpdate, stringResource(R.string.update_check), detail,
            trailing = if (update == UpdateState.Checking) { { CircularProgressIndicator() } } else null, onClick = check,
        )
        (update as? UpdateState.Available)?.release?.let { r ->
            Column(Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp)) {
                if (r.notes.isNotEmpty()) Text(r.notes, maxLines = 8, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.Silver)
                Button({ open(r.apkUrl) }, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.update_download, Formatter.formatShortFileSize(context, r.sizeBytes))) }
                TextButton({ open(r.pageUrl) }) { Text(stringResource(R.string.update_notes)) }
                Text(stringResource(R.string.update_install_hint), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
            }
        }
    }
    Panel(R.string.set_about) {
        Wordmark(Modifier.padding(16.dp))
        Text(stringResource(R.string.about_version, version), Modifier.padding(horizontal = 16.dp))
        Text(stringResource(R.string.about_developer), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = TmColors.Silver)
        if (noBrowser) Text(stringResource(R.string.no_browser), Modifier.padding(horizontal = 16.dp), color = TmColors.Alert)
        val link: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = TmColors.GrayText) }
        Item(Icons.Outlined.Code, stringResource(R.string.about_github), vm.repositoryUrl.removePrefix("https://"), link) { open(vm.repositoryUrl) }
        Item(Icons.Outlined.NewReleases, stringResource(R.string.about_releases), null, link) { open("${vm.repositoryUrl}/releases") }
        Item(Icons.Outlined.BugReport, stringResource(R.string.about_issues), null, link) { open("${vm.repositoryUrl}/issues") }
    }
}
