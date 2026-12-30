package pe.pisanucas.tikdoxer.directo

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pe.pisanucas.tikdoxer.datos.Aporte
import pe.pisanucas.tikdoxer.datos.BatallaGuardada
import pe.pisanucas.tikdoxer.datos.CambioSeguidor
import pe.pisanucas.tikdoxer.datos.Grabacion
import pe.pisanucas.tikdoxer.datos.Muestra
import pe.pisanucas.tikdoxer.datos.OrigenContado
import pe.pisanucas.tikdoxer.datos.PalabraContada
import pe.pisanucas.tikdoxer.datos.Pregunta
import pe.pisanucas.tikdoxer.datos.RegaloContado
import pe.pisanucas.tikdoxer.datos.Repositorio

/** Lo que la pantalla necesita saber de una cuenta en este momento. */
data class EstadoRegistro(
    val fase: Fase = Fase.APAGADO, val texto: String = "", val sala: String = "", val inicioMs: Long = 0, val viendo: Long = 0,
    val rival: String = "", val nuestros: Long = 0, val suyos: Long = 0
) { val enVivo get() = sala.isNotEmpty() }

/** Espera los lives de una cuenta y los anota. Hay una por cada cuenta. */
class Escucha(private val cuenta: String, private val repo: Repositorio, private val alcance: CoroutineScope, private val alCambiar: (EstadoRegistro) -> Unit) {
    private val turno = Mutex()
    private var vigia = Vigia(emptyMap())
    @Volatile private var abierto: Abierto? = null
    @Volatile private var cancelada = false
    @Volatile var estado = EstadoRegistro(Fase.CONECTANDO); private set
    private val conexion: TikTokLive = TikTokLive(cuenta, "", ::cambia, { sala, inicio -> runBlocking { abre(sala, inicio) } }, ::llega)

    private class Abierto(val sala: String, val inicioMs: Long, val conectadoMs: Long, val cuaderno: Cuaderno, val arbitro: Arbitro) {
        @Volatile var vistoMs = System.currentTimeMillis()
        @Volatile var cambio = true
        var vuelta = 0
    }

    fun empieza() = conexion.empieza()

    /** Deja de escuchar. El live queda abierto a propósito: si vuelve durante el mismo live, continúa donde quedó. */
    fun termina(guardar: Boolean) {
        conexion.termina()
        if (guardar && abierto != null) runBlocking { guarda() }
        cancelada = true; abierto = null
    }

    @Synchronized private fun pon(cambia: (EstadoRegistro) -> EstadoRegistro) { if (!cancelada) { estado = cambia(estado); alCambiar(estado) } }

    private fun cambia(f: Fase, texto: String) {
        pon { it.copy(fase = f, texto = texto) }
        if (f == Fase.REINTENTANDO) abierto?.let { a -> synchronized(a.arbitro) { a.arbitro.corte() } }
        if (f == Fase.ESPERANDO) runBlocking { cierra() }
    }

    /** Se llama cada vez que se comprueba que la cuenta sigue en vivo. */
    private suspend fun abre(sala: String, inicio: Long) {
        if (cancelada) return
        val ahora = System.currentTimeMillis()
        abierto?.let { if (it.sala == sala) { it.vistoMs = ahora; it.cambio = true; return } }
        cierra()
        val t = repo.tablas
        t.cierraAbiertas(cuenta, sala)
        vigia = Vigia(t.cambiosYa(cuenta).associate { it.usuario to (Cambio.valueOf(it.cambio) to it.cuandoMs) })
        val g = t.grabacion(sala)
        val previo = if (g == null) Previo() else Previo(
            Totales(g.pico, g.pasaron, g.taps, g.comentarios, g.compartidas, g.regalos, g.monedas, g.nuevos, g.entradas, g.monedasInvitados, g.puesto),
            t.aportes(sala).map { Aportado(it.usuario, it.nombre, it.foto, it.monedas, it.regalos, it.comentarios, it.taps, it.compartidas, it.entradas) },
            t.regalosDe(sala).map { RegaloSumado(it.regalo, it.nombre, it.dibujo, it.monedas, it.veces) },
            t.origenesDe(sala).associate { it.origen to it.veces }, t.palabrasDe(sala).associate { it.palabra to it.veces })
        val desde = g?.inicioMs ?: if (inicio in 1..ahora) inicio else ahora
        abierto = Abierto(sala, desde, g?.conectadoMs ?: ahora, Cuaderno(cuenta, previo) { conexion.numero }, Arbitro(cuenta) { conexion.numero })
        pon { it.copy(sala = sala, inicioMs = desde) }
        guarda()
        ficha()
    }

    private fun llega(e: Evento) {
        val a = abierto ?: return
        val ahora = System.currentTimeMillis()
        a.vistoMs = ahora
        val fin = e.batalla?.let { b -> synchronized(a.arbitro) { a.arbitro.llega(b, ahora) } }
        a.cuaderno.anota(e)
        a.cambio = true
        // Quien transmite no se sigue a sí mismo.
        val novedad = if (e.usuario.equals(cuenta, true)) null else vigia.mira(e, ahora)
        if (fin != null || novedad != null) runBlocking {
            fin?.let { batalla(a, it) }
            novedad?.let { repo.tablas.ponCambios(listOf(CambioSeguidor(usuario = it.usuario, nombre = it.nombre, foto = it.foto, cambio = it.cambio.name, cuandoMs = it.cuandoMs, cuenta = cuenta))) }
        }
        if (e.tipo == Tipo.PUBLICO || e.tipo == Tipo.BATALLA) synchronized(a.arbitro) {
            val b = a.arbitro
            pon { it.copy(viendo = a.cuaderno.viendo, rival = if (b.activa) b.contra else "", nuestros = b.nuestros, suyos = b.suyos) }
        }
    }

    private suspend fun batalla(a: Abierto, f: FinBatalla) =
        repo.tablas.ponBatalla(BatallaGuardada(f.id, a.sala, f.cuandoMs, f.rival, f.rivalUsuario, f.resultado, f.nuestros, f.suyos, f.figura, f.figuraPuntos))

    /** Se llama cada pocos segundos: si el celular apaga la app, se pierde muy poco. */
    suspend fun late() {
        val a = abierto ?: return
        synchronized(a.arbitro) { a.arbitro.revisa(System.currentTimeMillis()) }?.let { batalla(a, it); pon { e -> e.copy(rival = "") } }
        if (a.cambio) guarda()
    }

    private suspend fun guarda(cerrada: Boolean = false) = turno.withLock {
        val a = abierto ?: return@withLock
        if (cancelada) return@withLock
        a.cambio = false
        val c = a.cuaderno; val t = c.totales(); val s = a.sala; val ahora = System.currentTimeMillis()
        // Regalos, orígenes y palabras cambian poco: van cada medio minuto y al cerrar.
        val todo = cerrada || a.vuelta++ % 6 == 0
        val minuto = ((a.vistoMs - a.inicioMs) / 60_000).toInt()
        repo.tablas.anota(
            Grabacion(s, a.inicioMs, a.conectadoMs, maxOf(a.vistoMs, a.inicioMs), cerrada, t.pico, t.pasaron, t.taps, t.comentarios, t.compartidas, t.regalos, t.monedas, t.nuevos, cuenta, conexion.titulo, t.entradas, t.monedasInvitados, t.puesto),
            c.pendientes().map { Aporte(s, it.usuario, it.nombre, it.foto, it.monedas, it.regalos, it.comentarios, it.taps, it.compartidas, it.entradas) },
            if (minuto >= 0 && t.pico > 0) Muestra(s, minuto, c.viendo, t.monedas, t.taps, t.comentarios) else null,
            if (todo) c.regalos().map { RegaloContado(s, it.id, it.nombre, it.dibujo, it.monedas, it.veces) } else emptyList(),
            if (todo) c.origenes().map { OrigenContado(s, it.key, it.value) } else emptyList(),
            if (todo) c.palabras(40).map { PalabraContada(s, it.first, it.second) } else emptyList(),
            c.consultas().map { Pregunta(sala = s, usuario = it.usuario, nombre = it.nombre, texto = it.texto, cuandoMs = ahora) })
    }

    private suspend fun cierra() {
        if (abierto == null) { repo.tablas.cierraAbiertas(cuenta, ""); return }
        guarda(cerrada = true)
        abierto = null
        pon { EstadoRegistro(it.fase, it.texto) }
        ficha()
    }

    /** Al empezar y al terminar se mira cuántos seguidores tienes, para que el gráfico quede al día. */
    private fun ficha() { alcance.launch { if (!cancelada) try { repo.actualiza(cuenta) } catch (_: IOException) { } } }
}
