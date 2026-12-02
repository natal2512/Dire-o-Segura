package br.com.direcaosegura

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun isIgnoringBattery(ctx: Context): Boolean =
    ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

@Composable
fun BatteryDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { Prefs.setBatteryAsked(ctx); onClose() },
        title = { Text("Manter a gravação ativa") },
        text = { Text("Para gravar com a tela apagada sem o celular interromper, na lista que vai abrir escolha Direção Segura e marque Não otimizar (ou Sem restrições).") },
        confirmButton = {
            TextButton({
                Prefs.setBatteryAsked(ctx)
                try {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: Exception) {
                    try { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
                }
                onClose()
            }) { Text("Abrir") }
        },
        dismissButton = { TextButton({ Prefs.setBatteryAsked(ctx); onClose() }) { Text("Agora não") } }
    )
}

fun label(t: String) = when (t) {
    "COLISAO" -> "Impacto ou colisão"
    "FREADA" -> "Frenagem brusca"
    "ACELERACAO" -> "Aceleração brusca"
    "PALAVRA" -> "Palavra-chave detectada"
    "VELOCIDADE" -> "Excesso de velocidade"
    else -> t
}

@Composable
fun AlertsTab() {
    val ctx = LocalContext.current
    val rec by RecorderState.recording.collectAsState()
    var events by remember { mutableStateOf(listOf<EventItem>()) }
    var totals by remember { mutableStateOf(Triple(0, 0L, 0.0)) }
    LaunchedEffect(rec) { events = Store.events(ctx); totals = Store.totals(ctx) }
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }
    var sel by remember { mutableStateOf<EventItem?>(null) }
    sel?.let { EventDialog(it) { sel = null } }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp).padding(top = 24.dp)) {
        Text("Alertas", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val h = totals.second / 3600; val m = (totals.second % 3600) / 60
            Metric("Viagens", "${totals.first}", Modifier.weight(1f))
            Metric("Tempo", "${h}h ${m}min", Modifier.weight(1f))
            Metric("Distância", "%.1f km".format(totals.third), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        if (events.isEmpty()) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
                Text("Nenhum alerta ainda. Frenagens, impactos e excesso de velocidade aparecem aqui durante as viagens.", Modifier.padding(20.dp))
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(events) { e ->
                Card(Modifier.fillMaxWidth().clickable { sel = e }, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (e.type == "COLISAO" || e.type == "FREADA" || e.type == "PALAVRA") Icons.Filled.Warning else Icons.Filled.Speed, null,
                            tint = if (e.type == "COLISAO" || e.type == "PALAVRA") Pal.Bad else Pal.Warn)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(label(e.type), fontWeight = FontWeight.Bold)
                            Text("${fmt.format(Date(e.t))} • ${e.speed} km/h", color = Pal.Sub, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Metric(title: String, value: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, color = Pal.Sub, fontSize = 12.sp)
            Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
fun ExtraSettings() {
    val ctx = LocalContext.current
    var sens by remember { mutableStateOf(Prefs.sens(ctx)) }
    var lim by remember { mutableIntStateOf(Prefs.speedLimit(ctx)) }
    var info by remember { mutableStateOf("") }
    Text("Sensibilidade dos alertas", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("L" to "Baixa", "M" to "Média", "H" to "Alta").forEach { (k, l) ->
            FilterChip(sens == k, { sens = k; Prefs.setSens(ctx, k) }, { Text(l) })
        }
    }
    Text("Avisar acima de", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(80, 100, 110, 120).forEach { v -> FilterChip(lim == v, { lim = v; Prefs.setSpeedLimit(ctx, v) }, { Text("$v") }) }
    }
    Text("(km/h)", color = Pal.Sub, fontSize = 12.sp)
    OutlinedButton(onClick = { info = concurrentInfo(ctx) }) { Text("Testar câmeras simultâneas") }
    if (info.isNotEmpty()) Text(info, fontSize = 13.sp)
}

private fun concurrentInfo(ctx: Context): String {
    if (Build.VERSION.SDK_INT < 30) return "É preciso Android 11 ou mais novo."
    return concurrentInfo30(ctx)
}

@RequiresApi(30)
private fun concurrentInfo30(ctx: Context): String {
    val sets = ctx.getSystemService(CameraManager::class.java).concurrentCameraIds
    return if (sets.any { it.size >= 2 })
        "Este aparelho informa suporte a duas câmeras ao mesmo tempo: " + sets.joinToString { it.joinToString("+") }
    else "Este aparelho não libera duas câmeras ao mesmo tempo para apps."
}
