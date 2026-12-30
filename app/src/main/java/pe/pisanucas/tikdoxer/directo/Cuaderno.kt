package pe.pisanucas.tikdoxer.directo

/** Totales de un live. */
data class Totales(
    val pico: Long = 0, val pasaron: Long = 0, val taps: Long = 0, val comentarios: Long = 0, val compartidas: Long = 0,
    val regalos: Long = 0, val monedas: Long = 0, val nuevos: Long = 0
)

/** Lo que hizo una persona en un live. */
data class Aportado(val usuario: String, val nombre: String, val foto: String = "", val monedas: Long = 0, val regalos: Long = 0, val comentarios: Long = 0, val taps: Long = 0, val compartidas: Long = 0)

/** Va anotando el live. Se puede retomar con lo ya guardado si la app se cerró a la mitad. No depende de Android. */
class Cuaderno(private val cuenta: String, antes: Totales = Totales(), gente: List<Aportado> = emptyList()) {
    private var t = antes
    private var tapsVistos = antes.taps
    private val personas = HashMap<String, Aportado>().apply { gente.forEach { put(it.usuario, it) } }
    private val tocados = HashSet<String>()
    var viendo = 0L; private set

    @Synchronized fun anota(e: Evento) {
        when (e.tipo) {
            Tipo.PUBLICO -> { viendo = e.cantidad.toLong(); t = t.copy(pico = maxOf(t.pico, viendo), pasaron = maxOf(t.pasaron, e.total)) }
            Tipo.TAP -> { tapsVistos += e.cantidad; t = t.copy(taps = maxOf(t.taps, e.total, tapsVistos)); suma(e) { it.copy(taps = it.taps + e.cantidad) } }
            Tipo.CHAT -> { t = t.copy(comentarios = t.comentarios + 1); suma(e) { it.copy(comentarios = it.comentarios + 1) } }
            Tipo.COMPARTE -> { t = t.copy(compartidas = t.compartidas + 1); suma(e) { it.copy(compartidas = it.compartidas + 1) } }
            Tipo.SIGUE -> t = t.copy(nuevos = t.nuevos + 1)
            Tipo.REGALO -> {
                val valor = e.monedas.toLong() * e.cantidad
                t = t.copy(regalos = t.regalos + e.cantidad, monedas = t.monedas + valor)
                suma(e) { it.copy(regalos = it.regalos + e.cantidad, monedas = it.monedas + valor) }
            }
            Tipo.ENTRA, Tipo.FIN, Tipo.BATALLA -> {}
        }
    }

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

enum class Cambio { YA_SEGUIA, SIGUIO, VOLVIO, SE_FUE }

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
        val seguia = previo != null && previo.first != Cambio.SE_FUE
        val siguio = e.tipo == Tipo.SIGUE
        if (siguio || e.sigue == true) {
            if (e.sigue == true) elDatoLlega = true
            vistoSiguiendo[u] = ahora; dudas.remove(u)
            return when {
                previo == null -> cambia(e, if (siguio) Cambio.SIGUIO else Cambio.YA_SEGUIA, ahora)
                !seguia -> cambia(e, Cambio.VOLVIO, ahora)
                // Le dio a «seguir» alguien que ya te seguía: en el medio se había ido.
                siguio && ahora - previo.second > MARGEN -> cambia(e, Cambio.VOLVIO, ahora)
                else -> null
            }
        }
        if (e.sigue != false || !seguia) return null
        // Un «no te sigue» solo se cree si TikTok está mandando el dato en este live, si se repite y si no acaba de seguirte.
        if (!elDatoLlega || ahora - maxOf(vistoSiguiendo[u] ?: 0, previo!!.second) < MARGEN) return null
        val n = (dudas[u] ?: 0) + 1
        dudas[u] = n
        return if (n >= 2) { dudas.remove(u); cambia(e, Cambio.SE_FUE, ahora) } else null
    }

    private fun cambia(e: Evento, c: Cambio, ahora: Long): Novedad { estado[e.usuario] = c to ahora; return Novedad(e.usuario, e.nombre, e.foto, c, ahora) }

    private companion object { const val MARGEN = 10 * 60_000L }
}
