package com.tonmeister.player

import android.content.pm.ActivityInfo
import android.view.WindowInsets
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.graphics.Color
import com.tonmeister.dlna.FakeRenderer
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerView
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.player.TestLibrary.await
import com.tonmeister.testing.TestMedia
import com.tonmeister.ui.R
import com.tonmeister.ui.nav.TopDestination
import com.tonmeister.ui.theme.TmColors
import com.tonmeister.ui.widget.WidgetKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class InterfaceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app = TestLibrary.app

    private fun s(@StringRes id: Int, vararg args: Any) = ui.activity.getString(id, *args)
    private fun wait(m: SemanticsMatcher) = ui.waitUntilAtLeastOneExists(m, 10_000)
    private fun click(m: SemanticsMatcher) { wait(m); ui.onAllNodes(m).onFirst().performClick() }
    private fun icon(@StringRes id: Int) = hasContentDescription(s(id))
    private fun go(d: TopDestination) = click(hasText(s(d.label)) and isSelectable())
    private fun search(text: String) {
        go(TopDestination.LIBRARY)
        click(icon(R.string.nav_search))
        wait(hasSetTextAction())
        ui.onNode(hasSetTextAction()).performTextReplacement(text)
    }

    private fun keyboardVisible() = ui.runOnUiThread { ui.activity.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true }

    /** El teclado se abre con retraso y puede tapar un botón justo antes de pulsarlo: se espera a que salga y se cierra. */
    private fun hideKeyboard() {
        try {
            ui.waitUntil(5_000) { keyboardVisible() }
        } catch (_: ComposeTimeoutException) {
            return // Dispositivo sin teclado en pantalla.
        }
        ui.runOnUiThread { ui.activity.window.insetsController?.hide(WindowInsets.Type.ime()) }
        ui.waitUntil(5_000) { !keyboardVisible() }
        ui.waitForIdle()
    }

    /** Pista de 90 s: no termina en mitad de la prueba. */
    private fun playLong() {
        search("Tono largo")
        click(hasText("Tono largo") and hasClickAction() and !hasSetTextAction())
        await("suena") { it.isPlaying && it.current?.title == "Tono largo" }
        wait(hasTestTag("mini_player"))
    }

    private fun defaults() = runBlocking { app.playerPrefs().setSource(MusicSource.LOCAL); app.playerPrefs().setView(PlayerView.COVER) }
    @Before fun quiet() { defaults(); app.player().clearQueue(); app.player().dismissError() }
    @After fun stop() { defaults(); app.player().clearQueue() }

    @Test fun navegacion_entre_secciones() {
        go(TopDestination.LIBRARY); wait(hasText(s(R.string.tab_tracks)))
        click(icon(R.string.nav_search)); wait(hasText(s(R.string.search_hint)))
        click(icon(R.string.back)); wait(icon(R.string.nav_search))
        go(TopDestination.AUDIO_LAB); wait(hasTestTag("audio_lab"))
        go(TopDestination.SETTINGS); wait(hasText(s(R.string.set_online)))
        go(TopDestination.HOME); wait(hasText("HIGH FIDELITY MUSIC EXPERIENCE")); wait(icon(R.string.nav_search))
        ui.onNode(hasTestTag("now_playing_button") and icon(R.string.nothing_playing)).assertIsDisplayed()
        ui.onNode(hasTestTag("mini_player")).assertDoesNotExist()
    }

    @Test fun del_mini_reproductor_al_reproductor_y_rotacion() {
        playLong()
        click(hasTestTag("mini_player").let { hasText("Tono largo") and hasAncestorTag("mini_player") })
        wait(hasTestTag("now_playing"))
        ui.onNode(hasTestTag("mini_player")).assertDoesNotExist()
        for (o in listOf(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)) {
            ui.activityRule.scenario.onActivity { it.requestedOrientation = o }
            wait(hasTestTag("now_playing"))
            wait(icon(R.string.pause))
            assertTrue(app.player().state.value.isPlaying)
        }
        click(icon(R.string.pause))
        await("pausa desde la pantalla") { !it.isPlaying }
        click(icon(R.string.play))
        await("reanuda") { it.isPlaying }
        click(icon(R.string.queue))
        wait(hasText(s(R.string.clear_queue)))
    }

    @Test fun volver_a_una_seccion_cierra_el_reproductor_y_los_detalles() {
        playLong()
        go(TopDestination.LIBRARY)
        click(hasText("Tono largo") and hasAncestorTag("mini_player"))
        wait(hasTestTag("now_playing"))
        go(TopDestination.AUDIO_LAB); wait(hasTestTag("audio_lab"))
        go(TopDestination.LIBRARY); wait(hasText(s(R.string.tab_albums)))
        ui.onNode(hasTestTag("now_playing")).assertDoesNotExist()
        click(hasText(s(R.string.tab_albums)))
        click(hasText("Señales de prueba"))
        wait(icon(R.string.back))
        go(TopDestination.LIBRARY); wait(hasText(s(R.string.tab_albums)))
    }

    @Test fun el_boton_central_muestra_lo_que_suena() {
        playLong()
        val button = hasTestTag("now_playing_button") and hasContentDescription(s(R.string.now_playing_title, "Tono largo"))
        click(button)
        wait(hasTestTag("now_playing"))
        wait(button and isSelected())
        click(icon(R.string.back))
        wait(button and isNotSelected())
    }

    @Test fun limitar_la_biblioteca_a_una_carpeta() {
        val scanner = app.scanner()
        val original = runBlocking { scanner.folderFilter.first() }
        fun folders(done: (Set<String>) -> Boolean) = runBlocking {
            kotlinx.coroutines.withTimeout(20_000) { app.library().tracks.first { list -> done(list.map { it.folder }.toSet()) } }
        }
        try {
            runBlocking { scanner.setFolderFilter(FolderFilter()) }
            // Otra carpeta con música, si el dispositivo la tiene. Las añadidas con el selector no cuentan: siempre se incluyen.
            val outside = runBlocking { scanner.detectedFolders().keys }.filter { it.startsWith("primary/Music") && it != TestMedia.FOLDER }.toSet()
            go(TopDestination.SETTINGS)
            click(hasText(s(R.string.folders_title)))
            click(hasText(s(R.string.folders_selected)))
            wait(hasText(s(R.string.folders_pick)))
            folders { it.containsAll(outside) }
            click(hasText("Music") and hasClickAction())
            val box = hasContentDescription("TonmeisterTest") and isToggleable()
            wait(box)
            ui.onNode(box).performScrollTo().performClick()
            wait(box and isOn())
            folders { TestMedia.FOLDER in it && it.none(outside::contains) }
            click(hasText(s(R.string.folders_all)))
            wait(hasText(s(R.string.folders_all)) and isSelected())
            folders { it.containsAll(outside + TestMedia.FOLDER) }
        } finally {
            runBlocking { scanner.setFolderFilter(original) }
        }
    }

    @Test fun cambiar_imagen_y_acerca_de() {
        go(TopDestination.LIBRARY)
        click(hasText(s(R.string.tab_albums)))
        click(hasText("Señales de prueba"))
        click(hasClickAction() and SemanticsMatcher("cambiar imagen") { it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.image_change) })
        wait(hasText(s(R.string.image_choose)))
        ui.onNode(hasText(s(R.string.image_reset))).assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        go(TopDestination.SETTINGS)
        wait(hasText(s(R.string.about_developer)))
        ui.onNode(hasText(s(R.string.about_developer))).performScrollTo().assertIsDisplayed()
        ui.onNode(hasText("github.com/", substring = true)).performScrollTo().assertIsDisplayed()
        ui.onNode(hasText(s(R.string.update_check))).performScrollTo().assertIsDisplayed()
    }

    private fun hasAncestorTag(tag: String) = androidx.compose.ui.test.hasAnyAncestor(hasTestTag(tag)) or hasTestTag(tag)

    @Test fun letra_incluida_en_el_archivo() {
        playLong()
        click(hasText("Tono largo") and hasAncestorTag("mini_player"))
        wait(hasTestTag("now_playing"))
        ui.onNode(icon(R.string.lyrics)).performScrollTo().performClick()
        wait(hasText("Segunda línea de prueba"))
        ui.onNode(hasText(s(R.string.lyrics_from, s(R.string.lyrics_embedded)))).assertIsDisplayed()
        app.player().seekTo(30_000)
        click(hasText("Segunda línea de prueba"))
        val at = runBlocking { app.player().positionMs.first { it < 10_000 } }
        assertTrue("$at", at in 900..3_000)
    }

    @Test fun los_tres_modos_cambian_sin_cortar_la_musica_y_se_recuerdan() {
        playLong()
        click(hasText("Tono largo") and hasAncestorTag("mini_player"))
        wait(hasTestTag("view_cover"))
        click(hasText(s(R.string.view_lyrics)))
        wait(hasTestTag("view_lyrics")); wait(hasText("Segunda línea de prueba"))
        click(icon(R.string.lyrics_later))
        wait(hasText(s(R.string.lyrics_offset, "+0.25 s")))
        click(icon(R.string.lyrics_earlier))
        wait(hasText(s(R.string.lyrics_offset, "+0.00 s")))
        click(hasText(s(R.string.view_spectrum)))
        wait(hasTestTag("view_spectrum")); wait(icon(R.string.spectrum_sensitivity))
        assertTrue(app.player().state.value.isPlaying)
        assertTrue("Sin saltos ni reinicios", runBlocking { app.player().positionMs.first() } > 500)
        click(icon(R.string.back))
        click(hasTestTag("now_playing_button"))
        wait(hasTestTag("view_spectrum"))
        assertEquals(PlayerView.SPECTRUM, runBlocking { app.playerPrefs().prefs.first().view })
    }

    @Test fun spotify_oculta_lo_que_no_le_corresponde_y_no_toca_lo_local() {
        playLong()
        click(hasText("Tono largo") and hasAncestorTag("mini_player"))
        wait(hasTestTag("view_cover"))
        click(hasText(s(R.string.source_spotify)) and isSelectable())
        wait(hasTestTag("spotify_pane"))
        ui.waitUntilDoesNotExist(hasTestTag("view_cover"), 5_000)
        for (t in listOf(R.string.view_lyrics, R.string.view_spectrum)) ui.onNode(hasText(s(t))).assertDoesNotExist()
        ui.onNode(icon(R.string.queue)).assertDoesNotExist()
        if (BuildConfig.SPOTIFY_CLIENT_ID.isEmpty()) wait(hasText(s(R.string.spotify_not_configured)))
        assertTrue(app.player().state.value.isPlaying)
        click(hasText(s(R.string.source_local)))
        wait(hasTestTag("view_cover"))
    }

    @Test fun ecualizador_y_modo_reference() {
        val original = runBlocking { app.audio().settings.first() }
        try {
            runBlocking { app.audio().update(AudioSettings()) }
            go(TopDestination.AUDIO_LAB)
            val band = hasContentDescription(s(R.string.lab_band, "1 kHz")) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
            wait(band)
            ui.onNode(band).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
            val changed = runBlocking { kotlinx.coroutines.withTimeout(5_000) { app.audio().settings.first { it.graphicGainsDb[5] != 0.0 } } }
            assertEquals(5.0, changed.graphicGainsDb[5], 0.01)
            ui.onNode(band).assertIsEnabled()
            ui.onNode(hasText(s(R.string.mode_reference)) and isSelectable()).performScrollTo().performClick()
            runBlocking { kotlinx.coroutines.withTimeout(5_000) { app.audio().settings.first { it.mode == AudioMode.REFERENCE } } }
            ui.waitUntil(5_000) { runCatching { ui.onNode(hasContentDescription(s(R.string.lab_band, "1 kHz"))).assertIsNotEnabled() }.isSuccess }
        } finally {
            runBlocking { app.audio().update(original) }
        }
    }

    @Test fun busqueda_sin_resultados_y_con_resultados() {
        search("zzzz")
        wait(hasText(s(R.string.search_none, "zzzz")))
        search("senales")
        wait(hasText("Señales de prueba"))
    }

    @Test fun aviso_de_archivo_danado() {
        search("corrupto")
        click(hasText("corrupto") and hasClickAction() and !hasSetTextAction())
        val title = "corrupto"
        wait(hasText(s(R.string.err_corrupt, title)) or hasText(s(R.string.err_unsupported, title)) or hasText(s(R.string.err_unknown, title)))
    }

    @Test fun editar_titulo_y_volver_al_original() {
        search("Tono largo")
        wait(hasText("Tono largo") and hasClickAction() and !hasSetTextAction())
        click(icon(R.string.more_options))
        click(hasText(s(R.string.edit_action)))
        val field = hasSetTextAction() and hasText("Tono largo")
        wait(field)
        ui.onNode(field).performTextReplacement("Tono corregido")
        hideKeyboard()
        ui.onNode(hasText(s(R.string.save))).performScrollTo().performClick()
        wait(icon(R.string.edit_revert))
        assertEquals("Tono corregido", runBlocking { app.library().track(TestLibrary.load().getValue("Tono largo").id).first()!!.title })
        click(icon(R.string.edit_revert))
        wait(field)
    }

    @Test fun crear_y_eliminar_una_lista() {
        go(TopDestination.LIBRARY)
        click(hasText(s(R.string.tab_playlists)) and hasClickAction())
        click(hasText(s(R.string.playlist_new)))
        wait(hasSetTextAction())
        ui.onNode(hasSetTextAction()).performTextInput("Lista de prueba")
        click(hasText(s(R.string.save)))
        click(hasText("Lista de prueba"))
        wait(hasText(s(R.string.empty_list)))
        click(icon(R.string.playlist_delete))
        click(hasText(s(R.string.delete)))
        ui.waitUntilDoesNotExist(hasText("Lista de prueba"), 10_000)
    }

    @Test fun ajustes_ofrece_los_seis_widgets() {
        go(TopDestination.SETTINGS)
        click(hasText(s(R.string.widgets_title)))
        wait(hasText(s(R.string.widgets_note)))
        WidgetKind.entries.forEach { ui.onNode(hasText(s(it.label)) and hasClickAction()).performScrollTo().assertIsDisplayed().assertIsEnabled() }
    }

    @Test fun crear_un_tema_lo_aplica_y_eliminarlo_devuelve_el_original() {
        runBlocking { app.appearance().update { Appearance() } }
        go(TopDestination.SETTINGS)
        click(hasText(s(R.string.look_title)))
        click(hasText("Titanio claro"))
        fun saved() = runBlocking { app.appearance().appearance.first() }
        ui.waitUntil(5_000) { saved().selected == "titanio" && TmColors.Background == Color(0xFFEEF1F5) }
        ui.onNode(hasText(s(R.string.look_new))).performScrollTo().performClick()
        val name = hasSetTextAction() and hasText(s(R.string.look_default_name))
        wait(name)
        ui.onNode(name).performTextReplacement("Tema de prueba")
        ui.onNode(hasTestTag("theme_code")).performScrollTo().performTextReplacement("#AA3300")
        hideKeyboard()
        ui.onNode(hasText(s(R.string.save))).performScrollTo().performClick()
        ui.waitUntil(5_000) { saved().theme.run { this.name == "Tema de prueba" && accent == 0xFFAA3300.toInt() } }
        wait(icon2("Tema de prueba"))
        ui.onNode(icon2("Tema de prueba")).performScrollTo().performClick()
        click(icon(R.string.delete))
        ui.onAllNodes(hasText(s(R.string.delete)) and hasClickAction()).onFirst().performClick()
        ui.waitUntil(5_000) { saved() == Appearance() && TmColors.Background == Color(0xFF0B0E13) }
    }

    private fun icon2(theme: String) = hasContentDescription(s(R.string.look_edit_named, theme))

    @Test fun el_selector_encuentra_un_equipo_y_cambia_la_salida() = FakeRenderer(FakeRenderer.lan(), announce = true).use { fake ->
        playLong()
        click(hasTestTag("now_playing_button"))
        click(icon(R.string.out_title))
        wait(hasText(FakeRenderer.NAME))
        ui.onNode(hasText(FakeRenderer.NAME)).performScrollTo().performClick()
        ui.waitUntil(10_000) { fake.state == "PLAYING" }
        wait(hasText(s(R.string.out_playing_on, FakeRenderer.NAME)))
        ui.onNode(hasText(s(R.string.out_here))).performScrollTo().performClick()
        ui.waitUntil(10_000) { fake.state == "STOPPED" && app.outputs().state.value.active == null }
    }

    companion object {
        @JvmStatic @BeforeClass fun library() { TestLibrary.load() }
    }
}
