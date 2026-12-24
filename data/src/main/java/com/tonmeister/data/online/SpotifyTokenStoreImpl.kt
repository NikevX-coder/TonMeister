package com.tonmeister.data.online

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tonmeister.domain.spotify.SpotifyTokenStore
import com.tonmeister.domain.spotify.SpotifyTokens
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Credenciales de Spotify cifradas con Android Keystore. */
@Singleton
class SpotifyTokenStoreImpl @Inject constructor(private val store: DataStore<Preferences>, private val secrets: SecretBox) : SpotifyTokenStore {
    private val access = stringPreferencesKey("spotify_access_encrypted")
    private val refresh = stringPreferencesKey("spotify_refresh_encrypted")
    private val expires = longPreferencesKey("spotify_expires")

    override val loggedIn = store.data.map { it[access] != null }.distinctUntilChanged()

    override suspend fun load(): SpotifyTokens? {
        val p = store.data.first()
        return SpotifyTokens(p[access]?.let(secrets::decrypt) ?: return null, p[refresh]?.let(secrets::decrypt), p[expires] ?: 0)
    }

    override suspend fun save(tokens: SpotifyTokens?) {
        val a = tokens?.access?.let(secrets::encrypt)
        val r = tokens?.refresh?.let(secrets::encrypt)
        store.edit {
            it.remove(refresh)
            if (a == null) { it.remove(access); it.remove(expires) } else { it[access] = a; it[expires] = tokens.expiresAtMs }
            if (r != null) it[refresh] = r
        }
    }
}
