package pe.pisanucas.tikdoxer.datos

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import pe.pisanucas.tikdoxer.directo.Puntos
import pe.pisanucas.tikdoxer.nucleo.Lectura
import pe.pisanucas.tikdoxer.nucleo.LectorPerfil

/** De dónde sale la ficha. Las pruebas ponen una inventada. */
fun interface FuenteFicha { suspend fun ficha(usuario: String): Lectura }

/**
 * Pide a TikTok la ficha pública de la cuenta, como la vería cualquiera en el navegador. Sin contraseña ni sesión.
 * No es un servicio oficial: TikTok puede cambiarlo.
 */
class TikTokWeb : FuenteFicha {
    /** Lanza [IOException] solo si no hay conexión. */
    override suspend fun ficha(usuario: String): Lectura = coroutineScope {
        val u = URLEncoder.encode(usuario, "UTF-8")
        val live = async { runCatching { LectorPerfil.deLive(baja("${Puntos.tiktok}/api-live/user/room/?aid=1988&app_name=tiktok_web&device_platform=web_pc&uniqueId=$u&sourceType=54")) } }
        val pagina = runCatching { LectorPerfil.deHtml(baja("${Puntos.tiktok}/@$u")) }
        val l = live.await()
        if (pagina.exceptionOrNull() is IOException && l.exceptionOrNull() is IOException) throw IOException("Sin conexión")
        LectorPerfil.junta(pagina.getOrDefault(Lectura.SinDatos), l.getOrDefault(Lectura.SinDatos))
    }

    private suspend fun baja(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36")
            c.setRequestProperty("Accept-Language", "es-419,es;q=0.9")
            c.setRequestProperty("Referer", "https://www.tiktok.com/")
            val flujo = if (c.responseCode >= 400) c.errorStream else c.inputStream
            flujo?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally { c.disconnect() }
    }
}
