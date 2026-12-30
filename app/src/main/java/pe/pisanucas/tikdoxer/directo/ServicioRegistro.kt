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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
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
import pe.pisanucas.tikdoxer.MainActivity
import pe.pisanucas.tikdoxer.R
import pe.pisanucas.tikdoxer.TikDoxerApp
import pe.pisanucas.tikdoxer.datos.Repositorio

/** Mantiene una [Escucha] por cada cuenta tuya. Usa únicamente los usuarios: no pide contraseñas ni toca tus cuentas. */
class ServicioRegistro : Service() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repo: Repositorio
    private var andando = false
    private var despierto: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        repo = (application as TikDoxerApp).repositorio
        // Android exige mostrar el aviso enseguida, aunque después no haya nada que hacer.
        ServiceCompat.startForeground(this, AVISO, aviso("Preparando el registro"), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (repo.usuario.value.isEmpty() || !repo.registrar.value || i?.action == APAGA) {
            if (i?.action == APAGA && repo.usuario.value.isNotEmpty()) repo.anotaApagado()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
        }
        if (!andando) {
            andando = true
            despierto = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tikdoxer:registro").apply { setReferenceCounted(false) }
            alcance.launch { repo.cuentas.collect { ajusta(it) } }
            alcance.launch { late() }
        }
        return START_STICKY
    }

    /** Pone o saca escuchas según las cuentas que haya. Entran de a una, para no hacer todas las conexiones juntas. */
    private suspend fun ajusta(cuentas: List<String>) {
        synchronized(escuchas) { escuchas.keys - cuentas.toSet() }.forEach { suelta(it) }
        for (c in cuentas) {
            if (synchronized(escuchas) { c in escuchas } || !alcance.isActive) continue
            val e = Escucha(c, repo, alcance) { n -> _estado.update { it + (c to n) }; notifica() }
            synchronized(escuchas) { escuchas[c] = e }
            _estado.update { it + (c to e.estado) }
            e.empieza()
            delay(1_500)
        }
        notifica()
    }

    private suspend fun late() {
        while (alcance.isActive) {
            delay(5_000)
            synchronized(escuchas) { escuchas.values.toList() }.forEach { it.late() }
            // Con la pantalla apagada el celular se duerme y no se enteraría de los lives.
            val hace = repo.siempre.value || _estado.value.values.any { it.enVivo }
            despierto?.let { if (hace && !it.isHeld) it.acquire() else if (!hace && it.isHeld) it.release() }
        }
    }

    override fun onDestroy() {
        alcance.cancel()
        val todas = synchronized(escuchas) { escuchas.values.toList().also { escuchas.clear() } }
        todas.forEach { it.termina(guardar = true) }
        despierto?.let { if (it.isHeld) it.release() }
        _estado.value = emptyMap()
        super.onDestroy()
    }

    // ---------- Aviso ----------

    private fun notifica() {
        if (!alcance.isActive) return
        val e = _estado.value
        val vivos = e.filter { it.value.enVivo }.keys
        val t = when {
            vivos.isNotEmpty() -> "Registrando en vivo: " + vivos.joinToString { "@$it" }
            e.size == 1 -> e.values.first().texto.ifEmpty { "Conectando" }
            else -> "Atento a los lives de tus ${e.size} cuentas"
        }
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
        private val escuchas = LinkedHashMap<String, Escucha>()
        private val _estado = MutableStateFlow<Map<String, EstadoRegistro>>(emptyMap())
        /** Cómo va cada cuenta. Vacío si el registro está apagado. */
        val estado: StateFlow<Map<String, EstadoRegistro>> = _estado

        /** Deja de escuchar una cuenta sin guardar más nada suyo: se usa antes de borrarla. */
        fun suelta(cuenta: String) { synchronized(escuchas) { escuchas.remove(cuenta) }?.termina(guardar = false); _estado.update { it - cuenta } }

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
