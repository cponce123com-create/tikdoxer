package pe.pisanucas.tikdoxer

import org.junit.Assert.*
import org.junit.Test
import pe.pisanucas.tikdoxer.nucleo.*
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Con datos inventados: ninguno es de una cuenta real. */
class NucleoTest {
    private val lima = ZoneId.of("America/Lima")
    private fun pagina(detalle: String) = "<html><script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\" type=\"application/json\">{\"__DEFAULT_SCOPE__\":{\"webapp.user-detail\":$detalle}}</script></html>"

    @Test fun leeLaPaginaDelPerfil() {
        val r = LectorPerfil.deHtml(pagina("""{"statusCode":0,"userInfo":{"user":{"id":"7","uniqueId":"demo","nickname":"Demo \u00f1","avatarLarger":"https:\u002F\u002Fx/a.jpg","signature":"hola","verified":false,"createTime":1600000000},
            "stats":{"followerCount":1200,"followingCount":3,"heartCount":-5,"videoCount":9},"statsV2":{"followerCount":"1234","followingCount":"3","heartCount":"3000000000","videoCount":"9"}}}"""))
        val p = (r as Lectura.Ok).perfil
        assertEquals("demo", p.usuario); assertEquals("Demo ñ", p.nombre); assertEquals("https://x/a.jpg", p.foto)
        assertEquals(1234, p.seguidores); assertEquals(3_000_000_000L, p.meGusta); assertEquals(1_600_000_000_000L, p.creadaMs)
    }
    @Test fun distingueNoExisteDeSinDatos() {
        assertEquals(Lectura.NoExiste, LectorPerfil.deHtml(pagina("""{"statusCode":10202}""")))
        assertEquals(Lectura.SinDatos, LectorPerfil.deHtml("<html>Please wait...</html>"))
        assertEquals(Lectura.SinDatos, LectorPerfil.deHtml(pagina("""{"statusCode":0,"userInfo":{"user":{"uniqueId":"x"},"stats":{}}}""")))
        assertEquals(Lectura.SinDatos, LectorPerfil.deLive("<html>"))
    }
    @Test fun usaElRespaldoYAvisaSiEstaEnVivo() {
        val v = LectorPerfil.deLive("""{"data":{"user":{"uniqueId":"demo","nickname":"D"},"stats":{"followerCount":10,"followingCount":2},"liveRoom":{"status":2}},"statusCode":0}""")
        val p = (LectorPerfil.junta(Lectura.SinDatos, v) as Lectura.Ok).perfil
        assertTrue(p.enVivo); assertNull(p.meGusta)
    }
    @Test fun limpiaElUsuario() {
        for (t in listOf("@demo.user_1", " https://www.tiktok.com/@Demo.User_1?lang=es ", "demo.user_1")) assertEquals("demo.user_1", LectorPerfil.limpiaUsuario(t))
    }

    private val export = """{"Profile And Settings":{"Profile Info":{"ProfileMap":{"emailAddress":"secreto@x.pe"}},"Follower":{"FansList":[{"Date":"2026-12-01 10:00:00","UserName":"ana"},{"Date":"2026-12-02 10:00:00","UserName":"beto"}]},
        "Following":{"Following":[{"Date":"2026-12-02 10:00:00","UserName":"otro"}]}},"Direct Message":{"Direct Messages":{"ChatHistory":{"Chat History with ana:":[{"Content":"privado"}]}}},
        "Tiktok Live":{"Go Live History":{"GoLiveList":[{"RoomId":"111","LiveDuration":"2026-12-02 01:00:00 - 2026-12-02 03:30:00 (150 mins)","LiveTitle":"uno","TotalViews":"1,500","TotalGifters":4,"TotalEarnings":"3.50 USD","TotalLikesReceived":90},
        {"RoomId":"222","LiveStartTime":"2026-12-08 20:00:00 UTC","LiveEndTime":"2026-12-08 21:00:00 UTC","TotalViews":10,"TotalEarnings":"0"}]},"Go Live Settings":{"X":[{"Date":"2020-01-01 00:00:00"}]},"Watch Live History":{"WatchLiveMap":{"1":{"WatchTime":"2026-01-01 00:00:00"}}}}}"""

    @Test fun leeLivesYSeguidoresEnZip() {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { it.putNextEntry(ZipEntry("user_data_tiktok.json")); it.write(export.toByteArray()); it.closeEntry() }
        val c = LectorArchivo.lee(b.toByteArray().inputStream())
        assertEquals(listOf("ana", "beto"), c.seguidores!!.map { it.usuario })
        assertEquals(listOf("111", "222"), c.lives.map { it.id })
        val l = c.lives[0]
        assertEquals(150 * 60_000L, l.duraMs); assertEquals(1500L, l.vistas); assertEquals(4L, l.donadores); assertEquals(3.5, l.ganancia!!, 0.0); assertEquals("USD", l.moneda); assertEquals(90L, l.meGusta)
        assertEquals(60 * 60_000L, c.lives[1].duraMs)
        val t = c.secciones.joinToString()
        assertFalse(listOf("secreto", "privado", "ana", "111").any { it in t }); assertTrue("LiveDuration" in t)
    }
    @Test fun listaVaciaNoBorraANadie() = assertNull(LectorArchivo.lee("""{"Your Activity":{"Follower":{"FansList":[]}}}""".byteInputStream()).seguidores)
    @Test fun rechazaLoQueNoEs() {
        for (t in listOf("[]", "hola", "{\"a\":", "")) try { LectorArchivo.lee(t.byteInputStream()); fail(t) } catch (_: ArchivoInvalido) { }
        assertNull(LectorArchivo.lee("{}".byteInputStream()).seguidores)
    }
    @Test fun sabeQuienSeFueYQuienVolvio() {
        fun l(f: Long, vararg s: Pair<String, Long>) = ListaFechada(f, s.map { Seguidor(it.first, it.second) })
        val una = comparaSeguidores(listOf(l(100, "a" to 1, "b" to 2)))
        assertTrue(una.all { it.estado == Estado.SIGUE })
        val m = comparaSeguidores(listOf(l(300, "a" to 1, "b" to 250, "c" to 260, "e" to 50), l(100, "a" to 1, "b" to 2, "d" to 3, "e" to 4), l(200, "a" to 1, "d" to 3, "e" to 4))).associateBy { it.usuario }
        assertEquals(Estado.SIGUE, m["a"]!!.estado); assertEquals(Estado.VOLVIO, m["b"]!!.estado); assertEquals(Estado.NUEVO, m["c"]!!.estado)
        assertEquals(Estado.SE_FUE, m["d"]!!.estado); assertEquals(300, m["d"]!!.cuandoMs); assertEquals(Estado.VOLVIO, m["e"]!!.estado)
    }
    @Test fun resumePorSemanaEnHoraDeLima() {
        val c = LectorArchivo.lee(export.byteInputStream())
        val r = resumeLives(c.lives, 0, Periodo.SEMANA, lima)
        assertEquals(2, r.cuantos); assertEquals(210 * 60_000L, r.duraMs); assertEquals(2, r.porTramo.size)
        // El 2 de diciembre a la 1 a. m. UTC todavía es martes 1 en Lima.
        assertEquals(DayOfWeek.TUESDAY, r.mejorDia); assertEquals(3.5, r.ganancias["USD"]!!, 0.0)
        assertEquals(0, resumeLives(emptyList(), 0, Periodo.MES, lima).cuantos)
    }
}
