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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.NetworkOutputError
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.ui.appearance.AppBackdrop
import com.tonmeister.ui.appearance.AppearanceScreen
import com.tonmeister.ui.appearance.AppearanceViewModel
import com.tonmeister.ui.appearance.ThemeEditorScreen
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
import com.tonmeister.ui.nav.Motion
import com.tonmeister.ui.nav.PLAYER
import com.tonmeister.ui.nav.TopDestination
import com.tonmeister.ui.output.OutputViewModel
import com.tonmeister.ui.player.MiniPlayer
import com.tonmeister.ui.player.NowPlayingButton
import com.tonmeister.ui.player.NowPlayingScreen
import com.tonmeister.ui.player.PlayerViewModel
import com.tonmeister.ui.player.QueueScreen
import com.tonmeister.ui.settings.FoldersScreen
import com.tonmeister.ui.settings.SettingsScreen
import com.tonmeister.ui.spotify.SpotifyDetailScreen
import com.tonmeister.ui.spotify.SpotifyQueueScreen
import com.tonmeister.ui.spotify.SpotifySearchScreen
import com.tonmeister.ui.theme.TmColors
import com.tonmeister.ui.theme.TonmeisterTheme
import com.tonmeister.ui.widget.WidgetsScreen
import kotlinx.coroutines.launch

private const val SEARCH = "search"
private const val FOLDERS = "folders"
private const val QUEUE = "queue"
private const val APPEARANCE = "appearance"
private const val WIDGETS = "widgets"
private const val THEME = "theme"
private const val NEW = "new"
private const val LYRICS = "lyrics"
private const val SPOTIFY_SEARCH = "spotify_search"
private const val SPOTIFY_QUEUE = "spotify_queue"
private const val SPOTIFY_ITEM = "spotify_item"

@Composable
fun TonmeisterRoot() = TonmeisterTheme {
    val look: AppearanceViewModel = hiltViewModel()
    val appearance by look.appearance.collectAsStateWithLifecycle()
    val app: AppViewModel = hiltViewModel()
    val player: PlayerViewModel = hiltViewModel()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val access = rememberMusicAccess(app, snackbar)
    var menu by remember { mutableStateOf<Track?>(null) }

    fun open(kind: GroupKind, arg: String) = nav.navigate("detail/$kind/${Uri.encode(arg)}")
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

    // «Atrás» también cambia de sección sin pasar por la barra.
    LaunchedEffect(route) { TopDestination.entries.find { it.route == route }?.let { section = it } }
    fun selected(d: TopDestination) = section == d && route != PLAYER
    fun openPlayer() = nav.navigate(PLAYER) { launchSingleTop = true }
    // La búsqueda es la de la fuente que se está viendo.
    val search: () -> Unit = { nav.navigate(if (player.prefs.value?.source == MusicSource.SPOTIFY) SPOTIFY_SEARCH else SEARCH) { launchSingleTop = true } }

    PlaybackErrorMessages(app, snackbar)
    LostOutputMessage(snackbar)
    SpotifyConnection(player)
    // Con poca altura (teléfono en horizontal) la barra inferior ocuparía casi la mitad de la pantalla.
    val rail = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    val prefs by player.prefs.collectAsStateWithLifecycle()
    val playback by app.player.state.collectAsStateWithLifecycle()
    // Nada se dibuja hasta conocer el tema guardado: evita un destello del original.
    Box(Modifier.fillMaxSize().drawWithContent { if (appearance != null) drawContent() }) {
        AppBackdrop(playback.current?.artworkUri?.takeIf { prefs?.source == MusicSource.LOCAL })
        Row(Modifier.fillMaxSize()) {
            if (rail) NavigationRail(containerColor = TmColors.BarGlass) {
                Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.SpaceEvenly) {
                    TopDestination.entries.forEach { d ->
                        if (d.ordinal == TopDestination.entries.size / 2) NowPlayingButton(app, player, route == PLAYER, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp), ::openPlayer)
                        NavigationRailItem(selected(d), { goTop(d) }, { Icon(d.icon, contentDescription = null) }, label = { Text(stringResource(d.label), maxLines = 1) })
                    }
                }
            }
            Scaffold(
                if (rail) Modifier.weight(1f).consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier.weight(1f),
                containerColor = Color.Transparent, contentColor = TmColors.Text,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column(if (rail) Modifier.navigationBarsPadding() else Modifier) {
                        if (route != PLAYER) MiniPlayer(app, player, ::openPlayer)
                        if (!rail) NavigationBar(containerColor = TmColors.BarGlass) {
                            TopDestination.entries.forEach { d ->
                                if (d.ordinal == TopDestination.entries.size / 2) {
                                    Box(Modifier.weight(1f), Alignment.Center) { NowPlayingButton(app, player, route == PLAYER, onClick = ::openPlayer) }
                                }
                                NavigationBarItem(
                                    selected(d), { goTop(d) }, { Icon(d.icon, contentDescription = null) },
                                    label = { Text(stringResource(d.label), maxLines = 1) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                NavHost(
                    nav, TopDestination.HOME.route, Modifier.padding(padding).consumeWindowInsets(padding),
                    enterTransition = { Motion.enter(this, pop = false) }, exitTransition = { Motion.exit(this, pop = false) },
                    popEnterTransition = { Motion.enter(this, pop = true) }, popExitTransition = { Motion.exit(this, pop = true) },
                ) {
                    composable(TopDestination.HOME.route) { WithSearch(search) { HomeScreen(app, player, access, { menu = it }) } }
                    composable(TopDestination.LIBRARY.route) { WithSearch(search) { LibraryScreen(app, player, access, ::open, { menu = it }) } }
                    composable(SEARCH) { SearchScreen(app, { nav.popBackStack() }, ::open, { menu = it }) }
                    composable(TopDestination.AUDIO_LAB.route) { AudioLabScreen() }
                    composable(TopDestination.SETTINGS.route) { SettingsScreen(app, access, { nav.navigate(FOLDERS) }, { nav.navigate(APPEARANCE) }, { nav.navigate(WIDGETS) }) }
                    composable(APPEARANCE) { AppearanceScreen({ nav.popBackStack() }, { nav.navigate("$THEME/${it ?: NEW}") }) }
                    composable(WIDGETS) { WidgetsScreen { nav.popBackStack() } }
                    composable("$THEME/{id}") { e -> ThemeEditorScreen(e.arguments!!.getString("id").takeIf { it != NEW }, { nav.popBackStack() }) }
                    composable(FOLDERS) { FoldersScreen(access, { nav.popBackStack() }) }
                    composable("detail/{kind}/{arg}") { DetailScreen(app, { nav.popBackStack() }, ::open, { menu = it }) }
                    composable(PLAYER) {
                        NowPlayingScreen(
                            app, player, { nav.popBackStack() }, { nav.navigate(QUEUE) }, { goTop(TopDestination.AUDIO_LAB) }, { menu = it },
                            { nav.navigate(SPOTIFY_QUEUE) { launchSingleTop = true } },
                            { nav.navigate("$SPOTIFY_ITEM/${it.kind}/${it.id}/${Uri.encode(it.title)}") },
                        ) {
                            IconButton({ nav.navigate(LYRICS) }) { Icon(Icons.Outlined.Lyrics, stringResource(R.string.lyrics), tint = TmColors.Soft) }
                        }
                    }
                    composable(SPOTIFY_SEARCH) { SpotifySearchScreen({ nav.popBackStack() }) }
                    composable(SPOTIFY_QUEUE) { SpotifyQueueScreen({ nav.popBackStack() }) }
                    composable("$SPOTIFY_ITEM/{kind}/{id}/{title}") { e ->
                        val kind = SpotifyItem.Kind.valueOf(e.arguments!!.getString("kind")!!)
                        val id = e.arguments!!.getString("id")!!
                        SpotifyDetailScreen(SpotifyItem(kind, id, "spotify:${kind.name.lowercase()}:$id", e.arguments!!.getString("title")!!, null, null), { nav.popBackStack() })
                    }
                    composable(LYRICS) { LyricsScreen({ nav.popBackStack() }) }
                    composable("edit/{id}") { EditScreen({ nav.popBackStack() }) }
                    composable(QUEUE) { QueueScreen(app) { nav.popBackStack() } }
                }
            }
        }
    }
    menu?.let { t ->
        TrackSheet(app, t, { menu = null }, { open(GroupKind.ALBUM, it.toString()) }, { open(GroupKind.ARTIST, it.toString()) }) {
            SheetAction(Icons.Outlined.Edit, stringResource(R.string.edit_action)) { menu = null; nav.navigate("edit/${t.id}") }
        }
    }
}

/** El equipo de la red dejó de responder. Los demás avisos se muestran en el selector, donde se originan. */
@Composable
private fun LostOutputMessage(snackbar: SnackbarHostState, vm: OutputViewModel = hiltViewModel()) {
    val state by vm.outputs.state.collectAsStateWithLifecycle()
    val text = stringResource(R.string.out_err_lost)
    if (state.error == NetworkOutputError.LOST) LaunchedEffect(Unit) {
        snackbar.showSnackbar(text)
        vm.outputs.dismissError()
    }
}

/** Solo hay enlace con Spotify mientras es la fuente elegida y la aplicación está a la vista. */
@Composable
private fun SpotifyConnection(player: PlayerViewModel) {
    val prefs by player.prefs.collectAsStateWithLifecycle()
    if (prefs?.source == MusicSource.SPOTIFY) LifecycleStartEffect(Unit) {
        player.spotify.attach()
        onStopOrDispose { player.spotify.detach() }
    }
}

/** Búsqueda flotante de Inicio y Biblioteca. Las listas dejan [SearchClearance] al final para no quedar tapadas. */
@Composable
private fun WithSearch(onSearch: () -> Unit, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    content()
    FloatingActionButton(
        onSearch, Modifier.align(Alignment.BottomEnd).padding(16.dp), shape = CircleShape,
        containerColor = TmColors.PanelHigh, contentColor = TmColors.Accent,
    ) { Icon(Icons.Outlined.Search, stringResource(R.string.nav_search)) }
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
