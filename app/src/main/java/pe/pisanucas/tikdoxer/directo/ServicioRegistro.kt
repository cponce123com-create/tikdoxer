package pe.pisanucas.tikdoxer.directo

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pe.pisanucas.tikdoxer.MainActivity
import pe.pisanucas.tikdoxer.R
import pe.pisanucas.tikdoxer.TikDoxerApp
import pe.pisanucas.tikdoxer.datos.Aporte
import pe.pisanucas.tikdoxer.datos.BatallaGuardada
import pe.pisanucas.tikdoxer.datos.CambioSeguidor
import pe.pisanucas.tikdoxer.datos.Grabacion
import pe.pisanucas.tikdoxer.datos.Repositorio

/** Lo que la pantalla necesita saber del registro en este momento. */
data class EstadoRegistro(
    val fase: Fase = Fase.APAGADO, val texto: String = "", val sala: String = "", val inicioMs: Long = 0, val viendo: Long = 0,
    val rival: String = "", val nuestros: Long = 0, val suyos: Long = 0
) { val enVivo get() = sala.isNotEmpty() }

/** Espera tus lives y los anota solo. Usa únicamente tu usuario: no pide contraseña ni toca tu cuenta. */
class ServicioRegistro : Service() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val turno = Mutex()
    private lateinit var repo: Repositorio
    private var conexion: TikTokLive? = null
    private var vigia = Vigia(emptyMap())
    @Volatile private var abierto: Abierto? = null

    private class Abierto(val sala: String, val inicioMs: Long, val conectadoMs: Long, val cuaderno: Cuaderno, val arbitro: Arbitro) {
        @Volatile var vistoMs = System.currentTimeMillis()
        @Volatile var cambio = true
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        repo = (application as TikDoxerApp).repositorio
        // Android exige mostrar el aviso enseguida, aunque después no haya nada que hacer.
        ServiceCompat.startForeground(this, AVISO, aviso("Preparando el registro"), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        val usuario = repo.usuario.value
        if (usuario.isEmpty() || !repo.registrar.value || i?.action == APAGA) {
            if (i?.action == APAGA && usuario.isNotEmpty()) repo.anotaApagado()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
        }
        if (conexion == null) { conexion = escucha(usuario).also { it.empieza() }; alcance.launch { late() } }
        return START_STICKY
    }

    private fun escucha(usuario: String): TikTokLive {
        lateinit var c: TikTokLive
        c = TikTokLive(usuario, "", ::cambia, { sala, inicio, _ -> runBlocking { abre(usuario, sala, inicio) { c.numero } } }, ::llega)
        return c
    }

    private fun cambia(f: Fase, texto: String) {
        _estado.update { it.copy(fase = f, texto = texto) }
        if (f == Fase.REINTENTANDO) abierto?.let { a -> synchronized(a.arbitro) { a.arbitro.corte() } }
        if (f == Fase.ESPERANDO) runBlocking { cierra() }
        notifica()
    }

    /** Se llama cada vez que se comprueba que sigues en vivo. */
    private suspend fun abre(usuario: String, sala: String, inicio: Long, numero: () -> Long) {
        val ahora = System.currentTimeMillis()
        abierto?.let { if (it.sala == sala) { it.vistoMs = ahora; it.cambio = true; return } }
        cierra()
        val t = repo.tablas
        t.cierraAbiertas(sala)
        vigia = Vigia(t.cambiosYa().associate { it.usuario to (Cambio.valueOf(it.cambio) to it.cuandoMs) })
        val previa = t.grabacion(sala)
        val cuaderno = if (previa == null) Cuaderno(usuario) else Cuaderno(usuario,
            Totales(previa.pico, previa.pasaron, previa.taps, previa.comentarios, previa.compartidas, previa.regalos, previa.monedas, previa.nuevos),
            t.aportes(sala).map { Aportado(it.usuario, it.nombre, it.foto, it.monedas, it.regalos, it.comentarios, it.taps, it.compartidas) })
        val desde = previa?.inicioMs ?: if (inicio in 1..ahora) inicio else ahora
        abierto = Abierto(sala, desde, previa?.conectadoMs ?: ahora, cuaderno, Arbitro(usuario, numero))
        _estado.update { it.copy(sala = sala, inicioMs = desde) }
        guarda()
        ficha(usuario)
    }

    private fun llega(e: Evento) {
        val a = abierto ?: return
        val ahora = System.currentTimeMillis()
        a.vistoMs = ahora
        val fin = e.batalla?.let { b -> synchronized(a.arbitro) { a.arbitro.llega(b, ahora) } }
        a.cuaderno.anota(e)
        a.cambio = true
        val novedad = vigia.mira(e, ahora)
        if (fin != null || novedad != null) runBlocking {
            fin?.let { batalla(a, it) }
            novedad?.let { repo.tablas.ponCambios(listOf(CambioSeguidor(usuario = it.usuario, nombre = it.nombre, foto = it.foto, cambio = it.cambio.name, cuandoMs = it.cuandoMs))) }
        }
        synchronized(a.arbitro) {
            val b = a.arbitro
            _estado.update { it.copy(viendo = a.cuaderno.viendo, rival = if (b.activa) b.contra else "", nuestros = b.nuestros, suyos = b.suyos) }
        }
    }

    private suspend fun batalla(a: Abierto, f: FinBatalla) =
        repo.tablas.ponBatalla(BatallaGuardada(f.id, a.sala, f.cuandoMs, f.rival, f.rivalUsuario, f.resultado, f.nuestros, f.suyos, f.figura, f.figuraPuntos))

    /** Guarda cada pocos segundos: si el celular apaga la app, se pierde muy poco. */
    private suspend fun late() {
        var vuelta = 0
        while (alcance.isActive) {
            delay(5_000)
            val a = abierto ?: continue
            synchronized(a.arbitro) { a.arbitro.revisa(System.currentTimeMillis()) }?.let { batalla(a, it) }
            if (a.cambio) guarda()
            if (++vuelta % 6 == 0) notifica()
        }
    }

    private suspend fun guarda(cerrada: Boolean = false) = turno.withLock {
        val a = abierto ?: return@withLock
        a.cambio = false
        val t = a.cuaderno.totales()
        repo.tablas.anota(Grabacion(a.sala, a.inicioMs, a.conectadoMs, maxOf(a.vistoMs, a.inicioMs), cerrada, t.pico, t.pasaron, t.taps, t.comentarios, t.compartidas, t.regalos, t.monedas, t.nuevos),
            a.cuaderno.pendientes().map { Aporte(a.sala, it.usuario, it.nombre, it.foto, it.monedas, it.regalos, it.comentarios, it.taps, it.compartidas) })
    }

    private suspend fun cierra() {
        if (abierto == null) { repo.tablas.cierraAbiertas(""); return }
        guarda(cerrada = true)
        abierto = null
        _estado.update { EstadoRegistro(it.fase, it.texto) }
        ficha(repo.usuario.value)
    }

    /** Al empezar y al terminar se mira cuántos seguidores tienes, para que el gráfico quede al día. */
    private fun ficha(usuario: String) { if (usuario.isNotEmpty()) alcance.launch { try { repo.actualiza(usuario) } catch (_: IOException) { } } }

    override fun onDestroy() {
        conexion?.termina(); conexion = null
        // El live sigue abierto a propósito: si la app vuelve durante el mismo live, continúa donde quedó.
        if (abierto != null && repo.usuario.value.isNotEmpty()) runBlocking { guarda() }
        abierto = null
        alcance.cancel()
        _estado.value = EstadoRegistro()
        super.onDestroy()
    }

    // ---------- Aviso ----------

    private fun notifica() {
        if (conexion == null) return
        val e = _estado.value
        val m = (System.currentTimeMillis() - e.inicioMs) / 60_000
        val t = if (e.enVivo) (if (e.fase == Fase.EN_VIVO) "Registrando tu live" else "En vivo, reconectando") + " · " + (if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min") else e.texto
        getSystemService(NotificationManager::class.java).notify(AVISO, aviso(t))
    }

    private fun aviso(texto: String) = NotificationCompat.Builder(this, CANAL).setSmallIcon(R.drawable.ic_aviso).setContentTitle("TikDoxer").setContentText(texto)
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "Apagar", PendingIntent.getService(this, 1, Intent(this, ServicioRegistro::class.java).setAction(APAGA), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        private const val AVISO = 1
        private const val CANAL = "registro"
        private const val APAGA = "apaga"
        private val _estado = MutableStateFlow(EstadoRegistro())
        val estado: StateFlow<EstadoRegistro> = _estado

        fun canal(c: Context) = c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "Registro de tus lives", NotificationManager.IMPORTANCE_LOW))

        fun enciende(c: Context) {
            val r = (c.applicationContext as TikDoxerApp).repositorio
            if (r.usuario.value.isEmpty() || !r.registrar.value) return
            // Con la app cerrada, Android puede no dejar encenderlo: se intenta otra vez al abrirla o en la próxima revisión.
            try { ContextCompat.startForegroundService(c, Intent(c, ServicioRegistro::class.java)) } catch (_: IllegalStateException) { }
        }
        fun apaga(c: Context) { c.stopService(Intent(c, ServicioRegistro::class.java)) }
    }
}

/** Al prender el celular o actualizar la app, el registro vuelve solo. */
class AlEncender : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) ServicioRegistro.enciende(c) }
}
