package com.tonmeister.data.audio

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.tonmeister.data.db.AudioBandEntity
import com.tonmeister.data.db.AudioProfileDao
import com.tonmeister.data.db.AudioProfileEntity
import com.tonmeister.data.db.ProfileWithBands
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioProfile
import com.tonmeister.domain.audio.AudioProfileRepository
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.BuiltInPresets
import com.tonmeister.domain.audio.CompressorSettings
import com.tonmeister.domain.audio.FilterType
import com.tonmeister.domain.audio.ParametricBand
import com.tonmeister.domain.audio.PassFilter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Singleton
class AudioProfileRepositoryImpl @Inject constructor(
    private val dao: AudioProfileDao,
    private val store: DataStore<Preferences>,
) : AudioProfileRepository {
    private val selectedKey = longPreferencesKey("audio_profile")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    /** Vigente en memoria: el motor responde al instante y el disco se actualiza al terminar el gesto. */
    private val current = MutableStateFlow<AudioSettings?>(null)
    private val loaded = CompletableDeferred<Unit>()

    init {
        scope.launch {
            current.value = dao.get(AudioProfileEntity.CURRENT_ID)?.toSettings() ?: AudioSettings()
            loaded.complete(Unit)
            @OptIn(FlowPreview::class)
            current.drop(1).filterNotNull().debounce(400).collect {
                dao.save(it.toEntity(AudioProfileEntity.CURRENT_ID, AudioProfileEntity.CURRENT_NAME), it::toBands)
            }
        }
    }

    override val settings = current.filterNotNull()
    override val profiles = dao.profiles().map { rows ->
        BuiltInPresets.all + rows.map { AudioProfile(it.profile.id, it.profile.name, false, it.toSettings()) }
    }
    override val activeProfileId = combine(settings, profiles, store.data.map { it[selectedKey] }) { s, all, id ->
        all.find { it.id == id && it.settings.sameSoundAs(s) }?.id ?: all.find { it.settings.sameSoundAs(s) }?.id
    }

    override suspend fun update(settings: AudioSettings) {
        loaded.await()
        current.value = settings.sanitized()
    }

    override suspend fun apply(profile: AudioProfile) {
        // Los de fábrica solo definen preamplificación y EQ gráfico: el resto del Audio Lab se respeta.
        val base = settings.first()
        update(
            if (profile.builtIn) {
                base.copy(
                    mode = if (base.mode == AudioMode.REFERENCE) AudioMode.NORMAL else base.mode,
                    preampDb = profile.settings.preampDb, graphicGainsDb = profile.settings.graphicGainsDb,
                )
            } else {
                profile.settings
            },
        )
        store.edit { it[selectedKey] = profile.id }
    }

    /** En REFERENCE no suena ningún perfil; en NORMAL solo cuentan preamplificación, EQ gráfico y limitador. */
    private fun AudioSettings.sameSoundAs(other: AudioSettings) = when {
        other.mode == AudioMode.REFERENCE -> mode == AudioMode.REFERENCE && this == other
        other.mode == AudioMode.NORMAL && mode == AudioMode.NORMAL ->
            preampDb == other.preampDb && graphicGainsDb == other.graphicGainsDb
        else -> this == other
    }

    override suspend fun saveAs(name: String): AudioProfile {
        val clean = name.trim()
        require(clean.isNotEmpty())
        val s = settings.first()
        val id = dao.save(s.toEntity(dao.idByName(clean) ?: 0, clean), s::toBands)
        store.edit { it[selectedKey] = id }
        return AudioProfile(id, clean, false, s)
    }

    override suspend fun delete(id: Long) = dao.delete(id)
}

private const val GRAPHIC = "GRAPHIC"
private const val PARAMETRIC = "PARAMETRIC"

internal fun AudioSettings.toEntity(id: Long, name: String) = AudioProfileEntity(
    id = id, name = name, mode = mode.name, preampDb = preampDb,
    highPassEnabled = highPass.enabled, highPassHz = highPass.frequency, highPassQ = highPass.q,
    lowPassEnabled = lowPass.enabled, lowPassHz = lowPass.frequency, lowPassQ = lowPass.q,
    bassBoostDb = bassBoostDb, stereoWidth = stereoWidth,
    compressorEnabled = compressor.enabled, compressorThresholdDb = compressor.thresholdDb, compressorRatio = compressor.ratio,
    compressorAttackMs = compressor.attackMs, compressorReleaseMs = compressor.releaseMs,
    compressorKneeDb = compressor.kneeDb, compressorMakeupDb = compressor.makeupDb, limiterEnabled = limiterEnabled,
)

internal fun AudioSettings.toBands(profileId: Long): List<AudioBandEntity> =
    graphicGainsDb.mapIndexed { i, g ->
        AudioBandEntity(profileId, GRAPHIC, i, true, FilterType.PEAK.name, AudioSettings.GRAPHIC_FREQUENCIES[i], g, AudioSettings.GRAPHIC_Q)
    } + parametric.mapIndexed { i, b ->
        AudioBandEntity(profileId, PARAMETRIC, i, b.enabled, b.type.name, b.frequency, b.gainDb, b.q)
    }

internal fun ProfileWithBands.toSettings(): AudioSettings = with(profile) {
    val ordered = bands.sortedBy { it.position }
    AudioSettings(
        mode = AudioMode.entries.find { it.name == mode } ?: AudioMode.NORMAL,
        preampDb = preampDb,
        graphicGainsDb = ordered.filter { it.kind == GRAPHIC }.map { it.gainDb },
        parametric = ordered.filter { it.kind == PARAMETRIC }.map { b ->
            ParametricBand(b.enabled, FilterType.entries.find { it.name == b.type } ?: FilterType.PEAK, b.frequency, b.gainDb, b.q)
        },
        highPass = PassFilter(highPassEnabled, highPassHz, highPassQ),
        lowPass = PassFilter(lowPassEnabled, lowPassHz, lowPassQ),
        bassBoostDb = bassBoostDb,
        stereoWidth = stereoWidth,
        compressor = CompressorSettings(
            compressorEnabled, compressorThresholdDb, compressorRatio, compressorAttackMs, compressorReleaseMs,
            compressorKneeDb, compressorMakeupDb,
        ),
        limiterEnabled = limiterEnabled,
    ).sanitized()
}
