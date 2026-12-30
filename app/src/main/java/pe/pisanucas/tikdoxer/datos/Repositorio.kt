package pe.pisanucas.tikdoxer.datos

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pe.pisanucas.tikdoxer.directo.Cambio
import pe.pisanucas.tikdoxer.directo.ServicioRegistro
import pe.pisanucas.tikdoxer.nucleo.*

/** Una cuenta en el panel. */
data class ResumenCuenta(
    val usuario: String, val nombre: String, val foto: String, val seguidores: Long?,
    /** Seguidores ganados o perdidos en el período; null si aún no hay con qué comparar. */
    val cambio: Long?, val lives: Int, val duraMs: Long, val monedas: Long, val taps: Long, val pasaron: Long, val nuevos: Long
)

/** Único lugar por donde pasan los datos: la pantalla no sabe si vienen de TikTok, del archivo o de la base. */
class Repositorio(private val contexto: Context, internal val tablas: Tablas, private val web: FuenteFicha) {
    private val ajustes = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** La cuenta que se está mirando. Vacía si no hay ninguna. */
    private val _usuario = MutableStateFlow(ajustes.getString("usuario", "").orEmpty())
    val usuario: StateFlow<String> = _usuario
    fun usa(u: String) { ajustes.edit().putString("usuario", u).apply(); _usuario.value = u }
    val cuentas: Flow<List<String>> = tablas.cuentas().map { l -> l.map { it.usuario } }

    /** Si la app debe registrar sola tus lives. */
    private val _registrar = MutableStateFlow(ajustes.getBoolean("registrar", true))
    val registrar: StateFlow<Boolean> = _registrar
    fun registra(si: Boolean) {
        ajustes.edit().putBoolean("registrar", si).apply(); _registrar.value = si
        if (si) ServicioRegistro.enciende(contexto) else ServicioRegistro.apaga(contexto)
    }
    /** Se apagó desde el aviso: queda apagado hasta que lo prendas en la app. */
    fun anotaApagado() { ajustes.edit().putBoolean("registrar", false).apply(); _registrar.value = false }

    /** Vigilar también con la pantalla apagada. Gasta más batería. */
    private val _siempre = MutableStateFlow(ajustes.getBoolean("siempre", true))
    val siempre: StateFlow<Boolean> = _siempre
    fun vigilaSiempre(si: Boolean) { ajustes.edit().putBoolean("siempre", si).apply(); _siempre.value = si }

    // ---------- Lo que se mira de una cuenta ----------

    fun fichas(u: String): Flow<List<FichaDiaria>> = tablas.fichas(u)
    fun lives(u: String): Flow<List<Live>> = combine(tablas.grabaciones(u), tablas.donadoresPorLive(), tablas.lives(u)) { propios, cuantos, archivo ->
        val donadores = cuantos.associate { it.sala to it.donadores }
        juntaLives(propios.map { Live(it.sala, it.inicioMs, it.vistoMs, it.titulo, vistas = it.pasaron, donadores = donadores[it.sala] ?: 0, meGusta = it.taps, monedas = it.monedas, pico = it.pico, nuevos = it.nuevos,
            comentarios = it.comentarios, compartidas = it.compartidas, monedasInvitados = it.monedasInvitados, puesto = it.puesto,
            registrado = true, parcial = it.conectadoMs - it.inicioMs > 5 * 60_000, enCurso = !it.cerrada) },
            archivo.map { Live(it.id, it.inicioMs, it.finMs, it.titulo, it.vistas, it.donadores, it.meGusta, it.ganancia, it.moneda) })
    }
    fun batallas(u: String): Flow<List<BatallaGuardada>> = tablas.batallas(u)
    fun participantes(u: String, desdeMs: Long, sala: String = ""): Flow<List<Participante>> = tablas.participantes(u, desdeMs, sala)
    fun regalos(u: String, desdeMs: Long, sala: String = ""): Flow<List<Sumado>> = tablas.regalos(u, desdeMs, sala)
    fun palabras(u: String, desdeMs: Long, sala: String = ""): Flow<List<Veces>> = tablas.palabras(u, desdeMs, sala)
    fun origenes(u: String, desdeMs: Long, sala: String = ""): Flow<List<Veces>> = tablas.origenes(u, desdeMs, sala).map { l ->
        l.groupBy { nombreOrigen(it.nombre) }.map { (n, v) -> Veces(n, v.sumOf { it.veces }) }.sortedByDescending { it.veces }
    }
    fun muestras(sala: String): Flow<List<Muestra>> = tablas.muestras(sala)
    fun preguntas(sala: String): Flow<List<Pregunta>> = tablas.preguntas(sala)
    fun horas(u: String, desdeMs: Long): Flow<List<Hora>> = tablas.muestrasDe(u, desdeMs).map { l ->
        porHora(l.map { Muestreo(it.sala, it.inicioMs + it.minuto * 60_000L, it.viendo, it.monedas) }, java.time.ZoneId.systemDefault())
    }.flowOn(Dispatchers.Default)
    fun importaciones(u: String): Flow<List<Importacion>> = tablas.importaciones(u)

    fun movimientos(u: String): Flow<List<Movimiento>> = combine(tablas.importaciones(u), tablas.cambios(u)) { l, cambios ->
        val vistos = deCambios(cambios)
        val ya = vistos.map { it.usuario.lowercase() }.toSet()
        // Lo visto en vivo es más reciente que el archivo: si alguien está en los dos, manda lo visto.
        (vistos + comparaSeguidores(l.filter { it.conSeguidores }.map { i -> ListaFechada(i.fechaMs, tablas.seguidores(i.id).map { Seguidor(it.usuario, it.desdeMs) }) })
            .filter { it.usuario.lowercase() !in ya }).sortedByDescending { it.cuandoMs }
    }.flowOn(Dispatchers.Default)

    private fun deCambios(l: List<CambioSeguidor>): List<Movimiento> = l.groupBy { it.usuario }.map { (u, suyos) ->
        val c = suyos.last()
        Movimiento(u, when (c.cambio) { Cambio.SE_FUE.name -> Estado.SE_FUE; Cambio.VOLVIO.name -> Estado.VOLVIO; Cambio.SIGUIO.name -> Estado.NUEVO; Cambio.NO_SIGUE.name -> Estado.NO_SIGUE; else -> Estado.SIGUE },
            c.cuandoMs, suyos.count { it.cambio == Cambio.VOLVIO.name }, c.nombre, enVivo = true)
    }

    /** Todas tus cuentas juntas, para compararlas. */
    fun panel(desdeMs: Long): Flow<List<ResumenCuenta>> = combine(tablas.cuentas(), tablas.todasLasFichas(), tablas.todasLasGrabaciones()) { cuentas, fichas, lives ->
        val deCuenta = fichas.groupBy { it.usuario }; val livesDe = lives.filter { it.inicioMs >= desdeMs }.groupBy { it.cuenta }
        cuentas.map { c ->
            val f = deCuenta[c.usuario].orEmpty(); val ultima = f.lastOrNull(); val l = livesDe[c.usuario].orEmpty()
            // Se compara con la última ficha de antes del período; si la cuenta es más nueva, con la primera que haya.
            val antes = (f.lastOrNull { it.vistaMs < desdeMs } ?: f.firstOrNull())?.takeIf { it !== ultima }
            ResumenCuenta(c.usuario, ultima?.nombre ?: c.usuario, ultima?.foto.orEmpty(), ultima?.seguidores, antes?.let { ultima!!.seguidores - it.seguidores },
                l.size, l.sumOf { (it.vistoMs - it.inicioMs).coerceAtLeast(0) }, l.sumOf { it.monedas }, l.sumOf { it.taps }, l.sumOf { it.pasaron }, l.sumOf { it.nuevos })
        }
    }

    // ---------- Cambiar cosas ----------

    /** Pide la ficha a TikTok y la guarda. */
    suspend fun actualiza(u: String): Lectura {
        val r = web.ficha(u)
        if (r is Lectura.Ok) {
            val p = r.perfil
            tablas.guarda(FichaDiaria(u, LocalDate.now().toString(), System.currentTimeMillis(), p.nombre, p.foto, p.biografia, p.enlace,
                p.verificada, p.privada, p.seguidores, p.siguiendo, p.meGusta, p.videos, p.creadaMs, p.enVivo))
        }
        return r
    }

    suspend fun agrega(u: String): Lectura {
        val ya = tablas.cuentasYa()
        if (ya.none { it.usuario == u } && ya.size >= TOPE) throw IllegalStateException("Ya tienes $TOPE cuentas. Quita una para agregar otra.")
        val r = actualiza(u)
        if (r is Lectura.Ok) { tablas.ponCuenta(Cuenta(u, System.currentTimeMillis())); usa(u) }
        return r
    }

    /** Borra la cuenta de este celular con todo lo suyo. No toca nada en TikTok. */
    suspend fun quita(u: String) {
        val quedan = tablas.cuentasYa().map { it.usuario } - u
        ServicioRegistro.suelta(u)
        tablas.quita(u)
        if (quedan.isEmpty()) ServicioRegistro.apaga(contexto)
        if (_usuario.value == u) usa(quedan.firstOrNull().orEmpty())
    }

    /** Devuelve lo que halló, para poder contarlo en pantalla. */
    suspend fun importa(cuenta: String, uri: Uri): Contenido = withContext(Dispatchers.IO) {
        val c = contexto.contentResolver.openInputStream(uri)?.use { LectorArchivo.lee(it) } ?: throw ArchivoInvalido("No pude abrir el archivo.")
        if (c.lives.isEmpty() && c.seguidores == null) return@withContext c
        tablas.importa(cuenta, fecha(uri), c.lives.map { LiveGuardado(it.id, it.inicioMs, it.finMs, it.titulo, it.vistas, it.donadores, it.meGusta, it.ganancia, it.moneda, cuenta) },
            c.seguidores?.map { it.usuario to it.desdeMs })
        c
    }

    /** La fecha del archivo si el celular la da; si no, la de hoy. */
    private fun fecha(uri: Uri): Long {
        val ahora = Instant.now().toEpochMilli()
        val f = try {
            contexto.contentResolver.query(uri, arrayOf("last_modified", OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) { 0L }
        return if (f in 1..ahora) f else ahora
    }

    companion object { const val TOPE = 5 }
}
