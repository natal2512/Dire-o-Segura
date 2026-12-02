package br.com.direcaosegura

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Acha o trecho de vídeo que cobre o horário do evento. Retorna (arquivo, milissegundos dentro do trecho). */
fun videoFor(ctx: Context, t: Long): Pair<File, Long>? {
    val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    val hit = Store.dir(ctx).walkTopDown()
        .filter { it.isFile && it.extension == "mp4" && it.name.startsWith("DS_") }
        .mapNotNull { f ->
            val st = try { fmt.parse(f.name.removePrefix("DS_").take(15))?.time } catch (e: Exception) { null }
            if (st == null) null else f to st
        }
        .filter { it.second <= t }
        .maxByOrNull { it.second } ?: return null
    val off = t - hit.second
    return if (off > 15 * 60_000L) null else hit.first to off
}

@Composable
fun EventDialog(e: EventItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val found = remember(e) { videoFor(ctx, e.t) }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(label(e.type), Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    TextButton(onClose) { Text("Fechar") }
                }
                Text("${fmt.format(Date(e.t))}  •  ${e.speed} km/h", color = Color.LightGray, fontSize = 14.sp)
                if (found != null) {
                    AndroidView(
                        factory = { c ->
                            VideoView(c).apply {
                                val mc = MediaController(c)
                                mc.setAnchorView(this)
                                setMediaController(mc)
                                setVideoURI(Uri.fromFile(found.first))
                                setOnPreparedListener { seekTo(max(0L, found.second - 10_000L).toInt()); start() }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(280.dp)
                    )
                    Text("Começa 10 segundos antes do alerta.", color = Color.Gray, fontSize = 12.sp)
                } else {
                    Text(
                        "Vídeo não encontrado no celular. Ele pode ter sido apagado pelo limite de espaço ou depois de enviado ao Drive.",
                        color = Color.White
                    )
                }
                if (e.lat != 0.0 || e.lon != 0.0) {
                    OutlinedButton(onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${e.lat},${e.lon}?q=${e.lat},${e.lon}(Alerta)")))
                        } catch (ex: Exception) { }
                    }) { Text("Ver local no mapa") }
                }
            }
        }
    }
}
