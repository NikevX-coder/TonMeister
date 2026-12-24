package com.tonmeister.data.online

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tonmeister.data.db.OnlineDao
import com.tonmeister.domain.metadata.OnlineSettings
import com.tonmeister.domain.metadata.OnlineSettingsRepository
import com.tonmeister.domain.metadata.Provider
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** AES-256-GCM con clave no exportable en Android Keystore. */
class SecretBox @Inject constructor() {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build(),
            )
            generateKey()
        }
    }

    fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()), Base64.NO_WRAP)
    }

    /** Null si la clave del dispositivo cambió o el dato está dañado. */
    fun decrypt(data: String): String? = try {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV)) }
        cipher.doFinal(bytes, IV, bytes.size - IV).decodeToString()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "tonmeister_secrets"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

@Singleton
class OnlineSettingsRepositoryImpl @Inject constructor(
    private val store: DataStore<Preferences>,
    private val dao: OnlineDao,
    private val secrets: SecretBox,
) : OnlineSettingsRepository {
    private val audioDbKey = stringPreferencesKey("audiodb_key_encrypted")
    private fun flag(p: Provider) = booleanPreferencesKey("online_${p.id}")

    /** Todo apagado de fábrica: ninguna consulta sale del dispositivo sin que el usuario lo active. */
    override val settings = store.data.map {
        OnlineSettings(
            musicBrainz = it[flag(Provider.MUSICBRAINZ)] ?: false,
            coverArt = it[flag(Provider.COVER_ART_ARCHIVE)] ?: false,
            lyrics = it[flag(Provider.LRCLIB)] ?: false,
            audioDb = it[flag(Provider.THEAUDIODB)] ?: false,
            hasAudioDbKey = it[audioDbKey] != null,
        )
    }

    override suspend fun setEnabled(provider: Provider, enabled: Boolean) { store.edit { it[flag(provider)] = enabled } }

    override suspend fun setAudioDbKey(key: String?) {
        val value = key?.trim()?.takeIf { it.isNotEmpty() }?.let(secrets::encrypt)
        store.edit { if (value == null) it.remove(audioDbKey) else it[audioDbKey] = value }
    }

    suspend fun audioDbKey(): String? = store.data.first()[audioDbKey]?.let(secrets::decrypt)
    override suspend fun clearCache() = dao.clearCache()
}
