package pe.pisanucas.tikdoxer

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import pe.pisanucas.tikdoxer.datos.*
import pe.pisanucas.tikdoxer.nucleo.*
import pe.pisanucas.tikdoxer.ui.App
import pe.pisanucas.tikdoxer.ui.Modelo
import pe.pisanucas.tikdoxer.ui.Tema

/** Recorre toda la app con una cuenta inventada y guarda una captura de cada pantalla. */
class RecorridoTest {
    @get:Rule val regla = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val c: Context = inst.targetContext

    private fun captura(nombre: String) {
        regla.waitForIdle(); Thread.sleep(900)
        val b = inst.uiAutomation.takeScreenshot() ?: return
        File(c.getExternalFilesDir(null), "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Una persona no escribe y toca en el mismo instante. */
    private fun calma() { regla.waitForIdle(); Thread.sleep(2000) }
    private fun baja() = regla.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 600) }
    private fun espera(t: String) = regla.waitUntil(15_000) { regla.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun ve(t: String) { regla.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(t, substring = true)); regla.onAllNodesWithText(t, substring = true).onFirst().assertExists() }
    private fun pestana(t: String) = regla.onNode(hasText(t) and hasClickAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).performClick()

    private fun archivo(nombre: String, gente: List<Pair<String, String>>): Uri {
        val f = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"); val hoy = LocalDateTime.now(ZoneOffset.UTC).withHour(20).withMinute(0).withSecond(0)
        val lives = (1..40).filter { it % 3 != 0 }.joinToString(",") { i ->
            val a = hoy.minusDays(i * 2L); val b = a.plusMinutes(45L + (i * 37) % 150)
            """{"RoomId":"90$i","LiveDuration":"${a.format(f)} - ${b.format(f)}","LiveTitle":"Live de prueba $i","TotalViews":"${300 + i * 41}","TotalGifters":${i % 9},"TotalEarnings":"${(i * 7) % 11}.50 USD"}"""
        }
        val s = gente.joinToString(",") { (u, d) -> """{"Date":"$d 12:00:00","UserName":"$u"}""" }
        return Uri.fromFile(File(c.cacheDir, nombre).apply { writeText("""{"Profile And Settings":{"Follower":{"FansList":[$s]}},"Tiktok Live":{"Go Live History":{"GoLiveList":[$lives]}}}""") })
    }

    @Test fun recorreTodo() {
        c.getSharedPreferences("ajustes", Context.MODE_PRIVATE).edit().clear().commit()
        val tablas = Room.inMemoryDatabaseBuilder(c, Base::class.java).build().tablas()
        val repo = Repositorio(c, tablas, FuenteFicha { u ->
            if (u == "nadie") Lectura.NoExiste
            else Lectura.Ok(Perfil(u, "Cuenta de Prueba", biografia = "Datos inventados para probar la app", seguidores = 12_480, siguiendo = 312, meGusta = 245_900, videos = 187, creadaMs = 1_600_000_000_000, enVivo = true))
        })
        val m = Modelo(repo)
        regla.setContent { Tema { App(m) } }
        captura("1-bienvenida")
        regla.onNode(hasSetTextAction()).performClick(); calma(); regla.onNode(hasSetTextAction()).performTextInput("nadie"); calma(); regla.onNodeWithText("Ver mi ficha").performClick(); espera("No encuentro la cuenta")
        // Días anteriores, para que haya gráfico.
        runBlocking { for (i in 14 downTo 1) { val d = LocalDate.now().minusDays(i.toLong())
            tablas.guarda(FichaDiaria("demo", d.toString(), d.atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), "Cuenta de Prueba", "", "", "", false, false, 12_480L - i * 31 + (i * 17) % 40, 312, 240_000, 180, 0, false)) } }
        regla.onNode(hasSetTextAction()).performClick(); calma(); captura("1b-teclado"); regla.onNode(hasSetTextAction()).performTextReplacement("https://www.tiktok.com/@Demo?lang=es"); calma(); regla.onNodeWithText("Ver mi ficha").performClick(); espera("Me gusta")
        captura("2-ficha"); ve("Cuenta creada")

        pestana("Lives"); espera("Aquí verás tus días"); captura("3-lives-vacio")
        pestana("Seguidores"); espera("quién se fue"); pestana("Archivo"); espera("Cómo pedir"); captura("4-archivo")
        m.importa(archivo("uno.json", listOf("ana.demo" to "2026-10-01", "beto.demo" to "2026-11-02", "caro.demo" to "2026-11-09"))); espera("Listo:"); captura("5-importado")
        pestana("Seguidores"); espera("Ya tienes tu lista"); espera("@ana.demo")
        // La fecha del archivo se toma en segundos en algunos celulares.
        Thread.sleep(1500)
        m.importa(archivo("dos.json", listOf("ana.demo" to "2026-10-01", "caro.demo" to "2026-12-20", "dina.demo" to "2026-12-22"))); espera("Volvió"); espera("Nuevo"); captura("6-seguidores")
        regla.onNode(hasText("Volvieron", substring = true) and hasClickAction()).performClick(); espera("@caro.demo")
        regla.onNode(hasText("Se fueron", substring = true) and hasClickAction()).performClick(); espera("@beto.demo"); captura("7-se-fueron")
        pestana("Lives"); espera("Tiempo en vivo"); captura("8-lives")
        regla.onNodeWithText("90 días").performClick(); baja(); captura("9-lives-graficos")
        baja(); captura("10-lives-abajo")
        pestana("Archivo"); ve("Borrar todo y cambiar"); regla.onNodeWithText("Borrar todo y cambiar", substring = true).performClick(); espera("¿Borrar todo?"); captura("11-borrar")
        regla.onNodeWithText("Borrar todo").performClick(); espera("Ver mi ficha")
    }
}
