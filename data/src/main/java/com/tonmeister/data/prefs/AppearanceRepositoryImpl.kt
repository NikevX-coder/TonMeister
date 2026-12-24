package com.tonmeister.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tonmeister.domain.appearance.AppTheme
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.appearance.AppearanceRepository
import com.tonmeister.domain.appearance.Backdrop
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Singleton
class AppearanceRepositoryImpl @Inject constructor(private val store: DataStore<Preferences>) : AppearanceRepository {
    private val key = stringPreferencesKey("appearance")

    override val appearance = store.data.map { read(it[key]) }.distinctUntilChanged()
    override suspend fun update(change: (Appearance) -> Appearance) { store.edit { it[key] = write(change(read(it[key]))) } }

    private fun write(a: Appearance) = JSONObject()
        .put("selected", a.selected).put("backdrop", a.backdrop.name).put("transparency", a.transparency.toDouble()).put("glow", a.glow)
        .put("custom", JSONArray(a.custom.map {
            JSONObject().put("id", it.id).put("name", it.name).put("colors", JSONArray(listOf(it.background, it.panel, it.accent, it.secondary, it.detail)))
        })).toString()

    /** Un dato ilegible devuelve el aspecto original en vez de impedir que la aplicación arranque. */
    private fun read(text: String?): Appearance = try {
        val default = Appearance()
        if (text == null) default else JSONObject(text).run {
            val custom = getJSONArray("custom")
            Appearance(
                getString("selected"),
                List(custom.length()) { i ->
                    val t = custom.getJSONObject(i)
                    val c = t.getJSONArray("colors")
                    fun color(n: Int) = c.getInt(n) or (0xFF shl 24)
                    AppTheme(t.getString("id"), t.getString("name").take(Appearance.MAX_NAME), color(0), color(1), color(2), color(3), color(4))
                }.take(Appearance.MAX_CUSTOM),
                Backdrop.entries.find { it.name == optString("backdrop") } ?: default.backdrop,
                optDouble("transparency", 0.0).toFloat().coerceIn(0f, Appearance.MAX_TRANSPARENCY),
                optBoolean("glow", true),
            )
        }
    } catch (_: JSONException) {
        Appearance()
    }
}
