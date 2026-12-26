package com.innova.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Todo se guarda en el propio teléfono: modelos, memoria y chat. */
class Store(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("innova", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "models").apply { mkdirs() }

    var userName: String
        get() = prefs.getString("name", "") ?: ""
        set(v) = prefs.edit().putString("name", v).apply()

    fun facts(): List<String> = list("facts")
    fun addFact(f: String) = save("facts", (facts() + f).distinct().takeLast(200))
    fun forget() = prefs.edit().remove("facts").remove("name").apply()

    private fun list(key: String): List<String> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return List(a.length()) { a.getString(it) }
    }
    private fun save(key: String, v: List<String>) = prefs.edit().putString(key, JSONArray(v).toString()).apply()

    /** Aprende datos sencillos de lo que dices. */
    fun learn(text: String) {
        Regex("""me llamo ([\p{L}]+)""", RegexOption.IGNORE_CASE).find(text)?.let { userName = it.groupValues[1] }
        Regex("""^(?:recuerda que|no olvides que) (.+)""", RegexOption.IGNORE_CASE).find(text)?.let { addFact(it.groupValues[1]) }
        Regex("""(me gusta .+|vivo en .+|mi \p{L}+ favorit[oa] es .+)""", RegexOption.IGNORE_CASE).find(text)?.let { addFact(it.value) }
    }

    fun memoryPrompt() = buildString {
        if (userName.isNotEmpty()) append("El usuario se llama $userName. ")
        if (facts().isNotEmpty()) append("Datos que recuerdas: ${facts().takeLast(30).joinToString("; ")}. ")
    }

    var instructions: String
        get() = prefs.getString("instructions", "") ?: ""
        set(v) = prefs.edit().putString("instructions", v).apply()

    private val chatDir = File(ctx.filesDir, "chats").apply { mkdirs() }

    fun loadChat(id: String): List<Msg> = runCatching {
        val a = JSONArray(File(chatDir, id).readText())
        List(a.length()) {
            val o = a.getJSONObject(it)
            Msg(o.getBoolean("u"), o.getString("t"), o.optString("i").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    fun saveChat(id: String, m: List<Msg>) {
        if (m.isEmpty()) return
        val a = JSONArray()
        m.forEach { a.put(JSONObject().put("u", it.user).put("t", it.text).put("i", it.image ?: "")) }
        File(chatDir, id).writeText(a.toString())
    }

    /** (id, título), del más reciente al más antiguo. */
    fun chats(): List<Pair<String, String>> = (chatDir.listFiles() ?: emptyArray())
        .sortedByDescending { it.lastModified() }
        .map { it.name to (loadChat(it.name).firstOrNull()?.text?.take(60) ?: "Chat") }

    fun deleteChat(id: String) {
        loadChat(id).mapNotNull { it.image }.forEach { File(it).delete() }
        File(chatDir, id).delete()
    }

    fun models(): List<ModelInfo> = (dir.listFiles() ?: emptyArray())
        .filter { it.name.endsWith(".litertlm") }.sortedBy { it.name }
        .map { f -> ModelInfo(f.name, f.absolutePath, prefs.getStringSet("tags_${f.name}", null) ?: Router.guessTags(f.name)) }

    fun toggleTag(m: ModelInfo, tag: String) =
        prefs.edit().putStringSet("tags_${m.name}", if (tag in m.tags) m.tags - tag else m.tags + tag).apply()

    fun delete(m: ModelInfo) { File(m.path).delete() }

    private fun write(name: String, input: InputStream, total: Long, progress: (String) -> Unit) {
        val part = File(dir, "$name.part")
        try {
            var done = 0L; var last = 0L
            input.use { i -> part.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = i.read(buf); if (n < 0) break
                    o.write(buf, 0, n); done += n
                    if (done - last > 5_000_000) {
                        last = done
                        progress(if (total > 0) "${done * 100 / total}%" else "${done / 1_000_000} MB")
                    }
                }
            } }
            check(total <= 0 || done == total) { "Descarga incompleta" }
            check(part.renameTo(File(dir, name))) { "No se pudo guardar el modelo" }
        } finally { part.delete() }
    }

    fun import(uri: Uri, progress: (String) -> Unit) {
        var name = "modelo.litertlm"; var size = 0L
        ctx.contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                size = it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE))
            }
        }
        require(name.endsWith(".litertlm")) { "El archivo debe ser .litertlm" }
        write(File(name).name, ctx.contentResolver.openInputStream(uri)!!, size, progress)
    }

    fun download(url: String, progress: (String) -> Unit) {
        val name = url.substringBefore('?').substringAfterLast('/')
        require(url.startsWith("https://") && name.endsWith(".litertlm")) { "Usa un enlace https que termine en .litertlm" }
        val c = URL(url).openConnection() as HttpURLConnection
        check(c.responseCode == 200) { "El servidor respondió ${c.responseCode}" }
        write(name, c.inputStream, c.contentLengthLong, progress)
    }
}

/** Contexto de internet desde Wikipedia en español. */
fun webSearch(q: String): String = runCatching {
    val url = "https://es.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=3" +
        "&prop=extracts&exintro=1&explaintext=1&exchars=700&gsrsearch=" + URLEncoder.encode(q, "UTF-8")
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 6000; c.readTimeout = 6000
    c.setRequestProperty("User-Agent", "Innova/0.1")
    val pages = JSONObject(c.inputStream.bufferedReader().readText()).getJSONObject("query").getJSONObject("pages")
    pages.keys().asSequence().joinToString("\n") {
        val p = pages.getJSONObject(it); "${p.getString("title")}: ${p.optString("extract")}"
    }
}.getOrDefault("")

data class Msg(val user: Boolean, val text: String, val image: String? = null)
