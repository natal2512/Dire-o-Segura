package br.com.direcaosegura

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val alertMsg = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        alertMsg.value = intent?.getStringExtra("alert_msg")
        setContent {
            DSTheme { Surface(Modifier.fillMaxSize(), color = Pal.Bg) { App(alertMsg.value) { alertMsg.value = null } } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        alertMsg.value = intent.getStringExtra("alert_msg")
    }
}

private fun startRec(ctx: Context) {
    ContextCompat.startForegroundService(ctx, Intent(ctx, RecordingService::class.java))
}

private fun stopRec(ctx: Context) {
    ctx.startService(Intent(ctx, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
}

fun batteryTemp(ctx: Context): Float? {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val t = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    return if (t < 0) null else t / 10f
}

/** Cuida das permissões e do aviso de bateria; entrega uma função única "ligar/desligar proteção". */
@Composable
fun RecordGate(content: @Composable (toggle: () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val rec by RecorderState.recording.collectAsState()
    var askBattery by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.CAMERA] == true) startRec(ctx)
        else Toast.makeText(ctx, "Permita a câmera para gravar", Toast.LENGTH_LONG).show()
    }
    val toggle: () -> Unit = {
        if (rec) stopRec(ctx)
        else if (!isIgnoringBattery(ctx) && !Prefs.batteryAsked(ctx)) askBattery = true
        else {
            val need = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
            val missing = need.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) startRec(ctx) else launcher.launch(missing.toTypedArray())
        }
    }
    if (askBattery) BatteryDialog { askBattery = false }
    content(toggle)
}

@Composable
fun App(alert: String? = null, onAlertClose: () -> Unit = {}) {
    var tab by remember { mutableIntStateOf(0) }
    if (alert != null) QuickSendDialog(alert, onAlertClose)
    RecordGate { toggle ->
        Scaffold(containerColor = Pal.Bg, bottomBar = { NavBar(tab) { tab = it } }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> Dashboard(toggle) { tab = it }
                    1 -> CameraTab(toggle)
                    2 -> HistoryTab()
                    else -> SettingsTab()
                }
            }
        }
    }
}

@Composable
fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf<Pair<ImageVector, String>>(
        Icons.Filled.Home to "Início", Icons.Filled.Videocam to "Câmera",
        Icons.Filled.History to "Histórico", Icons.Filled.Settings to "Ajustes"
    )
    NavigationBar(containerColor = Pal.Card) {
        items.forEachIndexed { i, (icon, label) ->
            NavigationBarItem(
                selected = selected == i, onClick = { onSelect(i) },
                icon = { Icon(icon, label) }, label = { Text(label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Pal.Ok, selectedTextColor = Pal.Ok, indicatorColor = Color(0x3310B981),
                    unselectedIconColor = Pal.Sub, unselectedTextColor = Pal.Sub
                )
            )
        }
    }
}

@Composable
private fun InfoCard(title: String, icon: ImageVector, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    CardBox(modifier.heightIn(min = 112.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = Pal.Cyan, modifier = Modifier.size(18.dp))
            Text(title, color = Pal.Sub, fontSize = 13.sp)
        }
        content()
    }
}

@Composable
fun Dashboard(toggle: () -> Unit, go: (Int) -> Unit) {
    val ctx = LocalContext.current
    val rec by RecorderState.recording.collectAsState()
    val elapsed by RecorderState.elapsed.collectAsState()
    val vs by RecorderState.voice.collectAsState()
    var temp by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableIntStateOf(0) }
    var alertsToday by remember { mutableIntStateOf(0) }
    var showKey by remember { mutableStateOf(false) }
    LaunchedEffect(rec) {
        while (true) {
            temp = batteryTemp(ctx)
            val r = withContext(Dispatchers.IO) {
                val start = Score.dayStart()
                Pair(DriveSync.pending(ctx).size, Store.events(ctx).count { it.t >= start })
            }
            pending = r.first; alertsToday = r.second
            delay(10_000)
        }
    }
    val kw = Prefs.keyword(ctx)
    val mode = when (Prefs.mode(ctx)) { "AUDIO" -> "Só áudio"; "IMAGE" -> "Só imagem"; else -> "Imagem e som" }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Direção Segura", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
            Text("Proteção para quem vive de dirigir", color = Pal.Sub, fontSize = 14.sp)
        }
        CardBox(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).background(if (rec) Pal.Ok else Pal.Sub, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (rec) "PROTEGIDO" else "PROTEÇÃO DESLIGADA", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    color = if (rec) Pal.Ok else Pal.Text
                )
            }
            if (rec) Text("Gravando há %02d:%02d".format(elapsed / 60, elapsed % 60), color = Pal.Sub)
            else Text("Toque no botão para começar a gravar.", color = Pal.Sub, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = toggle, modifier = Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (rec) Pal.Bad else Pal.Ok, contentColor = if (rec) Color.White else Color(0xFF04201A))
            ) {
                Icon(Icons.Filled.Shield, null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (rec) "Parar proteção" else "Iniciar proteção", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        SetupCard(go)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard("Palavra-chave", Icons.Filled.VpnKey, Modifier.weight(1f).clickable { go(3) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (kw.isEmpty()) "Não definida" else if (showKey) kw else "••••••",
                        color = Pal.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                    )
                    if (kw.isNotEmpty()) IconButton(onClick = { showKey = !showKey }, modifier = Modifier.size(32.dp)) {
                        Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Mostrar ou ocultar", tint = Pal.Sub)
                    }
                }
                if (rec && kw.isNotEmpty() && vs.isNotEmpty()) Text(vs, color = if (vs == "Escutando") Pal.Cyan else Pal.Warn, fontSize = 12.sp)
            }
            InfoCard("Modo", Icons.Filled.Mic, Modifier.weight(1f).clickable { go(3) }) {
                Text(mode, color = Pal.Text, fontWeight = FontWeight.Bold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard("Google Drive", Icons.Filled.Cloud, Modifier.weight(1f).clickable { go(3) }) {
                val connected = Prefs.driveConnected(ctx)
                Text(
                    if (!connected) "Desconectado" else if (!Prefs.driveOn(ctx)) "Conectado, envio desligado" else "Conectado",
                    color = if (connected) Pal.Ok else Pal.Warn, fontWeight = FontWeight.Bold
                )
                if (connected && Prefs.driveOn(ctx)) Text("$pending para enviar", color = Pal.Sub, fontSize = 13.sp)
            }
            InfoCard("Temperatura", Icons.Filled.Thermostat, Modifier.weight(1f)) {
                val t = temp
                Text(
                    if (t == null) "—" else "%.1f °C".format(Locale("pt", "BR"), t),
                    color = if (t == null) Pal.Sub else if (t >= 42f) Pal.Bad else if (t >= 38f) Pal.Warn else Pal.Ok,
                    fontWeight = FontWeight.Bold, fontSize = 20.sp
                )
                Text(if (t != null && t >= 42f) "Muito quente" else "Aparelho", color = Pal.Sub, fontSize = 13.sp)
            }
        }
        CardBox(Modifier.fillMaxWidth().clickable { go(2) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = if (alertsToday > 0) Pal.Warn else Pal.Sub)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Alertas de hoje", color = Pal.Sub, fontSize = 13.sp)
                    Text(if (alertsToday == 0) "Nenhum alerta" else "$alertsToday alertas", fontWeight = FontWeight.Bold)
                }
                Text("Ver", color = Pal.Cyan)
            }
        }
    }
}

@Composable
fun CameraTab(toggle: () -> Unit) {
    val rec by RecorderState.recording.collectAsState()
    val elapsed by RecorderState.elapsed.collectAsState()
    val msg by RecorderState.message.collectAsState()
    val bytes by RecorderState.bytes.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { c ->
            PreviewView(c).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                RecorderState.setPreview(surfaceProvider)
            }
        }, onRelease = { RecorderState.setPreview(null) }, modifier = Modifier.fillMaxSize())
        if (!rec) Text("Toque no botão para gravar", color = Color.White, fontSize = 18.sp, modifier = Modifier.align(Alignment.Center))
        CameraChips(Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        if (rec) Text(
            "● %02d:%02d  •  %d MB".format(elapsed / 60, elapsed % 60, bytes / 1048576), color = Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp)
                .background(Color(0x99000000), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 6.dp)
        )
        if (msg.isNotEmpty()) Text(msg, color = Pal.Warn, modifier = Modifier.align(Alignment.TopCenter).padding(top = 104.dp, start = 16.dp, end = 16.dp))
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).size(84.dp).clip(CircleShape)
                .background(Color.White).clickable { toggle() }, contentAlignment = Alignment.Center
        ) {
            if (rec) Box(Modifier.size(32.dp).background(Pal.Bad, RoundedCornerShape(6.dp)))
            else Box(Modifier.size(64.dp).background(Pal.Bad, CircleShape))
        }
    }
}

@Composable
fun HistoryTab() {
    var sub by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Alertas", "Vídeos", "Pontuação").forEachIndexed { i, l -> FilterChip(sub == i, { sub = i }, { Text(l) }) }
        }
        when (sub) {
            0 -> AlertsTab()
            1 -> VideosScreen()
            else -> ScoreTab()
        }
    }
}
