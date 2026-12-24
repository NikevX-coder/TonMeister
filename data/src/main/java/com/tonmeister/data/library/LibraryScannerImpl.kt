package com.tonmeister.data.library

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tonmeister.data.db.ScanRow
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.db.TrackEntity
import com.tonmeister.data.prefs.FolderPreferences
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.domain.library.MusicFolder
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.library.ScanSummary
import com.tonmeister.domain.library.TextNormalizer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class LibraryScannerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: TonmeisterDatabase,
    private val mediaStore: MediaStoreSource,
    private val saf: SafSource,
    private val tags: TagReader,
    private val artwork: ArtworkStore,
    private val linker: TrackLinker,
    private val folderPrefs: FolderPreferences,
) : LibraryScanner {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    override val state = _state.asStateFlow()
    private val mutex = Mutex()
    private val reader = Dispatchers.IO.limitedParallelism(4)
    private var observing = false

    override val folders: Flow<List<MusicFolder>> = folderPrefs.folders.map { uris ->
        uris.map { MusicFolder(it, saf.displayName(it.toUri()), saf.isAccessible(it.toUri())) }
    }

    override val folderFilter = folderPrefs.filter

    override fun requestScan(full: Boolean) {
        observeChanges()
        enqueue(full, delayMs = 0)
    }

    private fun enqueue(full: Boolean, delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<ScanWorker>()
            .setInputData(workDataOf(ScanWorker.FULL to full))
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        // Los avisos automáticos se agrupan: uno nuevo reinicia la espera del pendiente.
        val name = if (delayMs > 0) "library-scan-auto" else "library-scan"
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    @Synchronized
    private fun observeChanges() {
        if (observing) return
        observing = true
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = enqueue(full = false, delayMs = 3_000)
            },
        )
    }

    override suspend fun scan(full: Boolean): ScanState = mutex.withLock {
        val result = try {
            withContext(Dispatchers.IO) { runScan(full) }
        } catch (e: CancellationException) {
            _state.value = ScanState.Idle
            throw e
        } catch (e: Exception) {
            ScanState.Failed(e.javaClass.simpleName)
        }
        result.also { _state.value = it }
    }

    private suspend fun runScan(full: Boolean): ScanState {
        val trees = folderPrefs.folders.first().map(String::toUri)
        val permission = mediaStore.hasPermission()
        if (!permission && trees.isEmpty()) return ScanState.PermissionRequired
        _state.value = ScanState.Running(0, 0)

        // Solo las fuentes leídas por completo pueden dar archivos por desaparecidos.
        val completed = hashSetOf<String>()
        val found = LinkedHashMap<String, FoundFile>()
        if (permission) mediaStore.list()?.let { list ->
            completed += SOURCE_MEDIASTORE
            val filter = folderPrefs.filter.first()
            list.filter { filter.accepts(it.folder) }.forEach { found.putIfAbsent(it.path, it) }
        }
        var inaccessible = 0
        for (tree in trees) {
            val list = if (saf.isAccessible(tree)) saf.list(tree) else null
            if (list == null) inaccessible++ else {
                completed += tree.toString()
                list.forEach { found.putIfAbsent(it.path, it) }
            }
        }

        val dao = db.scan()
        val index = dao.index()
        val byUri = index.associateBy { it.uri }
        val byPath = index.groupBy { it.path }
        val claimed = hashSetOf<Long>()
        val pending = mutableListOf<Pair<FoundFile, ScanRow?>>()
        val restored = mutableListOf<Long>()
        var unchanged = 0
        for (file in found.values) {
            // Por ruta si el id de MediaStore cambió (p. ej. tras reindexar): conserva favoritos y listas.
            val row = byUri[file.uri.toString()]?.takeIf { it.id !in claimed }
                ?: byPath[file.path]?.firstOrNull { it.id !in claimed }
            row?.let { claimed += it.id }
            val same = row != null && row.uri == file.uri.toString() && row.path == file.path &&
                row.sizeBytes == file.sizeBytes && row.dateModified == file.dateModified
            if (same && !full) {
                unchanged++
                if (!row.available) restored += row.id
            } else {
                pending += file to row
            }
        }

        var unreadable = 0
        var processed = 0
        _state.value = ScanState.Running(0, pending.size)
        for (batch in pending.chunked(BATCH)) {
            val read = coroutineScope { batch.map { (f, row) -> async(reader) { Triple(f, row, tags.read(f.uri)) } }.awaitAll() }
            val entities = read.map { (file, row, t) ->
                if (t == null) unreadable++
                val artworkId = t?.picture?.let { artwork.save(it, "embedded") }
                entity(file, row, t, artworkId)
            }
            db.withTransaction {
                val ids = entities.map { e -> if (e.id == 0L) dao.insert(e) else e.id.also { dao.update(e) } }
                linker.relink(ids)
            }
            processed += batch.size
            _state.value = ScanState.Running(processed, pending.size)
        }

        val gone = index.filter { it.available && it.id !in claimed && (it.source in completed || it.source.isOrphan(trees)) }.map { it.id }
        db.withTransaction {
            gone.chunked(500).forEach { dao.setAvailable(it, false) }
            restored.chunked(500).forEach { dao.setAvailable(it, true) }
        }
        return ScanState.Finished(
            ScanSummary(
                added = pending.count { it.second == null }, updated = pending.count { it.second != null },
                unchanged = unchanged, unavailable = gone.size, unreadable = unreadable, inaccessibleFolders = inaccessible,
            ),
        )
    }

    /** Carpeta que el usuario quitó de la biblioteca. */
    private fun String.isOrphan(trees: List<Uri>) = this != SOURCE_MEDIASTORE && trees.none { it.toString() == this }

    private fun entity(file: FoundFile, row: ScanRow?, t: FileTags?, artworkId: Long?) = TrackEntity(
        id = row?.id ?: 0,
        uri = file.uri.toString(),
        source = file.source,
        path = file.path,
        fileName = file.fileName.substringBeforeLast('.'),
        folder = file.folder,
        title = t?.title,
        artist = t?.artist,
        album = t?.album,
        albumArtist = t?.albumArtist,
        // MediaStore traduce los géneros numéricos de ID3v1, como "(17)".
        genre = TextNormalizer.clean(file.genreHint) ?: t?.genre,
        year = t?.year,
        trackNumber = t?.trackNumber,
        discNumber = t?.discNumber,
        durationMs = t?.durationMs ?: 0,
        container = t?.container,
        codec = t?.codec,
        bitrate = t?.bitrate,
        sampleRate = t?.sampleRate,
        bitDepth = t?.bitDepth,
        channels = t?.channels,
        sizeBytes = file.sizeBytes,
        dateModified = file.dateModified,
        dateAdded = row?.dateAdded ?: System.currentTimeMillis(),
        artworkId = artworkId,
    )

    override suspend fun addFolder(uri: String) {
        context.contentResolver.takePersistableUriPermission(uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        folderPrefs.add(uri)
        requestScan()
    }

    override suspend fun removeFolder(uri: String) {
        folderPrefs.remove(uri)
        if (saf.isAccessible(uri.toUri())) {
            context.contentResolver.releasePersistableUriPermission(uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        requestScan()
    }

    override suspend fun detectedFolders(): Map<String, Int> = withContext(Dispatchers.IO) {
        if (mediaStore.hasPermission()) mediaStore.list().orEmpty().groupingBy { it.folder }.eachCount() else emptyMap()
    }

    override suspend fun setFolderFilter(filter: FolderFilter) {
        folderPrefs.setFilter(filter)
        requestScan()
    }

    private companion object {
        const val BATCH = 40
    }
}

@HiltWorker
class ScanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanner: LibraryScanner,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        scanner.scan(inputData.getBoolean(FULL, false))
        return Result.success()
    }

    companion object {
        const val FULL = "full"
    }
}
