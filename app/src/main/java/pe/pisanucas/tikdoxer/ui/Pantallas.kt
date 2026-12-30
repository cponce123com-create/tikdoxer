package pe.pisanucas.tikdoxer.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay
import pe.pisanucas.tikdoxer.datos.BatallaGuardada
import pe.pisanucas.tikdoxer.datos.Donador
import pe.pisanucas.tikdoxer.datos.FichaDiaria
import pe.pisanucas.tikdoxer.datos.Importacion
import pe.pisanucas.tikdoxer.directo.EstadoRegistro
import pe.pisanucas.tikdoxer.directo.Fase
import pe.pisanucas.tikdoxer.nucleo.*

private enum class Seccion(val titulo: String, val icono: ImageVector) {
    FICHA("Ficha", Icons.Filled.Person), LIVES("Lives", Icons.Filled.DateRange), BATALLAS("Batallas", Icons.Filled.Star), GENTE("Gente", Icons.Filled.Favorite)
}

private val ES = Locale("es", "PE")
private val PERIODOS = listOf(7 to "7 días", 30 to "30 días", 90 to "90 días", 0 to "Todo")

@Composable
fun App(m: Modelo) {
    val usuario by m.usuario.collectAsStateWithLifecycle()
    val ocupado by m.ocupado.collectAsStateWithLifecycle()
    val aviso by m.aviso.collectAsStateWithLifecycle()
    if (usuario.isEmpty()) { Bienvenida(ocupado, aviso, m::busca); return }

    var seccion by rememberSaveable { mutableStateOf(Seccion.FICHA) }
    var ajustes by rememberSaveable { mutableStateOf(false) }
    val fichas by m.fichas.collectAsStateWithLifecycle()
    val lives by m.lives.collectAsStateWithLifecycle()
    val batallas by m.batallas.collectAsStateWithLifecycle()
    val movimientos by m.movimientos.collectAsStateWithLifecycle()
    val importaciones by m.importaciones.collectAsStateWithLifecycle()
    val secciones by m.secciones.collectAsStateWithLifecycle()
    val donadores by m.donadores.collectAsStateWithLifecycle()
    val diasDonadores by m.diasDonadores.collectAsStateWithLifecycle()
    val registrar by m.registrar.collectAsStateWithLifecycle()
    val registro by m.registro.collectAsStateWithLifecycle()

    // Algunos celulares no reconocen el tipo del ZIP: se acepta cualquiera y la app comprueba el contenido.
    val abre = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(m::importa) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { m.registra(true) }
    // El registro funciona aunque se niegue el permiso: solo no se ve el aviso.
    val prende = { if (Build.VERSION.SDK_INT >= 33) permiso.launch(Manifest.permission.POST_NOTIFICATIONS) else m.registra(true) }
    LaunchedEffect(usuario) { if (registrar) prende() }
    val sinFrenos = sinFrenosDeBateria()

    val foco = LocalFocusManager.current
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(seccion, ajustes) { foco.clearFocus(); teclado?.hide() }
    BackHandler(ajustes) { ajustes = false }
    Scaffold(
        containerColor = Color3.Fondo,
        bottomBar = {
            NavigationBar(containerColor = Color3.Tarjeta) {
                Seccion.entries.forEach { s -> NavigationBarItem(s == seccion && !ajustes, { if (s != seccion || ajustes) { seccion = s; ajustes = false; m.cierraAviso() } }, { Icon(s.icono, null) }, label = { Text(s.titulo, maxLines = 1) }) }
            }
        }
    ) { margen ->
        // Cada pantalla tiene su propia posición: al cambiar se empieza desde arriba.
        key(seccion, ajustes) { LazyColumn(Modifier.fillMaxSize().padding(margen), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (ajustes) IconButton({ ajustes = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                    Text(if (ajustes) "Ajustes" else if (seccion == Seccion.FICHA) "@$usuario" else seccion.titulo, Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Black)
                    if (ocupado) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    else if (seccion == Seccion.FICHA && !ajustes) IconButton({ m.busca(usuario) }) { Icon(Icons.Filled.Refresh, "Actualizar la ficha") }
                    if (!ajustes) IconButton({ ajustes = true; m.cierraAviso() }) { Icon(Icons.Filled.Settings, "Ajustes") }
                }
            }
            aviso?.let { a -> item { Cartel(a, m::cierraAviso) } }
            if (ajustes) {
                item { Registro(registro, registrar, sinFrenos, true, prende) { m.registra(false) } }
                archivo(importaciones, secciones, ocupado, { abre.launch(arrayOf("*/*")) }, m::borraTodo)
            } else when (seccion) {
                Seccion.FICHA -> {
                    item { Registro(registro, registrar, sinFrenos, false, prende) { m.registra(false) } }
                    ficha(fichas, lives)
                }
                Seccion.LIVES -> lives(lives, m)
                Seccion.BATALLAS -> batallas(batallas)
                Seccion.GENTE -> item { Gente(donadores, diasDonadores, m::donadoresDe, movimientos) }
            }
        } }
    }
}

// ---------- Registro automático ----------

/** Vuelve a mirar al regresar de los ajustes del celular. */
@Composable
private fun sinFrenosDeBateria(): Boolean {
    val c = LocalContext.current
    fun mira() = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    var si by remember { mutableStateOf(mira()) }
    LifecycleResumeEffect(Unit) { si = mira(); onPauseOrDispose { } }
    return si
}

@SuppressLint("BatteryLife")
private fun pideBateria(c: Context) = abreAlguno(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}")), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

/** En Xiaomi, Redmi y POCO hay un permiso aparte de inicio automático. En los demás se abre la ficha de la app. */
private fun pideInicio(c: Context) = abreAlguno(c, Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))

private fun abreAlguno(c: Context, vararg i: Intent) { for (x in i) try { c.startActivity(x); return } catch (_: RuntimeException) { /* ese celular no tiene esa pantalla */ } }

private val esXiaomi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

@Composable
private fun Registro(e: EstadoRegistro, encendido: Boolean, sinFrenos: Boolean, enAjustes: Boolean, alPrender: () -> Unit, alApagar: () -> Unit) {
    val c = LocalContext.current
    val color = if (!encendido) Color3.Suave else if (e.enVivo) Color3.Coral else if (e.fase == Fase.ERROR || e.fase == Fase.REINTENTANDO) Color3.Ambar else Color3.Lima
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(if (!encendido) "Registro apagado" else if (e.enVivo) "En vivo: registrando" else "Registro automático", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                val detalle = when {
                    !encendido -> "Tus próximos lives no se van a anotar."
                    e.enVivo && e.fase == Fase.EN_VIVO -> ""
                    e.texto.isNotEmpty() -> e.texto
                    else -> "Encendiendo"
                }
                if (detalle.isNotEmpty()) Text(detalle, color = Color3.Suave, fontSize = 15.sp)
            }
            Switch(encendido, { if (it) alPrender() else alApagar() })
        }
        if (e.enVivo) {
            var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(e.sala) { while (true) { ahora = System.currentTimeMillis(); delay(10_000) } }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column { Text(Formato.tiempo((ahora - e.inicioMs).coerceAtLeast(0)), color = Color3.Cielo, fontSize = 26.sp, fontWeight = FontWeight.Black); Text("en vivo", color = Color3.Suave, fontSize = 14.sp) }
                if (e.viendo > 0) Column { Text(Formato.numero(e.viendo), color = Color3.Coral, fontSize = 26.sp, fontWeight = FontWeight.Black); Text("viendo", color = Color3.Suave, fontSize = 14.sp) }
            }
            if (e.rival.isNotEmpty()) Text("Batalla con ${e.rival}: ${Formato.numero(e.nuestros)} a ${Formato.numero(e.suyos)}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        } else if (encendido && !enAjustes) Text("Cuando transmitas, anota solo tus horas, regalos, donadores, batallas y seguidores.", color = Color3.Suave, fontSize = 15.sp)
        if (encendido && !sinFrenos) {
            Text("Falta un permiso para que tu celular no cierre el registro por ahorrar batería.", fontSize = 15.sp)
            Button({ pideBateria(c) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Permitir en segundo plano", fontWeight = FontWeight.Bold) }
        }
        if (encendido && esXiaomi && enAjustes) {
            Text("En tu celular activa también el inicio automático de TikDoxer.", fontSize = 15.sp)
            OutlinedButton({ pideInicio(c) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Abrir inicio automático") }
        }
        if (enAjustes) Text("Solo usa tu usuario, sin contraseña. Para entrar a la señal del live se apoya en un servicio externo, Euler Stream, que recibe el número público del live.", color = Color3.Suave, fontSize = 14.sp)
    }
}

// ---------- Ficha ----------

private fun LazyListScope.ficha(fichas: List<FichaDiaria>, lives: List<Live>) {
    val f = fichas.lastOrNull() ?: return
    item {
        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AsyncImage(f.foto, null, Modifier.size(80.dp).clip(CircleShape).background(Color3.Borde).border(3.dp, if (f.enVivo) Color3.Coral else Color3.Lima, CircleShape))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(f.nombre, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (f.verificada) Etiqueta("Verificada", Color3.Cielo)
                    if (f.privada) Etiqueta("Privada", Color3.Suave)
                }
            }
            if (f.biografia.isNotBlank()) Text(f.biografia, color = Color3.Suave, fontSize = 15.sp)
            if (f.enlace.isNotBlank()) Text(f.enlace, color = Color3.Cielo, fontSize = 14.sp)
        }
    }
    item {
        Tarjeta {
            Text("Seguidores", color = Color3.Suave, fontSize = 14.sp)
            Text(Formato.numero(f.seguidores), color = Color3.Lima, fontSize = 48.sp, fontWeight = FontWeight.Black)
            if (fichas.size > 1) {
                Linea(remember(fichas) { fichas.map { Punto("", Formato.fecha(it.vistaMs, "d MMM"), it.seguidores.toDouble()) } }, Color3.Lima) { Formato.numero(it.toLong()) }
                Text("${Formato.cambio(f.seguidores - fichas.first().seguidores)} desde el ${Formato.fecha(fichas.first().vistaMs, "d MMM")}", fontSize = 15.sp)
            } else Text("Mañana empieza el gráfico: la app guarda el número una vez al día.", color = Color3.Suave, fontSize = 14.sp)
        }
    }
    if (lives.isNotEmpty()) item {
        val (esta, pasada) = remember(lives) { ZoneId.systemDefault().let { semanas(lives, LocalDate.now(it), it) } }
        Tarjeta {
            Text("Tu semana", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Comparado("En vivo", Formato.tiempo(esta.duraMs), Formato.tiempo(pasada.duraMs), esta.duraMs.compareTo(pasada.duraMs))
            Comparado("Lives", "${esta.lives}", "${pasada.lives}", esta.lives.compareTo(pasada.lives))
            Comparado("Monedas", Formato.numero(esta.monedas), Formato.numero(pasada.monedas), esta.monedas.compareTo(pasada.monedas))
            Comparado("Te siguieron en vivo", Formato.numero(esta.nuevos), Formato.numero(pasada.nuevos), esta.nuevos.compareTo(pasada.nuevos))
        }
    }
    item {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Dato("Me gusta", f.meGusta?.let(Formato::numero) ?: "Sin dato", Color3.Coral, Modifier.weight(1f))
            Dato("Videos", f.videos?.let(Formato::numero) ?: "Sin dato", Color3.Cielo, Modifier.weight(1f))
        }
    }
    item {
        Tarjeta {
            Renglon("Sigues a", Formato.numero(f.siguiendo))
            if (f.meGusta != null && f.videos != null && f.videos > 0) Renglon("Me gusta por video", Formato.numero(f.meGusta / f.videos))
            if (f.creadaMs > 0) Renglon("Cuenta creada", Formato.fecha(f.creadaMs))
            Renglon("Actualizado", Formato.fecha(f.vistaMs, "d MMM, h:mm a"))
        }
    }
}

@Composable
private fun Comparado(nombre: String, ahora: String, antes: String, signo: Int) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(nombre, fontSize = 15.sp); Text("Semana pasada: $antes", color = Color3.Suave, fontSize = 13.sp) }
    Text(ahora, color = if (signo > 0) Color3.Lima else Color3.Texto, fontSize = 20.sp, fontWeight = FontWeight.Black)
}

// ---------- Lives ----------

private fun LazyListScope.lives(lives: List<Live>, m: Modelo) {
    if (lives.isEmpty()) { item { Vacio("Tu próximo live se anota solo", "Aquí saldrán tus días, horas, monedas y mejores donadores. No tienes que hacer nada: solo transmite con el registro encendido.") }; return }
    item {
        var dias by rememberSaveable { mutableIntStateOf(30) }
        var periodo by rememberSaveable { mutableStateOf(Periodo.SEMANA) }
        val r = remember(lives, dias, periodo) { resumeLives(lives, desde(dias), periodo, ZoneId.systemDefault()) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Periodos(dias) { dias = it }
            if (r.cuantos == 0) Tarjeta { Text("Sin lives en este período. Tu último live guardado es del ${Formato.fecha(lives.last().inicioMs)}.") }
            else {
                Tarjeta {
                    Text("Tiempo en vivo", color = Color3.Suave, fontSize = 14.sp)
                    Text(Formato.tiempo(r.duraMs), color = Color3.Cielo, fontSize = 40.sp, fontWeight = FontWeight.Black)
                    Text("${r.cuantos} ${if (r.cuantos == 1) "live" else "lives"} en ${r.diasActivos} ${if (r.diasActivos == 1) "día" else "días"}", fontSize = 15.sp)
                }
                Tarjeta {
                    Text("Monedas en regalos", color = Color3.Suave, fontSize = 14.sp)
                    Text(Formato.numero(r.monedas), color = Color3.Ambar, fontSize = 40.sp, fontWeight = FontWeight.Black)
                    if (r.monedas > 0) {
                        val d = dolares(r.monedas)
                        Text("Entre ${Formato.dinero(d.start, "")} y ${Formato.dinero(d.endInclusive, "USD")} para ti, aprox.", fontSize = 15.sp)
                        Text("Es una estimación: TikTok no publica cuánto paga por moneda. El monto exacto está en tu saldo de TikTok.", color = Color3.Suave, fontSize = 14.sp)
                    }
                    r.ganancias.filter { it.value > 0 }.forEach { (moneda, d) -> Renglon("Ganancia en tu archivo", Formato.dinero(d, moneda)) }
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Dato("Personas que pasaron", Formato.numero(r.vistas), Color3.Texto, Modifier.weight(1f)); Dato("Por live", Formato.numero(r.vistas / r.cuantos), Color3.Texto, Modifier.weight(1f))
                }
                Tarjeta {
                    Text("Tus días", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    r.mejorDia?.let { Text("Transmites más los ${it.getDisplayName(TextStyle.FULL, ES)}.", color = Color3.Suave, fontSize = 15.sp) }
                    Barras(remember(r) { r.porDia.mapIndexed { i, v -> java.time.DayOfWeek.of(i + 1).let { d -> Punto(d.getDisplayName(TextStyle.SHORT, ES).take(3), d.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() }, v.toDouble()) } } }, Color3.Cielo) { Formato.tiempo(it.toLong()) }
                }
                Tarjeta {
                    Text("Horas en vivo", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(periodo == Periodo.SEMANA, { periodo = Periodo.SEMANA }, { Text("Por semana") }); FilterChip(periodo == Periodo.MES, { periodo = Periodo.MES }, { Text("Por mes") })
                    }
                    val f = DateTimeFormatter.ofPattern(if (periodo == Periodo.MES) "MMM" else "d MMM", ES)
                    fun largo(d: LocalDate) = if (periodo == Periodo.MES) d.format(DateTimeFormatter.ofPattern("MMMM", ES)).replaceFirstChar { it.uppercase() } else "Semana del " + d.format(f)
                    Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), largo(it.desde), it.duraMs.toDouble()) } }, Color3.Cielo) { Formato.tiempo(it.toLong()) }
                    if (r.monedas > 0) {
                        Text("Monedas", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), largo(it.desde), it.monedas.toDouble()) } }, Color3.Ambar) { Formato.numero(it.toLong()) }
                    }
                }
            }
        }
    }
    item { Text("Todos tus lives", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    items(lives.asReversed(), key = { it.id }) { UnLive(it, m) }
}

@Composable
private fun UnLive(l: Live, m: Modelo) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    Tarjeta(if (l.registrado) Modifier.clip(RoundedCornerShape(18.dp)).clickable { abierto = !abierto } else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(l.titulo.ifBlank { Formato.fecha(l.inicioMs, "EEEE d 'de' MMMM").replaceFirstChar { it.uppercase() } }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (l.enCurso) Etiqueta("Ahora", Color3.Coral)
        }
        Text(Formato.fecha(l.inicioMs, if (l.titulo.isBlank()) "h:mm a" else "EEE d MMM yyyy, h:mm a") + " · " + Formato.tiempo(l.duraMs), color = Color3.Suave, fontSize = 14.sp)
        val partes = listOfNotNull(l.monedas?.let { cuenta(it, "moneda") }, l.donadores?.let { cuenta(it, "donador", "donadores") }, l.vistas?.let { cuenta(it, "persona") }, l.ganancia?.takeIf { it > 0 }?.let { Formato.dinero(it, l.moneda) })
        if (partes.isNotEmpty()) Text(partes.joinToString(" · "), fontSize = 14.sp)
        if (!l.registrado) return@Tarjeta
        if (!abierto) { Text("Ver detalle", color = Color3.Cielo, fontSize = 14.sp); return@Tarjeta }
        if (l.parcial) Text("El registro entró con el live ya empezado: los conteos son desde ese momento.", color = Color3.Ambar, fontSize = 14.sp)
        Renglon("Máximo al mismo tiempo", Formato.numero(l.pico ?: 0)); Renglon("Taps", Formato.numero(l.meGusta ?: 0)); Renglon("Te siguieron", Formato.numero(l.nuevos ?: 0))
        val mejores by remember(l.id) { m.mejores(l.id) }.collectAsStateWithLifecycle(emptyList())
        if (mejores.isNotEmpty()) Text("Quienes más donaron", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        mejores.forEachIndexed { i, a -> Persona(i + 1, a.nombre, a.usuario, a.foto, Formato.numero(a.monedas), "") }
    }
}

// ---------- Batallas ----------

private fun LazyListScope.batallas(todas: List<BatallaGuardada>) {
    if (todas.isEmpty()) { item { Vacio("Tus batallas se anotan solas", "Cuando tengas una en vivo, aquí saldrá contra quién fue, el marcador, si ganaste y quién aportó más.") }; return }
    item {
        val g = todas.count { it.resultado > 0 }; val p = todas.count { it.resultado < 0 }; val e = todas.size - g - p
        Tarjeta {
            Text("Has ganado", color = Color3.Suave, fontSize = 14.sp)
            Text("${g * 100 / todas.size} %", color = Color3.Lima, fontSize = 48.sp, fontWeight = FontWeight.Black)
            Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
                listOf(g to Color3.Lima, e to Color3.Suave, p to Color3.Coral).forEach { (n, c) -> if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(c)) }
            }
            Text(listOfNotNull(cuenta(g.toLong(), "ganada"), cuenta(p.toLong(), "perdida"), if (e > 0) cuenta(e.toLong(), "empate") else null).joinToString(" · "), fontSize = 15.sp)
        }
    }
    items(todas, key = { it.id }) { b ->
        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Contra ${b.rival}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (b.resultado > 0) Etiqueta("Ganaste", Color3.Lima) else if (b.resultado < 0) Etiqueta("Perdiste", Color3.Coral) else Etiqueta("Empate", Color3.Suave)
            }
            Text("${Formato.numero(b.nuestros)} a ${Formato.numero(b.suyos)}", fontSize = 24.sp, fontWeight = FontWeight.Black)
            if (b.figura.isNotBlank()) Text("Quien más aportó: ${b.figura}, ${cuenta(b.figuraPuntos, "punto")}", fontSize = 14.sp)
            val otras = todas.filter { it.rivalUsuario.isNotEmpty() && it.rivalUsuario == b.rivalUsuario }
            Text(Formato.fecha(b.cuandoMs, "EEE d MMM yyyy, h:mm a") + if (otras.size > 1) " · Contra esta cuenta vas ${otras.count { it.resultado > 0 }} a ${otras.count { it.resultado < 0 }}" else "", color = Color3.Suave, fontSize = 14.sp)
        }
    }
}

// ---------- Gente ----------

@Composable
private fun Gente(donadores: List<Donador>, dias: Int, alPeriodo: (Int) -> Unit, movimientos: List<Movimiento>) {
    var ve by rememberSaveable { mutableStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Donadores", "Seguidores").forEachIndexed { i, t -> SegmentedButton(ve == i, { ve = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) } }
        }
        if (ve == 1) { ListaSeguidores(movimientos); return@Column }
        Periodos(dias, alPeriodo)
        if (donadores.isEmpty()) Vacio("Tus donadores salen aquí", "Cada regalo de tus lives se suma a quien lo mandó. Si ya transmitiste, prueba con otro período.")
        else Tarjeta {
            Text("Quienes más te apoyan", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            donadores.forEachIndexed { i, d -> Persona(i + 1, d.nombre, d.usuario, d.foto, Formato.numero(d.monedas), "${cuenta(d.regalos, "regalo")} en ${cuenta(d.lives.toLong(), "live")}") }
        }
    }
}

@Composable
private fun Persona(puesto: Int, nombre: String, usuario: String, foto: String, valor: String, detalle: String) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text("$puesto", Modifier.widthIn(min = 20.dp), color = if (puesto <= 3) Color3.Ambar else Color3.Suave, fontWeight = FontWeight.Black, fontSize = 16.sp)
    AsyncImage(foto.ifEmpty { null }, null, Modifier.size(40.dp).clip(CircleShape).background(Color3.Borde))
    Column(Modifier.weight(1f)) {
        Text(nombre, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(detalle.ifEmpty { "@$usuario" }, color = Color3.Suave, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    Column(horizontalAlignment = Alignment.End) { Text(valor, color = Color3.Ambar, fontWeight = FontWeight.Black, fontSize = 18.sp); Text("monedas", color = Color3.Suave, fontSize = 12.sp) }
}

// ---------- Bienvenida ----------

@Composable
private fun Bienvenida(ocupado: Boolean, aviso: Aviso?, alBuscar: (String) -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    val foco = LocalFocusManager.current
    val teclado = LocalSoftwareKeyboardController.current
    // Sin esto el teclado queda abierto y tapa la ficha.
    val busca = { foco.clearFocus(); teclado?.hide(); alBuscar(texto) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(56.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            listOf(Color3.Cielo to 28, Color3.Coral to 48, Color3.Lima to 72).forEach { (c, h) -> Box(Modifier.size(18.dp, h.dp).background(c, RoundedCornerShape(5.dp))) }
        }
        Text("TikDoxer", fontSize = 44.sp, fontWeight = FontWeight.Black)
        Text("Tu cuenta de TikTok en números: crecimiento, lives, seguidores y ganancias.", color = Color3.Suave, fontSize = 17.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(texto, { texto = it }, Modifier.fillMaxWidth(), label = { Text("Tu usuario") }, prefix = { Text("@") }, singleLine = true, enabled = !ocupado,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { busca() }))
        Button({ busca() }, Modifier.fillMaxWidth().height(54.dp), enabled = !ocupado && texto.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
            if (ocupado) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp) else Text("Ver mi ficha", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        aviso?.let { Cartel(it, null) }
        Text("No pide contraseña. Todo se guarda solo en este celular.", color = Color3.Suave, fontSize = 14.sp)
    }
}

@Composable
private fun ListaSeguidores(todos: List<Movimiento>) {
    var filtro by rememberSaveable { mutableStateOf<Estado?>(null) }
    var busca by rememberSaveable { mutableStateOf("") }
    var tope by rememberSaveable { mutableIntStateOf(100) }
    val lista = remember(todos, filtro, busca) { todos.filter { (if (filtro == null) it.estado != Estado.SE_FUE else it.estado == filtro) && it.usuario.contains(busca.trim().removePrefix("@"), true) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<Estado?, String>>(null to "Te siguen", Estado.NUEVO to "Nuevos", Estado.SE_FUE to "Se fueron", Estado.VOLVIO to "Volvieron").forEach { (e, t) ->
                val n = todos.count { if (e == null) it.estado != Estado.SE_FUE else it.estado == e }
                FilterChip(filtro == e, { filtro = e; tope = 100 }, { Text("$t ${Formato.numero(n.toLong())}") })
            }
        }
        OutlinedTextField(busca, { busca = it; tope = 100 }, Modifier.fillMaxWidth(), label = { Text("Buscar usuario") }, singleLine = true)
        if (lista.isEmpty()) Text(if (todos.isEmpty()) "Aún no hay nadie. Se llena sola en tu próximo live." else "Nadie por aquí.", color = Color3.Suave)
        lista.take(tope).forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.nombre.ifBlank { "@${s.usuario}" }, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    if (s.nombre.isNotBlank()) Text("@${s.usuario}", color = Color3.Suave, fontSize = 14.sp)
                    Text(when { s.estado == Estado.SE_FUE -> "Ya no te seguía el "; s.enVivo && s.estado == Estado.SIGUE -> "Te sigue. Visto el "; else -> "Te sigue desde el " } + Formato.fecha(s.cuandoMs), color = Color3.Suave, fontSize = 14.sp)
                }
                when (s.estado) {
                    Estado.NUEVO -> Etiqueta("Nuevo", Color3.Lima); Estado.VOLVIO -> Etiqueta("Volvió", Color3.Ambar); Estado.SE_FUE -> Etiqueta("Se fue", Color3.Coral); Estado.SIGUE -> {}
                }
            }
        }
        if (lista.size > tope) OutlinedButton({ tope += 200 }, Modifier.fillMaxWidth().height(48.dp)) { Text("Ver más") }
        Text("Salen de lo que TikTok dice de cada persona mientras transmites. Si alguien deja de seguirte y no vuelve a tus lives, baja tu total, pero TikTok no da su nombre.", color = Color3.Suave, fontSize = 13.sp)
    }
}

// ---------- Ajustes ----------

private fun LazyListScope.archivo(importaciones: List<Importacion>, secciones: List<String>, ocupado: Boolean, alElegir: () -> Unit, alBorrar: () -> Unit) {
    item {
        Tarjeta {
            Text("Opcional: lives antiguos", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("No hace falta para usar la app. Solo sirve si quieres traer tus lives de antes, y TikTok puede tardar días en darte el archivo.", color = Color3.Suave, fontSize = 15.sp)
            listOf("En TikTok entra a Perfil, ☰, Ajustes y privacidad, Cuenta, Descargar tus datos.", "Elige todos los datos y el formato JSON.", "Cuando esté listo, descárgalo y agrégalo aquí. Sirve el ZIP tal cual.")
                .forEachIndexed { i, t -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("${i + 1}", color = Color3.Lima, fontWeight = FontWeight.Black, fontSize = 18.sp); Text(t, fontSize = 15.sp) } }
            OutlinedButton(alElegir, Modifier.fillMaxWidth().height(52.dp), enabled = !ocupado, shape = RoundedCornerShape(14.dp)) { Text("Agregar archivo", fontWeight = FontWeight.Bold) }
            Text("De ese archivo la app solo lee tus lives y seguidores. Se salta los mensajes y no lo envía a ningún lado.", color = Color3.Suave, fontSize = 14.sp)
        }
    }
    if (importaciones.isNotEmpty()) item { Tarjeta { Text("Archivos agregados", fontSize = 18.sp, fontWeight = FontWeight.Bold); importaciones.asReversed().forEach { Renglon(Formato.fecha(it.fechaMs), if (it.conSeguidores) "Con seguidores" else "Solo lives") } } }
    if (secciones.isNotEmpty()) item {
        val copia = LocalClipboardManager.current
        Tarjeta {
            Text("Qué trae tu archivo", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Solo nombres de secciones y campos, sin tus datos. Sirve para agregar más cosas a la app.", color = Color3.Suave, fontSize = 14.sp)
            OutlinedButton({ copia.setText(AnnotatedString(secciones.joinToString("\n"))) }, Modifier.height(48.dp)) { Text("Copiar lista") }
        }
    }
    item {
        var pregunta by remember { mutableStateOf(false) }
        TextButton({ pregunta = true }, enabled = !ocupado) { Text("Borrar todo y cambiar de cuenta", color = Color3.Coral) }
        if (pregunta) AlertDialog({ pregunta = false }, { TextButton({ pregunta = false; alBorrar() }) { Text("Borrar todo", color = Color3.Coral) } }, dismissButton = { TextButton({ pregunta = false }) { Text("Cancelar") } },
            title = { Text("¿Borrar todo?") }, text = { Text("Se pierden la ficha, los lives y las listas guardadas en este celular. No se puede deshacer.") })
    }
}

// ---------- Piezas ----------

@Composable
private fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) = Surface(modifier.fillMaxWidth(), RoundedCornerShape(18.dp), Color3.Tarjeta, Color3.Texto, border = BorderStroke(1.dp, Color3.Borde)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = contenido)
}

@Composable
private fun Dato(titulo: String, valor: String, color: Color, modifier: Modifier) = Tarjeta(modifier.fillMaxHeight()) {
    Text(titulo, color = Color3.Suave, fontSize = 14.sp); Text(valor, color = color, fontSize = 24.sp, fontWeight = FontWeight.Black)
}

@Composable
private fun Renglon(nombre: String, valor: String) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(nombre, color = Color3.Suave, fontSize = 15.sp); Text(valor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }

@Composable
private fun Etiqueta(texto: String, color: Color) = Text(texto, Modifier.background(color.copy(alpha = 0.16f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Cartel(a: Aviso, alCerrar: (() -> Unit)?) {
    val c = if (a.malo) Color3.Coral else Color3.Cielo
    Row(Modifier.fillMaxWidth().background(c.copy(alpha = 0.14f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(a.texto, Modifier.weight(1f), fontSize = 15.sp)
        alCerrar?.let { TextButton(it) { Text("Cerrar", color = c) } }
    }
}

@Composable
private fun Vacio(titulo: String, detalle: String) = Tarjeta { Text(titulo, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(detalle, color = Color3.Suave, fontSize = 15.sp) }

@Composable
private fun Periodos(dias: Int, alCambiar: (Int) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    PERIODOS.forEach { (d, t) -> FilterChip(dias == d, { alCambiar(d) }, { Text(t) }) }
}

/** «1 regalo», «5 regalos». */
private fun cuenta(n: Long, una: String, varias: String = una + "s") = "${Formato.numero(n)} ${if (n == 1L) una else varias}"
