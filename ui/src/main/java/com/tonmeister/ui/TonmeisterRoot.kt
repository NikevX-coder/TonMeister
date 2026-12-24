package com.tonmeister.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.ui.audiolab.AudioLabScreen
import com.tonmeister.ui.common.SheetAction
import com.tonmeister.ui.common.TrackSheet
import com.tonmeister.ui.library.DetailScreen
import com.tonmeister.ui.library.HomeScreen
import com.tonmeister.ui.library.LibraryScreen
import com.tonmeister.ui.library.MusicAccess
import com.tonmeister.ui.library.SearchScreen
import com.tonmeister.ui.lyrics.LyricsScreen
import com.tonmeister.ui.metadata.EditScreen
import com.tonmeister.ui.nav.TopDestination
import com.tonmeister.ui.player.MiniPlayer
import com.tonmeister.ui.player.NowPlayingScreen
import com.tonmeister.ui.player.QueueScreen
import com.tonmeister.ui.settings.SettingsScreen
import com.tonmeister.ui.theme.TmColors
import com.tonmeister.ui.theme.TonmeisterTheme
import kotlinx.coroutines.launch

private const val PLAYER = "player"
private const val QUEUE = "queue"
private const val LYRICS = "lyrics"

@Composable
fun TonmeisterRoot() = TonmeisterTheme {
    val app: AppViewModel = hiltViewModel()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val access = rememberMusicAccess(app, snackbar)
    var menu by remember { mutableStateOf<Track?>(null) }

    fun open(kind: DetailKind, arg: String) = nav.navigate("detail/$kind/${Uri.encode(arg)}")
    var section by rememberSaveable { mutableStateOf(TopDestination.HOME) }
    fun goTop(d: TopDestination) {
        // El reproductor se abre encima de cualquier sección: no debe reaparecer al volver a ella.
        nav.popBackStack(PLAYER, inclusive = true)
        val again = section == d
        section = d
        if (again && nav.popBackStack(d.route, inclusive = false)) return
        nav.navigate(d.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    PlaybackErrorMessages(app, snackbar)
    // Con poca altura (teléfono en horizontal) la barra inferior ocuparía casi la mitad de la pantalla.
    val rail = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    Row(Modifier.fillMaxSize().background(TmColors.Black)) {
        if (rail) NavigationRail(containerColor = TmColors.BlackSoft) {
            Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.SpaceEvenly) {
                TopDestination.entries.forEach { d ->
                    NavigationRailItem(route == d.route, { goTop(d) }, { Icon(d.icon, contentDescription = null) }, label = { Text(stringResource(d.label), maxLines = 1) })
                }
            }
        }
        Scaffold(
            if (rail) Modifier.weight(1f).consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier.weight(1f),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column(if (rail) Modifier.navigationBarsPadding() else Modifier) {
                    if (route != PLAYER) MiniPlayer(app) { nav.navigate(PLAYER) { launchSingleTop = true } }
                    if (!rail) NavigationBar {
                        TopDestination.entries.forEach { d ->
                            NavigationBarItem(
                                route == d.route, { goTop(d) }, { Icon(d.icon, contentDescription = null) },
                                label = { Text(stringResource(d.label), maxLines = 1) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(nav, TopDestination.HOME.route, Modifier.padding(padding).consumeWindowInsets(padding)) {
                composable(TopDestination.HOME.route) { HomeScreen(app, access, { menu = it }) }
                composable(TopDestination.LIBRARY.route) { LibraryScreen(app, access, ::open, { menu = it }) }
                composable(TopDestination.SEARCH.route) { SearchScreen(app, ::open, { menu = it }) }
                composable(TopDestination.AUDIO_LAB.route) { AudioLabScreen() }
                composable(TopDestination.SETTINGS.route) { SettingsScreen(app, access) }
                composable("detail/{kind}/{arg}") { DetailScreen(app, { nav.popBackStack() }, ::open, { menu = it }) }
                composable(PLAYER) {
                    NowPlayingScreen(app, { nav.popBackStack() }, { nav.navigate(QUEUE) }, { goTop(TopDestination.AUDIO_LAB) }, { menu = it }) {
                        IconButton({ nav.navigate(LYRICS) }) { Icon(Icons.Outlined.Lyrics, stringResource(R.string.lyrics), tint = TmColors.Silver) }
                    }
                }
                composable(LYRICS) { LyricsScreen({ nav.popBackStack() }) }
                composable("edit/{id}") { EditScreen({ nav.popBackStack() }) }
                composable(QUEUE) { QueueScreen(app) { nav.popBackStack() } }
            }
        }
    }
    menu?.let { t ->
        TrackSheet(app, t, { menu = null }, { open(DetailKind.ALBUM, it.toString()) }, { open(DetailKind.ARTIST, it.toString()) }) {
            SheetAction(Icons.Outlined.Edit, stringResource(R.string.edit_action)) { menu = null; nav.navigate("edit/${t.id}") }
        }
    }
}

@Composable
private fun rememberMusicAccess(app: AppViewModel, snackbar: SnackbarHostState): MusicAccess {
    val context = LocalContext.current
    val activity: Activity? = LocalActivity.current
    val scope = rememberCoroutineScope()
    fun check() = context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(check()) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // El permiso puede cambiar en los ajustes del sistema mientras la app está en segundo plano.
    LifecycleResumeEffect(Unit) {
        granted = check()
        onPauseOrDispose { }
    }
    LaunchedEffect(granted) { app.rescan() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        // Tras una negativa definitiva Android ya no muestra el diálogo.
        refused = !ok && activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_AUDIO) == false
    }
    val failure = stringResource(R.string.set_folder_unavailable)
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch { if (!app.addFolder(uri.toString())) snackbar.showSnackbar(failure) }
    }
    return MusicAccess(
        granted, refused,
        request = {
            if (refused) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else permission.launch(Manifest.permission.READ_MEDIA_AUDIO)
        },
        pickFolder = { folder.launch(null) },
    )
}

@Composable
private fun PlaybackErrorMessages(app: AppViewModel, snackbar: SnackbarHostState) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val error = state.error ?: return
    val text = when (error.kind) {
        PlaybackError.Kind.FILE_NOT_FOUND -> R.string.err_not_found
        PlaybackError.Kind.NO_PERMISSION -> R.string.err_permission
        PlaybackError.Kind.UNSUPPORTED_FORMAT -> R.string.err_unsupported
        PlaybackError.Kind.CORRUPT_FILE -> R.string.err_corrupt
        PlaybackError.Kind.AUDIO_OUTPUT -> R.string.err_output
        PlaybackError.Kind.UNKNOWN -> R.string.err_unknown
    }.let { stringResource(it, error.title.orEmpty()) }
    LaunchedEffect(error.sequence) {
        snackbar.showSnackbar(text)
        app.player.dismissError()
    }
}
