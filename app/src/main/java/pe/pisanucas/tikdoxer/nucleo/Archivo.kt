package pe.pisanucas.tikdoxer.nucleo

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.Reader
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.ZipInputStream

data class Live(
    val id: String,
    val inicioMs: Long,
    val finMs: Long,
    val titulo: String = "",
    val vistas: Long? = null,
    val donadores: Long? = null,
    val meGusta: Long? = null,
    val ganancia: Double? = null,
    /** Vacía si TikTok no dice en qué moneda está la ganancia. */
    val moneda: String = "",
    /** Monedas en regalos, contadas por la app durante el live. */
    val monedas: Long? = null,
    val pico: Long? = null,
    val nuevos: Long? = null,
    val comentarios: Long? = null,
    val compartidas: Long? = null,
    val monedasInvitados: Long = 0,
    val puesto: Long = 0,
    /** Lo registró la app, no el archivo. */
    val registrado: Boolean = false,
    /** La app se conectó con el live ya empezado: los conteos no son de todo el live. */
    val parcial: Boolean = false,
    val enCurso: Boolean = false
) { val duraMs get() = (finMs - inicioMs).coerceAtLeast(0) }

data class Seguidor(val usuario: String, val desdeMs: Long)

/** Lo que se sacó del archivo. [secciones] solo lleva nombres de campos, nunca datos personales. */
class Contenido(val lives: List<Live>, val seguidores: List<Seguidor>?, val secciones: List<String>)

class ArchivoInvalido(mensaje: String) : Exception(mensaje)

/**
 * Lee el archivo de «Descargar tus datos» de TikTok, en ZIP o JSON.
 *
 * Va por partes para no llenar la memoria y se salta sin leer todo lo que no hace falta: mensajes, búsquedas, correo.
 * TikTok cambia los nombres de las secciones, por eso las busca por parecido y no por su lugar exacto.
 */
object LectorArchivo {

    fun lee(entrada: InputStream): Contenido {
        val e = BufferedInputStream(entrada)
        e.mark(4)
        val zip = e.read() == 'P'.code && e.read() == 'K'.code
        e.reset()
        if (!zip) return deJson(e.reader())
        ZipInputStream(e).use { z ->
            while (true) {
                val x = z.nextEntry ?: break
                if (!x.isDirectory && x.name.endsWith(".json", true)) return deJson(z.reader())
            }
        }
        throw ArchivoInvalido("Ese ZIP no trae un archivo JSON. Al pedir tus datos en TikTok, elige el formato JSON, no TXT.")
    }

    fun deJson(texto: Reader): Contenido {
        val lives = LinkedHashMap<String, Live>()
        var seguidores: List<Seguidor>? = null
        val secciones = ArrayList<String>()
        fun explora(r: JsonReader, ruta: String, nivel: Int) {
            r.beginObject()
            while (r.hasNext()) {
                val nombre = r.nextName()
                val n = llano(nombre)
                val aqui = if (ruta.isEmpty()) nombre else "$ruta > $nombre"
                val suelto = r.peek() != JsonToken.BEGIN_OBJECT && r.peek() != JsonToken.BEGIN_ARRAY
                when {
                    suelto -> r.skipValue()
                    "golive" in n && "setting" !in n -> {
                        val x = JsonParser.parseReader(r)
                        secciones.add(aqui + campos(x))
                        buscaLives(x) { lives[it.id] = it }
                    }
                    n in LISTAS_SEGUIDORES -> {
                        val x = JsonParser.parseReader(r)
                        secciones.add(aqui + campos(x))
                        // Una lista vacía casi siempre es una sección que no se pidió: tomarla en serio haría parecer que todos se fueron.
                        seguidores = buscaSeguidores(x).ifEmpty { seguidores }
                    }
                    r.peek() == JsonToken.BEGIN_OBJECT && nivel < 2 && "message" !in n -> { secciones.add(aqui); explora(r, aqui, nivel + 1) }
                    else -> { secciones.add(aqui); r.skipValue() }
                }
            }
            r.endObject()
        }
        try {
            val r = JsonReader(texto)
            if (r.peek() != JsonToken.BEGIN_OBJECT) throw ArchivoInvalido("Ese archivo no es el de TikTok.")
            explora(r, "", 0)
        } catch (e: ArchivoInvalido) { throw e
        } catch (e: Exception) { throw ArchivoInvalido("No pude leer el archivo. Puede estar incompleto: vuelve a descargarlo de TikTok.") }
        return Contenido(lives.values.filter { it.inicioMs > 0 }.sortedBy { it.inicioMs }, seguidores, secciones)
    }

    private val LISTAS_SEGUIDORES = setOf("follower", "followers", "followerlist", "fanslist")

    private fun llano(t: String) = t.lowercase().filter { it.isLetterOrDigit() }

    /** Los nombres de los campos del primer elemento, para saber qué trae sin mostrar ningún dato. */
    private fun campos(x: JsonElement): String {
        var o: JsonElement? = x
        while (true) {
            val y = o
            o = when {
                y is JsonArray -> if (y.size() > 0) y[0] else return " (vacío)"
                y is JsonObject && y.size() > 0 && y.entrySet().all { !it.value.isJsonPrimitive && !it.value.isJsonNull } -> y.entrySet().first().value
                y is JsonObject -> return " [" + y.keySet().joinToString() + "]"
                else -> return " (vacío)"
            }
        }
    }

    private fun buscaSeguidores(x: JsonElement): List<Seguidor> {
        val r = LinkedHashMap<String, Seguidor>()
        fun ve(e: JsonElement) {
            when (e) {
                is JsonArray -> e.forEach { ve(it) }
                is JsonObject -> {
                    val c = e.entrySet().associate { llano(it.key) to it.value }
                    val u = c["username"].comoTexto()
                    if (u.isNotBlank()) r[u.lowercase()] = Seguidor(u, fechas(c["date"].comoTexto()).firstOrNull() ?: 0)
                    else e.entrySet().forEach { ve(it.value) }
                }
                else -> {}
            }
        }
        ve(x)
        return r.values.toList()
    }

    private fun buscaLives(x: JsonElement, alHallar: (Live) -> Unit) {
        when (x) {
            is JsonArray -> x.forEach { buscaLives(it, alHallar) }
            is JsonObject -> {
                val l = live(x)
                if (l != null) alHallar(l) else x.entrySet().forEach { buscaLives(it.value, alHallar) }
            }
            else -> {}
        }
    }

    private fun live(o: JsonObject): Live? {
        val c = o.entrySet().filter { it.value.isJsonPrimitive }.map { llano(it.key) to it.value.asString.trim() }
        fun con(vararg partes: String) = c.firstOrNull { (k, _) -> partes.any { it in k } }?.second.orEmpty()
        val tiempos = c.filter { (k, _) -> listOf("start", "end", "duration", "date", "time").any { it in k } && "mute" !in k }
        // Primero lo que dice expresamente inicio y fin; si no, las fechas que vengan dentro de la duración.
        val inicio = c.firstOrNull { "start" in it.first }?.let { fechas(it.second).firstOrNull() }
        val fin = c.firstOrNull { "end" in it.first && "gend" !in it.first }?.let { fechas(it.second).lastOrNull() }
        val sueltas = tiempos.flatMap { fechas(it.second) }
        val desde = inicio ?: sueltas.minOrNull() ?: return null
        val minutos = c.filter { "duration" in it.first }.firstNotNullOfOrNull { MINUTOS.find(it.second)?.groupValues?.get(1)?.toDoubleOrNull() }
        val hasta = fin ?: sueltas.maxOrNull()?.takeIf { it > desde } ?: (desde + ((minutos ?: 0.0) * 60_000).toLong())
        val dinero = con("earning", "income", "revenue")
        return Live(
            id = con("roomid").ifEmpty { desde.toString() }, inicioMs = desde, finMs = maxOf(desde, hasta), titulo = con("title"),
            vistas = entero(con("view")), donadores = entero(con("gifter")), meGusta = entero(con("like")),
            ganancia = decimal(dinero), moneda = MONEDA.find(dinero.uppercase())?.value ?: if ('$' in dinero) "USD" else "")
    }

    private val MINUTOS = Regex("(\\d+(?:\\.\\d+)?)\\s*min", RegexOption.IGNORE_CASE)
    private val MONEDA = Regex("\\b(USD|PEN|EUR|MXN|COP|CLP|ARS|BRL|GBP)\\b")
    private val FECHA = Regex("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})(?::(\\d{2}))?")

    private fun entero(t: String): Long? = t.replace(",", "").toBigDecimalOrNull()?.toLong()
    private fun decimal(t: String): Double? = Regex("-?\\d[\\d,]*(\\.\\d+)?").find(t)?.value?.replace(",", "")?.toDoubleOrNull()

    /** Las horas del archivo vienen en UTC. */
    internal fun fechas(t: String): List<Long> = FECHA.findAll(t).mapNotNull { m ->
        val n = m.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
        try { LocalDateTime.of(n[0], n[1], n[2], n[3], n[4], n[5]).toInstant(ZoneOffset.UTC).toEpochMilli() } catch (_: java.time.DateTimeException) { null }
    }.toList()
}
