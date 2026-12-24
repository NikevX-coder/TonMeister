package com.tonmeister.player

import android.content.pm.ActivityInfo
import android.view.WindowInsets
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.SemanticsMatcher
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.player.TestLibrary.await
import com.tonmeister.ui.R
import com.tonmeister.ui.nav.TopDestination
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
        go(TopDestination.SEARCH)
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

    @Before fun quiet() { app.player().clearQueue(); app.player().dismissError() }
    @After fun stop() = app.player().clearQueue()

    @Test fun navegacion_entre_secciones() {
        go(TopDestination.LIBRARY); wait(hasText(s(R.string.tab_tracks)))
        go(TopDestination.SEARCH); wait(hasText(s(R.string.search_hint)))
        go(TopDestination.AUDIO_LAB); wait(hasTestTag("audio_lab"))
        go(TopDestination.SETTINGS); wait(hasText(s(R.string.set_online)))
        go(TopDestination.HOME); wait(hasText("High Fidelity Music Experience"))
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

    companion object {
        @JvmStatic @BeforeClass fun library() { TestLibrary.load() }
    }
}
