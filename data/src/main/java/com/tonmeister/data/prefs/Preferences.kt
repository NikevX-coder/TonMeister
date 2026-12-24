package com.tonmeister.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tonmeister.data.db.QueueDao
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.playback.QueueStore
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.playback.SavedQueue
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerPreferences
import com.tonmeister.domain.player.PlayerPrefs
import com.tonmeister.domain.player.PlayerView
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Singleton
class FolderPreferences @Inject constructor(private val store: DataStore<Preferences>) {
    private val key = stringSetPreferencesKey("music_folders")
    val folders: Flow<List<String>> = store.data.map { it[key].orEmpty().sorted() }
    suspend fun add(uri: String) { store.edit { it[key] = it[key].orEmpty() + uri } }
    suspend fun remove(uri: String) { store.edit { it[key] = it[key].orEmpty() - uri } }

    private val onlySelected = booleanPreferencesKey("library_only_selected")
    private val selected = stringSetPreferencesKey("library_selected_folders")
    val filter: Flow<FolderFilter> = store.data.map { FolderFilter(it[onlySelected] ?: false, it[selected].orEmpty()) }.distinctUntilChanged()
    suspend fun setFilter(f: FolderFilter) { store.edit { it[onlySelected] = f.onlySelected; it[selected] = f.selected } }
}

@Singleton
class QueueStoreImpl @Inject constructor(
    private val store: DataStore<Preferences>,
    private val dao: QueueDao,
) : QueueStore {
    private val index = intPreferencesKey("queue_index")
    private val position = longPreferencesKey("queue_position")
    private val shuffle = booleanPreferencesKey("queue_shuffle")
    private val repeat = stringPreferencesKey("queue_repeat")

    override suspend fun load(): SavedQueue? {
        val ids = dao.load().ifEmpty { return null }
        val p = store.data.first()
        return SavedQueue(
            trackIds = ids,
            index = (p[index] ?: 0).coerceIn(ids.indices),
            positionMs = p[position] ?: 0,
            shuffle = p[shuffle] ?: false,
            repeat = RepeatMode.entries.find { it.name == p[repeat] } ?: RepeatMode.OFF,
        )
    }

    override suspend fun saveQueue(trackIds: List<Long>) = dao.replace(trackIds)

    override suspend fun savePosition(index: Int, positionMs: Long) {
        store.edit { it[this.index] = index; it[position] = positionMs }
    }

    override suspend fun saveModes(shuffle: Boolean, repeat: RepeatMode) {
        store.edit { it[this.shuffle] = shuffle; it[this.repeat] = repeat.name }
    }
}

@Singleton
class PlayerPreferencesImpl @Inject constructor(private val store: DataStore<Preferences>) : PlayerPreferences {
    private val source = stringPreferencesKey("player_source")
    private val view = stringPreferencesKey("player_view")
    private val sensitivity = floatPreferencesKey("spectrum_sensitivity")

    override val prefs = store.data.map { p ->
        val default = PlayerPrefs()
        PlayerPrefs(
            source = MusicSource.entries.find { it.name == p[source] } ?: default.source,
            view = PlayerView.entries.find { it.name == p[view] } ?: default.view,
            spectrumSensitivity = (p[sensitivity] ?: default.spectrumSensitivity).coerceIn(0f, 1f),
        )
    }.distinctUntilChanged()

    override suspend fun setSource(source: MusicSource) { store.edit { it[this.source] = source.name } }
    override suspend fun setView(view: PlayerView) { store.edit { it[this.view] = view.name } }
    override suspend fun setSpectrumSensitivity(value: Float) { store.edit { it[sensitivity] = value.coerceIn(0f, 1f) } }
}
