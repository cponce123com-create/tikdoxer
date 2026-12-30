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

@Dao
abstract class Tablas {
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

    @Transaction open suspend fun borraTodo() { borraFichas(); borraLives(); borraImportaciones(); borraSeguidores() }
}

@Database(entities = [FichaDiaria::class, LiveGuardado::class, Importacion::class, SeguidorGuardado::class], version = 1, exportSchema = false)
abstract class Base : RoomDatabase() {
    abstract fun tablas(): Tablas
    companion object { fun abre(c: Context): Base = Room.databaseBuilder(c, Base::class.java, "tikdoxer.db").build() }
}
