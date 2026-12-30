package pe.pisanucas.tikdoxer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import pe.pisanucas.tikdoxer.datos.*
import pe.pisanucas.tikdoxer.directo.*

/** Usa la app de verdad contra un TikTok simulado (herramientas/live_simulado.py), con un live completo de principio a fin. */
class RecorridoTest {
    companion object {
        private const val SERVIDOR = "http://10.0.2.2:8799"
        @BeforeClass @JvmStatic fun prepara() {
            Puntos.tiktok = SERVIDOR; Puntos.firma = SERVIDOR; Puntos.esperaMs = 2_000
            val i = InstrumentationRegistry.getInstrumentation()
            i.uiAutomation.grantRuntimePermission(i.targetContext.packageName, "android.permission.POST_NOTIFICATIONS")
            i.uiAutomation.executeShellCommand("dumpsys deviceidle whitelist +${i.targetContext.packageName}").close()
        }
    }
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val c: Context = inst.targetContext
    private val t get() = (c.applicationContext as TikDoxerApp).repositorio.tablas
    private val min = 60_000L

    private fun captura(nombre: String) {
        regla.waitForIdle(); Thread.sleep(900)
        val b = inst.uiAutomation.takeScreenshot() ?: return
        File(c.getExternalFilesDir(null), "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun calma(ms: Long = 1500) { regla.waitForIdle(); Thread.sleep(ms) }
    private fun hay(x: String) = regla.onAllNodesWithText(x, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun espera(x: String) = try { regla.waitUntil(20_000) { hay(x) } } catch (e: Throwable) { captura("falla"); throw AssertionError("No salió: $x", e) }
    private fun hasta(que: String, ms: Long = 20_000, listo: suspend () -> Boolean) { val fin = System.currentTimeMillis() + ms; while (!runBlocking { listo() }) { if (System.currentTimeMillis() > fin) { captura("falla"); fail("No pasó: $que") }; Thread.sleep(300) } }
    private fun pestana(x: String) { regla.onNode(hasText(x) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and !hasAnyAncestor(hasScrollToIndexAction())).performClick(); calma(500) }
    private fun baja() { regla.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 600) }; regla.waitForIdle() }
    private fun ve(x: String) { regla.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(x, substring = true)) }
    private fun orden(q: String) { URL("$SERVIDOR/orden?q=" + URLEncoder.encode(q, "UTF-8")).readText(); Thread.sleep(400) }

    @Test fun recorreTodo() {
        captura("01-bienvenida")
        regla.onNode(hasSetTextAction()).performClick(); calma(); regla.onNode(hasSetTextAction()).performTextInput("nadie"); regla.onNodeWithText("Ver mi ficha").performClick(); espera("No encuentro la cuenta")
        regla.onNode(hasSetTextAction()).performTextReplacement("@Demo"); calma(); regla.onNodeWithText("Ver mi ficha").performClick()
        espera("Esperando tu próximo live"); captura("02-ficha-esperando")
        pestana("Lives"); espera("se anota solo"); captura("03-lives-vacio"); pestana("Batallas"); espera("se anotan solas"); pestana("Gente"); espera("Tus donadores"); pestana("Ficha")

        // Lo que ya estaría guardado de otros días.
        val dia = 24 * 60 * min; val ahora = System.currentTimeMillis()
        runBlocking {
            for (i in 14 downTo 1) { val d = LocalDate.now().minusDays(i.toLong()); t.guarda(FichaDiaria("demo", d.toString(), d.atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), "Cuenta de Prueba", "", "", "", false, false, 12_480L - i * 31 + (i * 17) % 40, 312, 240_000, 180, 0, false)) }
            for (i in 1L..24L) if (i % 3 != 0L) { val a = ahora - i * 2 * dia - i * 25 * min
                t.anota(Grabacion("50$i", a, a, a + (50 + (i * 37) % 140) * min, true, 90 + i * 3, 700 + i * 31, 4000 + i * 250, 80 + i, i, 10 + i, 150 + (i * 131) % 900, i % 5),
                    listOf(Aporte("50$i", "ana.demo", "Ana 💗", "", 100 + i * 9, 5, 3, 0, 0), Aporte("50$i", "u$i", "Persona $i", "", 50, 1, 1, 0, 0)))
                if (i % 2 == 0L) t.ponBatalla(BatallaGuardada(i, "50$i", a, if (i % 4 == 0L) "Los Rivales" else "Otra cuenta", if (i % 4 == 0L) "rival.demo" else "otra", if (i % 4 == 0L) -1 else 1, 900 + i * 40, 1000 + i * 7, "Ana 💗", 300)) }
            t.ponCambios(listOf(CambioSeguidor(usuario = "beto.demo", nombre = "Beto", foto = "", cambio = Cambio.YA_SEGUIA.name, cuandoMs = ahora - 5 * dia)))
        }

        // El live empieza y la app lo descubre sola.
        orden("vivo"); espera("En vivo: registrando"); espera("143")
        orden("chat|ana.demo|1|hola"); orden("regalo|ana.demo|5|Perfume|20"); orden("regalo|dina.demo|1|Guantes|299"); orden("sigue|caro.demo")
        orden("chat|beto.demo|0|hola"); orden("chat|beto.demo|0|ya no te sigo")
        orden("abre"); orden("marca|1200|900"); espera("Batalla con Los Rivales: 1,200 a 900"); captura("04-en-vivo")
        val sala = "7300000000000000001"
        hasta("se guardan las monedas") { t.grabacion(sala)?.monedas == 399L }
        // Se corta la señal: sigue contando en el mismo live.
        orden("corta"); hasta("reconecta", 30_000) { ServicioRegistro.estado.value.fase == Fase.EN_VIVO }
        orden("regalo|ana.demo|1|Perfume|1"); hasta("suma tras el corte") { t.grabacion(sala)?.monedas == 400L }
        orden("cierra"); hasta("anota la batalla") { t.batallas().first().any { it.sala == sala && it.resultado == 1 && it.nuestros == 1200L && it.rivalUsuario == "rival.demo" } }
        // Se apaga y se prende la app a mitad del live: no se pierde lo contado.
        ServicioRegistro.apaga(c); hasta("se apaga") { ServicioRegistro.estado.value.fase == Fase.APAGADO }
        ServicioRegistro.enciende(c); hasta("vuelve") { ServicioRegistro.estado.value.fase == Fase.EN_VIVO }
        orden("regalo|dina.demo|1|Rosa|1"); hasta("retoma la cuenta") { t.grabacion(sala)?.monedas == 401L }
        orden("fin"); hasta("cierra el live") { t.grabacion(sala)?.cerrada == true }; espera("Esperando tu próximo live")
        assertEquals(listOf("ana.demo" to 101L, "dina.demo" to 300L), runBlocking { t.aportes(sala) }.filter { it.monedas > 0 }.map { it.usuario to it.monedas }.sortedBy { it.first })
        assertEquals(1L, runBlocking { t.grabacion(sala)!!.nuevos })
        val cambios = runBlocking { t.cambiosYa() }.associate { it.usuario to it.cambio }
        assertEquals("SE_FUE", cambios["beto.demo"]); assertEquals("SIGUIO", cambios["caro.demo"]); assertEquals("YA_SEGUIA", cambios["ana.demo"])

        captura("05-ficha"); baja(); captura("06-ficha-semana")
        pestana("Lives"); espera("Tiempo en vivo"); captura("07-lives"); baja(); captura("08-lives-graficos")
        ve("Todos tus lives"); baja(); regla.onAllNodesWithText("Ver detalle").onFirst().performClick(); espera("Quienes más donaron"); captura("09-un-live")
        pestana("Batallas"); espera("Has ganado"); captura("10-batallas")
        pestana("Gente"); espera("Quienes más te apoyan"); captura("11-donadores")
        regla.onNode(hasText("Seguidores") and hasClickAction()).performClick(); espera("Se fueron 1"); espera("Volvieron 0"); captura("12-seguidores")
        regla.onNodeWithText("Se fueron 1").performClick(); espera("@beto.demo")
        regla.onNodeWithContentDescription("Ajustes").performClick(); espera("Opcional"); captura("13-ajustes")
        regla.onNode(isToggleable()).performClick(); espera("Registro apagado"); hasta("se detiene") { ServicioRegistro.estado.value.fase == Fase.APAGADO }
        regla.onNode(isToggleable()).performClick(); espera("Esperando tu próximo live")
        ve("Borrar todo y cambiar"); regla.onNodeWithText("Borrar todo y cambiar", substring = true).performClick(); espera("¿Borrar todo?"); regla.onNodeWithText("Borrar todo").performClick(); espera("Ver mi ficha")
        hasta("no queda nada") { t.grabaciones().first().isEmpty() && t.cambiosYa().isEmpty() }
    }

    /** Quien ya tenía la 0.1 no pierde lo guardado. */
    @Test fun actualizaDesdeLaPrimeraVersion() {
        val f = c.getDatabasePath("vieja.db"); c.deleteDatabase("vieja.db"); f.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            d.execSQL("CREATE TABLE `FichaDiaria` (`usuario` TEXT NOT NULL, `dia` TEXT NOT NULL, `vistaMs` INTEGER NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `biografia` TEXT NOT NULL, `enlace` TEXT NOT NULL, `verificada` INTEGER NOT NULL, `privada` INTEGER NOT NULL, `seguidores` INTEGER NOT NULL, `siguiendo` INTEGER NOT NULL, `meGusta` INTEGER, `videos` INTEGER, `creadaMs` INTEGER NOT NULL, `enVivo` INTEGER NOT NULL, PRIMARY KEY(`usuario`, `dia`))")
            d.execSQL("CREATE TABLE `LiveGuardado` (`id` TEXT NOT NULL, `inicioMs` INTEGER NOT NULL, `finMs` INTEGER NOT NULL, `titulo` TEXT NOT NULL, `vistas` INTEGER, `donadores` INTEGER, `meGusta` INTEGER, `ganancia` REAL, `moneda` TEXT NOT NULL, PRIMARY KEY(`id`))")
            d.execSQL("CREATE TABLE `Importacion` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fechaMs` INTEGER NOT NULL, `conSeguidores` INTEGER NOT NULL)")
            d.execSQL("CREATE TABLE `SeguidorGuardado` (`importacion` INTEGER NOT NULL, `usuario` TEXT NOT NULL, `desdeMs` INTEGER NOT NULL, PRIMARY KEY(`importacion`, `usuario`))")
            d.execSQL("CREATE INDEX `index_SeguidorGuardado_importacion` ON `SeguidorGuardado` (`importacion`)")
            d.execSQL("INSERT INTO FichaDiaria VALUES('demo','2026-12-30',1,'Demo','','','',0,0,2312,2781,1716,116,0,0)"); d.version = 1
        }
        val b = Base.abre(c, "vieja.db")
        runBlocking { assertEquals(2312L, b.tablas().fichas("demo").first().single().seguidores); assertTrue(b.tablas().grabaciones().first().isEmpty()) }
        b.close(); c.deleteDatabase("vieja.db")
    }
}
