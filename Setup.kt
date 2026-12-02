package br.com.direcaosegura

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Lista "Primeiros passos": some sozinha quando tudo estiver configurado. */
@Composable
fun SetupCard(go: (Int) -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var askBattery by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val refresh = tick
    val need = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
    val missing = need.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
    val items = listOf<Triple<String, Boolean, () -> Unit>>(
        Triple("Permitir câmera, microfone e localização", missing.isEmpty()) { launcher.launch(missing.toTypedArray()) },
        Triple("Liberar o app nas restrições de bateria", isIgnoringBattery(ctx)) { askBattery = true },
        Triple("Cadastrar um contato de emergência", SilentAlert.contactList(ctx).isNotEmpty()) { go(3) },
        Triple("Definir a palavra secreta e baixar o modelo de voz", Prefs.keyword(ctx).isNotBlank() && VoiceModel.ready(ctx)) { go(3) },
        Triple("Entrar com o Google para guardar no Drive", Prefs.driveConnected(ctx)) { go(3) }
    )
    val done = items.count { it.second }
    if (askBattery) BatteryDialog { askBattery = false; tick++ }
    if (done == items.size || refresh < 0) return
    CardBox(Modifier.fillMaxWidth()) {
        Text("Primeiros passos: $done de ${items.size}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Pal.Text)
        Text("Toque em cada item pendente para resolver.", color = Pal.Sub, fontSize = 12.sp)
        items.forEach { (label, ok, action) ->
            Row(Modifier.fillMaxWidth().clickable(enabled = !ok) { action() }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (ok) "✔" else "○", color = if (ok) Pal.Ok else Pal.Warn, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(label, color = if (ok) Pal.Sub else Pal.Text, fontSize = 14.sp)
            }
        }
    }
}
