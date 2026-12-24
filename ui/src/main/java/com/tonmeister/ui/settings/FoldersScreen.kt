package com.tonmeister.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.library.FolderNode
import com.tonmeister.domain.library.FolderTree
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.library.MusicAccess
import com.tonmeister.ui.library.PermissionCard
import com.tonmeister.ui.library.tracksLabel
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class FoldersViewModel @Inject constructor(private val scanner: LibraryScanner) : ViewModel() {
    val filter = scanner.folderFilter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** Null mientras se consulta el dispositivo. */
    val tree = MutableStateFlow<FolderTree?>(null)
    val expanded = MutableStateFlow(emptySet<String>())
    private val writes = Mutex()

    fun load() = viewModelScope.launch {
        val first = tree.value == null
        val t = FolderTree(scanner.detectedFolders())
        if (first) expanded.value = t.roots.toSet()
        tree.value = t
    }
    fun toggle(path: String) { expanded.value = expanded.value.let { if (path in it) it - path else it + path } }

    /** Parte siempre de lo guardado: dos toques seguidos no se pisan. */
    fun change(block: (FolderFilter) -> FolderFilter) = viewModelScope.launch {
        writes.withLock { scanner.setFolderFilter(block(scanner.folderFilter.first())) }
    }
}

@Composable
fun FoldersScreen(access: MusicAccess, onBack: () -> Unit, vm: FoldersViewModel = hiltViewModel()) {
    val filter by vm.filter.collectAsStateWithLifecycle()
    val tree by vm.tree.collectAsStateWithLifecycle()
    val expanded by vm.expanded.collectAsStateWithLifecycle()
    LaunchedEffect(access.granted) { vm.load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.folders_title), onBack)
        val f = filter
        val t = tree
        if (!access.granted) return@Column PermissionCard(access)
        if (f == null || t == null) return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        val nodes = remember(t, expanded) { t.visible(expanded) }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.selectableGroup()) {
                    Mode(R.string.folders_all, !f.onlySelected) { vm.change { it.copy(onlySelected = false) } }
                    Mode(R.string.folders_selected, f.onlySelected) { vm.change { it.copy(onlySelected = true) } }
                }
                Text(
                    stringResource(if (f.onlySelected && f.selected.isEmpty()) R.string.folders_pick else R.string.folders_note),
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                    color = if (f.onlySelected && f.selected.isEmpty()) TmColors.Brass else TmColors.GrayText,
                )
            }
            if (nodes.isEmpty()) item { EmptyState(stringResource(R.string.empty_library)) }
            else if (f.onlySelected) items(nodes, { it.path }) { n ->
                FolderRow(n, n.path in expanded, f, { vm.toggle(n.path) }) { on -> vm.change { it.with(n.path, on) } }
            }
        }
    }
}

@Composable
private fun Mode(label: Int, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, null)
    Text(stringResource(label), Modifier.padding(start = 16.dp))
}

@Composable
private fun FolderRow(node: FolderNode, open: Boolean, filter: FolderFilter, onToggle: () -> Unit, onSelect: (Boolean) -> Unit) {
    val name = if (node.path == "primary") stringResource(R.string.folders_internal) else node.name
    val own = node.path in filter.selected
    val covered = filter.covers(node.path)
    Row(
        Modifier.fillMaxWidth().clickable(node.hasChildren, onClick = onToggle).padding(start = (8 + 20 * node.depth.coerceAtMost(6)).dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp)) {
            if (node.hasChildren) Icon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, stringResource(if (open) R.string.folders_collapse else R.string.folders_expand), tint = TmColors.GrayText)
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (covered) TmColors.White else TmColors.GrayText)
            Text(tracksLabel(node.trackCount), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
        }
        // Las incluidas por una carpeta superior se muestran marcadas; se cambian desde ella.
        Checkbox(covered, onSelect, Modifier.semantics { contentDescription = name }, enabled = own || !covered)
    }
}
