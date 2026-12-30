package pe.pisanucas.tikdoxer.datos

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import pe.pisanucas.tikdoxer.TikDoxerApp
import pe.pisanucas.tikdoxer.directo.ServicioRegistro

/** Guarda la ficha una vez al día aunque no abras la app, para que el gráfico no tenga huecos. */
class RevisionDiaria(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val r = (applicationContext as TikDoxerApp).repositorio
        var fallo = false
        for (c in r.tablas.cuentasYa()) { try { r.actualiza(c.usuario) } catch (_: IOException) { fallo = true }; delay(2_000) }
        return if (fallo && runAttemptCount < 3) Result.retry() else Result.success()
    }
    companion object {
        fun programa(c: Context) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("ficha-diaria", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RevisionDiaria>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("reanuda-registro", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReanudaRegistro>(15, TimeUnit.MINUTES).build())
        }
    }
}

/** Algunos celulares cierran las apps para ahorrar batería: cada cuarto de hora comprueba que el registro siga encendido. */
class ReanudaRegistro(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { ServicioRegistro.enciende(applicationContext); return Result.success() }
}
