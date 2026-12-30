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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.ui.text.style.TextOverflow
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
import pe.pisanucas.tikdoxer.datos.FichaDiaria
import pe.pisanucas.tikdoxer.datos.Importacion
import pe.pisanucas.tikdoxer.datos.Participante
import pe.pisanucas.tikdoxer.datos.Repositorio
import pe.pisanucas.tikdoxer.datos.ResumenCuenta
import pe.pisanucas.tikdoxer.datos.Sumado
import pe.pisanucas.tikdoxer.datos.Veces
import pe.pisanucas.tikdoxer.directo.EstadoRegistro
import pe.pisanucas.tikdoxer.directo.Fase
import pe.pisanucas.tikdoxer.nucleo.*

private enum class Seccion(val titulo: String, val icono: ImageVector) {
    PANEL("Panel", Icons.Filled.Home), FICHA("Ficha", Icons.Filled.Person), LIVES("Lives", Icons.Filled.DateRange), BATALLAS("Batallas", Icons.Filled.Star), GENTE("Gente", Icons.Filled.Favorite)
}

private val ES = Locale("es", "PE")

@Composable
fun App(m: Modelo) {
    val usuario by m.usuario.collectAsStateWithLifecycle()
    val ocupado by m.ocupado.collectAsStateWithLifecycle()
    val aviso by m.aviso.collectAsStateWithLifecycle()
    if (usuario.isEmpty()) { Bienvenida(ocupado, aviso) { m.agrega(it) }; return }

    var seccion by rememberSaveable { mutableStateOf(Seccion.PANEL) }
    var ajustes by rememberSaveable { mutableStateOf(false) }
    /** Número del live que se está mirando de cerca, o vacío. */
    var sala by rememberSaveable { mutableStateOf("") }
    var agregando by rememberSaveable { mutableStateOf(false) }
    /** 0 es Ranking y 1 Seguidores: se recuerda al pasar de una cuenta a otra. */
    var enGente by rememberSaveable { mutableIntStateOf(0) }
    val cuentas by m.cuentas.collectAsStateWithLifecycle()
    val panel by m.panel.collectAsStateWithLifecycle()
    val dias by m.dias.collectAsStateWithLifecycle()
    val registrar by m.registrar.collectAsStateWithLifecycle()
    val registro by m.registro.collectAsStateWithLifecycle()

    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { m.registra(true) }
    // El registro funciona aunque se niegue el permiso: solo no se ve el aviso.
    val prende = { if (Build.VERSION.SDK_INT >= 33) permiso.launch(Manifest.permission.POST_NOTIFICATIONS) else m.registra(true) }
    LaunchedEffect(Unit) { if (registrar) prende() }
    val sinFrenos = sinFrenosDeBateria()

    val foco = LocalFocusManager.current
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(seccion, ajustes) { foco.clearFocus(); teclado?.hide() }
    BackHandler(ajustes || sala.isNotEmpty() || seccion != Seccion.PANEL) { if (sala.isNotEmpty()) sala = "" else if (ajustes) ajustes = false else seccion = Seccion.PANEL }
    if (agregando) Agregar(ocupado, aviso, { m.agrega(it) { agregando = false } }) { agregando = false; m.cierraAviso() }

    Scaffold(
        containerColor = Color3.Fondo,
        bottomBar = {
            NavigationBar(containerColor = Color3.Tarjeta) {
                Seccion.entries.forEach { s -> NavigationBarItem(s == seccion && !ajustes, { if (s != seccion || ajustes || sala.isNotEmpty()) { seccion = s; ajustes = false; sala = ""; m.cierraAviso() } }, { Icon(s.icono, null) }, label = { Text(s.titulo, maxLines = 1, fontSize = 12.sp) }) }
            }
        }
    ) { margen ->
        // Cada pantalla tiene su propia posición: al cambiar se empieza desde arriba.
        key(seccion, ajustes, sala, usuario) { LazyColumn(Modifier.fillMaxSize().padding(margen), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (ajustes || sala.isNotEmpty()) IconButton({ if (sala.isNotEmpty()) sala = "" else ajustes = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                    Text(when { ajustes -> "Ajustes"; sala.isNotEmpty() -> "Un live"; seccion == Seccion.PANEL -> "Mis cuentas"; else -> seccion.titulo }, Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Black)
                    if (ocupado) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    else if (seccion.ordinal <= 1 && !ajustes) IconButton({ m.actualiza() }) { Icon(Icons.Filled.Refresh, "Actualizar las fichas") }
                    if (!ajustes) IconButton({ ajustes = true; sala = ""; m.cierraAviso() }) { Icon(Icons.Filled.Settings, "Ajustes") }
                }
            }
            if (!agregando) aviso?.let { a -> item { Cartel(a, m::cierraAviso) } }
            // En las pantallas de una sola cuenta, arriba se elige cuál.
            if (!ajustes && sala.isEmpty() && seccion != Seccion.PANEL && cuentas.size > 1) item { Elegir(panel, usuario, registro, m::mira) }
            when {
                ajustes -> ajustes(m, registro, registrar, sinFrenos, prende, usuario)
                sala.isNotEmpty() -> item { DetalleLive(sala, m) }
                seccion == Seccion.PANEL -> panel(panel, dias, m, registro, registrar, sinFrenos, prende, { agregando = true }) { m.mira(it); seccion = Seccion.FICHA }
                seccion == Seccion.FICHA -> item { Ficha(m, registro[usuario]) }
                seccion == Seccion.LIVES -> item { Lives(m, dias) { sala = it } }
                seccion == Seccion.BATALLAS -> item { Batallas(m) }
                else -> item { Gente(m, dias, enGente) { enGente = it } }
            }
        } }
    }
}

@Composable
private fun Elegir(panel: List<ResumenCuenta>, elegida: String, registro: Map<String, EstadoRegistro>, alElegir: (String) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    panel.forEach { c ->
        FilterChip(c.usuario == elegida, { alElegir(c.usuario) }, { Text("@${c.usuario}", maxLines = 1) }, Modifier.height(44.dp),
            leadingIcon = { Foto(c.foto, 26, if (registro[c.usuario]?.enVivo == true) Color3.Coral else null) })
    }
}

@Composable
private fun Agregar(ocupado: Boolean, aviso: Aviso?, alAgregar: (String) -> Unit, alCerrar: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    var mia by rememberSaveable { mutableStateOf(false) }
    AlertDialog(alCerrar, { TextButton({ alAgregar(texto) }, enabled = !ocupado && mia && texto.isNotBlank()) { Text(if (ocupado) "Buscando" else "Agregar") } },
        dismissButton = { TextButton(alCerrar) { Text("Cancelar") } }, title = { Text("Agregar otra cuenta") }, containerColor = Color3.Tarjeta,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(texto, { texto = it }, label = { Text("Usuario") }, prefix = { Text("@") }, singleLine = true, enabled = !ocupado,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { mia = !mia }, verticalAlignment = Alignment.CenterVertically) { Checkbox(mia, { mia = it }); Text("Es mía o tengo permiso de su dueño", color = Color3.Texto, fontSize = 15.sp) }
                aviso?.let { Text(it.texto, color = if (it.malo) Color3.Coral else Color3.Cielo, fontSize = 15.sp) }
            }
        })
}

// ---------- Panel ----------

private enum class Metrica(val titulo: String, val color: Color, val valor: (ResumenCuenta) -> Long) {
    SEGUIDORES("Seguidores", Color3.Lima, { it.seguidores ?: 0 }), HORAS("Horas en vivo", Color3.Cielo, { it.duraMs }), MONEDAS("Monedas", Color3.Ambar, { it.monedas }), TAPS("Taps", Color3.Coral, { it.taps }), PUBLICO("Público", Color3.Texto, { it.pasaron })
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.panel(todas: List<ResumenCuenta>, dias: Int, m: Modelo, registro: Map<String, EstadoRegistro>, registrar: Boolean, sinFrenos: Boolean, prende: () -> Unit, alAgregar: () -> Unit, alAbrir: (String) -> Unit) {
    item { Registro(registro, registrar, sinFrenos, false, prende) { m.registra(false) } }
    item { Periodos(dias, m::periodo) }
    items(todas, key = { it.usuario }) { c ->
        val e = registro[c.usuario]
        Tarjeta(Modifier.clip(RoundedCornerShape(18.dp)).clickable { alAbrir(c.usuario) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Foto(c.foto, 52, if (e?.enVivo == true) Color3.Coral else Color3.Lima)
                Column(Modifier.weight(1f)) {
                    Text(c.nombre, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${c.usuario}", color = Color3.Suave, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(c.seguidores?.let(Formato::numero) ?: "Sin dato", color = Color3.Lima, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    Text(if (c.cambio == null) "seguidores" else "${Formato.cambio(c.cambio)} en el período", color = if ((c.cambio ?: 0) < 0) Color3.Coral else Color3.Suave, fontSize = 13.sp)
                }
            }
            if (e?.enVivo == true) Etiqueta(if (e.viendo > 0) "En vivo, ${Formato.numero(e.viendo)} viendo" else "En vivo", Color3.Coral)
            else if (e?.fase == Fase.ERROR || e?.fase == Fase.REINTENTANDO) Text(e.texto, color = Color3.Ambar, fontSize = 14.sp)
            Text(if (c.lives == 0) "Sin lives registrados en el período" else listOf(cuenta(c.lives.toLong(), "live"), Formato.tiempo(c.duraMs), cuenta(c.monedas, "moneda"), cuenta(c.taps, "tap")).joinToString(" · "), fontSize = 14.sp)
        }
    }
    item {
        if (todas.size < Repositorio.TOPE) OutlinedButton(alAgregar, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Agregar otra cuenta (${todas.size} de ${Repositorio.TOPE})", fontWeight = FontWeight.Bold) }
    }
    if (todas.size > 1) item {
        var que by rememberSaveable { mutableStateOf(Metrica.SEGUIDORES) }
        Tarjeta {
            Titulo("Compara tus cuentas")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Metrica.entries.forEach { x -> FilterChip(que == x, { que = x }, { Text(x.titulo) }) } }
            val orden = todas.sortedByDescending { que.valor(it) }
            orden.forEach { c -> val v = que.valor(c); Medida("@${c.usuario}", v, que.valor(orden.first()), que.color, if (que == Metrica.HORAS) Formato.tiempo(v) else Formato.numero(v)) }
        }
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
private fun Registro(todas: Map<String, EstadoRegistro>, encendido: Boolean, sinFrenos: Boolean, enAjustes: Boolean, alPrender: () -> Unit, alApagar: () -> Unit) {
    val c = LocalContext.current
    val vivos = todas.count { it.value.enVivo }
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(12.dp).background(if (!encendido) Color3.Suave else if (vivos > 0) Color3.Coral else Color3.Lima, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(if (!encendido) "Registro apagado" else "Registro automático", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(when {
                    !encendido -> "Tus próximos lives no se van a anotar."
                    vivos > 0 -> "Anotando ${cuenta(vivos.toLong(), "live")} ahora"
                    todas.isEmpty() -> "Encendiendo"
                    todas.size == 1 -> todas.values.first().texto.ifEmpty { "Conectando" }
                    else -> "Atento a los lives de tus ${todas.size} cuentas"
                }, color = Color3.Suave, fontSize = 15.sp)
            }
            Switch(encendido, { if (it) alPrender() else alApagar() })
        }
        if (encendido && !sinFrenos) {
            Text("Falta un permiso para que tu celular no cierre el registro por ahorrar batería.", fontSize = 15.sp)
            Button({ pideBateria(c) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Permitir en segundo plano", fontWeight = FontWeight.Bold) }
        }
        if (encendido && esXiaomi && enAjustes) {
            Text("En tu celular activa también el inicio automático de TikDoxer.", fontSize = 15.sp)
            OutlinedButton({ pideInicio(c) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Abrir inicio automático") }
        }
        if (enAjustes) Text("Solo usa los nombres de usuario, sin contraseñas. Para entrar a la señal del live se apoya en un servicio externo, Euler Stream, que recibe el número público del live.", color = Color3.Suave, fontSize = 14.sp)
    }
}

// ---------- Ficha ----------

@Composable
private fun Ficha(m: Modelo, e: EstadoRegistro?) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val fichas by m.fichas.collectAsStateWithLifecycle()
    val lives by m.lives.collectAsStateWithLifecycle()
    val f = fichas.lastOrNull() ?: return@Column
    if (e?.enVivo == true) Tarjeta {
        var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(e.sala) { while (true) { ahora = System.currentTimeMillis(); delay(10_000) } }
        Etiqueta("En vivo ahora", Color3.Coral)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column { Text(Formato.tiempo((ahora - e.inicioMs).coerceAtLeast(0)), color = Color3.Cielo, fontSize = 26.sp, fontWeight = FontWeight.Black); Text("en vivo", color = Color3.Suave, fontSize = 14.sp) }
            if (e.viendo > 0) Column { Text(Formato.numero(e.viendo), color = Color3.Coral, fontSize = 26.sp, fontWeight = FontWeight.Black); Text("viendo", color = Color3.Suave, fontSize = 14.sp) }
        }
        if (e.rival.isNotEmpty()) Text("Batalla con ${e.rival}: ${Formato.numero(e.nuestros)} a ${Formato.numero(e.suyos)}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        if (e.fase != Fase.EN_VIVO && e.texto.isNotEmpty()) Text(e.texto, color = Color3.Ambar, fontSize = 14.sp)
    }
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Foto(f.foto, 80, if (e?.enVivo == true) Color3.Coral else Color3.Lima)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(f.nombre, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("@${f.usuario}", color = Color3.Suave, fontSize = 15.sp)
                if (f.verificada) Etiqueta("Verificada", Color3.Cielo)
                if (f.privada) Etiqueta("Privada", Color3.Suave)
            }
        }
        if (f.biografia.isNotBlank()) Text(f.biografia, color = Color3.Suave, fontSize = 15.sp)
        if (f.enlace.isNotBlank()) Text(f.enlace, color = Color3.Cielo, fontSize = 14.sp)
    }
    Tarjeta {
        Text("Seguidores", color = Color3.Suave, fontSize = 14.sp)
        Text(Formato.numero(f.seguidores), color = Color3.Lima, fontSize = 48.sp, fontWeight = FontWeight.Black)
        if (fichas.size > 1) {
            Linea(remember(fichas) { fichas.map { Punto("", Formato.fecha(it.vistaMs, "d MMM"), it.seguidores.toDouble()) } }, Color3.Lima) { Formato.numero(it.toLong()) }
            Text("${Formato.cambio(f.seguidores - fichas.first().seguidores)} desde el ${Formato.fecha(fichas.first().vistaMs, "d MMM")}", fontSize = 15.sp)
            val dias = remember(fichas) { fichas.zipWithNext { a, b -> Punto(Formato.fecha(b.vistaMs, "d MMM"), Formato.fecha(b.vistaMs, "EEEE d MMM").replaceFirstChar { it.uppercase() }, (b.seguidores - a.seguidores).toDouble()) }.takeLast(14) }
            val peor = dias.minBy { it.valor }; val mejor = dias.maxBy { it.valor }
            if (mejor.valor > 0) Renglon("Mejor día", "${mejor.corto} (${Formato.cambio(mejor.valor.toLong())})")
            if (peor.valor < 0) Renglon("Día que más perdiste", "${peor.corto} (${Formato.cambio(peor.valor.toLong())})")
        } else Text("Mañana empieza el gráfico: la app guarda el número una vez al día.", color = Color3.Suave, fontSize = 14.sp)
    }
    if (lives.isNotEmpty()) Tarjeta {
        val (esta, pasada) = remember(lives) { ZoneId.systemDefault().let { semanas(lives, LocalDate.now(it), it) } }
        Titulo("Tu semana")
        Comparado("En vivo", Formato.tiempo(esta.duraMs), Formato.tiempo(pasada.duraMs), esta.duraMs.compareTo(pasada.duraMs))
        Comparado("Lives", "${esta.lives}", "${pasada.lives}", esta.lives.compareTo(pasada.lives))
        Comparado("Monedas", Formato.numero(esta.monedas), Formato.numero(pasada.monedas), esta.monedas.compareTo(pasada.monedas))
        Comparado("Te siguieron en vivo", Formato.numero(esta.nuevos), Formato.numero(pasada.nuevos), esta.nuevos.compareTo(pasada.nuevos))
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Dato("Me gusta", f.meGusta?.let(Formato::numero) ?: "Sin dato", Color3.Coral, Modifier.weight(1f))
        Dato("Videos", f.videos?.let(Formato::numero) ?: "Sin dato", Color3.Cielo, Modifier.weight(1f))
    }
    Tarjeta {
        Renglon("Sigues a", Formato.numero(f.siguiendo))
        if (f.meGusta != null && f.videos != null && f.videos > 0) Renglon("Me gusta por video", Formato.numero(f.meGusta / f.videos))
        if (f.creadaMs > 0) Renglon("Cuenta creada", Formato.fecha(f.creadaMs))
        Renglon("Actualizado", Formato.fecha(f.vistaMs, "d MMM, h:mm a"))
    }
}

@Composable
private fun Comparado(nombre: String, ahora: String, antes: String, signo: Int) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(nombre, fontSize = 15.sp); Text("Semana pasada: $antes", color = Color3.Suave, fontSize = 13.sp) }
    Text(ahora, color = if (signo > 0) Color3.Lima else Color3.Texto, fontSize = 20.sp, fontWeight = FontWeight.Black)
}

// ---------- Lives ----------

@Composable
private fun Lives(m: Modelo, dias: Int, alAbrir: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val lives by m.lives.collectAsStateWithLifecycle()
    if (lives.isEmpty()) { Vacio("El próximo live se anota solo", "Aquí saldrán días, horas, público, monedas, regalos y preguntas de esta cuenta. No tienes que hacer nada: solo transmite con el registro encendido."); return@Column }
    var periodo by rememberSaveable { mutableStateOf(Periodo.SEMANA) }
    val r = remember(lives, dias, periodo) { resumeLives(lives, desde(dias), periodo, ZoneId.systemDefault()) }
    Periodos(dias, m::periodo)
    if (r.cuantos == 0) Tarjeta { Text("Sin lives en este período. El último live guardado es del ${Formato.fecha(lives.last().inicioMs)}.") }
    else {
        Tarjeta {
            Text("Tiempo en vivo", color = Color3.Suave, fontSize = 14.sp)
            Text(Formato.tiempo(r.duraMs), color = Color3.Cielo, fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text("${cuenta(r.cuantos.toLong(), "live")} en ${cuenta(r.diasActivos.toLong(), "día")}", fontSize = 15.sp)
        }
        Monedas(r.monedas, r.ganancias)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Dato("Personas que pasaron", Formato.numero(r.vistas), Color3.Texto, Modifier.weight(1f)); Dato("Por live", Formato.numero(r.vistas / r.cuantos), Color3.Texto, Modifier.weight(1f))
        }
        val horas by m.horas.collectAsStateWithLifecycle()
        val conHoras = horas.filter { it.minutos > 0 }
        if (conHoras.isNotEmpty()) Tarjeta {
            Titulo("Tus mejores horas")
            mejorHora(horas)?.let { Text("Te ve más gente a las ${hora(it.hora)}: ${Formato.numero(it.promedio.toLong())} personas en promedio.", color = Color3.Suave, fontSize = 15.sp) }
                ?: Text("Con unos lives más te diré cuál es tu mejor hora.", color = Color3.Suave, fontSize = 15.sp)
            Barras(remember(horas) { conHoras.map { Punto(hora(it.hora).substringBefore(' '), "A las ${hora(it.hora)}", it.promedio) } }, Color3.Coral) { "${Formato.numero(it.toLong())} personas en promedio" }
        }
        Tarjeta {
            Titulo("Tus días")
            r.mejorDia?.let { Text("Transmites más los ${it.getDisplayName(TextStyle.FULL, ES)}.", color = Color3.Suave, fontSize = 15.sp) }
            Barras(remember(r) { r.porDia.mapIndexed { i, v -> java.time.DayOfWeek.of(i + 1).let { d -> Punto(d.getDisplayName(TextStyle.SHORT, ES).take(3), d.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() }, v.toDouble()) } } }, Color3.Cielo) { Formato.tiempo(it.toLong()) }
        }
        if (dias != 1) Tarjeta {
            Titulo("Horas en vivo")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(periodo == Periodo.SEMANA, { periodo = Periodo.SEMANA }, { Text("Por semana") }); FilterChip(periodo == Periodo.MES, { periodo = Periodo.MES }, { Text("Por mes") })
            }
            val f = DateTimeFormatter.ofPattern(if (periodo == Periodo.MES) "MMM" else "d MMM", ES)
            fun largo(d: LocalDate) = if (periodo == Periodo.MES) d.format(DateTimeFormatter.ofPattern("MMMM", ES)).replaceFirstChar { it.uppercase() } else "Semana del " + d.format(f)
            Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), largo(it.desde), it.duraMs.toDouble()) } }, Color3.Cielo) { Formato.tiempo(it.toLong()) }
            if (r.monedas > 0) {
                Titulo("Monedas")
                Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), largo(it.desde), it.monedas.toDouble()) } }, Color3.Ambar) { Formato.numero(it.toLong()) }
            }
        }
        val regalos by m.regalos.collectAsStateWithLifecycle(); val origenes by m.origenes.collectAsStateWithLifecycle(); val palabras by m.palabras.collectAsStateWithLifecycle()
        Regalos(regalos); Origenes(origenes); Dichas(palabras)
    }
    Titulo("Todos los lives")
    var tope by rememberSaveable { mutableIntStateOf(20) }
    lives.asReversed().take(tope).forEach { UnLive(it) { alAbrir(it.id) } }
    if (lives.size > tope) OutlinedButton({ tope += 40 }, Modifier.fillMaxWidth().height(48.dp)) { Text("Ver más") }
}

private fun hora(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "a. m." else "p. m."}"

@Composable
private fun Monedas(n: Long, archivo: Map<String, Double> = emptyMap(), invitados: Long = 0) = Tarjeta {
    Text("Monedas en regalos", color = Color3.Suave, fontSize = 14.sp)
    Text(Formato.numero(n), color = Color3.Ambar, fontSize = 40.sp, fontWeight = FontWeight.Black)
    if (n > 0) {
        val d = dolares(n)
        Text("Entre ${Formato.dinero(d.start, "")} y ${Formato.dinero(d.endInclusive, "USD")} para ti, aprox.", fontSize = 15.sp)
        Text("Es una estimación: TikTok no publica cuánto paga por moneda. El monto exacto está en tu saldo de TikTok.", color = Color3.Suave, fontSize = 14.sp)
    }
    if (invitados > 0) Renglon("Regalos a tus invitados, aparte", Formato.numero(invitados))
    archivo.filter { it.value > 0 }.forEach { (moneda, d) -> Renglon("Ganancia en tu archivo", Formato.dinero(d, moneda)) }
}

@Composable
private fun Regalos(l: List<Sumado>) { if (l.isNotEmpty()) Tarjeta {
    Titulo("Regalos que recibes")
    l.take(8).forEach { g ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (g.dibujo.isNotEmpty()) AsyncImage(g.dibujo, null, Modifier.size(36.dp))
            Column(Modifier.weight(1f)) { Text(g.nombre.ifBlank { "Regalo" }, fontWeight = FontWeight.SemiBold, fontSize = 16.sp); Text("${cuenta(g.monedas.toLong(), "moneda")} cada uno", color = Color3.Suave, fontSize = 14.sp) }
            Column(horizontalAlignment = Alignment.End) { Text(Formato.numero(g.veces * g.monedas), color = Color3.Ambar, fontWeight = FontWeight.Black, fontSize = 18.sp); Text(cuenta(g.veces, "vez", "veces"), color = Color3.Suave, fontSize = 13.sp) }
        }
    }
} }

@Composable
private fun Origenes(l: List<Veces>) { if (l.isNotEmpty()) Tarjeta {
    Titulo("Por dónde entran")
    l.take(8).forEach { Medida(it.nombre, it.veces, l.first().veces, Color3.Cielo) }
} }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Dichas(l: List<Veces>) { if (l.isNotEmpty()) Tarjeta {
    Titulo("De qué hablan")
    Text("Palabras más repetidas en los comentarios.", color = Color3.Suave, fontSize = 15.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        l.forEach { Text("${it.nombre} ${Formato.numero(it.veces)}", Modifier.background(Color3.Borde, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 15.sp) }
    }
} }

@Composable
private fun UnLive(l: Live, alAbrir: () -> Unit) = Tarjeta(if (l.registrado) Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = alAbrir) else Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(l.titulo.ifBlank { Formato.fecha(l.inicioMs, "EEEE d 'de' MMMM").replaceFirstChar { it.uppercase() } }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        if (l.enCurso) Etiqueta("Ahora", Color3.Coral)
    }
    Text(Formato.fecha(l.inicioMs, if (l.titulo.isBlank()) "h:mm a" else "EEE d MMM yyyy, h:mm a") + " · " + Formato.tiempo(l.duraMs), color = Color3.Suave, fontSize = 14.sp)
    val partes = listOfNotNull(l.monedas?.let { cuenta(it, "moneda") }, l.donadores?.let { cuenta(it, "donador", "donadores") }, l.vistas?.let { cuenta(it, "persona") }, l.ganancia?.takeIf { it > 0 }?.let { Formato.dinero(it, l.moneda) })
    if (partes.isNotEmpty()) Text(partes.joinToString(" · "), fontSize = 14.sp)
    if (l.registrado) Text("Ver detalle", color = Color3.Cielo, fontSize = 14.sp)
}

@Composable
private fun DetalleLive(sala: String, m: Modelo) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val lives by m.lives.collectAsStateWithLifecycle()
    val l = lives.firstOrNull { it.id == sala } ?: return@Column
    val muestras by remember(sala) { m.muestrasDe(sala) }.collectAsStateWithLifecycle(emptyList())
    val gente by remember(sala) { m.participantesDe(sala) }.collectAsStateWithLifecycle(emptyList())
    val regalos by remember(sala) { m.regalosDe(sala) }.collectAsStateWithLifecycle(emptyList())
    val origenes by remember(sala) { m.origenesDe(sala) }.collectAsStateWithLifecycle(emptyList())
    val palabras by remember(sala) { m.palabrasDe(sala) }.collectAsStateWithLifecycle(emptyList())
    val preguntas by remember(sala) { m.preguntasDe(sala) }.collectAsStateWithLifecycle(emptyList())
    Tarjeta {
        if (l.enCurso) Etiqueta("En vivo ahora", Color3.Coral)
        if (l.titulo.isNotBlank()) Text(l.titulo, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(Formato.fecha(l.inicioMs, "EEEE d 'de' MMMM, h:mm a").replaceFirstChar { it.uppercase() }, color = Color3.Suave, fontSize = 15.sp)
        Text(Formato.tiempo(l.duraMs), color = Color3.Cielo, fontSize = 40.sp, fontWeight = FontWeight.Black)
        if (l.parcial) Text("El registro entró con el live ya empezado: los conteos son desde ese momento.", color = Color3.Ambar, fontSize = 14.sp)
    }
    if (muestras.size > 1) Tarjeta {
        Titulo("Público minuto a minuto")
        val pico = muestras.maxBy { it.viendo }
        Text("En promedio te vieron ${Formato.numero(muestras.map { it.viendo }.average().toLong())}. El mejor momento fue a las ${Formato.fecha(l.inicioMs + pico.minuto * 60_000L, "h:mm a")}, con ${Formato.numero(pico.viendo)}.", color = Color3.Suave, fontSize = 15.sp)
        Linea(remember(muestras) { muestras.map { Punto("", Formato.fecha(l.inicioMs + it.minuto * 60_000L, "h:mm a"), it.viendo.toDouble()) } }, Color3.Coral) { Formato.numero(it.toLong()) }
    }
    Monedas(l.monedas ?: 0, invitados = l.monedasInvitados)
    Tarjeta {
        Renglon("Personas que pasaron", Formato.numero(l.vistas ?: 0)); Renglon("Máximo al mismo tiempo", Formato.numero(l.pico ?: 0)); Renglon("Taps", Formato.numero(l.meGusta ?: 0))
        Renglon("Comentarios", Formato.numero(l.comentarios ?: 0)); Renglon("Compartidas", Formato.numero(l.compartidas ?: 0)); Renglon("Te siguieron", Formato.numero(l.nuevos ?: 0))
        if (l.puesto > 0) Renglon("Mejor puesto en rankings", "N.º ${Formato.numero(l.puesto)}")
    }
    Ranking(gente, emptyMap(), 5)
    Regalos(regalos); Origenes(origenes)
    if (preguntas.isNotEmpty()) Tarjeta {
        Titulo("Lo que te preguntaron")
        var tope by rememberSaveable { mutableIntStateOf(8) }
        preguntas.take(tope).forEach { q -> Column(Modifier.padding(vertical = 4.dp)) { Text(q.texto, fontSize = 16.sp); Text(q.nombre, color = Color3.Suave, fontSize = 14.sp) } }
        if (preguntas.size > tope) TextButton({ tope += 30 }) { Text("Ver más") }
    }
    Dichas(palabras)
}

// ---------- Batallas ----------

@Composable
private fun Batallas(m: Modelo) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val todas by m.batallas.collectAsStateWithLifecycle()
    if (todas.isEmpty()) { Vacio("Tus batallas se anotan solas", "Cuando esta cuenta tenga una en vivo, aquí saldrá contra quién fue, el marcador, si ganaste y quién aportó más."); return@Column }
    run {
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
    var tope by rememberSaveable { mutableIntStateOf(30) }
    todas.take(tope).forEach { b ->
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
    if (todas.size > tope) OutlinedButton({ tope += 60 }, Modifier.fillMaxWidth().height(48.dp)) { Text("Ver más") }
}

// ---------- Gente ----------

private enum class Orden(val titulo: String, val unidad: String, val color: Color, val valor: (Participante) -> Long) {
    MONEDAS("Monedas", "monedas", Color3.Ambar, { it.monedas }), TAPS("Taps", "taps", Color3.Coral, { it.taps }), COMENTARIOS("Comentarios", "comentarios", Color3.Cielo, { it.comentarios }),
    COMPARTIDAS("Compartidas", "veces", Color3.Lima, { it.compartidas }), FIELES("Los más fieles", "lives", Color3.Texto, { it.lives.toLong() })
}

@Composable
private fun Gente(m: Modelo, dias: Int, ve: Int, alVer: (Int) -> Unit) {
    val movimientos by m.movimientos.collectAsStateWithLifecycle()
    val gente by m.participantes.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Ranking", "Seguidores").forEachIndexed { i, t -> SegmentedButton(ve == i, { alVer(i) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) } }
        }
        if (ve == 1) { ListaSeguidores(movimientos); return@Column }
        Periodos(dias, m::periodo)
        if (gente.isEmpty()) Vacio("Tu gente sale aquí", "Quién da más taps, regala, comenta y vuelve a los lives de esta cuenta. Si ya transmitiste, prueba con otro período.")
        else Ranking(gente, remember(movimientos) { movimientos.associate { it.usuario to it.estado } }, 50)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ranking(gente: List<Participante>, estados: Map<String, Estado>, cuantos: Int) {
    if (gente.isEmpty()) return
    // En un solo live, «los más fieles» no dice nada: todos estuvieron una vez.
    val ordenes = Orden.entries.filter { it != Orden.FIELES || gente.any { g -> g.lives > 1 } }
    var orden by rememberSaveable { mutableStateOf(Orden.MONEDAS) }
    val o = if (orden in ordenes) orden else Orden.MONEDAS
    val lista = remember(gente, o) { gente.filter { o.valor(it) > 0 }.sortedByDescending { o.valor(it) } }
    Tarjeta {
        Titulo("Ranking de tu gente")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ordenes.forEach { x -> FilterChip(o == x, { orden = x }, { Text(x.titulo) }) } }
        if (lista.isEmpty()) Text("Nadie todavía en este período.", color = Color3.Suave, fontSize = 15.sp)
        lista.take(cuantos).forEachIndexed { i, p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", Modifier.widthIn(min = 20.dp), color = if (i < 3) Color3.Ambar else Color3.Suave, fontWeight = FontWeight.Black, fontSize = 16.sp)
                Foto(p.foto, 40)
                Column(Modifier.weight(1f)) {
                    Text(p.nombre, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${p.usuario}", color = Color3.Suave, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (estados[p.usuario]) {
                        null -> {}
                        Estado.NO_SIGUE -> Text("No te sigue", color = Color3.Ambar, fontSize = 13.sp)
                        Estado.SE_FUE -> Text("Dejó de seguirte", color = Color3.Coral, fontSize = 13.sp)
                        else -> Text("Te sigue", color = Color3.Lima, fontSize = 13.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) { Text(Formato.numero(o.valor(p)), color = o.color, fontWeight = FontWeight.Black, fontSize = 18.sp); Text(o.unidad, color = Color3.Suave, fontSize = 12.sp) }
            }
        }
        if (o == Orden.TAPS) Text("TikTok agrupa los taps y en lives muy llenos no los envía todos: sirve para comparar, no como número exacto.", color = Color3.Suave, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListaSeguidores(todos: List<Movimiento>) {
    var filtro by rememberSaveable { mutableStateOf<Estado?>(null) }
    var busca by rememberSaveable { mutableStateOf("") }
    var tope by rememberSaveable { mutableIntStateOf(100) }
    val lista = remember(todos, filtro, busca) { todos.filter { (if (filtro == null) it.estado != Estado.SE_FUE && it.estado != Estado.NO_SIGUE else it.estado == filtro) && it.usuario.contains(busca.trim().removePrefix("@"), true) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<Estado?, String>>(null to "Te siguen", Estado.NUEVO to "Nuevos", Estado.SE_FUE to "Se fueron", Estado.VOLVIO to "Volvieron", Estado.NO_SIGUE to "No te siguen").forEach { (e, t) ->
                val n = todos.count { if (e == null) it.estado != Estado.SE_FUE && it.estado != Estado.NO_SIGUE else it.estado == e }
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
                    Text(when { s.estado == Estado.NO_SIGUE -> "Participa y no te sigue. Visto el "; s.estado == Estado.SE_FUE -> "Ya no te seguía el "; s.enVivo && s.estado == Estado.SIGUE -> "Te sigue. Visto el "; else -> "Te sigue desde el " } + Formato.fecha(s.cuandoMs), color = Color3.Suave, fontSize = 14.sp)
                }
                when (s.estado) {
                    Estado.NUEVO -> Etiqueta("Nuevo", Color3.Lima); Estado.VOLVIO -> Etiqueta("Volvió", Color3.Ambar); Estado.SE_FUE -> Etiqueta("Se fue", Color3.Coral); Estado.NO_SIGUE -> Etiqueta("No te sigue", Color3.Suave); Estado.SIGUE -> {}
                }
            }
        }
        if (lista.size > tope) OutlinedButton({ tope += 200 }, Modifier.fillMaxWidth().height(48.dp)) { Text("Ver más") }
        Text("Son las personas que participan en tus lives: TikTok dice si te siguen cuando comentan o regalan. Si alguien deja de seguirte y no vuelve a tus lives, baja tu total, pero TikTok no da su nombre.", color = Color3.Suave, fontSize = 13.sp)
    }
}

// ---------- Ajustes ----------

private fun LazyListScope.ajustes(m: Modelo, registro: Map<String, EstadoRegistro>, registrar: Boolean, sinFrenos: Boolean, prende: () -> Unit, usuario: String) {
    item { Registro(registro, registrar, sinFrenos, true, prende) { m.registra(false) } }
    item {
        val siempre by m.siempre.collectAsStateWithLifecycle()
        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Titulo("Vigilar las 24 horas"); Text("Sigue atento con la pantalla apagada. Gasta más batería: conviene dejar el celular cargando.", color = Color3.Suave, fontSize = 15.sp) }
                Spacer(Modifier.width(12.dp)); Switch(siempre, m::vigilaSiempre)
            }
        }
    }
    item {
        val cuentas by m.cuentas.collectAsStateWithLifecycle()
        val ocupado by m.ocupado.collectAsStateWithLifecycle()
        var quita by remember { mutableStateOf("") }
        Tarjeta {
            Titulo("Tus cuentas")
            cuentas.forEach { u -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("@$u", Modifier.weight(1f), fontSize = 16.sp); TextButton({ quita = u }, enabled = !ocupado) { Text("Quitar", color = Color3.Coral) } } }
        }
        if (quita.isNotEmpty()) AlertDialog({ quita = "" }, { TextButton({ m.quita(quita); quita = "" }) { Text("Quitar y borrar", color = Color3.Coral) } }, dismissButton = { TextButton({ quita = "" }) { Text("Cancelar") } }, containerColor = Color3.Tarjeta,
            title = { Text("¿Quitar @$quita?") }, text = { Text("Se borra de este celular todo lo registrado de esa cuenta: fichas, lives, batallas y gente. No se puede deshacer. En TikTok no cambia nada.") })
    }
    item {
        val importaciones by m.importaciones.collectAsStateWithLifecycle(); val secciones by m.secciones.collectAsStateWithLifecycle(); val ocupado by m.ocupado.collectAsStateWithLifecycle()
        // Algunos celulares no reconocen el tipo del ZIP: se acepta cualquiera y la app comprueba el contenido.
        val abre = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(m::importa) }
        val copia = LocalClipboardManager.current
        Tarjeta {
            Titulo("Opcional: lives antiguos de @$usuario")
            Text("No hace falta para usar la app. Si algún día tienes el archivo de «Descargar tus datos» de TikTok, en formato JSON, agrégalo aquí. La app se salta tus mensajes y no lo envía a ningún lado.", color = Color3.Suave, fontSize = 15.sp)
            OutlinedButton({ abre.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().height(48.dp), enabled = !ocupado, shape = RoundedCornerShape(14.dp)) { Text("Agregar archivo") }
            importaciones.asReversed().forEach { Renglon(Formato.fecha(it.fechaMs), if (it.conSeguidores) "Con seguidores" else "Solo lives") }
            if (secciones.isNotEmpty()) TextButton({ copia.setText(AnnotatedString(secciones.joinToString("\n"))) }) { Text("Copiar los nombres de sus secciones") }
        }
    }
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
        Text("Tus cuentas de TikTok en números: crecimiento, lives, seguidores y ganancias.", color = Color3.Suave, fontSize = 17.sp, lineHeight = 24.sp)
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
    listOf(1 to "Hoy", 7 to "7 días", 30 to "30 días", 90 to "90 días", 0 to "Todo").forEach { (d, t) -> FilterChip(dias == d, { alCambiar(d) }, { Text(t) }) }
}

@Composable
private fun Titulo(t: String) = Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Foto(direccion: String, lado: Int, borde: Color? = null) = AsyncImage(direccion.ifEmpty { null }, null,
    Modifier.size(lado.dp).clip(CircleShape).background(Color3.Borde).then(if (borde != null) Modifier.border(2.dp, borde, CircleShape) else Modifier))

/** Una fila con su barra, para comparar cantidades de un vistazo. */
@Composable
private fun Medida(nombre: String, valor: Long, mayor: Long, color: Color, texto: String = Formato.numero(valor)) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row { Text(nombre, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(texto, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color3.Borde)) {
        Box(Modifier.fillMaxWidth(if (mayor > 0) (valor.toFloat() / mayor).coerceIn(0f, 1f) else 0f).fillMaxHeight().background(color, RoundedCornerShape(4.dp)))
    }
}

/** «1 regalo», «5 regalos». */
private fun cuenta(n: Long, una: String, varias: String = una + "s") = "${Formato.numero(n)} ${if (n == 1L) una else varias}"
