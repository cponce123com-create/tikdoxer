package pe.pisanucas.tikdoxer.directo

/** Lo que TikTok cuenta de una batalla. */
class DatoBatalla(
    val clase: Clase,
    val id: Long,
    /** Hora de TikTok al enviar el dato, para corregir el reloj del celular. */
    val creadoMs: Long = 0,
    /** 0 sin empezar, 1 en curso, 2 terminada, 3 en castigo, 4 castigo terminado; -1 si no lo dice. */
    val estado: Int = -1,
    val accion: Int = 0,
    val inicioMs: Long = 0,
    val finMs: Long = 0,
    val lados: List<Lado> = emptyList(),
    val equipos: List<Equipo> = emptyList(),
    val anfitriones: List<Anfitrion> = emptyList(),
    /** Por cuenta: 0 ganó, 1 perdió, 2 empató. */
    val resultados: Map<Long, Int> = emptyMap(),
    val acabo: Boolean = false
) {
    enum class Clase { BATALLA, MARCADOR }
    class Apoyo(val id: Long, val nombre: String, val puntos: Long)
    class Lado(val quien: Long, val puntos: Long, val apoyos: List<Apoyo>)
    class Equipo(val miembros: Set<Long>, val puntos: Long, val apoyos: List<Apoyo>, val resultado: Int = -1)
    class Anfitrion(val id: Long, val usuario: String, val nombre: String)

    companion object {
        const val ABRE = 4
        const val TERMINA = 5
        const val CORTA = 6

        /** Convierte un mensaje de batalla, o null si no es de los que interesan. */
        fun lee(metodo: String, p: Proto): DatoBatalla? = when (metodo) {
            "WebcastLinkMicBattle" -> batalla(p)
            "WebcastLinkMicArmies" -> marcador(p)
            else -> null
        }

        private class Marco { var estado = -1; var inicio = 0L; var fin = 0L; var hay = false }

        private fun hora(p: Proto): Long { var h = 0L; while (p.sigue()) if (p.campo == 4) h = p.numero() else p.salta(); return ms(h) }

        /** Algunas horas llegan en segundos y otras en milisegundos. */
        private fun ms(h: Long): Long = if (h in 1..99_999_999_999L) h * 1000 else h

        private fun marco(p: Proto, m: Marco) {
            var dura = 0L; var extra = 0L; var fin = 0L
            m.hay = true
            // En protobuf, un número que vale 0 no viaja: si no viene el estado, no ha empezado.
            m.estado = 0
            while (p.sigue()) when (p.campo) {
                2 -> m.inicio = ms(p.numero()); 3 -> dura = p.numero(); 5 -> m.estado = p.numero().toInt()
                9 -> extra = p.numero(); 10 -> fin = ms(p.numero()); else -> p.salta()
            }
            m.fin = if (fin > 0) fin else if (m.inicio > 0 && dura > 0) m.inicio + (dura + extra) * 1000 else 0
        }

        private fun apoyo(p: Proto): Apoyo {
            var id = 0L; var n = 0L; var nombre = ""
            while (p.sigue()) when (p.campo) { 1 -> id = p.numero(); 2 -> n = p.numero(); 3 -> nombre = p.texto(); else -> p.salta() }
            return Apoyo(id, nombre, n)
        }

        private fun lado(quien: Long, p: Proto): Lado {
            var n = 0L; var suyo = quien; val a = ArrayList<Apoyo>()
            while (p.sigue()) when (p.campo) { 1 -> a.add(apoyo(p.mensaje())); 2 -> n = p.numero(); 3 -> p.texto().toLongOrNull()?.let { if (suyo == 0L) suyo = it }; else -> p.salta() }
            return Lado(suyo, n, a)
        }

        /** Un par clave y valor, que es como viajan los marcadores de cada cuenta. */
        private fun par(p: Proto): Lado {
            var k = 0L; var l: Lado? = null
            while (p.sigue()) when (p.campo) { 1 -> k = p.numero(); 2 -> l = lado(k, p.mensaje()); else -> p.salta() }
            return l?.let { if (it.quien == 0L) Lado(k, it.puntos, it.apoyos) else it } ?: Lado(k, 0, emptyList())
        }

        private fun equipo(p: Proto): Equipo {
            val quienes = HashSet<Long>(); var n = 0L; val a = ArrayList<Apoyo>()
            while (p.sigue()) when (p.campo) {
                2 -> { val u = p.mensaje(); while (u.sigue()) if (u.campo == 1) quienes.add(u.numero()) else u.salta() }
                3 -> n = p.numero()
                4 -> a.addAll(lado(0, p.mensaje()).apoyos)
                else -> p.salta()
            }
            return Equipo(quienes, n, a)
        }

        private fun equipoFinal(p: Proto): Equipo {
            val quienes = HashSet<Long>(); var r = 0; var n = 0L
            while (p.sigue()) when (p.campo) {
                2 -> { val u = p.mensaje(); while (u.sigue()) if (u.campo == 1) quienes.add(u.numero()) else u.salta() }
                3 -> r = p.numero().toInt(); 4 -> n = p.numero(); else -> p.salta()
            }
            return Equipo(quienes, n, emptyList(), r)
        }

        private fun persona(p: Proto): Anfitrion {
            var id = 0L; var nombre = ""; var usuario = ""
            while (p.sigue()) when (p.campo) { 1 -> id = p.numero(); 2 -> nombre = p.texto(); 4 -> usuario = p.texto(); else -> p.salta() }
            return Anfitrion(id, usuario, nombre)
        }

        private fun ficha(p: Proto): Anfitrion? { var a: Anfitrion? = null; while (p.sigue()) if (p.campo == 1) a = persona(p.mensaje()) else p.salta(); return a }

        private fun batalla(p: Proto): DatoBatalla {
            var id = 0L; var creado = 0L; val m = Marco(); var accion = 0
            val lados = ArrayList<Lado>(); val gente = ArrayList<Anfitrion>(); val res = HashMap<Long, Int>()
            var equipos: List<Equipo> = emptyList(); val finales = ArrayList<Equipo>()
            while (p.sigue()) when (p.campo) {
                1 -> creado = hora(p.mensaje())
                2 -> id = p.numero()
                3 -> marco(p.mensaje(), m)
                4 -> accion = p.numero().toInt()
                5 -> { val e = p.mensaje(); var k = 0L; var r = 0
                    while (e.sigue()) when (e.campo) { 1 -> k = e.numero()
                        2 -> { val b = e.mensaje(); while (b.sigue()) when (b.campo) { 1 -> { val u = b.numero(); if (k == 0L) k = u }; 2 -> r = b.numero().toInt(); else -> b.salta() } }
                        else -> e.salta() }
                    if (k != 0L) res[k] = r }
                9 -> lados.add(par(p.mensaje()))
                10 -> { val e = p.mensaje(); while (e.sigue()) if (e.campo == 2) ficha(e.mensaje())?.let { gente.add(it) } else e.salta() }
                17 -> finales.add(equipoFinal(p.mensaje()))
                18 -> equipos = equipos + equipo(p.mensaje())
                else -> p.salta()
            }
            for (f in finales) for (u in f.miembros) res[u] = f.resultado
            return DatoBatalla(Clase.BATALLA, id, creado, if (m.hay) m.estado else -1, accion, m.inicio, m.fin, lados, equipos, gente, res)
        }

        private fun marcador(p: Proto): DatoBatalla {
            var id = 0L; var creado = 0L; val m = Marco(); var razon = 0
            val lados = ArrayList<Lado>(); val equipos = ArrayList<Equipo>()
            while (p.sigue()) when (p.campo) {
                1 -> creado = hora(p.mensaje()); 2 -> id = p.numero(); 3 -> lados.add(par(p.mensaje()))
                7 -> razon = p.numero().toInt(); 14 -> equipos.add(equipo(p.mensaje())); 18 -> marco(p.mensaje(), m); else -> p.salta()
            }
            return DatoBatalla(Clase.MARCADOR, id, creado, if (m.hay) m.estado else -1, 0, m.inicio, m.fin, lados, equipos, acabo = razon == 2)
        }
    }
}
