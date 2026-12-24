package com.tonmeister.domain.library

import com.tonmeister.domain.model.Album
import com.tonmeister.domain.model.Artist
import com.tonmeister.domain.model.DuplicateGroup
import com.tonmeister.domain.model.NamedGroup
import com.tonmeister.domain.model.Playlist
import com.tonmeister.domain.model.PlaylistEntry
import com.tonmeister.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LibraryRepository {
    val tracks: Flow<List<Track>>
    val artists: Flow<List<Artist>>
    val albums: Flow<List<Album>>
    val genres: Flow<List<NamedGroup>>
    val folders: Flow<List<NamedGroup>>
    val favorites: Flow<List<Track>>
    val recentlyPlayed: Flow<List<Track>>
    val recentlyAdded: Flow<List<Track>>
    val mostPlayed: Flow<List<Track>>
    val duplicates: Flow<List<DuplicateGroup>>

    fun track(id: Long): Flow<Track?>
    fun artist(id: Long): Flow<Artist?>
    fun album(id: Long): Flow<Album?>
    fun tracksByArtist(id: Long): Flow<List<Track>>
    fun tracksByAlbum(id: Long): Flow<List<Track>>
    fun tracksByGenre(name: String): Flow<List<Track>>
    fun tracksByFolder(path: String): Flow<List<Track>>

    /** Devuelve las pistas disponibles en el mismo orden que [ids]; omite las inexistentes. */
    suspend fun tracksByIds(ids: List<Long>): List<Track>
    suspend fun setFavorite(trackId: Long, favorite: Boolean)
    suspend fun recordPlayback(trackId: Long, playedAt: Long, listenedMs: Long)
    suspend fun clearHistory()
}

interface PlaylistRepository {
    val playlists: Flow<List<Playlist>>
    fun playlist(id: Long): Flow<Playlist?>
    fun entries(playlistId: Long): Flow<List<PlaylistEntry>>
    suspend fun create(name: String): Long
    suspend fun rename(id: Long, name: String)
    suspend fun delete(id: Long)
    suspend fun add(playlistId: Long, trackIds: List<Long>)
    suspend fun removeEntry(entryId: Long)
    suspend fun move(playlistId: Long, from: Int, to: Int)
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val processed: Int, val total: Int) : ScanState
    data class Finished(val summary: ScanSummary) : ScanState
    data object PermissionRequired : ScanState
    data class Failed(val reason: String) : ScanState
}

data class ScanSummary(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val unavailable: Int,
    val unreadable: Int,
    val inaccessibleFolders: Int,
)

data class MusicFolder(val uri: String, val name: String, val accessible: Boolean)

interface LibraryScanner {
    val state: StateFlow<ScanState>
    /** Carpetas añadidas con el selector del sistema: siempre forman parte de la biblioteca. */
    val folders: Flow<List<MusicFolder>>
    val folderFilter: Flow<FolderFilter>

    /** Incremental: solo lee las etiquetas de los archivos nuevos o modificados. */
    fun requestScan(full: Boolean = false)
    suspend fun scan(full: Boolean = false): ScanState
    suspend fun addFolder(uri: String)
    suspend fun removeFolder(uri: String)

    /** Carpetas del dispositivo con música y cuántos archivos tiene cada una, estén o no en la biblioteca. */
    suspend fun detectedFolders(): Map<String, Int>
    /** Lo que quede fuera se oculta: conserva favoritos, listas e historial por si se vuelve a incluir. */
    suspend fun setFolderFilter(filter: FolderFilter)
}
