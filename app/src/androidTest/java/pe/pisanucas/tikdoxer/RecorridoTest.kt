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
    private fun orden(q: String, cuenta: String = "demo") { URL("$SERVIDOR/orden?c=$cuenta&q=" + URLEncoder.encode(q, "UTF-8")).readText(); Thread.sleep(400) }
    private fun fase(u: String) = ServicioRegistro.estado.value[u]?.fase

    @Test fun recorreTodo() {
        captura("01-bienvenida")
        regla.onNode(hasSetTextAction()).performClick(); calma(); regla.onNode(hasSetTextAction()).performTextInput("nadie"); regla.onNodeWithText("Ver mi ficha").performClick(); espera("No encuentro la cuenta")
        regla.onNode(hasSetTextAction()).performTextReplacement("@Demo"); calma(); regla.onNodeWithText("Ver mi ficha").performClick()
        espera("Esperando tu próximo live")

        // La segunda cuenta.
        ve("Agregar otra cuenta"); regla.onNodeWithText("Agregar otra cuenta", substring = true).performClick(); espera("Es mía"); calma(500)
        regla.onNode(hasSetTextAction()).performTextInput("donas.demo"); regla.onNodeWithText("Agregar").assertIsNotEnabled(); regla.onNodeWithText("Es mía o tengo permiso de su dueño").performClick(); captura("02-agregar")
        regla.onNodeWithText("Agregar").performClick(); espera("Atento a los lives de tus 2 cuentas"); espera("Donas de Prueba")
        hasta("escucha las dos") { fase("demo") == Fase.ESPERANDO && fase("donas.demo") == Fase.ESPERANDO }

        // Lo que ya estaría guardado de otros días.
        val dia = 24 * 60 * min; val ahora = System.currentTimeMillis()
        fun grab(sala: String, cuenta: String, a: Long, dura: Long, i: Long) = Grabacion(sala, a, a, a + dura * min, true, 90 + i * 3, 700 + i * 31, 4000 + i * 250, 80 + i, i, 10 + i, 150 + (i * 131) % 900, i % 5, cuenta, if (i % 2 == 0L) "Live de prueba" else "", 600, 0, 0)
        runBlocking {
            for (i in 14 downTo 1) { val d = LocalDate.now().minusDays(i.toLong()); val ms = d.atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
                t.guarda(FichaDiaria("demo", d.toString(), ms, "Cuenta de Prueba", "", "", "", false, false, 12_480L - i * 31 + (i * 17) % 40, 312, 240_000, 180, 0, false))
                t.guarda(FichaDiaria("donas.demo", d.toString(), ms, "Donas de Prueba", "", "", "", false, false, 860L + i * 2, 50, 900, 40, 0, false)) }
            for (i in 1L..24L) if (i % 3 != 0L) { val a = ahora - i * 2 * dia - i * 25 * min
                t.anota(grab("50$i", "demo", a, 50 + (i * 37) % 140, i),
                    listOf(Aporte("50$i", "ana.demo", "Ana 💗", "", 100 + i * 9, 5, 3, 200, 1, 1), Aporte("50$i", "u$i", "Persona $i", "", 50, 1, 1, 900 + i, 0, 1)))
                for (k in 0..50 step 5) t.anota(grab("50$i", "demo", a, 50 + (i * 37) % 140, i), emptyList(), Muestra("50$i", k, 40 + k * 2L + i, k * 3L, k * 80L, k.toLong()))
                if (i % 2 == 0L) t.ponBatalla(BatallaGuardada(i, "50$i", a, if (i % 4 == 0L) "Los Rivales" else "Otra cuenta", if (i % 4 == 0L) "rival.demo" else "otra", if (i % 4 == 0L) -1 else 1, 900 + i * 40, 1000 + i * 7, "Ana 💗", 300)) }
            t.anota(grab("600", "donas.demo", ahora - 3 * dia, 70, 1), listOf(Aporte("600", "caro.demo", "Caro", "", 20, 1, 1, 50, 0, 1)))
            t.ponCambios(listOf(CambioSeguidor(usuario = "beto.demo", nombre = "Beto", foto = "", cambio = Cambio.YA_SEGUIA.name, cuandoMs = ahora - 5 * dia, cuenta = "demo")))
        }

        // Las dos cuentas salen en vivo a la vez y la app lo descubre sola.
        orden("vivo"); orden("vivo", "donas.demo"); espera("Anotando 2 lives ahora"); espera("En vivo, 143 viendo")
        orden("chat|ana.demo|1|cuánto cuesta la docena?"); orden("chat|dina.demo|0|la docena está rica"); orden("regalo|ana.demo|5|Perfume|20"); orden("regalo|dina.demo|1|Guantes|299"); orden("sigue|caro.demo")
        orden("chat|beto.demo|0|hola"); orden("chat|beto.demo|0|ya no te sigo"); orden("invitado|dina.demo|500"); orden("taps|beto.demo|15"); orden("taps|ana.demo|9"); orden("taps|beto.demo|12")
        orden("entra|ana.demo|homepage_hot-live_cell"); orden("entra|beto.demo|homepage_follow"); orden("entra|dina.demo|homepage_hot"); orden("pregunta|caro.demo|¿Hacen envíos a La Merced?"); orden("puesto|14"); orden("puesto|9"); orden("publico|260")
        orden("regalo|caro.demo|2|Rosa|1", "donas.demo"); orden("taps|caro.demo|7", "donas.demo")
        orden("abre"); orden("marca|1200|900"); calma(); captura("03-panel-en-vivo")
        pestana("Ficha"); regla.onNodeWithText("@demo").performClick(); espera("Batalla con Los Rivales: 1,200 a 900"); captura("04-ficha-en-vivo")
        val sala = "7300000000000000001"; val otra = "7300000000000000002"
        hasta("se guardan las monedas") { t.grabacion(sala)?.monedas == 399L && t.grabacion(otra)?.monedas == 2L }
        // Se corta la señal de una: sigue contando en el mismo live y la otra ni se entera.
        orden("corta"); hasta("reconecta", 30_000) { fase("demo") == Fase.EN_VIVO }
        orden("regalo|ana.demo|1|Rosa|1"); hasta("suma tras el corte") { t.grabacion(sala)?.monedas == 400L }
        orden("cierra"); hasta("anota la batalla") { t.batallas("demo").first().any { it.sala == sala && it.resultado == 1 && it.nuestros == 1200L && it.rivalUsuario == "rival.demo" } }
        assertTrue(runBlocking { t.batallas("donas.demo").first() }.isEmpty())
        // Se apaga y se prende la app a mitad del live: no se pierde lo contado.
        ServicioRegistro.apaga(c); hasta("se apaga") { ServicioRegistro.estado.value.isEmpty() }
        ServicioRegistro.enciende(c); hasta("vuelve") { fase("demo") == Fase.EN_VIVO && fase("donas.demo") == Fase.EN_VIVO }
        orden("regalo|dina.demo|1|Rosa|1"); hasta("retoma la cuenta") { t.grabacion(sala)?.monedas == 401L }
        orden("fin"); orden("fin", "donas.demo"); hasta("cierran los lives") { t.grabacion(sala)?.cerrada == true && t.grabacion(otra)?.cerrada == true }

        val g = runBlocking { t.grabacion(sala)!! }
        assertEquals("demo", g.cuenta); assertEquals("Noche de batallas", g.titulo); assertEquals(1L, g.nuevos); assertEquals(500L, g.monedasInvitados); assertEquals(9L, g.puesto); assertEquals(260L, g.pico); assertEquals(3L, g.entradas)
        assertEquals(listOf("ana.demo" to 101L, "dina.demo" to 300L), runBlocking { t.aportes(sala) }.filter { it.monedas > 0 }.map { it.usuario to it.monedas }.sortedBy { it.first })
        assertEquals(27L, runBlocking { t.aportes(sala) }.first { it.usuario == "beto.demo" }.taps); assertEquals(7L, runBlocking { t.aportes(otra) }.single().taps)
        assertEquals("Los regalos suman lo mismo que el total", 401L, runBlocking { t.regalosDe(sala) }.sumOf { it.veces * it.monedas })
        val cambios = runBlocking { t.cambiosYa("demo") }.associate { it.usuario to it.cambio }
        assertEquals("SE_FUE", cambios["beto.demo"]); assertEquals("SIGUIO", cambios["caro.demo"]); assertEquals("YA_SEGUIA", cambios["ana.demo"])
        assertEquals(2, runBlocking { t.preguntas(sala).first() }.size); assertEquals(3L, runBlocking { t.origenesDe(sala) }.sumOf { it.veces }); assertEquals(2L, runBlocking { t.palabrasDe(sala) }.first { it.palabra == "docena" }.veces)

        pestana("Panel"); espera("Cuenta de Prueba"); captura("05-panel"); ve("Compara tus cuentas"); baja(); regla.onNodeWithText("Taps").performClick(); captura("06-comparar")
        pestana("Lives"); regla.onNodeWithText("30 días").performClick(); espera("Tiempo en vivo"); captura("07-lives"); baja(); captura("08-lives-horas"); baja(); baja(); captura("09-lives-regalos")
        for (n in 1..12) { if (hay("Ver detalle")) break; baja() }
        regla.onAllNodesWithText("Ver detalle").onFirst().performScrollTo().performClick(); espera("Un live"); espera("Noche de batallas"); captura("10-un-live"); baja(); captura("11-un-live"); baja(); baja(); captura("12-un-live")
        regla.onNodeWithContentDescription("Volver").performClick(); espera("Tiempo en vivo"); for (n in 1..12) { if (hay("Ver detalle")) break; baja() }
        regla.onAllNodesWithText("Ver detalle")[1].performScrollTo().performClick(); espera("Público minuto a minuto"); captura("12b-minuto-a-minuto")
        pestana("Batallas"); espera("Has ganado"); captura("13-batallas")
        pestana("Gente"); espera("Ranking de tu gente"); regla.onNodeWithText("Hoy").performClick(); regla.onNodeWithText("Taps").performClick(); espera("Dejó de seguirte"); captura("14-taps-hoy")
        regla.onNode(hasText("Seguidores") and hasClickAction()).performClick(); espera("Se fueron 1"); regla.onNodeWithText("No te siguen 0").assertExists(); captura("15-seguidores")
        regla.onNodeWithText("Se fueron 1").performClick(); espera("@beto.demo")
        // Cada cuenta guarda lo suyo.
        regla.onNodeWithText("@donas.demo").performClick(); espera("Te siguen 1"); pestana("Lives"); espera("Mini donas recién hechas"); 
        regla.onNodeWithContentDescription("Ajustes").performClick(); espera("Vigilar las 24 horas"); captura("16-ajustes")
        regla.onAllNodes(isToggleable()).onFirst().performClick(); espera("Registro apagado"); hasta("se detiene") { ServicioRegistro.estado.value.isEmpty() }
        regla.onAllNodes(isToggleable()).onFirst().performClick(); hasta("vuelve") { fase("demo") == Fase.ESPERANDO && fase("donas.demo") == Fase.ESPERANDO }
        // Quitar una no toca la otra.
        ve("Tus cuentas"); regla.onAllNodesWithText("Quitar")[1].performClick(); espera("¿Quitar @donas.demo?"); regla.onNodeWithText("Quitar y borrar").performClick()
        hasta("se borra solo esa") { t.cuentasYa().map { it.usuario } == listOf("demo") && t.grabacion(otra) == null && t.aportes(otra).isEmpty() && t.grabacion(sala) != null }
        hasta("deja de escucharla") { ServicioRegistro.estado.value.keys == setOf("demo") }
        ve("Tus cuentas"); regla.onNodeWithText("Quitar").performClick(); regla.onNodeWithText("Quitar y borrar").performClick(); espera("Ver mi ficha")
        hasta("no queda nada") { t.todasLasGrabaciones().first().isEmpty() && t.cambiosYa("demo").isEmpty() && ServicioRegistro.estado.value.isEmpty() }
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
        runBlocking { assertEquals(2312L, b.tablas().fichas("demo").first().single().seguidores); assertEquals("demo", b.tablas().cuentasYa().single().usuario) }
        b.close(); c.deleteDatabase("vieja.db")
    }

    /** Quien ya registró lives con la 0.2 los conserva en su cuenta. */
    @Test fun actualizaDesdeLaSegundaVersion() {
        val f = c.getDatabasePath("dos.db"); c.deleteDatabase("dos.db"); f.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d -> TABLAS_2.forEach(d::execSQL)
            d.execSQL("INSERT INTO FichaDiaria VALUES('demo','2026-12-30',1,'Demo','','','',0,0,2312,2781,1716,116,0,0)")
            d.execSQL("INSERT INTO Grabacion VALUES('77',1,1,2,1,5,6,7,8,9,1,40,2)"); d.execSQL("INSERT INTO Aporte VALUES('77','ana','Ana','',40,1,2,3,0)")
            d.execSQL("INSERT INTO BatallaGuardada VALUES(5,'77',1,'R','r',1,10,5,'Ana',3)"); d.execSQL("INSERT INTO CambioSeguidor VALUES(1,'ana','Ana','','SIGUIO',1)"); d.version = 2 }
        val b = Base.abre(c, "dos.db"); val x = b.tablas()
        runBlocking {
            assertEquals(40L, x.grabaciones("demo").first().single().monedas); assertEquals(1, x.batallas("demo").first().size); assertEquals("SIGUIO", x.cambiosYa("demo").single().cambio)
            assertEquals(3L, x.participantes("demo", 0, "").first().single().taps); assertEquals("demo", x.cuentasYa().single().usuario)
        }
        b.close(); c.deleteDatabase("dos.db")
    }

    private val TABLAS_2 = listOf(
        "CREATE TABLE `FichaDiaria` (`usuario` TEXT NOT NULL, `dia` TEXT NOT NULL, `vistaMs` INTEGER NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `biografia` TEXT NOT NULL, `enlace` TEXT NOT NULL, `verificada` INTEGER NOT NULL, `privada` INTEGER NOT NULL, `seguidores` INTEGER NOT NULL, `siguiendo` INTEGER NOT NULL, `meGusta` INTEGER, `videos` INTEGER, `creadaMs` INTEGER NOT NULL, `enVivo` INTEGER NOT NULL, PRIMARY KEY(`usuario`, `dia`))",
        "CREATE TABLE `LiveGuardado` (`id` TEXT NOT NULL, `inicioMs` INTEGER NOT NULL, `finMs` INTEGER NOT NULL, `titulo` TEXT NOT NULL, `vistas` INTEGER, `donadores` INTEGER, `meGusta` INTEGER, `ganancia` REAL, `moneda` TEXT NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE `Importacion` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fechaMs` INTEGER NOT NULL, `conSeguidores` INTEGER NOT NULL)",
        "CREATE TABLE `SeguidorGuardado` (`importacion` INTEGER NOT NULL, `usuario` TEXT NOT NULL, `desdeMs` INTEGER NOT NULL, PRIMARY KEY(`importacion`, `usuario`))",
        "CREATE INDEX `index_SeguidorGuardado_importacion` ON `SeguidorGuardado` (`importacion`)",
        "CREATE TABLE `Grabacion` (`sala` TEXT NOT NULL, `inicioMs` INTEGER NOT NULL, `conectadoMs` INTEGER NOT NULL, `vistoMs` INTEGER NOT NULL, `cerrada` INTEGER NOT NULL, `pico` INTEGER NOT NULL, `pasaron` INTEGER NOT NULL, `taps` INTEGER NOT NULL, `comentarios` INTEGER NOT NULL, `compartidas` INTEGER NOT NULL, `regalos` INTEGER NOT NULL, `monedas` INTEGER NOT NULL, `nuevos` INTEGER NOT NULL, PRIMARY KEY(`sala`))",
        "CREATE TABLE `Aporte` (`sala` TEXT NOT NULL, `usuario` TEXT NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `monedas` INTEGER NOT NULL, `regalos` INTEGER NOT NULL, `comentarios` INTEGER NOT NULL, `taps` INTEGER NOT NULL, `compartidas` INTEGER NOT NULL, PRIMARY KEY(`sala`, `usuario`))",
        "CREATE TABLE `BatallaGuardada` (`id` INTEGER NOT NULL, `sala` TEXT NOT NULL, `cuandoMs` INTEGER NOT NULL, `rival` TEXT NOT NULL, `rivalUsuario` TEXT NOT NULL, `resultado` INTEGER NOT NULL, `nuestros` INTEGER NOT NULL, `suyos` INTEGER NOT NULL, `figura` TEXT NOT NULL, `figuraPuntos` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE `CambioSeguidor` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `usuario` TEXT NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `cambio` TEXT NOT NULL, `cuandoMs` INTEGER NOT NULL)")
}
