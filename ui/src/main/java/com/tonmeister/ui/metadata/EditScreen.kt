package com.tonmeister.ui.metadata

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.metadata.MetadataEdit
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.ScoredCandidate
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.MediaRow
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.SectionTitle
import com.tonmeister.ui.common.describe
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun remoteMessage(reason: Remote.Reason): String = stringResource(
    when (reason) {
        Remote.Reason.DISABLED -> R.string.net_disabled
        Remote.Reason.OFFLINE -> R.string.net_offline
        Remote.Reason.TIMEOUT -> R.string.net_timeout
        Remote.Reason.RATE_LIMITED -> R.string.net_limited
        Remote.Reason.INVALID_RESPONSE -> R.string.net_invalid
        Remote.Reason.UNAVAILABLE -> R.string.net_unavailable
        Remote.Reason.UNAUTHORIZED -> R.string.net_unauthorized
    },
)

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Done(val result: Remote<List<ScoredCandidate>>) : SearchState
}

@HiltViewModel
class EditViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    saved: SavedStateHandle,
    library: LibraryRepository,
    private val repository: MetadataRepository,
) : ViewModel() {
    private val id = checkNotNull(saved.get<String>("id")).toLong()
    val track = library.track(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val metadata = repository.metadata(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search = _search.asStateFlow()
    private val _imageError = MutableStateFlow(false)
    val imageError = _imageError.asStateFlow()

    fun save(edit: MetadataEdit) { viewModelScope.launch { repository.saveEdit(id, edit) } }
    fun revert() { viewModelScope.launch { repository.revert(id) } }

    fun find() {
        val t = track.value ?: return
        viewModelScope.launch {
            _search.value = SearchState.Loading
            _search.value = SearchState.Done(repository.findCandidates(t))
        }
    }

    fun apply(c: ScoredCandidate) {
        val hadArtwork = track.value?.artworkPath != null
        _search.value = SearchState.Idle
        viewModelScope.launch {
            repository.applyCandidate(id, c.candidate)
            // La portada local tiene prioridad: solo se descarga si no existe ninguna.
            c.candidate.releaseId?.takeUnless { hadArtwork }?.let { repository.fetchCover(id, it) }
        }
    }

    fun setCover(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_IMAGE + 1) }?.takeIf { it.size <= MAX_IMAGE }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
            _imageError.value = bytes == null || !repository.setCover(id, bytes)
        }
    }

    private companion object {
        const val MAX_IMAGE = 25 * 1024 * 1024
    }
}

@Composable
fun EditScreen(onBack: () -> Unit, vm: EditViewModel = hiltViewModel()) {
    val track by vm.track.collectAsStateWithLifecycle()
    val metadata by vm.metadata.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val imageError by vm.imageError.collectAsStateWithLifecycle()
    val t = track ?: return
    val m = metadata ?: return
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::setCover) }
    Column(Modifier.fillMaxSize().imePadding().testTag("edit")) {
        ScreenHeader(stringResource(R.string.edit_title), onBack) {
            if (m.override != null) IconButton(vm::revert) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.edit_revert)) }
        }
        // La cabecera queda fija: volver y deshacer siguen a mano al desplazarse por los campos.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.edit_note), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Artwork(t.artworkPath, Modifier.size(104.dp))
                Column {
                    TextButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.Image, null)
                        Text(stringResource(R.string.edit_cover), Modifier.padding(start = 8.dp))
                    }
                    if (imageError) Text(stringResource(R.string.edit_cover_error), color = TmColors.Alert, style = MaterialTheme.typography.bodySmall)
                    Text(t.format.describe(), Modifier.padding(start = 12.dp), style = TechnicalText, color = TmColors.GrayText)
                }
            }
            // La clave reinicia los campos cuando cambian los datos guardados, por ejemplo al aplicar un candidato.
            androidx.compose.runtime.key(m) {
                val o = m.original
                val e = m.override
                var title by rememberSaveable { mutableStateOf(e?.title ?: o.title ?: t.title) }
                var artist by rememberSaveable { mutableStateOf(e?.artist ?: o.artist.orEmpty()) }
                var album by rememberSaveable { mutableStateOf(e?.album ?: o.album.orEmpty()) }
                var albumArtist by rememberSaveable { mutableStateOf(e?.albumArtist ?: o.albumArtist.orEmpty()) }
                var genre by rememberSaveable { mutableStateOf(e?.genre ?: o.genre.orEmpty()) }
                var year by rememberSaveable { mutableStateOf((e?.year ?: o.year)?.toString().orEmpty()) }
                Field(R.string.field_title, title, o.title) { title = it }
                Field(R.string.field_artist, artist, o.artist) { artist = it }
                Field(R.string.field_album, album, o.album) { album = it }
                Field(R.string.field_album_artist, albumArtist, o.albumArtist) { albumArtist = it }
                Field(R.string.field_genre, genre, o.genre) { genre = it }
                Field(R.string.field_year, year, o.year?.toString(), KeyboardType.Number) { v -> year = v.filter(Char::isDigit).take(4) }
                Button({ vm.save(MetadataEdit(title, artist, album, albumArtist, genre, year.toIntOrNull())) }, Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(stringResource(R.string.save))
                }
            }
            SectionTitle(stringResource(R.string.edit_online))
            TextButton(vm::find, Modifier.padding(horizontal = 8.dp), enabled = search != SearchState.Loading) {
                Icon(Icons.Outlined.TravelExplore, null)
                Text(stringResource(R.string.edit_search), Modifier.padding(start = 8.dp))
            }
            when (val s = search) {
                SearchState.Idle -> Unit
                SearchState.Loading -> CircularProgressIndicator(Modifier.padding(24.dp))
                is SearchState.Done -> when (val r = s.result) {
                    is Remote.Failure -> Message(remoteMessage(r.reason))
                    Remote.NotFound -> Message(stringResource(R.string.edit_not_found))
                    is Remote.Success -> {
                        Message(stringResource(R.string.edit_choose))
                        r.value.forEach { c ->
                            val v = c.candidate
                            MediaRow(
                                listOfNotNull(v.title, v.disambiguation?.let { "($it)" }).joinToString(" "),
                                listOfNotNull(v.artist, v.album, v.year?.toString(), v.durationMs?.let(::formatDuration)).joinToString(" · "),
                                null, { vm.apply(c) }, trailing = "${(c.score * 100).toInt()} %",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, Modifier.padding(16.dp), color = TmColors.GrayText)

@Composable
private fun Field(label: Int, value: String, original: String?, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), label = { Text(stringResource(label)) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    supportingText = if (value.trim() == original.orEmpty()) null else {
        { Text(stringResource(R.string.edit_original, original ?: stringResource(R.string.edit_no_tag))) }
    },
)
