package pe.pisanucas.tikdoxer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Cada color significa siempre lo mismo en toda la app. */
object Color3 {
    val Fondo = Color(0xFF0A0D14)
    val Tarjeta = Color(0xFF141A26)
    val Borde = Color(0xFF263044)
    val Texto = Color(0xFFF2F5FA)
    val Suave = Color(0xFFA0ABC0)
    /** Seguidores y crecimiento. */
    val Lima = Color(0xFFC6FF3D)
    /** Tiempo en vivo. */
    val Cielo = Color(0xFF4CC9F0)
    /** Dinero. */
    val Ambar = Color(0xFFFFC145)
    /** Pérdidas, errores y la señal de «en vivo». */
    val Coral = Color(0xFFFF5C7A)
}

@Composable
fun Tema(contenido: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Color3.Lima, onPrimary = Color3.Fondo, secondary = Color3.Cielo, background = Color3.Fondo, onBackground = Color3.Texto,
        surface = Color3.Fondo, onSurface = Color3.Texto, surfaceVariant = Color3.Tarjeta, onSurfaceVariant = Color3.Suave, surfaceContainer = Color3.Tarjeta,
        surfaceContainerHigh = Color3.Tarjeta, secondaryContainer = Color3.Borde, onSecondaryContainer = Color3.Lima, outline = Color3.Borde, error = Color3.Coral)
) { Surface(Modifier.fillMaxSize(), color = Color3.Fondo, content = contenido) }

object Formato {
    private val PERU = Locale("es", "PE")
    fun numero(n: Long): String = NumberFormat.getIntegerInstance(PERU).format(n)
    fun cambio(n: Long): String = (if (n > 0) "+" else "") + numero(n)
    fun dinero(d: Double, moneda: String): String = String.format(PERU, "%,.2f", d) + if (moneda.isEmpty()) "" else " $moneda"
    fun tiempo(ms: Long): String { val m = ms / 60_000; return if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else "" }
    fun fecha(ms: Long, patron: String = "d MMM yyyy"): String =
        if (ms <= 0) "sin fecha" else DateTimeFormatter.ofPattern(patron, PERU).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
}
