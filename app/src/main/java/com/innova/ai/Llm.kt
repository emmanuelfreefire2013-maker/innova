package com.innova.ai

import android.content.Context
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Un solo motor cargado a la vez (la memoria del teléfono es limitada). */
object Llm {
    private var engine: Engine? = null
    private var key = ""
    private val lock = Mutex()

    private fun load(ctx: Context, m: ModelInfo, vision: Boolean): Engine {
        val k = m.path + vision
        engine?.let { if (k == key) return it; it.close(); engine = null }
        fun build(b: Backend) = Engine(EngineConfig(
            modelPath = m.path, backend = b,
            visionBackend = if (vision) b else null,
            cacheDir = ctx.cacheDir.path
        )).also { e ->
            try { e.initialize() } catch (t: Throwable) { e.close(); throw t }
        }
        val e = runCatching { build(Backend.GPU()) }.getOrElse { build(Backend.CPU()) }
        engine = e; key = k
        return e
    }

    suspend fun ask(
        ctx: Context, model: ModelInfo, system: String, prompt: String,
        temperature: Double = 0.7, image: String? = null, onText: (String) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val config = ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = temperature)
            )
            load(ctx, model, image != null).createConversation(config).use { c ->
                val out = StringBuilder()
                val flow = if (image == null) c.sendMessageAsync(prompt)
                else c.sendMessageAsync(Contents.of(Content.ImageFile(image), Content.Text(prompt)))
                flow.collect { out.append(it.toString()); onText(out.toString()) }
                out.toString()
            }
        }
    }
}
