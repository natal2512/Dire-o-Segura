package br.com.direcaosegura

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

object Voice {
    private val units = arrayOf("zero", "um", "dois", "três", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze",
        "doze", "treze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove")
    private val tens = arrayOf("", "", "vinte", "trinta", "quarenta", "cinquenta", "sessenta", "setenta", "oitenta", "noventa")
    private val hund = arrayOf("", "cento", "duzentos", "trezentos", "quatrocentos", "quinhentos", "seiscentos", "setecentos", "oitocentos", "novecentos")

    fun numToPt(n: Int): String = when {
        n < 20 -> units[n]
        n < 100 -> tens[n / 10] + (if (n % 10 == 0) "" else " e " + units[n % 10])
        n == 100 -> "cem"
        else -> hund[n / 100] + (if (n % 100 == 0) "" else " e " + numToPt(n % 100))
    }

    /** "Salmo 91" vira "salmo noventa e um", como o reconhecedor de voz escreve. */
    fun normalize(s: String): String {
        var t = s.lowercase(Locale("pt", "BR"))
        t = Regex("\\d+").replace(t) { if (it.value.length <= 3) numToPt(it.value.toInt()) else it.value }
        t = Regex("[^\\p{L}\\s]").replace(t, " ")
        return Regex("\\s+").replace(t, " ").trim()
    }
}

/** Baixa e guarda o modelo de voz em português (31 MB) dentro do app. */
object VoiceModel {
    private const val URL_ZIP = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip"
    private fun root(ctx: Context) = File(ctx.filesDir, "vosk")

    fun path(ctx: Context): File? {
        val r = root(ctx)
        if (!File(r, "ok").exists()) return null
        return r.listFiles()?.firstOrNull { it.isDirectory && File(it, "am").exists() }
    }

    fun ready(ctx: Context) = path(ctx) != null

    fun download(ctx: Context, onProgress: (Int) -> Unit): Boolean = try {
        val r = root(ctx)
        r.deleteRecursively(); r.mkdirs()
        val c = URL(URL_ZIP).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        val total = c.contentLengthLong
        var got = 0L
        var last = -1
        val counting = object : FilterInputStream(c.inputStream) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0 && total > 0) {
                    got += n
                    val p = (got * 100 / total).toInt()
                    if (p != last) { last = p; onProgress(p) }
                }
                return n
            }
        }
        ZipInputStream(counting as InputStream).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val out = File(r, e.name)
                if (!out.canonicalPath.startsWith(r.canonicalPath)) throw SecurityException("arquivo inválido")
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zin.copyTo(it) }
                }
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        File(r, "ok").writeText("1")
        true
    } catch (e: Exception) { false }
}

data class Contact(val name: String, val phone: String, val email: String)

/** Monta a mensagem de alerta (com data, hora e localização) e lê os contatos. */
object SilentAlert {
    const val DEFAULT = "SOCORRO! Preciso de ajuda. Data e hora: {data_hora}. Minha localização: {local}. Fotos e vídeos: {pasta}"

    fun contactList(ctx: Context): List<Contact> = (1..3)
        .map { Contact(Prefs.cName(ctx, it).trim(), Prefs.cPhone(ctx, it).filter { ch -> ch.isDigit() || ch == '+' }, Prefs.cEmail(ctx, it).trim()) }
        .filter { it.phone.count { ch -> ch.isDigit() } >= 8 || it.email.contains("@") }

    /** Número no formato internacional (Brasil por padrão) para o link do WhatsApp. */
    fun intl(phone: String): String {
        val d = phone.filter { it.isDigit() }
        return if (phone.startsWith("+")) d else if (d.length == 10 || d.length == 11) "55$d" else d
    }

    @SuppressLint("MissingPermission")
    fun bestLocation(ctx: Context, prev: Location?): Location? {
        val list = mutableListOf<Location>()
        if (prev != null) list += prev
        try {
            val lm = ctx.getSystemService(LocationManager::class.java)
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { list += it }
            lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { list += it }
        } catch (e: Exception) { }
        return list.maxByOrNull { it.time }
    }

    fun build(ctx: Context, loc: Location?, test: Boolean): String {
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale("pt", "BR"))
        val now = fmt.format(Date())
        val local = if (loc == null) "indisponível no momento" else {
            val coords = "%.6f,%.6f".format(Locale.US, loc.latitude, loc.longitude)
            val old = (System.currentTimeMillis() - loc.time) / 1000 > 120
            "$coords https://maps.google.com/?q=$coords" + (if (old) " (posição de " + fmt.format(Date(loc.time)) + ")" else "")
        }
        val id = Prefs.driveFolder(ctx)
        val folder = if (id.isEmpty()) "ainda não enviados" else "https://drive.google.com/drive/folders/$id"
        var t = Prefs.msgTemplate(ctx).ifBlank { DEFAULT }
        val hadLocal = t.contains("{local}")
        val hadTime = t.contains("{data_hora}")
        t = t.replace("{data_hora}", now).replace("{local}", local).replace("{pasta}", folder)
        if (!hadTime) t += " Data e hora: $now."
        if (!hadLocal) t += " Localização: $local."
        return if (test) "[TESTE] $t" else t
    }
}
