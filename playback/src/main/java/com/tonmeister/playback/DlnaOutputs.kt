package com.tonmeister.playback

import com.tonmeister.dlna.Discovery
import com.tonmeister.dlna.Renderer
import com.tonmeister.dlna.RendererInfo
import com.tonmeister.domain.playback.AudioOutputs
import com.tonmeister.domain.playback.NetworkOutput
import com.tonmeister.domain.playback.NetworkOutputError
import com.tonmeister.domain.playback.NetworkOutputs
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Busca y elige el equipo. [PlaybackService] observa [target] y traslada allí la reproducción. */
@Singleton
class DlnaOutputs @Inject constructor() : AudioOutputs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val known = HashMap<String, RendererInfo>()
    private var searching: Job? = null
    private var connecting: Job? = null
    private val _state = MutableStateFlow(NetworkOutputs())
    override val state = _state.asStateFlow()

    private val _target = MutableStateFlow<Renderer?>(null)
    internal val target = _target.asStateFlow()
    /** Pide un cambio de volumen al reproductor activo. */
    internal var onVolume: ((Int) -> Unit)? = null

    override fun search() {
        if (searching?.isActive == true) return
        _state.update { it.copy(searching = true, error = null, found = listOfNotNull(it.active)) }
        searching = scope.launch {
            val failed = withContext(Dispatchers.IO) {
                try {
                    Discovery.search(active = { isActive }) { info -> scope.launch { add(info) } }
                    false
                } catch (_: IOException) {
                    true
                }
            }
            _state.update { it.copy(searching = false, error = if (failed) NetworkOutputError.NO_NETWORK else it.error) }
        }
    }

    override fun stopSearch() {
        searching?.cancel()
        _state.update { it.copy(searching = false) }
    }

    internal fun add(info: RendererInfo) {
        known[info.id] = info
        val new = NetworkOutput(info.id, info.name, info.model)
        _state.update { s -> s.copy(found = (s.found.filter { it.id != new.id } + new).sortedBy { it.name.lowercase() }) }
    }

    override fun select(output: NetworkOutput?) {
        connecting?.cancel()
        _state.update { it.copy(connecting = null, error = null) }
        if (output == null) return leave(null)
        val info = known[output.id] ?: return
        if (_state.value.active?.id == output.id) return
        _state.update { it.copy(connecting = output) }
        connecting = scope.launch {
            val renderer = Renderer(info)
            // Comprueba que responde antes de callar el teléfono.
            val answer = withContext(Dispatchers.IO) { runCatching { renderer.state(); runCatching { renderer.volume() }.getOrNull() } }
            if (!isActive) return@launch
            _state.update {
                if (answer.isSuccess) it.copy(connecting = null, active = output, volume = answer.getOrNull()) else it.copy(connecting = null, error = NetworkOutputError.UNREACHABLE)
            }
            if (answer.isSuccess) _target.value = renderer
        }
    }

    /** Vuelve a este dispositivo; [error] explica por qué si no lo pidió el usuario. */
    internal fun leave(error: NetworkOutputError?) {
        _state.update { it.copy(active = null, volume = null, error = error) }
        _target.value = null
    }

    internal fun volumeChanged(value: Int) = _state.update { if (it.active == null) it else it.copy(volume = value) }
    override fun setVolume(value: Int) {
        // En cola: justo al conectar, el servicio puede no haber hecho aún el traslado.
        scope.launch(Dispatchers.Main) { onVolume?.invoke(value.coerceIn(0, 100)) }
    }
    override fun dismissError() = _state.update { it.copy(error = null) }
}
