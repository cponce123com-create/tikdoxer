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
import pe.pisanucas.tikdoxer.TikDoxerApp

/** Guarda la ficha una vez al día aunque no abras la app, para que el gráfico no tenga huecos. */
class RevisionDiaria(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val r = (applicationContext as TikDoxerApp).repositorio
        val u = r.usuario.value
        if (u.isEmpty()) return Result.success()
        return try { r.actualiza(u); Result.success() } catch (_: IOException) { if (runAttemptCount < 3) Result.retry() else Result.success() }
    }
    companion object {
        fun programa(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("ficha-diaria", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RevisionDiaria>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}
