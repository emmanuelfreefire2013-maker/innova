package com.innova.ai

import java.util.Calendar

sealed interface Command {
    data class Alarm(val hour: Int, val minute: Int) : Command
    data class Timer(val seconds: Int) : Command
    data class Reminder(val atMillis: Long, val text: String) : Command
    data class WhatsApp(val phone: String?, val text: String) : Command
    data class OpenApp(val name: String) : Command
    data class Torch(val on: Boolean) : Command
    data class Tap(val label: String) : Command
    data class Swipe(val direction: String) : Command
    data object Back : Command
    data object Home : Command
    data class Play(val game: String) : Command
}

/** Órdenes en español que se ejecutan al instante, sin gastar el modelo. */
object Commands {
    private const val TIME = """(\d{1,2})(?::(\d{2}))?\s*(a\.?\s?m\.?|p\.?\s?m\.?|de la mañana|de la tarde|de la noche)?"""

    private fun time(h: String, m: String, suffix: String): Pair<Int, Int>? {
        var hour = h.toInt()
        val minute = m.ifEmpty { "0" }.toInt()
        val s = suffix.lowercase().replace(".", "").replace(" ", "")
        if ((s == "pm" || s == "delatarde" || s == "delanoche") && hour < 12) hour += 12
        if ((s == "am" || s == "delamañana") && hour == 12) hour = 0
        return if (hour in 0..23 && minute in 0..59) hour to minute else null
    }

    fun parse(input: String, now: Long = System.currentTimeMillis()): Command? {
        val t = input.trim().trimEnd('.', '!').replace(Regex("^(?i)(oye )?innova[,:]?\\s*"), "")
        fun m(p: String) = Regex(p, RegexOption.IGNORE_CASE).matchEntire(t)?.groupValues

        m("""(?:pon|activa|crea|programa)(?:me)? (?:una )?alarma (?:a|para) las? $TIME""")?.let { g ->
            return time(g[1], g[2], g[3])?.let { Command.Alarm(it.first, it.second) }
        }
        m("""(?:pon|activa|crea)(?:me)? (?:un )?(?:temporizador|cronómetro) (?:de|por) (\d{1,4}) (segundos?|minutos?|horas?)""")?.let { g ->
            val unit = g[2].lowercase()
            val mult = if (unit.startsWith("seg")) 1 else if (unit.startsWith("min")) 60 else 3600
            return Command.Timer(g[1].toInt() * mult)
        }
        m("""recu[eé]rdame (?:en|dentro de) (\d{1,4}) (minutos?|horas?) (?:que |de )?(.+)""")?.let { g ->
            val mult = if (g[2].lowercase().startsWith("min")) 60_000L else 3_600_000L
            return Command.Reminder(now + g[1].toLong() * mult, g[3])
        }
        m("""recu[eé]rdame (mañana )?a las? $TIME (?:que |de )?(.+)""")?.let { g ->
            val (h, min) = time(g[2], g[3], g[4]) ?: return null
            val c = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, min)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (g[1].isNotEmpty() || timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
            }
            return Command.Reminder(c.timeInMillis, g[5])
        }
        m("""(?:env[ií]a|manda)(?:le)? (?:un )?(?:mensaje )?(?:por |de )?whatsapp(?: al? (\+?[\d ]{7,18}))?(?: que diga|:)? (.+)""")?.let { g ->
            return Command.WhatsApp(g[1].filter { it.isDigit() }.ifEmpty { null }, g[2])
        }
        m("""(enciende|prende|activa|apaga|desactiva) la linterna""")?.let {
            return Command.Torch(!it[1].lowercase().let { v -> v == "apaga" || v == "desactiva" })
        }
        m("""(?:juega|jugar)(?: a| al)? (.+)""")?.let { return Command.Play(it[1]) }
        m("""(?:abre|abrir) (?:la app |la aplicación )?(.+)""")?.let { return Command.OpenApp(it[1]) }
        m("""toca (?:en )?(.+)""")?.let { return Command.Tap(it[1]) }
        m("""desliza (?:hacia )?(arriba|abajo|izquierda|derecha)""")?.let { return Command.Swipe(it[1].lowercase()) }
        if (m("""(?:vuelve )?atr[aá]s""") != null) return Command.Back
        if (m("""(?:ve al |ir al )?inicio""") != null) return Command.Home
        return null
    }
}
