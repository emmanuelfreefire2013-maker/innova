package com.innova.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlinx.coroutines.*
import java.io.File
import kotlin.coroutines.resume

class ControlService : AccessibilityService() {
    companion object { var instance: ControlService? = null }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var game: Job? = null

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { game?.cancel() }
    override fun onDestroy() { instance = null; scope.cancel(); super.onDestroy() }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)

    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): Boolean {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build(), null, null)
    }
    fun tap(x: Float, y: Float) = stroke(x, y, x, y, 60)

    fun swipeDirection(d: String): Boolean {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        return when (d) {
            "arriba" -> stroke(w / 2, h * .75f, w / 2, h * .25f, 250)
            "abajo" -> stroke(w / 2, h * .25f, w / 2, h * .75f, 250)
            "izquierda" -> stroke(w * .85f, h / 2, w * .15f, h / 2, 250)
            else -> stroke(w * .15f, h / 2, w * .85f, h / 2, 250)
        }
    }

    fun tapText(label: String): Boolean {
        var node: AccessibilityNodeInfo? = rootInActiveWindow?.findAccessibilityNodeInfosByText(label)?.firstOrNull()
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private suspend fun screenshot(): Bitmap? = if (Build.VERSION.SDK_INT < 30) null else
        suspendCancellableCoroutine { cont ->
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val bmp = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        ?.copy(Bitmap.Config.ARGB_8888, false)
                    result.hardwareBuffer.close()
                    cont.resume(bmp)
                }
                override fun onFailure(errorCode: Int) { cont.resume(null) }
            })
        }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /** Ver pantalla -> modelo de visión -> gesto. Solo actúa mientras el juego está delante. */
    fun play(pkg: String, name: String) {
        game?.cancel()
        game = scope.launch {
            val store = Store(this@ControlService)
            val model = Router.pick(store.models(), "", Mode.AUTO, hasImage = true)
            if (model == null || Build.VERSION.SDK_INT < 30) { toast("Necesitas Android 11+ y un modelo con visión"); return@launch }
            delay(5000)
            val history = ArrayDeque<String>()
            val file = File(cacheDir, "frame.jpg")
            var steps = 0
            while (isActive && steps++ < 200 && rootInActiveWindow?.packageName == pkg) {
                val shot = screenshot() ?: break
                withContext(Dispatchers.IO) {
                    val small = Bitmap.createScaledBitmap(shot, shot.width / 2, shot.height / 2, true)
                    file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                }
                val answer = try {
                    Llm.ask(this@ControlService, model,
                        "Juegas a $name. Coordenadas de 0 a 1000. Responde SOLO una línea: TAP x y | SWIPE x1 y1 x2 y2 | WAIT. " +
                            "Nunca compres nada ni aceptes pagos.",
                        "Jugadas anteriores: ${history.joinToString("; ")}. ¿Siguiente?", 0.3, file.absolutePath)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { toast("Error: ${e.message}"); break }
                if (rootInActiveWindow?.packageName != pkg) break
                val action = Regex("""(TAP|SWIPE|WAIT)[\s\d]*""").find(answer.uppercase())?.value?.trim() ?: "WAIT"
                val n = Regex("""\d+""").findAll(action).map { it.value.toInt().coerceIn(0, 1000) / 1000f }.toList()
                if (action.startsWith("TAP") && n.size >= 2) tap(n[0] * shot.width, n[1] * shot.height)
                if (action.startsWith("SWIPE") && n.size >= 4)
                    stroke(n[0] * shot.width, n[1] * shot.height, n[2] * shot.width, n[3] * shot.height, 250)
                history.addLast(action); if (history.size > 8) history.removeFirst()
                delay(600)
            }
            toast("Modo Jugar detenido")
        }
    }
}
