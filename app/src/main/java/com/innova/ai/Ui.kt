@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.innova.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

private val Violet = Color(0xFF8B5CF6)
private val Cyan = Color(0xFF22D3EE)
private val Night = Color(0xFF0B0B14)
private val Card = Color(0xFF171726)

@Composable
fun App(vm: ChatViewModel, activity: MainActivity) {
    var screen by remember { mutableStateOf("chat") }
    var preview by remember { mutableStateOf<String?>(null) }
    var splash by rememberSaveable { mutableStateOf(true) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Cyan, background = Night, surface = Night)) {
        Surface(Modifier.fillMaxSize()) {
            Box {
                Aurora()
                Particles()
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val back = { activity.endVoice(); screen = "chat" }
                    BackHandler(screen != "chat" || preview != null) { if (preview != null) preview = null else back() }
                    val html = preview
                    if (html != null) Column {
                        TextButton({ preview = null }) { Text("← Cerrar vista previa") }
                        HtmlView(html, Modifier.fillMaxSize())
                    } else AnimatedContent(screen, label = "screen", transitionSpec = {
                        (fadeIn(tween(350)) + scaleIn(initialScale = .9f)) togetherWith (fadeOut(tween(200)) + scaleOut(targetScale = 1.08f))
                    }) { s ->
                        when (s) {
                            "models" -> Models(vm, activity, back)
                            "codex" -> Codex(vm, back)
                            "menu" -> Menu(vm, { screen = it }, back)
                            "voice" -> Voice(vm, activity, back)
                            else -> Chat(vm, activity, { screen = it }, { preview = it })
                        }
                    }
                }
                if (splash) Splash { splash = false }
            }
        }
    }
}

@Composable
private fun Aurora() {
    val t by rememberInfiniteTransition(label = "a").animateFloat(0f, 1f,
        infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "t")
    Canvas(Modifier.fillMaxSize()) {
        fun blob(c: Color, x: Float, y: Float) {
            val o = Offset(size.width * x, size.height * y)
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .22f), Color.Transparent), o, size.width), size.width, o)
        }
        blob(Violet, t, .1f); blob(Cyan, 1f - t, .9f)
    }
}

@Composable
private fun Orb(active: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "o").animateFloat(.9f, 1.12f,
        infiniteRepeatable(tween(if (active) 450 else 1800), RepeatMode.Reverse), label = "p")
    Box(Modifier.size(56.dp).scale(pulse).background(Brush.linearGradient(listOf(Violet, Cyan)), CircleShape)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) { Text(if (active) "◉" else "🎙", fontSize = 22.sp) }
}

@Composable
private fun Chat(vm: ChatViewModel, activity: MainActivity, go: (String) -> Unit, preview: (String) -> Unit) {
    var attach by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val list = rememberLazyListState()
    LaunchedEffect(vm.messages.size, vm.messages.lastOrNull()?.text?.length) {
        if (vm.messages.isNotEmpty()) list.scrollToItem(vm.messages.lastIndex, Int.MAX_VALUE / 2)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ go("menu") }) { Text("☰", fontSize = 22.sp) }
            Text(if (vm.temporary) "Temporal" else "Innova", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ go("voice"); activity.startVoice() }) { Text("Voz") }
            TextButton({ vm.newChat() }) { Text("Nuevo") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Mode.entries.forEach { FilterChip(vm.mode == it, { vm.mode = it }, { Text(it.label) }) }
            FilterChip(vm.web, { vm.web = !vm.web }, { Text("🌐 Web") })
            FilterChip(activity.handsFree, { activity.toggleHandsFree() }, { Text("👂 «Innova»") })
        }
        if (vm.messages.isEmpty()) Welcome(vm, activity, Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f), list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(vm.messages) { i, m -> Entrance { Bubble(vm, activity, i, m, preview) } }
        }
        AnimatedVisibility(vm.status.isNotEmpty()) { Text(vm.status, color = Cyan, fontSize = 12.sp) }
        vm.image?.let { Row(verticalAlignment = Alignment.CenterVertically) {
            Picture(it, Modifier.size(64.dp)); TextButton({ vm.image = null }) { Text("✕ Quitar") }
        } }
        vm.attachment?.let { AssistChip({ vm.attachment = null }, { Text("📄 ${it.first} ✕") }) }
        AnimatedVisibility(attach) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ attach = false; activity.camera() }, { Text("📷 Cámara") })
                AssistChip({ attach = false; activity.pickImage.launch("image/*") }, { Text("🖼 Imagen") })
                AssistChip({ attach = false; activity.pickFile.launch(arrayOf("*/*")) }, { Text("📄 Archivo") })
            }
        }
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ attach = !attach }) { Text("＋", fontSize = 24.sp) }
            OutlinedTextField(vm.draft, { vm.draft = it }, Modifier.weight(1f), placeholder = { Text("Escribe a Innova") },
                shape = RoundedCornerShape(28.dp), maxLines = 5)
            Spacer(Modifier.width(8.dp))
            when {
                vm.busy -> Button({ vm.stop() }) { Text("■") }
                vm.draft.isNotBlank() -> Button({
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val t = vm.draft.trim(); vm.draft = ""; vm.send(t)
                }) { Text("↑") }
                else -> Orb(activity.listening) { activity.listen() }
            }
        }
    }
}

@Composable
private fun Welcome(vm: ChatViewModel, activity: MainActivity, modifier: Modifier) {
    val cards = listOf<Pair<String, () -> Unit>>(
        "📷 Analizar una foto" to { vm.draft = "Describe esta imagen en detalle"; activity.camera() },
        "🔎 Investigar un tema" to { vm.mode = Mode.RESEARCH; vm.draft = "Investiga sobre " },
        "📄 Resumir un archivo" to { vm.draft = "Resume este archivo"; activity.pickFile.launch(arrayOf("*/*")) },
        "🎓 Ponme un examen" to { vm.mode = Mode.STUDY; vm.draft = "Hazme preguntas sobre " },
        "🌍 Traducir" to { vm.mode = Mode.TRANSLATE },
        "💻 Crear una web" to { vm.mode = Mode.CODE; vm.draft = "Crea una página HTML de " }
    )
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        val name = vm.store.userName
        val time = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches"
        }
        Spacer(Modifier.height(24.dp))
        Shimmer(if (name.isEmpty()) time else "$time, $name")
        Spacer(Modifier.height(16.dp))
        cards.forEachIndexed { i, (label, action) ->
            Entrance(i * 80) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).glow().clickable(onClick = action).padding(14.dp)) { Text(label) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bubble(vm: ChatViewModel, activity: MainActivity, index: Int, m: Msg, preview: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().animateContentSize(), horizontalArrangement = if (m.user) Arrangement.End else Arrangement.Start) {
        Column(if (m.user) Modifier.widthIn(max = 300.dp).background(Card, RoundedCornerShape(20.dp)).padding(14.dp) else Modifier.fillMaxWidth()) {
            m.image?.let { Picture(it, Modifier.size(200.dp)) }
            if (m.text.isEmpty()) Thinking()
            else {
                var body = m.text
                if (body.startsWith("<think>")) {
                    var open by remember { mutableStateOf(false) }
                    val thought = body.removePrefix("<think>").substringBefore("</think>")
                    body = body.substringAfter("</think>", "")
                    TextButton({ open = !open }) { Text(if (body.isEmpty()) "🧠 Pensando…" else "🧠 Ver razonamiento") }
                    AnimatedVisibility(open) { Text(thought.trim(), color = Color.Gray, fontSize = 13.sp) }
                }
                body.split("```").forEachIndexed { i, part ->
                    if (i % 2 == 0) { if (part.isNotBlank()) SelectionContainer { Text(rich(part.trim())) } }
                    else CodeBlock(part.substringBefore('\n').trim(), part.substringAfter('\n', ""), preview)
                }
            }
            if (!vm.busy && m.text.isNotEmpty()) FlowRow {
                if (m.user) TextButton({ vm.edit(index) }) { Text("✎ Editar", fontSize = 12.sp) }
                else {
                    TextButton({
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("r", m.text))
                    }) { Text("Copiar", fontSize = 12.sp) }
                    TextButton({ activity.read(m.text) }) { Text("🔊 Leer", fontSize = 12.sp) }
                    TextButton({
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, m.text), "Compartir"))
                    }) { Text("Compartir", fontSize = 12.sp) }
                    if (index == vm.messages.lastIndex) TextButton({ vm.regenerate() }) { Text("↻ Otra", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun Thinking() {
    val t = rememberInfiniteTransition(label = "d")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val s by t.animateFloat(.4f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse, StartOffset(i * 160)), label = "s")
            Box(Modifier.size(10.dp).scale(s).background(Cyan, CircleShape))
        }
    }
}

@Composable
private fun CodeBlock(lang: String, code: String, preview: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ext = mapOf("html" to "html", "python" to "py", "kotlin" to "kt", "javascript" to "js", "java" to "java",
        "css" to "css", "json" to "json")[lang.lowercase()] ?: "txt"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { it.write(code.toByteArray()) }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(Color.Black, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.ifEmpty { "código" }, color = Cyan, modifier = Modifier.weight(1f))
            TextButton({
                context.getSystemSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", code))
            }) { Text("Copiar") }
            TextButton({ save.launch("innova.$ext") }) { Text("Guardar") }
            if (ext == "html") TextButton({ preview(code) }) { Text("▶ Vista") }
        }
        SelectionContainer {
            Text(code, Modifier.horizontalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
    }
}

/** El HTML generado corre aislado: sin acceso a archivos ni a funciones de la app. */
@Composable
private fun HtmlView(html: String, modifier: Modifier, onError: (String) -> Unit = {}) {
    AndroidView(modifier = modifier, factory = { ctx ->
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) onError("línea ${m.lineNumber()}: ${m.message()}")
                    return true
                }
            }
        }
    }, update = { if (it.tag != html) { it.tag = html; it.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } },
        onRelease = { it.destroy() })
}

@Composable
private fun Models(vm: ChatViewModel, activity: MainActivity, back: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val context: Context = activity
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(back) { Text("← Volver") }
            Text("Modelos (.litertlm)", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Button({ activity.pickModel.launch(arrayOf("*/*")) }) { Text("Importar archivo") }
            OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Enlace https de descarga") })
            Button({ val u = url.trim(); vm.install { s, p -> s.download(u, p) }; url = "" }) { Text("Descargar") }
            Text(vm.status, color = Cyan)
        }
        itemsIndexed(vm.models) { _, m ->
            Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(12.dp)) {
                Text(m.name, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    key(version) {
                        Router.TAGS.forEach { tag -> FilterChip(tag in m.tags, { vm.store.toggleTag(m, tag); vm.models = vm.store.models(); version++ }, { Text(tag) }) }
                    }
                }
                TextButton({ vm.store.delete(m); vm.models = vm.store.models() }) { Text("Eliminar") }
            }
        }
        item {
            Text("Dispositivo", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            OutlinedButton({ context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }) { Text("Elegir como asistente") }
            OutlinedButton({ context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Activar control y modo Jugar") }
            OutlinedButton({ vm.store.forget() }) { Text("Borrar mi memoria") }
        }
    }
}

@Composable
private fun Codex(vm: ChatViewModel, back: () -> Unit) {
    var goal by remember { mutableStateOf("") }
    var hours by remember { mutableFloatStateOf(0.5f) }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(vm.codexRunning) { view.keepScreenOn = vm.codexRunning; onDispose { view.keepScreenOn = false } }
    DisposableEffect(Unit) { onDispose { vm.stopCodex() } }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TextButton(back) { Text("← Volver (detiene Codex)") }
        Text("Codex", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(goal, { goal = it }, Modifier.fillMaxWidth(), label = { Text("¿Qué construyo? (HTML)") })
        Text("Duración: ${"%.1f".format(hours)} h")
        Slider(hours, { hours = it }, valueRange = 0.1f..8f)
        Button({ if (vm.codexRunning) vm.stopCodex() else if (goal.isNotBlank()) vm.codex(goal, hours) }) {
            Text(if (vm.codexRunning) "Detener" else "Empezar")
        }
        Text(vm.codexLog.lines().takeLast(5).joinToString("\n"), color = Cyan, fontSize = 12.sp)
        if (vm.codexHtml.isNotEmpty()) HtmlView(vm.codexHtml, Modifier.weight(1f).fillMaxWidth()) { vm.consoleErrors += it }
    }
}
