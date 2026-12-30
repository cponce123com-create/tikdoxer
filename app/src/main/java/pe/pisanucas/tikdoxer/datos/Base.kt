package pe.pisanucas.tikdoxer.datos

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Una cuenta tuya que la app lleva. */
@Entity
data class Cuenta(@PrimaryKey val usuario: String, val agregadaMs: Long)

/** Una foto de la ficha por día: con ellas se dibuja el crecimiento. */
@Entity(primaryKeys = ["usuario", "dia"])
data class FichaDiaria(
    val usuario: String, val dia: String, val vistaMs: Long, val nombre: String, val foto: String, val biografia: String, val enlace: String,
    val verificada: Boolean, val privada: Boolean, val seguidores: Long, val siguiendo: Long, val meGusta: Long?, val videos: Long?,
    val creadaMs: Long, val enVivo: Boolean
)

/** Un live que vino del archivo de TikTok. */
@Entity
data class LiveGuardado(
    @PrimaryKey val id: String, val inicioMs: Long, val finMs: Long, val titulo: String, val vistas: Long?, val donadores: Long?,
    val meGusta: Long?, val ganancia: Double?, val moneda: String, val cuenta: String
)

@Entity
data class Importacion(@PrimaryKey(autoGenerate = true) val id: Long = 0, val fechaMs: Long, val conSeguidores: Boolean, val cuenta: String)

@Entity(primaryKeys = ["importacion", "usuario"], indices = [Index("importacion")])
data class SeguidorGuardado(val importacion: Long, val usuario: String, val desdeMs: Long)

/** Un live registrado por la app mientras ocurría. */
@Entity
data class Grabacion(
    @PrimaryKey val sala: String, val inicioMs: Long, val conectadoMs: Long, val vistoMs: Long, val cerrada: Boolean,
    val pico: Long, val pasaron: Long, val taps: Long, val comentarios: Long, val compartidas: Long, val regalos: Long, val monedas: Long, val nuevos: Long,
    val cuenta: String, val titulo: String, val entradas: Long, val monedasInvitados: Long, val puesto: Long
)

@Entity(primaryKeys = ["sala", "usuario"])
data class Aporte(val sala: String, val usuario: String, val nombre: String, val foto: String, val monedas: Long, val regalos: Long, val comentarios: Long, val taps: Long, val compartidas: Long, val entradas: Long)

/** Cómo iba el live en cada minuto. Todo menos el público es acumulado. */
@Entity(primaryKeys = ["sala", "minuto"])
data class Muestra(val sala: String, val minuto: Int, val viendo: Long, val monedas: Long, val taps: Long, val comentarios: Long)

@Entity(primaryKeys = ["sala", "regalo"])
data class RegaloContado(val sala: String, val regalo: Long, val nombre: String, val dibujo: String, val monedas: Int, val veces: Long)

@Entity(primaryKeys = ["sala", "origen"])
data class OrigenContado(val sala: String, val origen: String, val veces: Long)

@Entity(primaryKeys = ["sala", "palabra"])
data class PalabraContada(val sala: String, val palabra: String, val veces: Long)

@Entity(indices = [Index("sala")])
data class Pregunta(@PrimaryKey(autoGenerate = true) val id: Long = 0, val sala: String, val usuario: String, val nombre: String, val texto: String, val cuandoMs: Long)

@Entity
data class BatallaGuardada(@PrimaryKey val id: Long, val sala: String, val cuandoMs: Long, val rival: String, val rivalUsuario: String, val resultado: Int,
    val nuestros: Long, val suyos: Long, val figura: String, val figuraPuntos: Long)

@Entity
data class CambioSeguidor(@PrimaryKey(autoGenerate = true) val id: Long = 0, val usuario: String, val nombre: String, val foto: String, val cambio: String, val cuandoMs: Long, val cuenta: String)

data class Participante(val usuario: String, val nombre: String, val foto: String, val monedas: Long, val regalos: Long, val taps: Long, val comentarios: Long, val compartidas: Long, val lives: Int)
data class LiveContado(val sala: String, val donadores: Long)
data class MuestraFechada(val sala: String, val inicioMs: Long, val minuto: Int, val viendo: Long, val monedas: Long)
data class Sumado(val nombre: String, val dibujo: String, val monedas: Int, val veces: Long)
data class Veces(val nombre: String, val veces: Long)

@Dao
abstract class Tablas {
    // ---------- Cuentas y ficha ----------
    @Query("SELECT * FROM Cuenta ORDER BY agregadaMs") abstract fun cuentas(): Flow<List<Cuenta>>
    @Query("SELECT * FROM Cuenta ORDER BY agregadaMs") abstract suspend fun cuentasYa(): List<Cuenta>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun ponCuenta(c: Cuenta)
    @Query("SELECT * FROM FichaDiaria WHERE usuario = :usuario ORDER BY dia") abstract fun fichas(usuario: String): Flow<List<FichaDiaria>>
    @Query("SELECT * FROM FichaDiaria WHERE usuario IN (SELECT usuario FROM Cuenta) ORDER BY dia") abstract fun todasLasFichas(): Flow<List<FichaDiaria>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun guarda(f: FichaDiaria)

    // ---------- Lives ----------
    @Query("SELECT * FROM Grabacion WHERE cuenta = :cuenta ORDER BY inicioMs") abstract fun grabaciones(cuenta: String): Flow<List<Grabacion>>
    @Query("SELECT * FROM Grabacion ORDER BY inicioMs") abstract fun todasLasGrabaciones(): Flow<List<Grabacion>>
    @Query("SELECT sala, COUNT(*) AS donadores FROM Aporte WHERE monedas > 0 GROUP BY sala") abstract fun donadoresPorLive(): Flow<List<LiveContado>>
    @Query("SELECT * FROM Grabacion WHERE sala = :sala") abstract suspend fun grabacion(sala: String): Grabacion?
    @Query("SELECT * FROM Aporte WHERE sala = :sala") abstract suspend fun aportes(sala: String): List<Aporte>
    @Query("SELECT * FROM RegaloContado WHERE sala = :sala") abstract suspend fun regalosDe(sala: String): List<RegaloContado>
    @Query("SELECT * FROM OrigenContado WHERE sala = :sala") abstract suspend fun origenesDe(sala: String): List<OrigenContado>
    @Query("SELECT * FROM PalabraContada WHERE sala = :sala") abstract suspend fun palabrasDe(sala: String): List<PalabraContada>
    @Query("SELECT * FROM Muestra WHERE sala = :sala ORDER BY minuto") abstract fun muestras(sala: String): Flow<List<Muestra>>
    @Query("SELECT m.sala AS sala, g.inicioMs AS inicioMs, m.minuto AS minuto, m.viendo AS viendo, m.monedas AS monedas FROM Muestra m JOIN Grabacion g ON g.sala = m.sala WHERE g.cuenta = :cuenta AND g.inicioMs >= :desde")
    abstract fun muestrasDe(cuenta: String, desde: Long): Flow<List<MuestraFechada>>
    @Query("SELECT * FROM Pregunta WHERE sala = :sala ORDER BY id DESC LIMIT 60") abstract fun preguntas(sala: String): Flow<List<Pregunta>>

    // Con un número de live, solo ese; con el número vacío, todos los de la cuenta desde esa fecha.
    @Query("SELECT MAX(r.nombre) AS nombre, MAX(r.dibujo) AS dibujo, MAX(r.monedas) AS monedas, SUM(r.veces) AS veces FROM RegaloContado r JOIN Grabacion g ON g.sala = r.sala " +
        "WHERE g.cuenta = :cuenta AND g.inicioMs >= :desde AND (:sala = '' OR g.sala = :sala) GROUP BY r.regalo ORDER BY SUM(r.veces) * MAX(r.monedas) DESC LIMIT 30")
    abstract fun regalos(cuenta: String, desde: Long, sala: String): Flow<List<Sumado>>
    @Query("SELECT o.origen AS nombre, SUM(o.veces) AS veces FROM OrigenContado o JOIN Grabacion g ON g.sala = o.sala WHERE g.cuenta = :cuenta AND g.inicioMs >= :desde AND (:sala = '' OR g.sala = :sala) GROUP BY o.origen ORDER BY SUM(o.veces) DESC")
    abstract fun origenes(cuenta: String, desde: Long, sala: String): Flow<List<Veces>>
    @Query("SELECT p.palabra AS nombre, SUM(p.veces) AS veces FROM PalabraContada p JOIN Grabacion g ON g.sala = p.sala WHERE g.cuenta = :cuenta AND g.inicioMs >= :desde AND (:sala = '' OR g.sala = :sala) GROUP BY p.palabra ORDER BY SUM(p.veces) DESC LIMIT 24")
    abstract fun palabras(cuenta: String, desde: Long, sala: String): Flow<List<Veces>>
    @Query("SELECT a.usuario AS usuario, MAX(a.nombre) AS nombre, MAX(a.foto) AS foto, SUM(a.monedas) AS monedas, SUM(a.regalos) AS regalos, SUM(a.taps) AS taps, SUM(a.comentarios) AS comentarios, " +
        "SUM(a.compartidas) AS compartidas, COUNT(*) AS lives FROM Aporte a JOIN Grabacion g ON g.sala = a.sala WHERE g.cuenta = :cuenta AND g.inicioMs >= :desde AND (:sala = '' OR g.sala = :sala) GROUP BY a.usuario")
    abstract fun participantes(cuenta: String, desde: Long, sala: String): Flow<List<Participante>>

    // ---------- Batallas y seguidores ----------
    @Query("SELECT b.* FROM BatallaGuardada b JOIN Grabacion g ON g.sala = b.sala WHERE g.cuenta = :cuenta ORDER BY b.cuandoMs DESC") abstract fun batallas(cuenta: String): Flow<List<BatallaGuardada>>
    @Query("SELECT * FROM CambioSeguidor WHERE cuenta = :cuenta ORDER BY cuandoMs, id") abstract fun cambios(cuenta: String): Flow<List<CambioSeguidor>>
    @Query("SELECT * FROM CambioSeguidor WHERE cuenta = :cuenta ORDER BY cuandoMs, id") abstract suspend fun cambiosYa(cuenta: String): List<CambioSeguidor>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponBatalla(b: BatallaGuardada)
    @Insert abstract suspend fun ponCambios(c: List<CambioSeguidor>)

    // ---------- Escribir un live ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponGrabacion(g: Grabacion)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponAportes(a: List<Aporte>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponMuestra(m: Muestra)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponRegalos(r: List<RegaloContado>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponOrigenes(o: List<OrigenContado>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponPalabras(p: List<PalabraContada>)
    @Insert protected abstract suspend fun ponPreguntas(p: List<Pregunta>)
    /** Lives que quedaron abiertos porque el celular apagó la app: se cierran en la última hora en que se vieron. */
    @Query("UPDATE Grabacion SET cerrada = 1 WHERE cerrada = 0 AND cuenta = :cuenta AND sala != :menos") abstract suspend fun cierraAbiertas(cuenta: String, menos: String)
    @Transaction open suspend fun anota(g: Grabacion, a: List<Aporte>, m: Muestra? = null, r: List<RegaloContado> = emptyList(), o: List<OrigenContado> = emptyList(), p: List<PalabraContada> = emptyList(), q: List<Pregunta> = emptyList()) {
        ponGrabacion(g); ponAportes(a); m?.let { ponMuestra(it) }; ponRegalos(r); ponOrigenes(o); ponPalabras(p); ponPreguntas(q)
    }

    // ---------- Archivo de TikTok ----------
    @Query("SELECT * FROM LiveGuardado WHERE cuenta = :cuenta ORDER BY inicioMs") abstract fun lives(cuenta: String): Flow<List<LiveGuardado>>
    @Query("SELECT * FROM Importacion WHERE cuenta = :cuenta ORDER BY fechaMs") abstract fun importaciones(cuenta: String): Flow<List<Importacion>>
    @Query("SELECT * FROM SeguidorGuardado WHERE importacion = :id") abstract suspend fun seguidores(id: Long): List<SeguidorGuardado>
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponLives(l: List<LiveGuardado>)
    @Insert protected abstract suspend fun ponImportacion(i: Importacion): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponSeguidores(s: List<SeguidorGuardado>)
    /** Todo o nada: un archivo a medio guardar haría parecer que se fue gente que no se fue. */
    @Transaction open suspend fun importa(cuenta: String, fechaMs: Long, lives: List<LiveGuardado>, seguidores: List<Pair<String, Long>>?) {
        ponLives(lives)
        val id = ponImportacion(Importacion(fechaMs = fechaMs, conSeguidores = seguidores != null, cuenta = cuenta))
        seguidores?.let { s -> ponSeguidores(s.map { SeguidorGuardado(id, it.first, it.second) }) }
    }

    // ---------- Quitar una cuenta ----------
    @Query("DELETE FROM Aporte WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q1(c: String)
    @Query("DELETE FROM Muestra WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q2(c: String)
    @Query("DELETE FROM RegaloContado WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q3(c: String)
    @Query("DELETE FROM OrigenContado WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q4(c: String)
    @Query("DELETE FROM PalabraContada WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q5(c: String)
    @Query("DELETE FROM Pregunta WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q6(c: String)
    @Query("DELETE FROM BatallaGuardada WHERE sala IN (SELECT sala FROM Grabacion WHERE cuenta = :c)") protected abstract suspend fun q7(c: String)
    @Query("DELETE FROM SeguidorGuardado WHERE importacion IN (SELECT id FROM Importacion WHERE cuenta = :c)") protected abstract suspend fun q8(c: String)
    @Query("DELETE FROM Grabacion WHERE cuenta = :c") protected abstract suspend fun q9(c: String)
    @Query("DELETE FROM Importacion WHERE cuenta = :c") protected abstract suspend fun q10(c: String)
    @Query("DELETE FROM LiveGuardado WHERE cuenta = :c") protected abstract suspend fun q11(c: String)
    @Query("DELETE FROM CambioSeguidor WHERE cuenta = :c") protected abstract suspend fun q12(c: String)
    @Query("DELETE FROM FichaDiaria WHERE usuario = :c") protected abstract suspend fun q13(c: String)
    @Query("DELETE FROM Cuenta WHERE usuario = :c") protected abstract suspend fun q14(c: String)
    @Transaction open suspend fun quita(c: String) { q1(c); q2(c); q3(c); q4(c); q5(c); q6(c); q7(c); q8(c); q9(c); q10(c); q11(c); q12(c); q13(c); q14(c) }
}

@Database(entities = [Cuenta::class, FichaDiaria::class, LiveGuardado::class, Importacion::class, SeguidorGuardado::class, Grabacion::class, Aporte::class, Muestra::class,
    RegaloContado::class, OrigenContado::class, PalabraContada::class, Pregunta::class, BatallaGuardada::class, CambioSeguidor::class], version = 3, exportSchema = false)
abstract class Base : RoomDatabase() {
    abstract fun tablas(): Tablas
    companion object {
        /** De la 0.1 a la 0.2 solo se agregan tablas: lo guardado se conserva. */
        private val DE_1_A_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `Grabacion` (`sala` TEXT NOT NULL, `inicioMs` INTEGER NOT NULL, `conectadoMs` INTEGER NOT NULL, `vistoMs` INTEGER NOT NULL, `cerrada` INTEGER NOT NULL, `pico` INTEGER NOT NULL, `pasaron` INTEGER NOT NULL, `taps` INTEGER NOT NULL, `comentarios` INTEGER NOT NULL, `compartidas` INTEGER NOT NULL, `regalos` INTEGER NOT NULL, `monedas` INTEGER NOT NULL, `nuevos` INTEGER NOT NULL, PRIMARY KEY(`sala`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Aporte` (`sala` TEXT NOT NULL, `usuario` TEXT NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `monedas` INTEGER NOT NULL, `regalos` INTEGER NOT NULL, `comentarios` INTEGER NOT NULL, `taps` INTEGER NOT NULL, `compartidas` INTEGER NOT NULL, PRIMARY KEY(`sala`, `usuario`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `BatallaGuardada` (`id` INTEGER NOT NULL, `sala` TEXT NOT NULL, `cuandoMs` INTEGER NOT NULL, `rival` TEXT NOT NULL, `rivalUsuario` TEXT NOT NULL, `resultado` INTEGER NOT NULL, `nuestros` INTEGER NOT NULL, `suyos` INTEGER NOT NULL, `figura` TEXT NOT NULL, `figuraPuntos` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `CambioSeguidor` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `usuario` TEXT NOT NULL, `nombre` TEXT NOT NULL, `foto` TEXT NOT NULL, `cambio` TEXT NOT NULL, `cuandoMs` INTEGER NOT NULL)")
            }
        }

        /** De la 0.2 a la 0.3 llegan las cinco cuentas: lo que había pasa a la única que existía. */
        private val DE_2_A_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (t in listOf("Grabacion", "CambioSeguidor", "LiveGuardado", "Importacion")) {
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `cuenta` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("UPDATE `$t` SET cuenta = COALESCE((SELECT usuario FROM FichaDiaria ORDER BY vistaMs DESC LIMIT 1), '')")
                }
                db.execSQL("ALTER TABLE `Grabacion` ADD COLUMN `titulo` TEXT NOT NULL DEFAULT ''")
                for (c in listOf("entradas", "monedasInvitados", "puesto")) db.execSQL("ALTER TABLE `Grabacion` ADD COLUMN `$c` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `Aporte` ADD COLUMN `entradas` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Cuenta` (`usuario` TEXT NOT NULL, `agregadaMs` INTEGER NOT NULL, PRIMARY KEY(`usuario`))")
                db.execSQL("INSERT OR IGNORE INTO Cuenta SELECT usuario, vistaMs FROM FichaDiaria ORDER BY vistaMs DESC LIMIT 1")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Muestra` (`sala` TEXT NOT NULL, `minuto` INTEGER NOT NULL, `viendo` INTEGER NOT NULL, `monedas` INTEGER NOT NULL, `taps` INTEGER NOT NULL, `comentarios` INTEGER NOT NULL, PRIMARY KEY(`sala`, `minuto`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `RegaloContado` (`sala` TEXT NOT NULL, `regalo` INTEGER NOT NULL, `nombre` TEXT NOT NULL, `dibujo` TEXT NOT NULL, `monedas` INTEGER NOT NULL, `veces` INTEGER NOT NULL, PRIMARY KEY(`sala`, `regalo`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `OrigenContado` (`sala` TEXT NOT NULL, `origen` TEXT NOT NULL, `veces` INTEGER NOT NULL, PRIMARY KEY(`sala`, `origen`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `PalabraContada` (`sala` TEXT NOT NULL, `palabra` TEXT NOT NULL, `veces` INTEGER NOT NULL, PRIMARY KEY(`sala`, `palabra`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Pregunta` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sala` TEXT NOT NULL, `usuario` TEXT NOT NULL, `nombre` TEXT NOT NULL, `texto` TEXT NOT NULL, `cuandoMs` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_Pregunta_sala` ON `Pregunta` (`sala`)")
            }
        }
        fun abre(c: Context, nombre: String = "tikdoxer.db"): Base = Room.databaseBuilder(c, Base::class.java, nombre).addMigrations(DE_1_A_2, DE_2_A_3).build()
    }
}
