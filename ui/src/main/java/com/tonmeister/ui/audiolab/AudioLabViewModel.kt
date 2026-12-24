package com.tonmeister.ui.audiolab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.audio.AudioEngineMonitor
import com.tonmeister.domain.audio.AudioProfile
import com.tonmeister.domain.audio.AudioProfileRepository
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.BuiltInPresets
import com.tonmeister.domain.audio.ResponseCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ResponseCurve(val db: DoubleArray, val maxDb: Double)

@HiltViewModel
class AudioLabViewModel @Inject constructor(
    private val repository: AudioProfileRepository,
    monitor: AudioEngineMonitor,
    calculator: ResponseCalculator,
) : ViewModel() {
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val profiles = repository.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuiltInPresets.all)
    val activeId = repository.activeProfileId.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val diagnostics = monitor.diagnostics
    val meters = monitor.meters

    val response = combine(repository.settings, monitor.diagnostics.map { it.track?.sampleRate ?: 48_000 }.distinctUntilChanged()) { s, fs ->
        val db = calculator.responseDb(s, FREQUENCIES, fs)
        ResponseCurve(db, db.max())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(settings: AudioSettings) { viewModelScope.launch { repository.update(settings) } }
    fun apply(profile: AudioProfile) { viewModelScope.launch { repository.apply(profile) } }
    fun save(name: String) { viewModelScope.launch { repository.saveAs(name) } }
    fun delete(profile: AudioProfile) { viewModelScope.launch { repository.delete(profile.id) } }

    companion object {
        const val POINTS = 160
        /** 20 Hz a 20 kHz en escala logarítmica. */
        val FREQUENCIES = DoubleArray(POINTS) { 20 * 1000.0.pow(it / (POINTS - 1.0)) }
    }
}
