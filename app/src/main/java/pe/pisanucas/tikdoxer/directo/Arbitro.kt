package pe.pisanucas.tikdoxer.directo

/** Cómo acabó una batalla. [resultado]: 1 ganaste, 0 empate, -1 perdiste. */
data class FinBatalla(val id: Long, val cuandoMs: Long, val rival: String, val rivalUsuario: String, val resultado: Int,
    val nuestros: Long, val suyos: Long, val figura: String, val figuraPuntos: Long)

/** Sigue cada batalla y dice cómo terminó. No depende de Android. */
class Arbitro(private val cuenta: String, private val numero: () -> Long) {
    private var id = 0L
    private var ultima = 0L
    private var yo = 0L
    private var desfase = 0L
    private var empezoMs = 0L
    private var finMs = 0L
    private var rivales = 1
    private var rival = ""
    private var rivalUsuario = ""
    private val gente = HashMap<Long, DatoBatalla.Anfitrion>()
    private var apoyos: List<DatoBatalla.Apoyo> = emptyList()
    /** Hubo un corte y todavía no llega un marcador nuevo. */
    private var dudosa = false
    var activa = false; private set
    var nuestros = 0L; private set
    var suyos = 0L; private set
    val contra: String get() = rival.ifEmpty { if (rivales > 1) "varios rivales" else "tu rival" }

    fun llega(d: DatoBatalla, ahora: Long): FinBatalla? {
        if (d.creadoMs > 0) { val x = d.creadoMs - ahora; desfase = if (x in -4000..4000) 0 else x }
        for (a in d.anfitriones) if (a.id != 0L) gente[a.id] = a
        if (d.id == 0L || d.id == ultima) return null
        val acabo = d.accion == DatoBatalla.TERMINA || d.accion == DatoBatalla.CORTA || d.estado >= 2 || d.acabo
        val quien = numero().takeIf { it != 0L } ?: gente.values.firstOrNull { it.usuario.equals(cuenta, true) }?.id ?: yo
        if (d.id != id || !activa) {
            // Una invitación todavía no es una batalla.
            val abre = d.accion == DatoBatalla.ABRE || d.estado == 1 || (d.clase == DatoBatalla.Clase.MARCADOR && d.estado == -1)
            if (acabo || !abre || quien == 0L || (d.finMs > 0 && d.finMs < ahora + desfase)) return null
            if (d.lados.isNotEmpty() && d.equipos.isEmpty() && d.lados.none { it.quien == quien }) return null
            if (d.anfitriones.isNotEmpty() && d.anfitriones.none { it.id == quien }) return null
            // Si empieza otra sin que llegara el final de la anterior, la anterior se cierra con su último marcador.
            val previa = if (activa) cierra(null, ahora) else null
            yo = quien; id = d.id; activa = true; empezoMs = ahora; finMs = d.finMs
            nuestros = 0; suyos = 0; rival = ""; rivalUsuario = ""; rivales = 1; apoyos = emptyList()
            val otros = d.anfitriones.filter { it.id != yo }
            if (otros.isNotEmpty()) { rivales = otros.size; bautiza(otros.first()) }
            anota(d)
            return previa
        }
        if (d.finMs > 0) finMs = d.finMs
        anota(d)
        if (!acabo) return null
        // Una batalla cortada antes de tiempo no cuenta como ganada ni perdida.
        if (d.accion == DatoBatalla.CORTA) { activa = false; ultima = id; return null }
        return cierra(d, ahora)
    }

    /** Si el aviso final nunca llega, la cierra un rato después de que se acabó el tiempo. */
    fun revisa(ahora: Long): FinBatalla? {
        if (!activa || finMs == 0L || ahora + desfase <= finMs + 45_000) return null
        if (dudosa) { olvida(); return null }
        return cierra(null, ahora)
    }

    fun corte() { dudosa = true }

    /** Se perdió la señal a mitad de batalla: no se sabe cómo acabó, así que no se anota. */
    fun olvida() { if (activa) { activa = false; ultima = id } }

    private fun cierra(d: DatoBatalla?, ahora: Long): FinBatalla {
        activa = false; ultima = id
        val oficial = when (d?.resultados?.get(yo)) { 0 -> 1; 1 -> -1; 2 -> 0; else -> null }
        val f = apoyos.firstOrNull()?.takeIf { it.puntos > 0 }
        return FinBatalla(id, empezoMs, contra, rivalUsuario, oficial ?: nuestros.compareTo(suyos).coerceIn(-1, 1), nuestros, suyos, f?.nombre.orEmpty(), f?.puntos ?: 0)
    }

    private fun bautiza(a: DatoBatalla.Anfitrion) { rival = a.nombre.ifBlank { a.usuario }; rivalUsuario = a.usuario }

    private fun anota(d: DatoBatalla) {
        if (d.lados.isNotEmpty() || d.equipos.isNotEmpty()) dudosa = false
        val eq = d.equipos.firstOrNull { yo in it.miembros }
        if (eq != null) {
            nuestros = eq.puntos
            suyos = d.equipos.filter { it !== eq }.maxOfOrNull { it.puntos } ?: suyos
            rivales = maxOf(rivales, 2)
            if (eq.apoyos.isNotEmpty()) apoyos = eq.apoyos.sortedByDescending { it.puntos }
        } else if (d.lados.isNotEmpty()) {
            d.lados.firstOrNull { it.quien == yo }?.let { m -> nuestros = m.puntos; if (m.apoyos.isNotEmpty()) apoyos = m.apoyos.sortedByDescending { it.puntos } }
            val otros = d.lados.filter { it.quien != yo }
            otros.maxByOrNull { it.puntos }?.let { mejor -> suyos = mejor.puntos; rivales = otros.size; gente[mejor.quien]?.let { bautiza(it) } }
        }
    }
}
