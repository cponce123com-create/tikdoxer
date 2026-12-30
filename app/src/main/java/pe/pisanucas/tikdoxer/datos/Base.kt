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

/** Una foto de la ficha por día: con ellas se dibuja el crecimiento. */
@Entity(primaryKeys = ["usuario", "dia"])
data class FichaDiaria(
    val usuario: String, val dia: String, val vistaMs: Long, val nombre: String, val foto: String, val biografia: String, val enlace: String,
    val verificada: Boolean, val privada: Boolean, val seguidores: Long, val siguiendo: Long, val meGusta: Long?, val videos: Long?,
    val creadaMs: Long, val enVivo: Boolean
)

@Entity
data class LiveGuardado(
    @PrimaryKey val id: String, val inicioMs: Long, val finMs: Long, val titulo: String, val vistas: Long?, val donadores: Long?,
    val meGusta: Long?, val ganancia: Double?, val moneda: String
)

@Entity
data class Importacion(@PrimaryKey(autoGenerate = true) val id: Long = 0, val fechaMs: Long, val conSeguidores: Boolean)

@Entity(primaryKeys = ["importacion", "usuario"], indices = [Index("importacion")])
data class SeguidorGuardado(val importacion: Long, val usuario: String, val desdeMs: Long)

/** Un live registrado por la app mientras ocurría. */
@Entity
data class Grabacion(
    @PrimaryKey val sala: String, val inicioMs: Long, val conectadoMs: Long, val vistoMs: Long, val cerrada: Boolean,
    val pico: Long, val pasaron: Long, val taps: Long, val comentarios: Long, val compartidas: Long, val regalos: Long, val monedas: Long, val nuevos: Long
)

@Entity(primaryKeys = ["sala", "usuario"])
data class Aporte(val sala: String, val usuario: String, val nombre: String, val foto: String, val monedas: Long, val regalos: Long, val comentarios: Long, val taps: Long, val compartidas: Long)

@Entity
data class BatallaGuardada(@PrimaryKey val id: Long, val sala: String, val cuandoMs: Long, val rival: String, val rivalUsuario: String, val resultado: Int,
    val nuestros: Long, val suyos: Long, val figura: String, val figuraPuntos: Long)

@Entity
data class CambioSeguidor(@PrimaryKey(autoGenerate = true) val id: Long = 0, val usuario: String, val nombre: String, val foto: String, val cambio: String, val cuandoMs: Long)

data class Donador(val usuario: String, val nombre: String, val foto: String, val monedas: Long, val regalos: Long, val lives: Int)
data class LiveContado(val sala: String, val donadores: Long)

@Dao
abstract class Tablas {
    @Query("SELECT * FROM Grabacion ORDER BY inicioMs") abstract fun grabaciones(): Flow<List<Grabacion>>
    @Query("SELECT sala, COUNT(*) AS donadores FROM Aporte WHERE monedas > 0 GROUP BY sala") abstract fun donadoresPorLive(): Flow<List<LiveContado>>
    @Query("SELECT * FROM Grabacion WHERE sala = :sala") abstract suspend fun grabacion(sala: String): Grabacion?
    @Query("SELECT * FROM Aporte WHERE sala = :sala") abstract suspend fun aportes(sala: String): List<Aporte>
    @Query("SELECT * FROM Aporte WHERE sala = :sala AND monedas > 0 ORDER BY monedas DESC LIMIT 10") abstract fun mejores(sala: String): Flow<List<Aporte>>
    @Query("SELECT a.usuario AS usuario, MAX(a.nombre) AS nombre, MAX(a.foto) AS foto, SUM(a.monedas) AS monedas, SUM(a.regalos) AS regalos, COUNT(*) AS lives " +
        "FROM Aporte a JOIN Grabacion g ON g.sala = a.sala WHERE a.monedas > 0 AND g.inicioMs >= :desde GROUP BY a.usuario ORDER BY SUM(a.monedas) DESC LIMIT 100")
    abstract fun donadores(desde: Long): Flow<List<Donador>>
    @Query("SELECT * FROM BatallaGuardada ORDER BY cuandoMs DESC") abstract fun batallas(): Flow<List<BatallaGuardada>>
    @Query("SELECT * FROM CambioSeguidor ORDER BY cuandoMs, id") abstract fun cambios(): Flow<List<CambioSeguidor>>
    @Query("SELECT * FROM CambioSeguidor ORDER BY cuandoMs, id") abstract suspend fun cambiosYa(): List<CambioSeguidor>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponBatalla(b: BatallaGuardada)
    @Insert abstract suspend fun ponCambios(c: List<CambioSeguidor>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponGrabacion(g: Grabacion)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponAportes(a: List<Aporte>)
    /** Live que quedó abierto porque el celular apagó la app: se cierra en la última hora en que se vio. */
    @Query("UPDATE Grabacion SET cerrada = 1 WHERE cerrada = 0 AND sala != :menos") abstract suspend fun cierraAbiertas(menos: String)
    @Transaction open suspend fun anota(g: Grabacion, a: List<Aporte>) { ponGrabacion(g); ponAportes(a) }
    @Query("DELETE FROM Grabacion") protected abstract suspend fun borraGrabaciones()
    @Query("DELETE FROM Aporte") protected abstract suspend fun borraAportes()
    @Query("DELETE FROM BatallaGuardada") protected abstract suspend fun borraBatallas()
    @Query("DELETE FROM CambioSeguidor") protected abstract suspend fun borraCambios()

    @Query("SELECT * FROM FichaDiaria WHERE usuario = :usuario ORDER BY dia") abstract fun fichas(usuario: String): Flow<List<FichaDiaria>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun guarda(f: FichaDiaria)

    @Query("SELECT * FROM LiveGuardado ORDER BY inicioMs") abstract fun lives(): Flow<List<LiveGuardado>>
    @Query("SELECT * FROM Importacion ORDER BY fechaMs") abstract fun importaciones(): Flow<List<Importacion>>
    @Query("SELECT * FROM SeguidorGuardado WHERE importacion = :id") abstract suspend fun seguidores(id: Long): List<SeguidorGuardado>

    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponLives(l: List<LiveGuardado>)
    @Insert protected abstract suspend fun ponImportacion(i: Importacion): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun ponSeguidores(s: List<SeguidorGuardado>)
    @Query("DELETE FROM FichaDiaria") protected abstract suspend fun borraFichas()
    @Query("DELETE FROM LiveGuardado") protected abstract suspend fun borraLives()
    @Query("DELETE FROM Importacion") protected abstract suspend fun borraImportaciones()
    @Query("DELETE FROM SeguidorGuardado") protected abstract suspend fun borraSeguidores()

    /** Todo o nada: un archivo a medio guardar haría parecer que se fue gente que no se fue. */
    @Transaction open suspend fun importa(fechaMs: Long, lives: List<LiveGuardado>, seguidores: List<Pair<String, Long>>?) {
        ponLives(lives)
        val id = ponImportacion(Importacion(fechaMs = fechaMs, conSeguidores = seguidores != null))
        seguidores?.let { s -> ponSeguidores(s.map { SeguidorGuardado(id, it.first, it.second) }) }
    }

    @Transaction open suspend fun borraTodo() { 
        borraFichas(); borraLives(); borraImportaciones(); borraSeguidores(); borraGrabaciones(); borraAportes(); borraBatallas(); borraCambios()
    }
}

@Database(entities = [FichaDiaria::class, LiveGuardado::class, Importacion::class, SeguidorGuardado::class,
    Grabacion::class, Aporte::class, BatallaGuardada::class, CambioSeguidor::class], version = 2, exportSchema = false)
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
        fun abre(c: Context, nombre: String = "tikdoxer.db"): Base = Room.databaseBuilder(c, Base::class.java, nombre).addMigrations(DE_1_A_2).build()
    }
}
