package br.com.direcaosegura

import android.content.Context
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object DriveSync {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Só funciona fora da thread principal. Retorna null se precisar de novo login do usuário. */
    fun token(ctx: Context): String? {
        val res = Tasks.await(Identity.getAuthorizationClient(ctx).authorize(request()))
        return if (res.hasResolution()) null else res.accessToken
    }

    private fun constraints(ctx: Context) = Constraints.Builder()
        .setRequiredNetworkType(if (Prefs.driveWifi(ctx)) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    fun enqueueNow(ctx: Context) {
        val w = OneTimeWorkRequestBuilder<UploadWorker>().setConstraints(constraints(ctx)).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("drive-now", ExistingWorkPolicy.KEEP, w)
    }

    fun schedule(ctx: Context) {
        val w = PeriodicWorkRequestBuilder<UploadWorker>(15, TimeUnit.MINUTES).setConstraints(constraints(ctx)).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("drive-periodic", ExistingPeriodicWorkPolicy.UPDATE, w)
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork("drive-periodic")
    }

    private fun doneFile(ctx: Context) = File(Store.dir(ctx), "enviados.txt")
    private fun done(ctx: Context): Set<String> =
        doneFile(ctx).takeIf { it.exists() }?.readLines()?.toHashSet() ?: emptySet()

    fun markDone(ctx: Context, f: File) = doneFile(ctx).appendText(f.absolutePath + "\n")

    /** Vídeos prontos que ainda não foram enviados (impactos primeiro). */
    fun pending(ctx: Context): List<File> {
        val sent = done(ctx)
        val onlyProt = Prefs.driveMode(ctx) == "PROT"
        val now = System.currentTimeMillis()
        return Store.dir(ctx).walkTopDown()
            .filter { it.isFile && it.extension == "mp4" && it.absolutePath !in sent }
            .filter { it.absolutePath !in RecorderState.currentPaths && now - it.lastModified() > 5_000 }
            .filter { !onlyProt || it.name.contains("PROTEGIDO") }
            .sortedWith(compareBy({ !it.name.contains("PROTEGIDO") }, { it.lastModified() }))
            .toList()
    }
}

class UploadWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!Prefs.driveOn(c)) return Result.success()
        val files = DriveSync.pending(c)
        val start = System.nanoTime()
        var ok = 0
        try {
            val first = DriveSync.token(c)
            if (first == null) { Prefs.setDriveMsg(c, "Entre novamente com o Google"); return Result.failure() }
            val root = DriveApi.folder(first, "DirecaoSegura", null)
            Prefs.setDriveFolder(c, root)
            val days = mutableMapOf<String, String>()
            for (f in files) {
                if (System.nanoTime() - start > 8L * 60 * 1_000_000_000) return Result.retry()
                val tk = DriveSync.token(c)
                if (tk == null) { Prefs.setDriveMsg(c, "Entre novamente com o Google"); return Result.failure() }
                val day = f.parentFile?.name ?: "sem-data"
                var dayId = days[day]
                if (dayId == null) {
                    dayId = DriveApi.folder(tk, day, root)
                    days[day] = dayId
                }
                DriveApi.upload(tk, f, dayId)
                DriveSync.markDone(c, f)
                ok++
                if (Prefs.driveDelete(c)) f.delete()
                Prefs.setDriveMsg(c, "Enviados nesta rodada: $ok")
            }
            // Eventos e viagens vão junto, para o painel web e para restaurar o histórico.
            for (n in listOf("eventos.jsonl", "viagens.jsonl")) {
                val f = File(Store.dir(c), n)
                if (!f.exists() || f.length() == 0L) continue
                val tk = DriveSync.token(c) ?: break
                DriveApi.putSmall(tk, f, root)
            }
            if (files.isEmpty()) Prefs.setDriveMsg(c, "Tudo enviado")
            return Result.success()
        } catch (e: Exception) {
            Prefs.setDriveMsg(c, "Erro no envio ($ok enviados): ${e.message}")
            return Result.retry()
        }
    }
}

object DriveApi {
    private fun open(url: String, method: String, token: String) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 20_000
            readTimeout = 60_000
        }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        val s = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw IOException("HTTP $code ${s.take(160)}")
        return s
    }

    private fun postJson(c: HttpURLConnection, body: JSONObject) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
    }

    /** Acha a pasta pelo nome (dentro de parent) ou cria. Com o escopo drive.file o app só enxerga o que criou. */
    fun folder(token: String, name: String, parent: String?): String {
        val q = "name='" + name.replace("'", "\\'") + "' and mimeType='application/vnd.google-apps.folder' and trashed=false" +
            (if (parent != null) " and '$parent' in parents" else "")
        val url = "https://www.googleapis.com/drive/v3/files?fields=files(id)&q=" + URLEncoder.encode(q, "UTF-8")
        val arr = JSONObject(read(open(url, "GET", token))).getJSONArray("files")
        if (arr.length() > 0) return arr.getJSONObject(0).getString("id")
        val meta = JSONObject().put("name", name).put("mimeType", "application/vnd.google-apps.folder")
        if (parent != null) meta.put("parents", JSONArray().put(parent))
        val p = open("https://www.googleapis.com/drive/v3/files?fields=id", "POST", token)
        postJson(p, meta)
        return JSONObject(read(p)).getString("id")
    }

    /** Upload em duas etapas (sessão resumable): abre a sessão e envia o arquivo em streaming. */
    fun upload(token: String, f: File, parent: String, mime: String = "video/mp4", name: String = f.name): String {
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put(parent))
        val init = open("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id", "POST", token)
        init.setRequestProperty("X-Upload-Content-Type", mime)
        init.setRequestProperty("X-Upload-Content-Length", f.length().toString())
        postJson(init, meta)
        if (init.responseCode != 200) read(init)
        val loc = init.getHeaderField("Location") ?: throw IOException("Drive não devolveu o endereço de envio")
        val put = (URL(loc).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            setFixedLengthStreamingMode(f.length())
            setRequestProperty("Content-Type", mime)
            connectTimeout = 20_000
            readTimeout = 120_000
        }
        f.inputStream().use { i -> put.outputStream.use { o -> i.copyTo(o, 256 * 1024) } }
        return JSONObject(read(put)).optString("id")
    }

    /** Envia um arquivo pequeno: atualiza se já existir na pasta, senão cria. */
    fun putSmall(token: String, f: File, parent: String) {
        val q = "name='" + f.name + "' and '$parent' in parents and trashed=false"
        val url = "https://www.googleapis.com/drive/v3/files?fields=files(id)&q=" + URLEncoder.encode(q, "UTF-8")
        val arr = JSONObject(read(open(url, "GET", token))).getJSONArray("files")
        if (arr.length() == 0) { upload(token, f, parent, "text/plain"); return }
        val id = arr.getJSONObject(0).getString("id")
        val c = open("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media", "POST", token)
        c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        c.setRequestProperty("Content-Type", "text/plain")
        c.doOutput = true
        c.outputStream.use { it.write(f.readBytes()) }
        read(c)
    }

    /** Compartilha o arquivo com um e-mail. Com mensagem, o Google envia um e-mail de aviso com o texto. */
    fun share(token: String, fileId: String, email: String, message: String?) {
        var url = "https://www.googleapis.com/drive/v3/files/$fileId/permissions?sendNotificationEmail=" + (message != null)
        if (message != null) url += "&emailMessage=" + URLEncoder.encode(message.take(900), "UTF-8")
        val c = open(url, "POST", token)
        postJson(c, JSONObject().put("type", "user").put("role", "reader").put("emailAddress", email))
        read(c)
    }
}
