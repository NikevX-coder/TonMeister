package com.tonmeister.spotify

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.spotify.sdk.android.auth.AuthorizationClient
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse
import com.spotify.sdk.android.auth.PKCEInformation
import com.tonmeister.integrations.Pkce
import com.tonmeister.integrations.SpotifyConfig
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Pantalla transparente que aloja el inicio de sesión oficial y entrega el código a [SpotifyRemote]. */
@AndroidEntryPoint
class SpotifyLoginActivity : ComponentActivity() {
    @Inject lateinit var config: SpotifyConfig
    @Inject lateinit var remote: SpotifyRemote
    private lateinit var pkce: Pkce
    private lateinit var state: String

    private val login = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val r = AuthorizationClient.getResponse(result.resultCode, result.data)
        when {
            // La app de Spotify puede no devolver el estado; PKCE ya impide usar un código ajeno.
            r.type == AuthorizationResponse.Type.CODE && r.code != null && (r.state.isNullOrEmpty() || r.state == state) -> remote.finishLogin(r.code!!, pkce)
            r.type == AuthorizationResponse.Type.CANCELLED || r.type == AuthorizationResponse.Type.EMPTY -> Unit
            else -> remote.loginFailed(r.error ?: "${r.type}")
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android puede cerrar la aplicación mientras el navegador está delante: la prueba debe sobrevivir.
        pkce = savedInstanceState?.getString(VERIFIER)?.let(::Pkce) ?: Pkce()
        state = savedInstanceState?.getString(STATE) ?: Pkce.random(16)
        if (savedInstanceState != null) return
        if (!config.configured) return finish()
        val request = AuthorizationRequest.Builder(config.clientId, AuthorizationResponse.Type.CODE, SpotifyConfig.REDIRECT_URI)
            .setScopes(SCOPES).setState(state)
            .setPkceInformation(PKCEInformation.sha256(pkce.verifier, pkce.challenge)).build()
        login.launch(AuthorizationClient.createLoginActivityIntent(this, request))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(VERIFIER, pkce.verifier)
        outState.putString(STATE, state)
    }

    private companion object {
        const val VERIFIER = "verifier"
        const val STATE = "state"
    }
}

/** Mando; lectura de la biblioteca; cola; y añadir canciones a una playlist, que solo ocurre cuando el usuario lo pide. */
private val SCOPES = arrayOf(
    "app-remote-control", "user-library-read", "playlist-read-private", "playlist-read-collaborative",
    "user-read-playback-state", "playlist-modify-private", "playlist-modify-public",
)
