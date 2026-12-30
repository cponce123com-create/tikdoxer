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
    val fichas = repo.usuario.flatMapLatest { repo.fichas(it) }.vivo(emptyList())
    val lives = repo.lives.vivo(emptyList())
    val batallas = repo.batallas.vivo(emptyList())
    val registrar = repo.registrar
    val registro = ServicioRegistro.estado
    private val _diasDonadores = MutableStateFlow(30)
    val diasDonadores: StateFlow<Int> = _diasDonadores
    val donadores = _diasDonadores.flatMapLatest { repo.donadores(desde(it)) }.vivo(emptyList())
    fun donadoresDe(dias: Int) { _diasDonadores.value = dias }
    fun mejores(sala: String) = repo.mejores(sala)
    fun registra(si: Boolean) = repo.registra(si)
    val movimientos = repo.movimientos.vivo(emptyList())
    val importaciones = repo.importaciones.vivo(emptyList())

    private val _ocupado = MutableStateFlow(false)
    val ocupado: StateFlow<Boolean> = _ocupado
    private val _aviso = MutableStateFlow<Aviso?>(null)
    val aviso: StateFlow<Aviso?> = _aviso
    /** Nombres de las secciones del último archivo, sin datos personales. */
    private val _secciones = MutableStateFlow<List<String>>(emptyList())
    val secciones: StateFlow<List<String>> = _secciones

    init { if (usuario.value.isNotEmpty()) busca(usuario.value) }

    fun busca(texto: String) {
        val u = LectorPerfil.limpiaUsuario(texto)
        if (u.isEmpty()) { _aviso.value = Aviso("Escribe tu usuario de TikTok.", true); return }
        trabaja {
            when (val r = repo.actualiza(u)) {
                is Lectura.Ok -> { repo.usa(u); if (r.perfil.meGusta == null) Aviso("TikTok solo entregó una parte de la ficha. Actualiza en unos minutos.") else null }
                Lectura.NoExiste -> Aviso("No encuentro la cuenta @$u. Revisa cómo está escrita.", true)
                Lectura.SinDatos -> Aviso("TikTok abrió la página sin los datos. Prueba en unos minutos o cambia entre wifi y datos móviles.", true)
            }
        }
    }

    fun importa(uri: Uri) = trabaja {
        val c = repo.importa(uri)
        _secciones.value = c.secciones
        when {
            c.lives.isEmpty() && c.seguidores == null -> Aviso("El archivo se leyó, pero no trae lives ni seguidores. Copia la lista de secciones y envíala para ajustar la app.", true)
            c.lives.isEmpty() -> Aviso("Listo: ${c.seguidores?.size} seguidores. El archivo no trae historial de lives.")
            c.seguidores == null -> Aviso("Listo: ${c.lives.size} lives. El archivo no trae la lista de seguidores.")
            else -> Aviso("Listo: ${c.lives.size} lives y ${c.seguidores.size} seguidores.")
        }
    }

    fun borraTodo() = trabaja { repo.borraTodo(); _secciones.value = emptyList(); null }
    fun cierraAviso() { _aviso.value = null }

    private fun trabaja(tarea: suspend () -> Aviso?) {
        if (_ocupado.value) return
        _ocupado.value = true; _aviso.value = null
        viewModelScope.launch {
            _aviso.value = try { tarea() }
                catch (e: ArchivoInvalido) { Aviso(e.message.orEmpty(), true) }
                catch (_: IOException) { Aviso("No hay conexión. Lo que ves es lo último guardado.", true) }
            _ocupado.value = false
        }
    }

    private fun <T> Flow<T>.vivo(inicial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), inicial)

    class Fabrica(private val repo: Repositorio) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = Modelo(repo) as T
    }
}
