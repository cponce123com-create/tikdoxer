package pe.pisanucas.tikdoxer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import pe.pisanucas.tikdoxer.datos.FichaDiaria
import pe.pisanucas.tikdoxer.datos.Importacion
import pe.pisanucas.tikdoxer.nucleo.*

private enum class Seccion(val titulo: String, val icono: ImageVector) {
    FICHA("Ficha", Icons.Filled.Person), LIVES("Lives", Icons.Filled.DateRange), SEGUIDORES("Seguidores", Icons.Filled.Favorite), ARCHIVO("Archivo", Icons.Filled.Add)
}

private val ES = Locale("es", "PE")

@Composable
fun App(m: Modelo) {
    val usuario by m.usuario.collectAsStateWithLifecycle()
    val ocupado by m.ocupado.collectAsStateWithLifecycle()
    val aviso by m.aviso.collectAsStateWithLifecycle()
    if (usuario.isEmpty()) { Bienvenida(ocupado, aviso, m::busca); return }

    var seccion by rememberSaveable { mutableStateOf(Seccion.FICHA) }
    val fichas by m.fichas.collectAsStateWithLifecycle()
    val lives by m.lives.collectAsStateWithLifecycle()
    val movimientos by m.movimientos.collectAsStateWithLifecycle()
    val importaciones by m.importaciones.collectAsStateWithLifecycle()
    val secciones by m.secciones.collectAsStateWithLifecycle()
    // Algunos celulares no reconocen el tipo del ZIP: se acepta cualquiera y la app comprueba el contenido.
    val abre = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(m::importa) }
    val elige = { abre.launch(arrayOf("*/*")) }

    val foco = LocalFocusManager.current
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(seccion) { foco.clearFocus(); teclado?.hide() }
    Scaffold(
        containerColor = Color3.Fondo,
        bottomBar = {
            NavigationBar(containerColor = Color3.Tarjeta) {
                Seccion.entries.forEach { s -> NavigationBarItem(s == seccion, { if (s != seccion) { seccion = s; m.cierraAviso() } }, { Icon(s.icono, null) }, label = { Text(s.titulo, maxLines = 1) }) }
            }
        }
    ) { margen ->
        LazyColumn(Modifier.fillMaxSize().padding(margen), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (seccion == Seccion.FICHA) "@$usuario" else seccion.titulo, Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Black)
                    if (ocupado) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    else if (seccion == Seccion.FICHA) IconButton({ m.busca(usuario) }) { Icon(Icons.Filled.Refresh, "Actualizar la ficha") }
                }
            }
            aviso?.let { a -> item { Cartel(a, m::cierraAviso) } }
            when (seccion) {
                Seccion.FICHA -> ficha(fichas)
                Seccion.LIVES -> lives(lives, elige)
                Seccion.SEGUIDORES -> seguidores(movimientos, importaciones, elige)
                Seccion.ARCHIVO -> archivo(importaciones, secciones, ocupado, elige, m::borraTodo)
            }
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

// ---------- Ficha ----------

private fun LazyListScope.ficha(fichas: List<FichaDiaria>) {
    val f = fichas.lastOrNull() ?: return
    item {
        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AsyncImage(f.foto, null, Modifier.size(80.dp).clip(CircleShape).background(Color3.Borde).border(3.dp, if (f.enVivo) Color3.Coral else Color3.Lima, CircleShape))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(f.nombre, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (f.enVivo) Etiqueta("En vivo", Color3.Coral)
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

// ---------- Lives ----------

private fun LazyListScope.lives(lives: List<Live>, alElegir: () -> Unit) {
    if (lives.isEmpty()) { item { Vacio("Aquí verás tus días, horas y ganancias en vivo", "Salen del archivo oficial que TikTok te entrega.", alElegir) }; return }
    item {
        var dias by rememberSaveable { mutableIntStateOf(30) }
        var periodo by rememberSaveable { mutableStateOf(Periodo.SEMANA) }
        val r = remember(lives, dias, periodo) {
            val zona = ZoneId.systemDefault()
            resumeLives(lives, if (dias == 0) 0 else LocalDate.now(zona).minusDays(dias - 1L).atStartOfDay(zona).toInstant().toEpochMilli(), periodo, zona)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to "7 días", 30 to "30 días", 90 to "90 días", 0 to "Todo").forEach { (d, t) -> FilterChip(dias == d, { dias = d }, { Text(t) }) }
            }
            if (r.cuantos == 0) Tarjeta { Text("Sin lives en este período. Tu último live guardado es del ${Formato.fecha(lives.last().inicioMs)}.") }
            else {
                Tarjeta {
                    Text("Tiempo en vivo", color = Color3.Suave, fontSize = 14.sp)
                    Text(Formato.tiempo(r.duraMs), color = Color3.Cielo, fontSize = 40.sp, fontWeight = FontWeight.Black)
                    Text("${r.cuantos} ${if (r.cuantos == 1) "live" else "lives"} en ${r.diasActivos} ${if (r.diasActivos == 1) "día" else "días"}", fontSize = 15.sp)
                }
                Tarjeta {
                    Text("Ganancia según TikTok", color = Color3.Suave, fontSize = 14.sp)
                    if (r.ganancias.isEmpty()) Text("El archivo no la trae", fontSize = 17.sp)
                    r.ganancias.forEach { (moneda, d) -> Text(Formato.dinero(d, moneda), color = Color3.Ambar, fontSize = 32.sp, fontWeight = FontWeight.Black) }
                    if ("" in r.ganancias) Text("El archivo no dice en qué unidad está. Compárala con tu saldo antes de tomarla como dinero.", color = Color3.Suave, fontSize = 14.sp)
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Dato("Vistas", Formato.numero(r.vistas), Color3.Texto, Modifier.weight(1f)); Dato("Donadores por live, sumados", Formato.numero(r.donadores), Color3.Texto, Modifier.weight(1f))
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
                    Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), (if (periodo == Periodo.MES) "" else "Semana del ") + it.desde.format(f), it.duraMs.toDouble()) } }, Color3.Cielo) { Formato.tiempo(it.toLong()) }
                    // Solo si hay una sola moneda: sumar dos distintas daría un número falso.
                    if (r.ganancias.size == 1 && r.ganancias.values.first() > 0) {
                        Text("Ganancia", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Barras(remember(r) { r.porTramo.map { Punto(it.desde.format(f), it.desde.format(f), it.ganancia) } }, Color3.Ambar) { Formato.dinero(it, r.ganancias.keys.first()) }
                    }
                }
            }
        }
    }
    item { Text("Todos tus lives", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    items(lives.asReversed(), key = { it.id }) { l ->
        Tarjeta {
            Text(l.titulo.ifBlank { "Live sin título" }, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(Formato.fecha(l.inicioMs, "EEE d MMM yyyy, h:mm a") + " · " + Formato.tiempo(l.duraMs), color = Color3.Suave, fontSize = 14.sp)
            val partes = listOfNotNull(l.vistas?.let { "${Formato.numero(it)} vistas" }, l.donadores?.let { "${Formato.numero(it)} donadores" }, l.ganancia?.let { Formato.dinero(it, l.moneda) })
            if (partes.isNotEmpty()) Text(partes.joinToString(" · "), fontSize = 14.sp)
        }
    }
}

// ---------- Seguidores ----------

private fun LazyListScope.seguidores(todos: List<Movimiento>, importaciones: List<Importacion>, alElegir: () -> Unit) {
    if (todos.isEmpty()) { item { Vacio("Aquí verás quién te sigue, quién se fue y quién volvió", "La lista sale del archivo oficial de TikTok.", alElegir) }; return }
    if (importaciones.count { it.conSeguidores } < 2) item { Cartel(Aviso("Ya tienes tu lista. Para saber quién se va y quién vuelve, agrega otro archivo más adelante, por ejemplo cada semana."), null) }
    item { ListaSeguidores(todos) }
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
        if (lista.isEmpty()) Text("Nadie por aquí.", color = Color3.Suave)
        lista.take(tope).forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("@${s.usuario}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(if (s.estado == Estado.SE_FUE) "Ya no estaba el ${Formato.fecha(s.cuandoMs)}" else "Te sigue desde el ${Formato.fecha(s.cuandoMs)}", color = Color3.Suave, fontSize = 14.sp)
                }
                when (s.estado) {
                    Estado.NUEVO -> Etiqueta("Nuevo", Color3.Lima); Estado.VOLVIO -> Etiqueta("Volvió", Color3.Ambar); Estado.SE_FUE -> Etiqueta("Se fue", Color3.Coral); Estado.SIGUE -> {}
                }
            }
        }
        if (lista.size > tope) OutlinedButton({ tope += 200 }, Modifier.fillMaxWidth().height(48.dp)) { Text("Ver más") }
        Text("Quien cambia su nombre de usuario aparece como que se fue y otro llegó: el archivo no trae cómo distinguirlo.", color = Color3.Suave, fontSize = 13.sp)
    }
}

// ---------- Archivo ----------

private fun LazyListScope.archivo(importaciones: List<Importacion>, secciones: List<String>, ocupado: Boolean, alElegir: () -> Unit, alBorrar: () -> Unit) {
    item {
        Tarjeta {
            Text("Cómo pedir tu archivo", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            listOf("En TikTok entra a Perfil, ☰, Ajustes y privacidad, Cuenta, Descargar tus datos.", "Elige todos los datos y el formato JSON.", "Cuando esté listo, descárgalo y agrégalo aquí. Sirve el ZIP tal cual.")
                .forEachIndexed { i, t -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("${i + 1}", color = Color3.Lima, fontWeight = FontWeight.Black, fontSize = 18.sp); Text(t, fontSize = 15.sp) } }
            Button(alElegir, Modifier.fillMaxWidth().height(52.dp), enabled = !ocupado, shape = RoundedCornerShape(14.dp)) { Text("Agregar archivo", fontWeight = FontWeight.Bold) }
            Text("La app solo lee tus lives y seguidores. Se salta los mensajes y no envía nada fuera del celular.", color = Color3.Suave, fontSize = 14.sp)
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
private fun Vacio(titulo: String, detalle: String, alElegir: () -> Unit) = Tarjeta {
    Text(titulo, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(detalle, color = Color3.Suave, fontSize = 15.sp)
    Button(alElegir, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text("Agregar archivo", fontWeight = FontWeight.Bold) }
    Text("¿Aún no lo tienes? Los pasos para pedirlo están en Archivo.", color = Color3.Suave, fontSize = 14.sp)
}
