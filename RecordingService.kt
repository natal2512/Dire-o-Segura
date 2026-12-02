package br.com.direcaosegura

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.sqrt

class RecordingService : LifecycleService(), SensorEventListener, LocationListener {

    private val handler = Handler(Looper.getMainLooper())
    private val preview = Preview.Builder().build()
    private var provider: ProcessCameraProvider? = null
    private class Cap(val vc: VideoCapture<Recorder>, val tag: String)
    private var caps = listOf<Cap>()
    private val active = mutableMapOf<String, Recording>()
    private val files = mutableMapOf<String, File>()
    private val bytesBy = mutableMapOf<String, Long>()
    private var segError = false
    private var speech: SpeechService? = null
    private var vModel: Model? = null
    private var lastKw = 0L
    private var switching = false
    private var running = false
    private var startedAt = 0L
    private var errors = 0

    private var protectCurrent = false
    private var protectAfter = false
    private var tripStart = 0L
    private var distM = 0.0
    private var maxKmh = 0
    private var evCount = 0
    private var prevLoc: Location? = null
    private val lastEv = mutableMapOf<String, Long>()

    private val rotate = Runnable { active.values.toList().forEach { it.stop() } }
    private val ticker = object : Runnable {
        override fun run() {
            val el = (SystemClock.elapsedRealtime() - startedAt) / 1000
            RecorderState.elapsed.value = el
            if (el == 10L && RecorderState.bytes.value == 0L) {
                RecorderState.message.value = "Sem imagem da câmera após 10 s. Feche outros apps que usam a câmera e tente de novo."
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> stopAll()
            ACTION_SWITCH -> switchCamera()
            else -> startAll()
        }
        return START_STICKY
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun hasMic() = granted(android.Manifest.permission.RECORD_AUDIO)
    private fun hasLoc() = granted(android.Manifest.permission.ACCESS_FINE_LOCATION)

    private fun startAll() {
        if (running) return
        val useMic = Prefs.audio(this) && hasMic()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        if (useMic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (hasLoc()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        try {
            ServiceCompat.startForeground(this, 1, buildNotification(), type)
        } catch (e: Exception) {
            // O Android 14 não deixa reiniciar a câmera sozinho em segundo plano.
            alert(3, "Gravação interrompida", "O Android encerrou a gravação. Abra o app e toque em gravar.")
            stopSelf()
            return
        }
        running = true
        errors = 0
        startedAt = SystemClock.elapsedRealtime()
        tripStart = System.currentTimeMillis()
        distM = 0.0; maxKmh = 0; evCount = 0; prevLoc = null
        protectCurrent = false; protectAfter = false
        RecorderState.recording.value = true
        RecorderState.message.value = ""
        handler.post(ticker)
        startSensors()
        startVoice()
        RecorderState.previewListener = { sp -> preview.setSurfaceProvider(sp) }
        preview.setSurfaceProvider(RecorderState.previewProvider)

        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                if (bindCameras()) startSegment() else finish()
            } catch (e: Exception) {
                RecorderState.message.value = "Erro ao abrir a câmera: ${e.message}"
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun newVc(qs: List<Quality>): VideoCapture<Recorder> {
        val sel = QualitySelector.fromOrderedList(qs.distinct(), FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
        return VideoCapture.withOutput(Recorder.Builder().setQualitySelector(sel).build())
    }

    /** Liga a(s) câmera(s) conforme a escolha: traseira, frontal ou as duas ao mesmo tempo. */
    private fun bindCameras(): Boolean {
        val p = provider ?: return false
        try {
            p.unbindAll()
            caps = emptyList()
            if (Prefs.camMode(this) == "BOTH") {
                try {
                    if (p.availableConcurrentCameraInfos.isEmpty()) throw IllegalStateException("aparelho sem suporte")
                    val qs = if (Prefs.quality(this) == "SD") listOf(Quality.SD, Quality.HD) else listOf(Quality.HD, Quality.SD)
                    val back = newVc(qs)
                    val front = newVc(qs)
                    val gb = UseCaseGroup.Builder().addUseCase(preview).addUseCase(back).build()
                    val gf = UseCaseGroup.Builder().addUseCase(front).build()
                    p.bindToLifecycle(listOf(
                        ConcurrentCamera.SingleCameraConfig(CameraSelector.DEFAULT_BACK_CAMERA, gb, this),
                        ConcurrentCamera.SingleCameraConfig(CameraSelector.DEFAULT_FRONT_CAMERA, gf, this)
                    ))
                    caps = listOf(Cap(back, "_T"), Cap(front, "_F"))
                    return true
                } catch (e: Exception) {
                    RecorderState.message.value = "Duas câmeras juntas não funcionaram (${e.message}). Usando só a traseira."
                    Prefs.setCamMode(this, "BACK")
                    p.unbindAll()
                }
            }
            val frontOnly = Prefs.camMode(this) == "FRONT"
            val q = when (Prefs.quality(this)) { "UHD" -> Quality.UHD; "HD" -> Quality.HD; "FHD" -> Quality.FHD; "SD" -> Quality.SD; else -> autoQuality() }
            val vc = newVc(listOf(q, Quality.FHD, Quality.HD, Quality.SD))
            p.bindToLifecycle(this, if (frontOnly) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, vc)
            caps = listOf(Cap(vc, if (frontOnly) "_F" else ""))
            return true
        } catch (e: Exception) {
            RecorderState.message.value = "Erro ao abrir a câmera: ${e.message}"
            return false
        }
    }

    /** Celular simples (pouca memória) grava em 720p; os demais em 1080p. */
    private fun autoQuality(): Quality {
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return if (am.isLowRamDevice || mi.totalMem < 3L * 1024 * 1024 * 1024) Quality.HD else Quality.FHD
    }

    private fun switchCamera() {
        if (!running || active.isEmpty()) return
        switching = true
        rotate.run()
    }

    @SuppressLint("MissingPermission")
    private fun startSegment() {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = File(Store.dir(this), day).apply { mkdirs() }
        files.clear(); bytesBy.clear(); segError = false
        RecorderState.bytes.value = 0
        caps.forEach { cap ->
            val file = File(dir, "DS_$stamp${cap.tag}.mp4")
            files[cap.tag] = file
            var pending = cap.vc.output.prepareRecording(this, FileOutputOptions.Builder(file).build())
            if (Prefs.audio(this) && hasMic() && cap.tag != "_F" || (Prefs.audio(this) && hasMic() && caps.size == 1)) pending = pending.withAudioEnabled()
            active[cap.tag] = pending.start(ContextCompat.getMainExecutor(this)) { ev ->
                if (ev is VideoRecordEvent.Status) {
                    bytesBy[cap.tag] = ev.recordingStats.numBytesRecorded
                    RecorderState.bytes.value = bytesBy.values.sum()
                } else if (ev is VideoRecordEvent.Finalize) onFinal(cap.tag, ev)
            }
        }
        RecorderState.currentPaths = files.values.map { it.absolutePath }.toSet()
        handler.postDelayed(rotate, Prefs.segMin(this) * 60_000L)
    }

    private fun errName(c: Int) = when (c) {
        VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "pouco espaço no celular"
        VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> "câmera inativa"
        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "nenhum dado de vídeo"
        VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED -> "falha ao codificar"
        VideoRecordEvent.Finalize.ERROR_RECORDER_ERROR -> "erro do gravador"
        VideoRecordEvent.Finalize.ERROR_INVALID_OUTPUT_OPTIONS -> "arquivo de saída inválido"
        else -> "código $c"
    }

    private fun onFinal(tag: String, ev: VideoRecordEvent.Finalize) {
        handler.removeCallbacks(rotate)
        active.remove(tag)
        files[tag]?.let { f ->
            if (protectCurrent && f.exists()) f.renameTo(File(f.parentFile, f.nameWithoutExtension + "_PROTEGIDO.mp4"))
        }
        if (ev.hasError() && ev.error != VideoRecordEvent.Finalize.ERROR_NONE) {
            segError = true
            RecorderState.message.value = "Erro de gravação: ${errName(ev.error)}"
        }
        if (active.isNotEmpty()) return
        protectCurrent = protectAfter
        protectAfter = false
        if (segError) errors++ else errors = 0
        segError = false
        enforceLimit()
        if (Prefs.driveOn(this)) DriveSync.enqueueNow(this)
        if (running && switching) {
            switching = false
            if (!bindCameras()) { finish(); return }
        }
        if (running && errors < 3) startSegment()
        else {
            if (running) RecorderState.message.value = RecorderState.message.value + " Gravação parada."
            finish()
        }
    }

    private fun enforceLimit() {
        val r = Store.dir(this)
        val files = r.walkTopDown().filter { it.isFile && it.extension == "mp4" }.sortedBy { it.lastModified() }.toList()
        var total = files.sumOf { it.length() }
        val gb = Prefs.limitGb(this)
        // "Auto": usa até 30% do espaço do celular (entre 1 e 16 GB), então serve para aparelhos grandes e pequenos.
        val limit = if (gb > 0) gb * 1024L * 1024L * 1024L
        else ((StatFs(r.path).availableBytes + total) * 0.3).toLong().coerceIn(1L shl 30, 16L shl 30)
        for (f in files) {
            if (total <= limit) break
            if (f.name.contains("PROTEGIDO")) continue
            total -= f.length()
            f.delete()
        }
        r.walkBottomUp().filter { it.isDirectory && it != r && it.listFiles().isNullOrEmpty() }.forEach { it.delete() }
    }

    // ---------- Eventos ----------
    private fun brakeThr() = when (Prefs.sens(this)) { "L" -> 5.0f; "H" -> 2.5f; else -> 3.5f }
    private fun accelThr() = when (Prefs.sens(this)) { "L" -> 4.0f; "H" -> 2.2f; else -> 3.0f }
    private fun crashThr() = when (Prefs.sens(this)) { "L" -> 35f; "H" -> 18f; else -> 25f }

    @SuppressLint("MissingPermission")
    private fun startSensors() {
        val sm = getSystemService(SensorManager::class.java)
        val s = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        if (hasLoc()) try {
            getSystemService(LocationManager::class.java)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        } catch (e: Exception) { }
    }

    private fun stopSensors() {
        getSystemService(SensorManager::class.java).unregisterListener(this)
        try { getSystemService(LocationManager::class.java).removeUpdates(this) } catch (e: Exception) { }
    }

    private fun event(type: String) {
        val now = System.currentTimeMillis()
        if (now - (lastEv[type] ?: 0L) < 20_000L) return
        lastEv[type] = now
        evCount++
        val l = prevLoc
        Store.addEvent(this, type, l?.latitude ?: 0.0, l?.longitude ?: 0.0, ((l?.speed ?: 0f) * 3.6f).toInt(), now)
        if (type == "COLISAO") {
            protectCurrent = true
            protectAfter = true
            alert(2, "Impacto detectado", "O vídeo deste trecho foi protegido contra exclusão.")
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        var m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) m = kotlin.math.abs(m - 9.81f)
        if (running && m > crashThr()) event("COLISAO")
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onLocationChanged(l: Location) {
        if (!running) return
        val kmh = (l.speed * 3.6f).toInt()
        maxKmh = max(maxKmh, kmh)
        val p = prevLoc
        if (p != null) {
            val dt = (l.time - p.time) / 1000f
            if (dt in 0.5f..3f) {
                if (l.accuracy < 30f) distM += p.distanceTo(l)
                val a = (l.speed - p.speed) / dt
                if (a < -brakeThr() && p.speed * 3.6f > 20f) event("FREADA")
                if (a > accelThr()) event("ACELERACAO")
            }
        }
        if (kmh > Prefs.speedLimit(this)) event("VELOCIDADE")
        prevLoc = l
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    // ---------- Palavra-chave por voz (offline) ----------
    private fun startVoice() {
        RecorderState.voice.value = ""
        val raw = Prefs.keyword(this)
        if (raw.isBlank() || !Prefs.voiceOn(this)) return
        if (!hasMic()) { RecorderState.voice.value = "Sem permissão do microfone"; return }
        val mpath = VoiceModel.path(this)
        if (mpath == null) { RecorderState.voice.value = "Baixe o modelo de voz em Ajustes"; return }
        val phrase = Voice.normalize(raw)
        if (phrase.isEmpty()) return
        RecorderState.voice.value = "Carregando voz..."
        Thread {
            try {
                val model = Model(mpath.absolutePath)
                val rec = Recognizer(model, 16000f, JSONArray().put(phrase).put("[unk]").toString())
                handler.post {
                    if (!running) { rec.close(); model.close(); return@post }
                    vModel = model
                    val s = SpeechService(rec, 16000f)
                    speech = s
                    s.startListening(object : RecognitionListener {
                        override fun onPartialResult(h: String?) { heard(h, "partial", phrase) }
                        override fun onResult(h: String?) { heard(h, "text", phrase) }
                        override fun onFinalResult(h: String?) { heard(h, "text", phrase) }
                        override fun onError(e: Exception?) { RecorderState.voice.value = "Erro na escuta de voz" }
                        override fun onTimeout() {}
                    })
                    RecorderState.voice.value = "Escutando"
                }
            } catch (e: Exception) {
                handler.post { RecorderState.voice.value = "Erro na voz: ${e.message}" }
            }
        }.start()
    }

    private fun heard(json: String?, key: String, phrase: String) {
        if (json == null) return
        val t = try { JSONObject(json).optString(key) } catch (e: Exception) { "" }
        if (t.isNotEmpty() && Voice.normalize(t).contains(phrase)) onKeyword()
    }

    /** A cada vez que a palavra é falada: registra, protege o vídeo e envia o SMS em silêncio. */
    private fun onKeyword() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastKw < 8_000L) return
        lastKw = now
        val loc = SilentAlert.bestLocation(this, prevLoc)
        Store.addEvent(this, "PALAVRA", loc?.latitude ?: 0.0, loc?.longitude ?: 0.0, ((loc?.speed ?: 0f) * 3.6f).toInt(), System.currentTimeMillis())
        evCount++
        protectCurrent = true
        protectAfter = true
        AlertSender.dispatch(this, loc, false)
    }

    private fun stopVoice() {
        try { speech?.stop(); speech?.shutdown() } catch (e: Exception) { }
        speech = null
        try { vModel?.close() } catch (e: Exception) { }
        vModel = null
        RecorderState.voice.value = ""
    }

    // ---------- Encerramento ----------
    private fun stopAll() {
        if (!running) { finish(); return }
        running = false
        if (active.isEmpty()) finish() else active.values.toList().forEach { it.stop() }
    }

    private fun finish() {
        val wasRunning = tripStart > 0
        running = false
        handler.removeCallbacks(rotate)
        handler.removeCallbacks(ticker)
        stopSensors()
        stopVoice()
        if (wasRunning && System.currentTimeMillis() - tripStart >= 10_000L) {
            Store.addTrip(this, tripStart, System.currentTimeMillis(), distM, maxKmh, evCount)
        }
        tripStart = 0
        RecorderState.recording.value = false
        RecorderState.elapsed.value = 0
        RecorderState.currentPaths = emptySet()
        RecorderState.bytes.value = 0
        active.clear()
        caps = emptyList()
        RecorderState.previewListener = null
        provider?.unbindAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (running) alert(3, "Gravação interrompida", "O sistema parou a gravação. Abra o app para retomar.")
        RecorderState.recording.value = false
        super.onDestroy()
    }

    private fun alert(id: Int, title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("alert", "Alertas", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(id, NotificationCompat.Builder(this, "alert")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build())
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Gravação", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Direção Segura gravando")
            .setContentText("Toque para abrir o app")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Parar", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "br.com.direcaosegura.STOP"
        const val ACTION_SWITCH = "br.com.direcaosegura.SWITCH"
        private const val CHANNEL = "rec"
    }
}
