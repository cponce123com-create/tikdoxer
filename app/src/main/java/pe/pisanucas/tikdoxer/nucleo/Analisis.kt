package pe.pisanucas.tikdoxer.nucleo

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class Estado { SIGUE, NUEVO, VOLVIO, SE_FUE }

/** [cuandoMs]: desde cuándo te sigue, o la fecha del archivo en que ya no estaba. */
data class Movimiento(val usuario: String, val estado: Estado, val cuandoMs: Long, val vueltas: Int, val nombre: String = "", /** Se notó durante un live. */ val enVivo: Boolean = false)

/** La lista de seguidores tal como estaba en una fecha. */
class ListaFechada(val fechaMs: Long, val seguidores: List<Seguidor>)

/**
 * Compara las listas de cada archivo para saber quién se fue y quién volvió.
 * TikTok no avisa quién deja de seguir: por eso hacen falta al menos dos archivos.
 */
fun comparaSeguidores(listas: List<ListaFechada>): List<Movimiento> {
    class Ficha(var nombre: String, var desde: Long, var esta: Boolean, var vueltas: Int, var seFue: Long, var nuevo: Boolean)
    val gente = LinkedHashMap<String, Ficha>()
    listas.sortedBy { it.fechaMs }.forEachIndexed { i, lista ->
        val ahora = HashSet<String>()
        for (s in lista.seguidores) {
            val k = s.usuario.lowercase()
            ahora.add(k)
            val f = gente[k]
            if (f == null) gente[k] = Ficha(s.usuario, s.desdeMs, true, 0, 0, i > 0)
            else {
                // Volvió si faltaba en el archivo anterior, o si su fecha es más nueva: se fue y regresó entre los dos.
                val regreso = !f.esta || (f.desde > 0 && s.desdeMs > f.desde)
                f.nuevo = false
                if (regreso) f.vueltas++
                f.esta = true; f.nombre = s.usuario
                if (s.desdeMs > 0) f.desde = s.desdeMs
            }
        }
        for ((k, f) in gente) if (f.esta && k !in ahora) { f.esta = false; f.seFue = lista.fechaMs; f.nuevo = false }
    }
    return gente.values.map { f ->
        val e = when { !f.esta -> Estado.SE_FUE; f.vueltas > 0 -> Estado.VOLVIO; f.nuevo -> Estado.NUEVO; else -> Estado.SIGUE }
        Movimiento(f.nombre, e, if (f.esta) f.desde else f.seFue, f.vueltas)
    }.sortedByDescending { it.cuandoMs }
}

class Tramo(val desde: LocalDate, val duraMs: Long, val ganancia: Double, val monedas: Long)

class ResumenLives(
    val cuantos: Int, val duraMs: Long, val diasActivos: Int, val vistas: Long, val donadores: Long,
    val monedas: Long,
    /** Ganancia por moneda: nunca se suman monedas distintas. */
    val ganancias: Map<String, Double>,
    /** De lunes a domingo, en milisegundos. */
    val porDia: List<Long>,
    val porTramo: List<Tramo>
) {
    val mejorDia: DayOfWeek? get() = porDia.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { DayOfWeek.of(it.index + 1) }
}

enum class Periodo { SEMANA, MES }

fun resumeLives(todos: List<Live>, desdeMs: Long, periodo: Periodo, zona: ZoneId): ResumenLives {
    val lives = todos.filter { it.inicioMs >= desdeMs }
    fun dia(l: Live): LocalDate = Instant.ofEpochMilli(l.inicioMs).atZone(zona).toLocalDate()
    fun tramo(d: LocalDate): LocalDate = if (periodo == Periodo.MES) d.withDayOfMonth(1) else d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val porDia = LongArray(7)
    // Un live cuenta en el día en que empezó, aunque pase de la medianoche.
    for (l in lives) porDia[dia(l).dayOfWeek.value - 1] += l.duraMs
    val grupos = lives.groupBy { tramo(dia(it)) }
    val tramos = ArrayList<Tramo>()
    if (grupos.isNotEmpty()) {
        var d = grupos.keys.min()
        val fin = grupos.keys.max()
        // Las semanas sin live también se muestran, en cero.
        while (d <= fin) {
            val g = grupos[d].orEmpty()
            tramos.add(Tramo(d, g.sumOf { it.duraMs }, g.sumOf { it.ganancia ?: 0.0 }, g.sumOf { it.monedas ?: 0 }))
            d = if (periodo == Periodo.MES) d.plusMonths(1) else d.plusWeeks(1)
        }
    }
    return ResumenLives(lives.size, lives.sumOf { it.duraMs }, lives.map { dia(it) }.distinct().size,
        lives.sumOf { it.vistas ?: 0 }, lives.sumOf { it.donadores ?: 0 }, lives.sumOf { it.monedas ?: 0 },
        lives.filter { it.ganancia != null }.groupBy { it.moneda }.mapValues { (_, v) -> v.sumOf { it.ganancia ?: 0.0 } },
        porDia.toList(), tramos)
}

/** Junta lo que registró la app con lo que trae el archivo. Si un live está en los dos, se completa uno con otro. */
fun juntaLives(registrados: List<Live>, archivo: List<Live>): List<Live> {
    val delArchivo = archivo.associateBy { it.id }
    val propios = registrados.map { l ->
        val a = delArchivo[l.id] ?: return@map l
        l.copy(titulo = l.titulo.ifBlank { a.titulo }, vistas = a.vistas ?: l.vistas, donadores = maxOf(a.donadores ?: 0, l.donadores ?: 0), ganancia = a.ganancia, moneda = a.moneda)
    }
    val ya = propios.map { it.id }.toSet()
    return (propios + archivo.filter { it.id !in ya }).sortedBy { it.inicioMs }
}

/**
 * Cuánto podrían ser esas monedas en dólares. TikTok no publica la tasa y las fuentes no coinciden:
 * unas calculan medio centavo por moneda y otras la mitad de eso. Por eso es un rango.
 */
fun dolares(monedas: Long): ClosedFloatingPointRange<Double> = monedas * 0.0025..monedas * 0.005

class Semana(val lives: Int, val duraMs: Long, val monedas: Long, val nuevos: Long)

/** Esta semana y la anterior, de lunes a domingo. */
fun semanas(lives: List<Live>, hoy: LocalDate, zona: ZoneId): Pair<Semana, Semana> {
    val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun ms(d: LocalDate) = d.atStartOfDay(zona).toInstant().toEpochMilli()
    fun de(a: Long, b: Long) = lives.filter { it.inicioMs in a until b }.let { l -> Semana(l.size, l.sumOf { it.duraMs }, l.sumOf { it.monedas ?: 0 }, l.sumOf { it.nuevos ?: 0 }) }
    return de(ms(lunes), ms(lunes.plusWeeks(1))) to de(ms(lunes.minusWeeks(1)), ms(lunes))
}
