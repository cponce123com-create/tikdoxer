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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import pe.pisanucas.tikdoxer.nucleo.*

/** Único lugar por donde pasan los datos: la pantalla no sabe si vienen de TikTok, del archivo o de la base. */
class Repositorio(private val contexto: Context, private val tablas: Tablas, private val web: FuenteFicha) {
    private val ajustes = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _usuario = MutableStateFlow(ajustes.getString("usuario", "").orEmpty())
    val usuario: StateFlow<String> = _usuario

    fun fichas(u: String): Flow<List<FichaDiaria>> = tablas.fichas(u)
    val lives: Flow<List<Live>> = tablas.lives().map { l -> l.map { Live(it.id, it.inicioMs, it.finMs, it.titulo, it.vistas, it.donadores, it.meGusta, it.ganancia, it.moneda) } }
    val importaciones: Flow<List<Importacion>> = tablas.importaciones()
    val movimientos: Flow<List<Movimiento>> = tablas.importaciones().map { l ->
        comparaSeguidores(l.filter { it.conSeguidores }.map { i -> ListaFechada(i.fechaMs, tablas.seguidores(i.id).map { Seguidor(it.usuario, it.desdeMs) }) })
    }.flowOn(Dispatchers.Default)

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

    suspend fun borraTodo() { tablas.borraTodo(); usa("") }
}
