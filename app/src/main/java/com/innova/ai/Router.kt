package com.innova.ai

enum class Mode(val label: String, val temperature: Double, val instruction: String) {
    AUTO("✨ Auto", 0.7, ""),
    FAST("⚡ Rápido", 0.5, "Responde breve y directo."),
    THINK("🧠 Razonar", 0.4, "Razona paso a paso y después da una conclusión clara."),
    CODE("💻 Código", 0.2, "Eres un programador experto. Entrega código completo en bloques con su lenguaje."),
    CREATIVE("🎨 Creativo", 1.0, "Sé imaginativo y original."),
    RESEARCH("🔎 Investigar", 0.3, "Escribe un informe ordenado: resumen, hallazgos y dudas abiertas. Usa solo la información dada y di de qué artículo sale cada dato."),
    STUDY("🎓 Estudiar", 0.5, "Eres un tutor. Explica poco a poco, haz una pregunta cada vez y corrige con cariño. No des la solución de golpe."),
    TRANSLATE("🌍 Traducir", 0.2, "Traduce al inglés si el texto está en español y al español si está en otro idioma, salvo que pidan otro. Devuelve solo la traducción.")
}

data class ModelInfo(val name: String, val path: String, val tags: Set<String>)

object Router {
    val TAGS = listOf("general", "rapido", "razonar", "codigo", "vision", "creativo")

    fun guessTags(file: String): Set<String> {
        val n = file.lowercase()
        val tags = mutableSetOf("general")
        if (listOf("coder", "code").any { it in n }) tags += "codigo"
        if (listOf("vl", "vision", "gemma-3n", "gemma3n", "gemma-4", "gemma4").any { it in n }) tags += "vision"
        if (listOf("r1", "think", "reason").any { it in n }) tags += "razonar"
        if (listOf("270m", "0.6b", "0_6b", "1b", "tiny", "mini").any { it in n }) tags += "rapido"
        return tags
    }

    fun classify(text: String, hasImage: Boolean): String {
        val t = text.lowercase()
        fun has(p: String) = Regex(p).containsMatchIn(t)
        return when {
            hasImage -> "vision"
            has("código|codigo|programa|html|python|kotlin|javascript|función|\\bapp\\b|script") -> "codigo"
            has("por qué|razona|analiza|calcula|demuestra|resuelve|compara") -> "razonar"
            has("cuento|poema|historia|inventa|imagina") -> "creativo"
            t.length < 60 -> "rapido"
            else -> "general"
        }
    }

    fun pick(models: List<ModelInfo>, text: String, mode: Mode, hasImage: Boolean = false): ModelInfo? {
        val want = if (hasImage) "vision" else when (mode) {
            Mode.FAST -> "rapido"
            Mode.THINK -> "razonar"
            Mode.CODE -> "codigo"
            Mode.CREATIVE -> "creativo"
            Mode.RESEARCH -> "razonar"
            Mode.STUDY, Mode.TRANSLATE -> "general"
            Mode.AUTO -> classify(text, false)
        }
        return models.firstOrNull { want in it.tags }
            ?: if (hasImage) null else models.firstOrNull { "general" in it.tags } ?: models.firstOrNull()
    }
}
