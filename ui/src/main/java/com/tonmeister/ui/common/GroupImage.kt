package com.tonmeister.ui.common

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.ui.R
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMAGE = 25 * 1024 * 1024

/** Null si no se pudo leer o supera el tamaño máximo. */
suspend fun readImage(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_IMAGE + 1) }?.takeIf { it.size <= MAX_IMAGE }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

data class GroupImageTarget(val kind: GroupKind, val key: String, val title: String)

/** Sobrevive a que Android cierre la pantalla mientras el selector de fotos está abierto. */
@Composable
fun rememberGroupImageTarget(): MutableState<GroupImageTarget?> = rememberSaveable(
    stateSaver = Saver(
        save = { t -> t?.let { arrayListOf(it.kind.name, it.key, it.title) } },
        restore = { (kind, key, title) -> GroupImageTarget(GroupKind.valueOf(kind), key, title) },
    ),
) { mutableStateOf(null) }

@HiltViewModel
class GroupImageViewModel @Inject constructor(
    @ApplicationContext private val context: Context, private val repository: MetadataRepository,
) : ViewModel() {
    val failed = MutableStateFlow(false)
    fun hasImage(t: GroupImageTarget) = repository.hasGroupImage(t.kind, t.key)

    fun set(t: GroupImageTarget, uri: Uri, onDone: () -> Unit) = viewModelScope.launch {
        val bytes = readImage(context, uri)
        if (bytes != null && repository.setGroupImage(t.kind, t.key, bytes)) onDone() else failed.value = true
    }

    fun reset(t: GroupImageTarget) = viewModelScope.launch { repository.setGroupImage(t.kind, t.key, null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupImageSheet(target: GroupImageTarget, onDismiss: () -> Unit, vm: GroupImageViewModel = hiltViewModel()) {
    val custom by remember(target) { vm.hasImage(target) }.collectAsStateWithLifecycle(false)
    val failed by vm.failed.collectAsStateWithLifecycle()
    LaunchedEffect(target) { vm.failed.value = false }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.set(target, uri, onDismiss) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = TmColors.Graphite) {
        Column(Modifier.navigationBarsPadding()) {
            Text(target.title.ifEmpty { stringResource(R.string.root_folder) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2)
            if (failed) Text(stringResource(R.string.edit_cover_error), Modifier.padding(horizontal = 16.dp), color = TmColors.Alert)
            SheetAction(Icons.Outlined.Image, stringResource(R.string.image_choose)) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (custom) SheetAction(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.image_reset)) { vm.reset(target); onDismiss() }
        }
    }
}
