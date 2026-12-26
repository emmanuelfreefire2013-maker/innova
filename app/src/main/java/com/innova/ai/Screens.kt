package com.innova.ai

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val A = Color(0xFF8B5CF6)
private val B = Color(0xFF22D3EE)
private val C = Color(0xFFF472B6)

@Composable
private fun loop(ms: Int): State<Float> = rememberInfiniteTransition(label = "loop")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = "v")

/** Chispas que flotan por el fondo. */
@Composable
fun Particles() {
    val t by loop(20_000)
    Canvas(Modifier.fillMaxSize()) {
        repeat(45) { i ->
            val x = (i * 0.618f) % 1f
            val y = 1f - ((i * 0.137f + t * (1 + i % 3)) % 1f)
            val wobble = sin((t * 2 * PI + i).toFloat()) * 18f
            drawCircle(if (i % 2 == 0) B else C, 1.5f + i % 3, Offset(x * size.width + wobble, y * size.height), alpha = .35f)
        }
    }
}

@Composable
fun Splash(done: () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        delay(150)
        done()
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B14)), contentAlignment = Alignment.Center) {
        VoiceOrb(p.value, Modifier.size(260.dp).scale(.3f + p.value).graphicsLayer { rotationZ = p.value * 180f })
        Text("Innova", fontSize = 40.sp, fontWeight = FontWeight.Black, modifier = Modifier.alpha(p.value))
    }
}

/** Orbe de ondas que reacciona al volumen. */
@Composable
fun VoiceOrb(level: Float, modifier: Modifier) {
    val t by loop(4000)
    val l by animateFloatAsState(level, spring(dampingRatio = .4f), label = "l")
    Canvas(modifier) {
        val r = size.minDimension / 4
        listOf(A, B, C).forEachIndexed { k, color ->
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0..90) {
                val a = i / 90f * 2 * PI.toFloat()
                val wave = sin(a * (3 + k) + t * 2 * PI.toFloat() * (k + 1)) * r * (.08f + .25f * l)
                val d = r * (1f + .35f * l) + wave
                val x = center.x + cos(a) * d
                val y = center.y + sin(a) * d
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color, alpha = .45f)
        }
    }
}

/** Cada elemento entra deslizándose y apareciendo. */
@Composable
fun Entrance(wait: Int = 0, content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(wait.toLong()); p.animateTo(1f, spring(dampingRatio = .7f, stiffness = 300f)) }
    Box(Modifier.graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * 60f }) { content() }
}

@Composable
fun Shimmer(text: String) {
    val t by loop(3000)
    Text(text, style = TextStyle(
        brush = Brush.linearGradient(listOf(A, B, C, A), Offset(t * 900f, 0f), Offset(t * 900f + 900f, 200f), TileMode.Repeated),
        fontSize = 32.sp, fontWeight = FontWeight.Bold
    ))
}

/** Borde de colores en movimiento. */
@Composable
fun Modifier.glow(): Modifier {
    val t by loop(5000)
    val brush = Brush.linearGradient(listOf(A, B, C, A), Offset(t * 800f, 0f), Offset(t * 800f + 800f, 300f), TileMode.Repeated)
    val shape = RoundedCornerShape(18.dp)
    return clip(shape).background(Color(0xCC171726)).border(1.5.dp, brush, shape)
}

/** Negritas (**así**) y títulos (#). */
fun rich(text: String): AnnotatedString = buildAnnotatedString {
    text.lines().forEachIndexed { n, line ->
        if (n > 0) append("\n")
        if (line.startsWith("#")) withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp)) {
            append(line.trimStart('#', ' '))
        } else line.split("**").forEachIndexed { i, part ->
            if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
        }
    }
}

@Composable
fun Picture(path: String, modifier: Modifier) {
    val bmp = remember(path) {
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
    }
    if (bmp != null) Image(bmp, "Imagen adjunta", modifier.clip(RoundedCornerShape(14.dp)))
}

@Composable
fun Voice(vm: ChatViewModel, activity: MainActivity, back: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(back) { Text("✕ Salir del modo voz") }
        Spacer(Modifier.weight(1f))
        VoiceOrb(if (activity.listening) activity.level else if (vm.busy) .5f else .1f, Modifier.size(320.dp))
        Text(if (activity.listening) "Te escucho…" else if (vm.busy) "Pensando…" else "…", fontSize = 22.sp)
        Spacer(Modifier.weight(1f))
        Text(vm.spoken(vm.messages.lastOrNull()?.text.orEmpty()).takeLast(220))
    }
}

/** Historial, herramientas y personalización. */
@Composable
fun Menu(vm: ChatViewModel, go: (String) -> Unit, back: () -> Unit) {
    var chats by remember { mutableStateOf(vm.store.chats()) }
    var search by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf(vm.store.instructions) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TextButton(back) { Text("← Volver") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ go("models") }) { Text("Modelos") }
                Button({ go("codex") }) { Text("Codex") }
                OutlinedButton({ vm.newChat(temp = true); go("chat") }) { Text("Chat temporal") }
            }
            OutlinedTextField(instructions, { instructions = it; vm.store.instructions = it }, Modifier.fillMaxWidth(),
                label = { Text("¿Cómo quieres que te responda?") })
            Text("Recuerdo de ti: " + vm.store.facts().joinToString().ifEmpty { "nada todavía" }, color = B, fontSize = 13.sp)
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Buscar chats") })
        }
        items(chats.filter { it.second.contains(search, true) }, key = { it.first }) { (id, title) ->
            Row(Modifier.fillMaxWidth().glow().clickable { vm.open(id); go("chat") }.padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), maxLines = 1)
                TextButton({ vm.store.deleteChat(id); if (id == vm.chatId) vm.newChat(); chats = vm.store.chats() }) { Text("✕") }
            }
        }
    }
}
