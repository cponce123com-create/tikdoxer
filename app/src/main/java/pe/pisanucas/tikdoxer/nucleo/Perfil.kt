package pe.pisanucas.tikdoxer.nucleo

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** La ficha pública de una cuenta: lo que cualquiera ve al abrir el perfil. */
data class Perfil(
    val usuario: String,
    val nombre: String,
    val foto: String = "",
    val biografia: String = "",
    val enlace: String = "",
    val verificada: Boolean = false,
    val privada: Boolean = false,
    val seguidores: Long,
    val siguiendo: Long,
    /** null cuando TikTok solo entregó la ficha corta. */
    val meGusta: Long? = null,
    val videos: Long? = null,
    /** Fecha de creación de la cuenta en milisegundos, o 0 si TikTok no la da. */
    val creadaMs: Long = 0,
    val enVivo: Boolean = false
)

sealed interface Lectura {
    data class Ok(val perfil: Perfil) : Lectura
    data object NoExiste : Lectura
    /** La página llegó sin los datos: TikTok pidió una verificación o cambió de formato. */
    data object SinDatos : Lectura
}

/** Lee la metadata que TikTok pone dentro de la página del perfil. No depende de Android. */
object LectorPerfil {
    private val BLOQUE = Regex("<script[^>]*id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)

    fun deHtml(html: String): Lectura {
        val json = BLOQUE.find(html)?.groupValues?.get(1) ?: return Lectura.SinDatos
        val detalle = objeto(json)?.hijo("__DEFAULT_SCOPE__")?.hijo("webapp.user-detail") ?: return Lectura.SinDatos
        if (detalle.numero("statusCode") in NO_EXISTE) return Lectura.NoExiste
        val info = detalle.hijo("userInfo") ?: return Lectura.SinDatos
        return arma(info.hijo("user"), info.hijo("statsV2") ?: info.hijo("stats"), info.hijo("stats"))
    }

    /** Respuesta corta de la búsqueda del live. Sirve de respaldo y además dice si está en vivo. */
    fun deLive(json: String): Lectura {
        if ("user_not_found" in json) return Lectura.NoExiste
        val datos = objeto(json)?.hijo("data") ?: return Lectura.SinDatos
        val r = arma(datos.hijo("user"), datos.hijo("stats"), null)
        // En la sala, 2 es al aire y 4 es terminado.
        return if (r is Lectura.Ok) Lectura.Ok(r.perfil.copy(enVivo = datos.hijo("liveRoom")?.numero("status") == 2L)) else r
    }

    /** Junta la ficha completa con el aviso de si está en vivo. */
    fun junta(pagina: Lectura, live: Lectura): Lectura = when {
        pagina is Lectura.Ok && live is Lectura.Ok -> Lectura.Ok(pagina.perfil.copy(enVivo = live.perfil.enVivo))
        pagina is Lectura.Ok -> pagina
        live is Lectura.Ok -> live
        pagina == Lectura.NoExiste || live == Lectura.NoExiste -> Lectura.NoExiste
        else -> Lectura.SinDatos
    }

    fun limpiaUsuario(t: String): String = t.trim()
        .replace(Regex("^(https?://)?(www\\.|m\\.)?tiktok\\.com/", RegexOption.IGNORE_CASE), "")
        .substringBefore('?').substringBefore('/').removePrefix("@")
        .filter { it.isLetterOrDigit() || it == '.' || it == '_' }.lowercase()

    private fun arma(u: JsonObject?, s: JsonObject?, respaldo: JsonObject?): Lectura {
        if (u == null || s == null) return Lectura.SinDatos
        fun n(vararg claves: String): Long? = claves.firstNotNullOfOrNull { s.numero(it) ?: respaldo?.numero(it) }
        val usuario = u.texto("uniqueId")
        val seguidores = n("followerCount")
        // Sin estos dos no hay ficha: mejor decirlo que mostrar ceros.
        if (usuario.isEmpty() || seguidores == null) return Lectura.SinDatos
        return Lectura.Ok(Perfil(
            usuario = usuario, nombre = u.texto("nickname").ifBlank { usuario },
            foto = listOf("avatarLarger", "avatarMedium", "avatarThumb").map { u.texto(it) }.firstOrNull { it.startsWith("https://") }.orEmpty(),
            biografia = u.texto("signature"), enlace = u.hijo("bioLink")?.texto("link").orEmpty(),
            verificada = u.si("verified"), privada = u.si("privateAccount") || u.si("secret"),
            seguidores = seguidores, siguiendo = n("followingCount") ?: 0,
            meGusta = n("heartCount", "heart"), videos = n("videoCount"),
            creadaMs = (u.numero("createTime") ?: 0) * 1000))
    }

    private val NO_EXISTE = setOf(10202L, 10221L, 10222L, 10223L)
    private fun objeto(t: String): JsonObject? = try { JsonParser.parseString(t) as? JsonObject } catch (_: RuntimeException) { null }
}

internal fun JsonObject.hijo(clave: String): JsonObject? = get(clave) as? JsonObject
internal fun JsonElement?.comoTexto(): String = if (this != null && isJsonPrimitive) asString else ""
internal fun JsonObject.texto(clave: String): String = get(clave).comoTexto()
internal fun JsonObject.numero(clave: String): Long? = texto(clave).toBigDecimalOrNull()?.toLong()
internal fun JsonObject.si(clave: String): Boolean = texto(clave) == "true"
