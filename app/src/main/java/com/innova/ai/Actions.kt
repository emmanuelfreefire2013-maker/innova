package com.innova.ai

import android.app.*
import android.content.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.provider.AlarmClock
import android.speech.tts.TextToSpeech
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Actions {
    fun run(ctx: Context, cmd: Command): String = try { exec(ctx, cmd) } catch (e: Exception) { "No pude hacerlo: ${e.message}" }

    private fun start(ctx: Context, i: Intent) = ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun exec(ctx: Context, cmd: Command): String = when (cmd) {
        is Command.Alarm -> {
            start(ctx, Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, cmd.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, cmd.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "⏰ Alarma para las %02d:%02d".format(cmd.hour, cmd.minute)
        }
        is Command.Timer -> {
            start(ctx, Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, cmd.seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "⏳ Temporizador de ${cmd.seconds} segundos"
        }
        is Command.Reminder -> {
            Reminders.add(ctx, cmd.atMillis, cmd.text)
            "🔔 Te recordaré \"${cmd.text}\" el " + SimpleDateFormat("d 'de' MMMM 'a las' h:mm a", Locale("es")).format(Date(cmd.atMillis))
        }
        is Command.WhatsApp -> {
            val url = "https://wa.me/${cmd.phone ?: ""}?text=${Uri.encode(cmd.text)}"
            start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            "💬 Mensaje preparado en WhatsApp. Revísalo y pulsa enviar."
        }
        is Command.OpenApp -> if (openApp(ctx, cmd.name)) "📱 Abriendo ${cmd.name}" else "No encontré la app ${cmd.name}"
        is Command.Torch -> {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cm.setTorchMode(id, cmd.on)
            if (cmd.on) "🔦 Linterna encendida" else "🔦 Linterna apagada"
        }
        is Command.Tap -> control { it.tapText(cmd.label) }
        is Command.Swipe -> control { it.swipeDirection(cmd.direction) }
        Command.Back -> control { it.back() }
        Command.Home -> control { it.home() }
        is Command.Play -> {
            val service = ControlService.instance
            val pkg = findPackage(ctx, cmd.game)
            when {
                service == null -> needAccess(ctx)
                pkg == null -> "No encontré el juego ${cmd.game}"
                else -> { openApp(ctx, cmd.game); service.play(pkg, cmd.game); "🎮 Modo Jugar (experimental). Para detenerlo, sal del juego." }
            }
        }
    }

    private fun needAccess(ctx: Context): String {
        start(ctx, Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        return "Activa «Innova: control y modo Jugar» en Accesibilidad y repite la orden."
    }

    private fun control(block: (ControlService) -> Boolean): String {
        val s = ControlService.instance ?: return "Activa primero el servicio de accesibilidad en Ajustes de Innova."
        // Los toques se aplican a la app que esté delante: primero Innova se aparta.
        s.home()
        Handler(Looper.getMainLooper()).postDelayed({ block(s) }, 900)
        return "👆 Hecho"
    }

    private fun findPackage(ctx: Context, name: String): String? {
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        fun label(i: Int) = apps[i].loadLabel(pm).toString().lowercase()
        val n = name.lowercase()
        val index = apps.indices.firstOrNull { label(it) == n } ?: apps.indices.firstOrNull { n in label(it) }
        return index?.let { apps[it].activityInfo.packageName }
    }

    private fun openApp(ctx: Context, name: String): Boolean {
        val pkg = findPackage(ctx, name) ?: return false
        start(ctx, ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false)
        return true
    }
}

object Reminders {
    private fun prefs(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun add(c: Context, at: Long, text: String) {
        val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        prefs(c).edit().putString("$id", JSONObject().put("at", at).put("text", text).toString()).apply()
        schedule(c, id, at, text)
    }
    fun remove(c: Context, id: Int) = prefs(c).edit().remove("$id").apply()

    private fun schedule(c: Context, id: Int, at: Long, text: String) {
        val pi = PendingIntent.getBroadcast(c, id,
            Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val am = c.getSystemService(AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun restore(c: Context) = prefs(c).all.forEach { (k, v) ->
        val o = JSONObject(v as String)
        schedule(c, k.toInt(), o.getLong("at"), o.getString("text"))
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        val id = intent.getIntExtra("id", 0)
        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel("reminders", "Recordatorios", NotificationManager.IMPORTANCE_HIGH)
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        nm.createNotificationChannel(channel)
        nm.notify(id, Notification.Builder(context, "reminders").setSmallIcon(R.drawable.ic_app)
            .setContentTitle("Recordatorio").setContentText(text).setAutoCancel(true).build())
        Reminders.remove(context, id)

        val pending = goAsync()
        var tts: TextToSpeech? = null
        var finished = false
        val end = Runnable { if (!finished) { finished = true; tts?.shutdown(); pending.finish() } }
        val main = Handler(Looper.getMainLooper())
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("es", "US")
                main.postDelayed({ tts?.speak("Recuerda: $text", TextToSpeech.QUEUE_FLUSH, null, "r") }, 1500)
            }
        }
        main.postDelayed(end, 9000)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Reminders.restore(context)
    }
}
