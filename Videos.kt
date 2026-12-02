package br.com.direcaosegura

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Copia o vídeo para Movies/DirecaoSegura, onde a Galeria e o Meus Arquivos enxergam. */
fun saveToGallery(ctx: Context, f: File): Boolean = try {
    val v = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, f.name)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/DirecaoSegura")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
    }
    val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
    ctx.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    if (Build.VERSION.SDK_INT >= 29) {
        v.clear(); v.put(MediaStore.Video.Media.IS_PENDING, 0)
        ctx.contentResolver.update(uri, v, null, null)
    }
    true
} catch (e: Exception) { false }

@Composable
fun VideoPlayerDialog(file: File, seekMs: Long, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                    TextButton(onClose) { Text("Fechar") }
                }
                AndroidView(
                    factory = { c ->
                        VideoView(c).apply {
                            val mc = MediaController(c); mc.setAnchorView(this); setMediaController(mc)
                            setVideoURI(Uri.fromFile(file))
                            setOnPreparedListener { if (seekMs > 0) seekTo(seekMs.toInt()); start() }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(300.dp)
                )
            }
        }
    }
}

private val NAME = Regex("""DS_(\d{8}_\d{6})(_T|_F)?(_PROTEGIDO)?\.mp4""")

data class Rec(val stamp: String, val time: Long, var back: File? = null, var front: File? = null, var prot: Boolean = false)

/** Junta o vídeo da traseira e o da frontal gravados no mesmo momento. */
fun loadRecs(ctx: Context): List<Rec> {
    val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    val map = linkedMapOf<String, Rec>()
    Store.dir(ctx).walkTopDown().filter { it.isFile && it.extension == "mp4" }.forEach { f ->
        val m = NAME.matchEntire(f.name) ?: return@forEach
        val stamp = m.groupValues[1]
        val r = map.getOrPut(stamp) { Rec(stamp, try { fmt.parse(stamp)?.time ?: 0L } catch (e: Exception) { 0L }) }
        if (m.groupValues[2] == "_F") r.front = f else r.back = f
        if (m.groupValues[3].isNotEmpty()) r.prot = true
    }
    return map.values.sortedByDescending { it.time }
}

@Composable
fun DualPlayerDialog(back: File, front: File, onClose: () -> Unit) {
    val views = remember { arrayOfNulls<VideoView>(2) }
    var ready by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready == 2) { views.forEach { it?.start() }; playing = true }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Traseira e frontal juntas", Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold)
                    TextButton(onClose) { Text("Fechar") }
                }
                listOf(back to "Traseira", front to "Frontal").forEachIndexed { i, (f, l) ->
                    Text(l, color = Color.LightGray, fontSize = 12.sp)
                    AndroidView(
                        factory = { c ->
                            VideoView(c).apply {
                                setVideoURI(Uri.fromFile(f))
                                setOnPreparedListener { ready += 1 }
                                views[i] = this
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(210.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (playing) { views.forEach { it?.pause() }; playing = false }
                        else { views.forEach { it?.start() }; playing = true }
                    }) { Text(if (playing) "Pausar" else "Continuar") }
                    OutlinedButton(onClick = { views.forEach { it?.seekTo(0); it?.start() }; playing = true }) { Text("Reiniciar") }
                }
            }
        }
    }
}

@Composable
fun VideosScreen(onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var recs by remember { mutableStateOf(listOf<Rec>()) }
    var play by remember { mutableStateOf<File?>(null) }
    var dual by remember { mutableStateOf<Rec?>(null) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { recs = withContext(Dispatchers.IO) { loadRecs(ctx) } }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }
    play?.let { VideoPlayerDialog(it, 0L) { play = null } }
    dual?.let { d ->
        val b = d.back; val f = d.front
        if (b != null && f != null) DualPlayerDialog(b, f) { dual = null }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
        if (onBack != null) Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Voltar") }
            Text("Meus vídeos", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        Text("Pasta no celular: ${Store.dir(ctx).absolutePath}", fontSize = 11.sp, color = Pal.Sub)
        if (note.isNotEmpty()) Text(note, Modifier.padding(vertical = 6.dp), fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (recs.isEmpty()) Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
            Text("Nenhum vídeo gravado ainda.", Modifier.padding(20.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(recs) { r ->
                val b = r.back; val f = r.front
                val mb = ((b?.length() ?: 0L) + (f?.length() ?: 0L)) / 1048576
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fmt.format(Date(r.time)), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            if (r.prot) Text("IMPACTO", color = Pal.Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        val cams = listOfNotNull(if (b != null) "Traseira" else null, if (f != null) "Frontal" else null).joinToString(" + ")
                        Text("$cams • $mb MB", color = Pal.Sub, fontSize = 12.sp)
                        if (b != null && f != null) {
                            Button(onClick = { dual = r }, modifier = Modifier.fillMaxWidth()) { Text("Ver as duas juntas") }
                        }
                        Row {
                            if (b != null) TextButton(onClick = { play = b }) { Text(if (f != null) "Só traseira" else "Assistir") }
                            if (f != null) TextButton(onClick = { play = f }) { Text(if (b != null) "Só frontal" else "Assistir") }
                            TextButton(onClick = {
                                note = "Salvando na Galeria..."
                                Thread {
                                    val ok = listOfNotNull(b, f).all { saveToGallery(ctx, it) }
                                    Handler(Looper.getMainLooper()).post { note = if (ok) "Salvo em Movies/DirecaoSegura (Galeria)" else "Não foi possível salvar" }
                                }.start()
                            }) { Text("Galeria") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CameraChips(modifier: Modifier) {
    val ctx = LocalContext.current
    val rec by RecorderState.recording.collectAsState()
    val msg by RecorderState.message.collectAsState()
    var mode by remember(rec, msg) { mutableStateOf(Prefs.camMode(ctx)) }
    val pm = ctx.packageManager
    val hasFront = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
    val hasBoth = hasFront && Build.VERSION.SDK_INT >= 30 && (pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT) ||
        try { ctx.getSystemService(CameraManager::class.java).concurrentCameraIds.any { it.size >= 2 } } catch (e: Exception) { false })
    val opts = listOf("BACK" to "Traseira", "FRONT" to "Frontal", "BOTH" to "Duas").filter { (k, _) ->
        when (k) { "FRONT" -> hasFront; "BOTH" -> hasBoth; else -> true }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opts.forEach { (k, l) ->
            FilterChip(
                selected = mode == k,
                onClick = {
                    mode = k; Prefs.setCamMode(ctx, k)
                    if (rec) ctx.startService(Intent(ctx, RecordingService::class.java).setAction(RecordingService.ACTION_SWITCH))
                },
                label = { Text(l) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color(0x99000000), labelColor = Color.White,
                    selectedContainerColor = Pal.Ok, selectedLabelColor = Color.White
                )
            )
        }
    }
}
