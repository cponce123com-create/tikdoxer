package pe.pisanucas.tikdoxer.directo

/** Totales de un live. */
data class Totales(
    val pico: Long = 0, val pasaron: Long = 0, val taps: Long = 0, val comentarios: Long = 0, val compartidas: Long = 0,
    val regalos: Long = 0, val monedas: Long = 0, val nuevos: Long = 0,
    val entradas: Long = 0, val monedasInvitados: Long = 0,
    /** Mejor puesto en los rankings de TikTok, o 0. */
    val puesto: Long = 0
)

/** Lo que hizo una persona en un live. */
data class Aportado(val usuario: String, val nombre: String, val foto: String = "", val monedas: Long = 0, val regalos: Long = 0, val comentarios: Long = 0, val taps: Long = 0, val compartidas: Long = 0, val entradas: Long = 0)

data class RegaloSumado(val id: Long, val nombre: String, val dibujo: String, val monedas: Int, val veces: Long)
data class Consulta(val usuario: String, val nombre: String, val texto: String)

/** Lo guardado de un live que se retoma. */
class Previo(val totales: Totales = Totales(), val gente: List<Aportado> = emptyList(), val regalos: List<RegaloSumado> = emptyList(),
    val origenes: Map<String, Long> = emptyMap(), val palabras: Map<String, Long> = emptyMap())

/** Va anotando el live. Se puede retomar con lo ya guardado si la app se cerró a la mitad. No depende de Android. */
class Cuaderno(private val cuenta: String, antes: Previo = Previo(), private val numero: () -> Long = { 0 }) {
    private var t = antes.totales
    private var tapsVistos = t.taps
    private val personas = HashMap<String, Aportado>().apply { antes.gente.forEach { put(it.usuario, it) } }
    private val regalos = HashMap<Long, RegaloSumado>().apply { antes.regalos.forEach { put(it.id, it) } }
    private val origenes = HashMap(antes.origenes)
    private val palabras = HashMap(antes.palabras)
    private val consultas = ArrayList<Consulta>()
    private var preguntas = 0
    private val tocados = HashSet<String>()
    var viendo = 0L; private set

    @Synchronized fun anota(e: Evento) {
        when (e.tipo) {
            Tipo.PUBLICO -> { viendo = e.cantidad.toLong(); t = t.copy(pico = maxOf(t.pico, viendo), pasaron = maxOf(t.pasaron, e.total)) }
            Tipo.TAP -> { tapsVistos += e.cantidad; t = t.copy(taps = maxOf(t.taps, e.total, tapsVistos)); suma(e) { it.copy(taps = it.taps + e.cantidad) } }
            Tipo.CHAT -> { t = t.copy(comentarios = t.comentarios + 1); suma(e) { it.copy(comentarios = it.comentarios + 1) }; lee(e) }
            Tipo.COMPARTE -> { t = t.copy(compartidas = t.compartidas + 1); suma(e) { it.copy(compartidas = it.compartidas + 1) } }
            Tipo.SIGUE -> t = t.copy(nuevos = t.nuevos + 1)
            Tipo.REGALO -> {
                val valor = e.monedas.toLong() * e.cantidad
                val yo = numero()
                // En un live con invitados, lo que les regalan a ellos no es tuyo.
                if (e.para != 0L && yo != 0L && e.para != yo) { t = t.copy(monedasInvitados = t.monedasInvitados + valor); return }
                val r = regalos[e.regalo] ?: RegaloSumado(e.regalo, e.texto, e.dibujo, e.monedas, 0)
                regalos[e.regalo] = r.copy(nombre = e.texto.ifBlank { r.nombre }, dibujo = e.dibujo.ifEmpty { r.dibujo }, veces = r.veces + e.cantidad)
                t = t.copy(regalos = t.regalos + e.cantidad, monedas = t.monedas + valor)
                suma(e) { it.copy(regalos = it.regalos + e.cantidad, monedas = it.monedas + valor) }
            }
            Tipo.ENTRA -> { t = t.copy(entradas = t.entradas + 1); suma(e) { it.copy(entradas = it.entradas + 1) }; if (e.origen.isNotBlank() && (e.origen in origenes || origenes.size < 60)) origenes[e.origen] = (origenes[e.origen] ?: 0) + 1 }
            Tipo.PREGUNTA -> pregunta(e)
            Tipo.PUESTO -> if (t.puesto == 0L || e.total < t.puesto) t = t.copy(puesto = e.total)
            Tipo.FIN, Tipo.BATALLA -> {}
        }
    }

    /** De los comentarios solo quedan las palabras más repetidas y las preguntas, que son lo útil para vender. */
    private fun lee(e: Evento) {
        if (e.usuario.equals(cuenta, true)) return
        if ('?' in e.texto) pregunta(e)
        for (p in Palabras.de(e.texto)) if (p in palabras || palabras.size < 5_000) palabras[p] = (palabras[p] ?: 0) + 1
    }

    private fun pregunta(e: Evento) { if (preguntas < 300) { preguntas++; consultas.add(Consulta(e.usuario, e.nombre, e.texto.take(200))) } }

    @Synchronized fun regalos(): List<RegaloSumado> = regalos.values.toList()
    @Synchronized fun origenes(): Map<String, Long> = HashMap(origenes)
    @Synchronized fun palabras(n: Int): List<Pair<String, Long>> = palabras.entries.filter { it.value > 1 }.sortedByDescending { it.value }.take(n).map { it.key to it.value }
    @Synchronized fun consultas(): List<Consulta> = consultas.toList().also { consultas.clear() }

    private fun suma(e: Evento, cambia: (Aportado) -> Aportado) {
        // Quien transmite no compite en su propio live.
        if (e.usuario.equals(cuenta, true) || (e.usuario !in personas && personas.size >= TOPE)) return
        val p = personas[e.usuario] ?: Aportado(e.usuario, e.nombre)
        personas[e.usuario] = cambia(p.copy(nombre = e.nombre, foto = e.foto.ifEmpty { p.foto }))
        tocados.add(e.usuario)
    }

    @Synchronized fun totales(): Totales = t

    /** Solo quienes cambiaron desde la última vez, para no reescribir a todos cada pocos segundos. */
    @Synchronized fun pendientes(): List<Aportado> = tocados.mapNotNull { personas[it] }.also { tocados.clear() }

    private companion object { const val TOPE = 50_000 }
}

/** Saca las palabras que dicen algo de un comentario. */
object Palabras {
    private val VACIAS = ("para como pero porque este esta esto estos estas ese esa eso esos esas aqui aquí alli allí con sin por los las una uno unos unas del que qué quien quién cual cuál cuando cuándo donde dónde " +
        "muy mas más tan tambien también solo sólo ahi ahí hola buenas buenos noches dias días tardes gracias jaja jajaja jajajaja bien todo todos toda todas nada algo eres soy estoy estas estás son fue ser hay tiene tienes tengo " +
        "hace hacer dice sobre entre desde hasta nos les sus mis tus yo tu tú el él ella ellos nosotros usted ustedes amigo amiga live tiktok").split(' ').toSet()
    fun de(t: String): Set<String> = Regex("[\\p{L}]{3,20}").findAll(t.lowercase().replace(Regex("@\\S+"), " ")).map { it.value }.filter { it !in VACIAS && it.toSet().size > 1 }.toSet()
}

enum class Cambio { YA_SEGUIA, SIGUIO, VOLVIO, SE_FUE, NO_SIGUE }

data class Novedad(val usuario: String, val nombre: String, val foto: String, val cambio: Cambio, val cuandoMs: Long)

/**
 * Se da cuenta de quién te empezó a seguir, quién se fue y quién volvió, a partir de lo que TikTok dice en el live.
 *
 * Solo sabe de quienes participan: si alguien deja de seguirte y no vuelve a tus lives, no hay forma de saber su nombre así.
 */
class Vigia(ultimos: Map<String, Pair<Cambio, Long>>) {
    private val estado = HashMap(ultimos)
    private val vistoSiguiendo = HashMap<String, Long>()
    private val dudas = HashMap<String, Int>()
    private var elDatoLlega = false

    /** Al empezar otro live hay que volver a comprobar que TikTok manda el dato. */
    fun nuevoLive() { elDatoLlega = false; dudas.clear() }

    fun mira(e: Evento, ahora: Long): Novedad? {
        val u = e.usuario
        if (u.isEmpty()) return null
        val previo = estado[u]
        val seguia = previo != null && previo.first != Cambio.SE_FUE && previo.first != Cambio.NO_SIGUE
        val siguio = e.tipo == Tipo.SIGUE
        if (siguio || e.sigue == true) {
            if (e.sigue == true) elDatoLlega = true
            vistoSiguiendo[u] = ahora; dudas.remove(u)
            return when {
                previo == null -> cambia(e, if (siguio) Cambio.SIGUIO else Cambio.YA_SEGUIA, ahora)
                previo.first == Cambio.NO_SIGUE -> cambia(e, Cambio.SIGUIO, ahora)
                !seguia -> cambia(e, Cambio.VOLVIO, ahora)
                // Le dio a «seguir» alguien que ya te seguía: en el medio se había ido.
                siguio && ahora - previo.second > MARGEN -> cambia(e, Cambio.VOLVIO, ahora)
                else -> null
            }
        }
        if (e.sigue != false) return null
        // Participa pero no te sigue: también sirve saberlo.
        if (previo == null) return if (elDatoLlega) cambia(e, Cambio.NO_SIGUE, ahora) else null
        if (!seguia) return null
        // Un «no te sigue» solo se cree si TikTok está mandando el dato en este live, si se repite y si no acaba de seguirte.
        if (!elDatoLlega || ahora - maxOf(vistoSiguiendo[u] ?: 0, previo.second) < MARGEN) return null
        val n = (dudas[u] ?: 0) + 1
        dudas[u] = n
        return if (n >= 2) { dudas.remove(u); cambia(e, Cambio.SE_FUE, ahora) } else null
    }

    private fun cambia(e: Evento, c: Cambio, ahora: Long): Novedad { estado[e.usuario] = c to ahora; return Novedad(e.usuario, e.nombre, e.foto, c, ahora) }

    private companion object { const val MARGEN = 10 * 60_000L }
}
