package pe.pisanucas.tikdoxer.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.pisanucas.tikdoxer.datos.Repositorio
import pe.pisanucas.tikdoxer.directo.ServicioRegistro
import pe.pisanucas.tikdoxer.nucleo.ArchivoInvalido
import pe.pisanucas.tikdoxer.nucleo.Lectura
import pe.pisanucas.tikdoxer.nucleo.LectorPerfil

/** Inicio del período: hoy cuenta como un día. Cero días significa todo. */
fun desde(dias: Int): Long { val z = ZoneId.systemDefault(); return if (dias == 0) 0 else LocalDate.now(z).minusDays(dias - 1L).atStartOfDay(z).toInstant().toEpochMilli() }

data class Aviso(val texto: String, val malo: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
class Modelo(private val repo: Repositorio) : ViewModel() {
    val usuario = repo.usuario
    val cuentas = repo.cuentas.vivo(emptyList())
    val registrar = repo.registrar
    val siempre = repo.siempre
    val registro = ServicioRegistro.estado

    /** Un solo período para toda la app: al cambiarlo en una pantalla, las demás lo respetan. */
    private val _dias = MutableStateFlow(7)
    val dias: StateFlow<Int> = _dias
    fun periodo(d: Int) { _dias.value = d }

    val panel = _dias.flatMapLatest { repo.panel(desde(it)) }.vivo(emptyList())
    val fichas = repo.usuario.flatMapLatest { repo.fichas(it) }.vivo(emptyList())
    val lives = repo.usuario.flatMapLatest { repo.lives(it) }.vivo(emptyList())
    val batallas = repo.usuario.flatMapLatest { repo.batallas(it) }.vivo(emptyList())
    val movimientos = repo.usuario.flatMapLatest { repo.movimientos(it) }.vivo(emptyList())
    val importaciones = repo.usuario.flatMapLatest { repo.importaciones(it) }.vivo(emptyList())
    val participantes = mirando { u, d -> repo.participantes(u, d) }
    val regalos = mirando { u, d -> repo.regalos(u, d) }
    val origenes = mirando { u, d -> repo.origenes(u, d) }
    val palabras = mirando { u, d -> repo.palabras(u, d) }
    val horas = mirando { u, d -> repo.horas(u, d) }

    // De un solo live.
    fun participantesDe(sala: String) = repo.participantes(usuario.value, 0, sala)
    fun regalosDe(sala: String) = repo.regalos(usuario.value, 0, sala)
    fun origenesDe(sala: String) = repo.origenes(usuario.value, 0, sala)
    fun palabrasDe(sala: String) = repo.palabras(usuario.value, 0, sala)
    fun muestrasDe(sala: String) = repo.muestras(sala)
    fun preguntasDe(sala: String) = repo.preguntas(sala)

    private val _ocupado = MutableStateFlow(false)
    val ocupado: StateFlow<Boolean> = _ocupado
    private val _aviso = MutableStateFlow<Aviso?>(null)
    val aviso: StateFlow<Aviso?> = _aviso
    /** Nombres de las secciones del último archivo, sin datos personales. */
    private val _secciones = MutableStateFlow<List<String>>(emptyList())
    val secciones: StateFlow<List<String>> = _secciones

    init { if (usuario.value.isNotEmpty()) actualiza() }

    fun mira(u: String) { _aviso.value = null; repo.usa(u) }
    fun registra(si: Boolean) = repo.registra(si)
    fun vigilaSiempre(si: Boolean) = repo.vigilaSiempre(si)

    /** Agrega una cuenta. [alLograr] se llama si TikTok la encontró. */
    fun agrega(texto: String, alLograr: () -> Unit = {}) {
        val u = LectorPerfil.limpiaUsuario(texto)
        if (u.isEmpty()) { _aviso.value = Aviso("Escribe un usuario de TikTok.", true); return }
        trabaja { val r = repo.agrega(u); if (r is Lectura.Ok) alLograr(); dice(r, u) }
    }

    /** Vuelve a pedir la ficha de todas tus cuentas. */
    fun actualiza() = trabaja {
        var malo: Aviso? = null
        for (u in cuentasYa()) dice(repo.actualiza(u), u)?.let { malo = it }
        malo
    }
    private suspend fun cuentasYa() = repo.tablas.cuentasYa().map { it.usuario }

    private fun dice(r: Lectura, u: String): Aviso? = when (r) {
        is Lectura.Ok -> if (r.perfil.meGusta == null) Aviso("TikTok solo entregó una parte de la ficha de @$u. Actualiza en unos minutos.") else null
        Lectura.NoExiste -> Aviso("No encuentro la cuenta @$u. Revisa cómo está escrita.", true)
        Lectura.SinDatos -> Aviso("TikTok abrió la página de @$u sin los datos. Prueba en unos minutos o cambia entre wifi y datos móviles.", true)
    }

    fun quita(u: String) = trabaja { repo.quita(u); null }

    fun importa(uri: Uri) = trabaja {
        val c = repo.importa(usuario.value, uri)
        _secciones.value = c.secciones
        when {
            c.lives.isEmpty() && c.seguidores == null -> Aviso("El archivo se leyó, pero no trae lives ni seguidores. Copia la lista de secciones y envíala para ajustar la app.", true)
            c.lives.isEmpty() -> Aviso("Listo: ${c.seguidores?.size} seguidores. El archivo no trae historial de lives.")
            c.seguidores == null -> Aviso("Listo: ${c.lives.size} lives. El archivo no trae la lista de seguidores.")
            else -> Aviso("Listo: ${c.lives.size} lives y ${c.seguidores.size} seguidores.")
        }
    }
    fun cierraAviso() { _aviso.value = null }

    private fun trabaja(tarea: suspend () -> Aviso?) {
        if (_ocupado.value) return
        _ocupado.value = true; _aviso.value = null
        viewModelScope.launch {
            _aviso.value = try { tarea() }
                catch (e: ArchivoInvalido) { Aviso(e.message.orEmpty(), true) }
                catch (_: IOException) { Aviso("No hay conexión. Lo que ves es lo último guardado.", true) }
                catch (e: IllegalStateException) { Aviso(e.message.orEmpty(), true) }
            _ocupado.value = false
        }
    }

    private fun <T> mirando(f: (String, Long) -> Flow<List<T>>): StateFlow<List<T>> =
        combine(repo.usuario, _dias) { u, d -> u to d }.flatMapLatest { (u, d) -> f(u, desde(d)) }.vivo(emptyList())
    private fun <T> Flow<T>.vivo(inicial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), inicial)

    class Fabrica(private val repo: Repositorio) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = Modelo(repo) as T
    }
}
