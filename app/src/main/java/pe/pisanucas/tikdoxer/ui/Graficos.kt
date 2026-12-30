package pe.pisanucas.tikdoxer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Punto(val corto: String, val largo: String, val valor: Double)

@Composable
private fun entrada(datos: Any): Float {
    val a = remember(datos) { Animatable(0f) }
    LaunchedEffect(datos) { a.animateTo(1f, tween(600)) }
    return a.value
}

/** Barras que se tocan: arriba sale el dato exacto de la que elijas. */
@Composable
fun Barras(puntos: List<Punto>, color: Color, formato: (Double) -> String) {
    val mayor = puntos.maxOfOrNull { it.valor } ?: 0.0
    var elegida by remember(puntos) { mutableIntStateOf(puntos.indices.maxByOrNull { puntos[it].valor } ?: -1) }
    val avance = entrada(puntos)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        puntos.getOrNull(elegida)?.let { Text("${it.largo}: ${formato(it.valor)}", color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        Canvas(Modifier.fillMaxWidth().height(150.dp)
            .semantics { contentDescription = puntos.joinToString { "${it.largo}: ${formato(it.valor)}" } }
            .pointerInput(puntos) { detectTapGestures { o -> if (puntos.isNotEmpty()) elegida = (o.x / size.width * puntos.size).toInt().coerceIn(puntos.indices) } }) {
            val paso = size.width / puntos.size.coerceAtLeast(1)
            val ancho = (paso * 0.62f).coerceAtMost(44.dp.toPx())
            puntos.forEachIndexed { i, p ->
                val alto = if (mayor > 0) (p.valor / mayor * size.height).toFloat() * avance else 0f
                val h = alto.coerceAtLeast(3.dp.toPx())
                drawRoundRect(if (i == elegida) color else color.copy(alpha = 0.38f), Offset(paso * i + (paso - ancho) / 2, size.height - h), Size(ancho, h), CornerRadius(6.dp.toPx()))
            }
        }
        // Con muchas barras las etiquetas se encimarían: se muestran salteadas.
        val cada = (puntos.size + 6) / 7
        Row(Modifier.fillMaxWidth()) {
            puntos.forEachIndexed { i, p -> if (cada <= 1 || i % cada == 0) Text(p.corto, Modifier.weight(minOf(cada.coerceAtLeast(1), puntos.size - i).toFloat()),
                color = Color3.Suave, fontSize = 12.sp, maxLines = 1, textAlign = if (cada <= 1) TextAlign.Center else TextAlign.Start) }
        }
    }
}

/** Línea de crecimiento. El eje no empieza en cero para que se note el cambio, por eso se escriben el mínimo y el máximo. */
@Composable
fun Linea(puntos: List<Punto>, color: Color, formato: (Double) -> String) {
    val menor = puntos.minOf { it.valor }; val mayor = puntos.maxOf { it.valor }
    var elegido by remember(puntos) { mutableIntStateOf(puntos.lastIndex) }
    val avance = entrada(puntos)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        puntos.getOrNull(elegido)?.let { Text("${it.largo}: ${formato(it.valor)}", color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        Canvas(Modifier.fillMaxWidth().height(150.dp)
            .semantics { contentDescription = "De ${formato(puntos.first().valor)} a ${formato(puntos.last().valor)}" }
            .pointerInput(puntos) { detectTapGestures { o -> elegido = Math.round(o.x / size.width * puntos.lastIndex).coerceIn(puntos.indices) } }) {
            val m = 8.dp.toPx()
            fun x(i: Int) = m + (size.width - 2 * m) * (if (puntos.size > 1) i.toFloat() / puntos.lastIndex else 0.5f)
            fun y(v: Double) = if (mayor > menor) size.height - m - ((v - menor) / (mayor - menor)).toFloat() * (size.height - 2 * m) * avance else size.height / 2
            val linea = Path().apply { puntos.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.valor)) else lineTo(x(i), y(p.valor)) } }
            val relleno = Path().apply { addPath(linea); lineTo(x(puntos.lastIndex), size.height); lineTo(x(0), size.height); close() }
            drawPath(relleno, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
            drawPath(linea, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            puntos.getOrNull(elegido)?.let { drawCircle(Color3.Fondo, 7.dp.toPx(), Offset(x(elegido), y(it.valor))); drawCircle(color, 5.dp.toPx(), Offset(x(elegido), y(it.valor))) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text("Mínimo ${formato(menor)}", color = Color3.Suave, fontSize = 12.sp); Text("Máximo ${formato(mayor)}", color = Color3.Suave, fontSize = 12.sp)
        }
    }
}
