package pe.pisanucas.tikdoxer

import org.junit.Assert.*
import org.junit.Test
import pe.pisanucas.tikdoxer.directo.*
import pe.pisanucas.tikdoxer.nucleo.*
import java.time.LocalDate
import java.time.ZoneId

class DirectoTest {
    private fun e() = ProtoEscribe()
    private val ana = e().numero(1, 12).texto(3, "Ana").texto(38, "ana").listo()
    private fun chat(sigue: Boolean?) = e().bytes(2, ana).texto(3, "hola").apply { if (sigue != null) bytes(18, if (sigue) e().numero(1, 1).numero(4, 1).listo() else ByteArray(0)) }.listo()
    private fun regalo(veces: Long, fin: Long) = e().numero(2, 5655).numero(5, veces).bytes(7, ana).numero(9, fin).bytes(15, e().numero(11, 1).numero(12, 20).texto(16, "Perfume").listo()).bytes(32, e().numero(4, 1).listo()).listo()

    @Test fun leeSiTeSigue() {
        assertEquals(true, TikTokLive.lee("WebcastChatMessage", chat(true), 1)!!.sigue)
        assertEquals(false, TikTokLive.lee("WebcastChatMessage", chat(false), 1)!!.sigue)
        assertNull(TikTokLive.lee("WebcastChatMessage", chat(null), 1)!!.sigue)
    }
    @Test fun unaRachaDeRegalosCuentaUnaSolaVez() {
        val c = Cuaderno("yo")
        assertNull(TikTokLive.lee("WebcastGiftMessage", regalo(3, 0), 1))
        val r = TikTokLive.lee("WebcastGiftMessage", regalo(5, 1), 2)!!
        assertEquals(true, r.sigue); c.anota(r)
        assertEquals(100, c.totales().monedas); assertEquals(5, c.totales().regalos)
        assertEquals(100, c.pendientes().single().monedas); assertTrue(c.pendientes().isEmpty())
    }
    @Test fun retomaUnLiveAMedias() {
        val c = Cuaderno("yo", Previo(Totales(pico = 50, monedas = 10, regalos = 1), listOf(Aportado("ana", "Ana", monedas = 10, regalos = 1))))
        c.anota(Evento(Tipo.REGALO, "ana", "Ana", cantidad = 2, monedas = 5)); c.anota(Evento(Tipo.PUBLICO, "", "", cantidad = 30, total = 400)); c.anota(Evento(Tipo.CHAT, "yo", "Yo"))
        assertEquals(20, c.totales().monedas); assertEquals(50, c.totales().pico); assertEquals(20, c.pendientes().single().monedas)
    }

    private val min = 60_000L
    private fun ve(u: String, s: Boolean?) = Evento(Tipo.CHAT, u, u, sigue = s)
    @Test fun notaQuienSeVaYQuienVuelve() {
        val v = Vigia(mapOf("beto" to (Cambio.YA_SEGUIA to 0L)))
        assertNull(v.mira(ve("beto", false), 20 * min)); assertNull("Sin prueba de que el dato llega, no se cree", v.mira(ve("beto", false), 21 * min))
        assertEquals(Cambio.YA_SEGUIA, v.mira(ve("ana", true), 22 * min)!!.cambio)
        assertNull(v.mira(ve("beto", false), 23 * min))
        assertEquals(Cambio.SE_FUE, v.mira(ve("beto", false), 24 * min)!!.cambio)
        assertNull(v.mira(ve("beto", false), 40 * min))
        assertEquals(Cambio.VOLVIO, v.mira(Evento(Tipo.SIGUE, "beto", "beto"), 41 * min)!!.cambio)
        assertNull("Acaba de volver", v.mira(ve("beto", false), 42 * min)); assertNull(v.mira(ve("beto", false), 43 * min))
        assertEquals(Cambio.SIGUIO, v.mira(Evento(Tipo.SIGUE, "caro", "caro"), 50 * min)!!.cambio)
        assertEquals(Cambio.NO_SIGUE, v.mira(ve("dani", false), 51 * min)!!.cambio); assertNull(v.mira(ve("dani", null), 52 * min)); assertNull(v.mira(ve("dani", false), 70 * min)); assertNull(v.mira(ve("dani", false), 71 * min))
        assertEquals("Si nunca te siguió, no volvió: es nuevo", Cambio.SIGUIO, v.mira(ve("dani", true), 90 * min)!!.cambio)
    }

    private fun lado(id: Long, n: Long) = DatoBatalla.Lado(id, n, listOf(DatoBatalla.Apoyo(9, "Ana", n)))
    private val dos = listOf(DatoBatalla.Anfitrion(1, "yo", "Yo"), DatoBatalla.Anfitrion(2, "rival", "Rival"))
    @Test fun anotaComoAcabaLaBatalla() {
        val a = Arbitro("yo") { 1 }
        assertNull(a.llega(DatoBatalla(DatoBatalla.Clase.BATALLA, 5, estado = 1, accion = 4, finMs = 300_000, anfitriones = dos), 1000))
        assertNull(a.llega(DatoBatalla(DatoBatalla.Clase.MARCADOR, 5, lados = listOf(lado(1, 80), lado(2, 100))), 2000))
        assertEquals(80, a.nuestros)
        val f = a.llega(DatoBatalla(DatoBatalla.Clase.BATALLA, 5, estado = 2, accion = 5, resultados = mapOf(1L to 1, 2L to 0)), 3000)!!
        assertEquals(-1, f.resultado); assertEquals("Rival", f.rival); assertEquals(100, f.suyos); assertEquals("Ana", f.figura)
        assertNull(a.llega(DatoBatalla(DatoBatalla.Clase.MARCADOR, 5, lados = listOf(lado(1, 80))), 4000))
        // Sin aviso final: la cierra el reloj con el marcador.
        a.llega(DatoBatalla(DatoBatalla.Clase.BATALLA, 6, estado = 1, accion = 4, finMs = 10_000, anfitriones = dos), 5000); a.llega(DatoBatalla(DatoBatalla.Clase.MARCADOR, 6, lados = listOf(lado(1, 9), lado(2, 3))), 6000)
        assertNull(a.revisa(11_000)); assertEquals(1, a.revisa(60_000)!!.resultado)
        // Cortada: no cuenta.
        a.llega(DatoBatalla(DatoBatalla.Clase.BATALLA, 7, estado = 1, accion = 4, anfitriones = dos), 70_000)
        assertNull(a.llega(DatoBatalla(DatoBatalla.Clase.BATALLA, 7, accion = 6), 71_000)); assertFalse(a.activa)
    }
    @Test fun juntaRegistradosYArchivo() {
        val r = juntaLives(listOf(Live("1", 10, 20, monedas = 7, donadores = 2, registrado = true)), listOf(Live("1", 10, 25, "Título", ganancia = 1.5, moneda = "USD"), Live("0", 5, 6)))
        assertEquals(listOf("0", "1"), r.map { it.id }); assertEquals(7L, r[1].monedas); assertEquals("Título", r[1].titulo); assertEquals(1.5, r[1].ganancia!!, 0.0)
    }
    @Test fun comparaConLaSemanaPasada() {
        val z = ZoneId.of("America/Lima"); fun t(d: String) = LocalDate.parse(d).atTime(20, 0).atZone(z).toInstant().toEpochMilli()
        val l = listOf("2026-12-20", "2026-12-21", "2026-12-27", "2026-12-28", "2026-12-30").mapIndexed { i, d -> Live("$i", t(d), t(d) + min, monedas = 10) }
        val (esta, pasada) = semanas(l, LocalDate.parse("2026-12-30"), z)
        assertEquals(2, esta.lives); assertEquals(2, pasada.lives); assertEquals(20, esta.monedas)
        assertEquals(2.5, dolares(1000).start, 1e-9); assertEquals(5.0, dolares(1000).endInclusive, 1e-9)
    }

    @Test fun loDeLosInvitadosNoEsTuyo() {
        val c = Cuaderno("yo", numero = { 1 })
        fun reg(para: Long) = Evento(Tipo.REGALO, "ana", "Ana", "Rosa", cantidad = 3, regalo = 5, monedas = 10, para = para)
        c.anota(reg(0)); c.anota(reg(1)); c.anota(reg(2))
        assertEquals(60, c.totales().monedas); assertEquals(30, c.totales().monedasInvitados); assertEquals(6, c.regalos().single().veces); assertEquals(60, c.pendientes().single().monedas)
    }
    @Test fun leeEntradasPreguntasYPuesto() {
        val en = TikTokLive.lee("WebcastMemberMessage", e().bytes(2, ana).texto(19, "homepage_hot-live_cell").listo(), 1)!!
        val pr = TikTokLive.lee("WebcastQuestionNewMessage", e().bytes(2, e().texto(2, "¿Hacen envíos?").bytes(5, ana).listo()).listo(), 2)!!
        val pu = TikTokLive.lee("WebcastRankUpdateMessage", e().bytes(2, e().numero(1, 1).numero(2, 14).listo()).bytes(2, e().numero(2, 9).listo()).listo(), 3)!!
        val c = Cuaderno("yo"); listOf(en, pr, pu, Evento(Tipo.PUESTO, "", "", total = 20)).forEach { c.anota(it) }
        repeat(2) { c.anota(Evento(Tipo.CHAT, "beto", "Beto", "hola @ana cuál es el precio de las donas?")) }
        assertEquals(1, c.totales().entradas); assertEquals(9, c.totales().puesto); assertEquals("Para ti", nombreOrigen(c.origenes().keys.single()))
        assertEquals(3, c.consultas().size); assertTrue(c.consultas().isEmpty()); assertEquals(setOf("precio", "donas"), c.palabras(9).map { it.first }.toSet())
    }
    @Test fun hallaLaMejorHora() {
        val z = ZoneId.of("America/Lima"); fun t(h: Int, m: Int) = LocalDate.parse("2026-12-30").atTime(h, m).atZone(z).toInstant().toEpochMilli()
        val l = (0..59).map { Muestreo("a", t(20, it), 100, it.toLong()) } + (0..59).map { Muestreo("a", t(21, it), 200, 59L + it) } + Muestreo("b", t(9, 0), 9000, 5)
        val h = porHora(l, z)
        assertEquals(21, mejorHora(h)!!.hora); assertEquals(59, h[20].monedas); assertEquals(59, h[21].monedas); assertEquals(5, h[9].monedas); assertNull(mejorHora(emptyList()))
    }
    @Test fun leeElTituloDelLive() {
        assertEquals("Mini donas", TikTokLive.tituloLive("""{"data":{"user":{"title":"no"},"liveRoom":{"title":" Mini donas "}}}""")); assertEquals("", TikTokLive.tituloLive("<html>"))
    }
}
