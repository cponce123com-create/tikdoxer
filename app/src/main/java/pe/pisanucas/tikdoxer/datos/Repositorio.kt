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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import pe.pisanucas.tikdoxer.directo.Cambio
import pe.pisanucas.tikdoxer.directo.ServicioRegistro
import pe.pisanucas.tikdoxer.nucleo.*

/** Único lugar por donde pasan los datos: la pantalla no sabe si vienen de TikTok, del archivo o de la base. */
class Repositorio(private val contexto: Context, internal val tablas: Tablas, private val web: FuenteFicha) {
    private val ajustes = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _usuario = MutableStateFlow(ajustes.getString("usuario", "").orEmpty())
    val usuario: StateFlow<String> = _usuario

    fun fichas(u: String): Flow<List<FichaDiaria>> = tablas.fichas(u)
    /** Si la app debe registrar sola tus lives. */
    private val _registrar = MutableStateFlow(ajustes.getBoolean("registrar", true))
    val registrar: StateFlow<Boolean> = _registrar
    fun registra(si: Boolean) {
        ajustes.edit().putBoolean("registrar", si).apply(); _registrar.value = si
        if (si) ServicioRegistro.enciende(contexto) else ServicioRegistro.apaga(contexto)
    }

    /** Se apagó desde el aviso: queda apagado hasta que lo prendas en la app. */
    fun anotaApagado() { ajustes.edit().putBoolean("registrar", false).apply(); _registrar.value = false }

    val lives: Flow<List<Live>> = combine(tablas.grabaciones(), tablas.donadoresPorLive(), tablas.lives()) { propios, cuantos, archivo ->
        val donadores = cuantos.associate { it.sala to it.donadores }
        juntaLives(propios.map { Live(it.sala, it.inicioMs, it.vistoMs, vistas = it.pasaron, donadores = donadores[it.sala] ?: 0, meGusta = it.taps, monedas = it.monedas, pico = it.pico, nuevos = it.nuevos,
            registrado = true, parcial = it.conectadoMs - it.inicioMs > 5 * 60_000, enCurso = !it.cerrada) },
            archivo.map { Live(it.id, it.inicioMs, it.finMs, it.titulo, it.vistas, it.donadores, it.meGusta, it.ganancia, it.moneda) })
    }
    val batallas: Flow<List<BatallaGuardada>> = tablas.batallas()
    fun donadores(desdeMs: Long): Flow<List<Donador>> = tablas.donadores(desdeMs)
    fun mejores(sala: String): Flow<List<Aporte>> = tablas.mejores(sala)
    val importaciones: Flow<List<Importacion>> = tablas.importaciones()
    val movimientos: Flow<List<Movimiento>> = combine(tablas.importaciones(), tablas.cambios()) { l, cambios ->
        val vistos = deCambios(cambios)
        val ya = vistos.map { it.usuario.lowercase() }.toSet()
        // Lo visto en vivo es más reciente que el archivo: si alguien está en los dos, manda lo visto.
        (vistos + comparaSeguidores(l.filter { it.conSeguidores }.map { i -> ListaFechada(i.fechaMs, tablas.seguidores(i.id).map { Seguidor(it.usuario, it.desdeMs) }) })
            .filter { it.usuario.lowercase() !in ya }).sortedByDescending { it.cuandoMs }
    }.flowOn(Dispatchers.Default)

    private fun deCambios(l: List<CambioSeguidor>): List<Movimiento> = l.groupBy { it.usuario }.map { (u, suyos) ->
        val c = suyos.last()
        Movimiento(u, when (c.cambio) { Cambio.SE_FUE.name -> Estado.SE_FUE; Cambio.VOLVIO.name -> Estado.VOLVIO; Cambio.SIGUIO.name -> Estado.NUEVO; else -> Estado.SIGUE },
            c.cuandoMs, suyos.count { it.cambio == Cambio.VOLVIO.name }, c.nombre, enVivo = true)
    }

    suspend fun actualiza(u: String): Lectura {
        val r = web.ficha(u)
        if (r is Lectura.Ok) {
            val p = r.perfil
            tablas.guarda(FichaDiaria(u, LocalDate.now().toString(), System.currentTimeMillis(), p.nombre, p.foto, p.biografia, p.enlace,
                p.verificada, p.privada, p.seguidores, p.siguiendo, p.meGusta, p.videos, p.creadaMs, p.enVivo))
        }
        return r
    }

    fun usa(u: String) { ajustes.edit().putString("usuario", u).apply(); _usuario.value = u }

    /** Devuelve lo que halló, para poder contarlo en pantalla. */
    suspend fun importa(uri: Uri): Contenido = withContext(Dispatchers.IO) {
        val c = contexto.contentResolver.openInputStream(uri)?.use { LectorArchivo.lee(it) } ?: throw ArchivoInvalido("No pude abrir el archivo.")
        if (c.lives.isEmpty() && c.seguidores == null) return@withContext c
        tablas.importa(fecha(uri), c.lives.map { LiveGuardado(it.id, it.inicioMs, it.finMs, it.titulo, it.vistas, it.donadores, it.meGusta, it.ganancia, it.moneda) },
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

    suspend fun borraTodo() { ServicioRegistro.apaga(contexto); usa(""); tablas.borraTodo() }
}
