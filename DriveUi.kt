package br.com.direcaosegura

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DriveCard() {
    val ctx = LocalContext.current
    var connected by remember { mutableStateOf(Prefs.driveConnected(ctx)) }
    var on by remember { mutableStateOf(Prefs.driveOn(ctx)) }
    var wifi by remember { mutableStateOf(Prefs.driveWifi(ctx)) }
    var del by remember { mutableStateOf(Prefs.driveDelete(ctx)) }
    var mode by remember { mutableStateOf(Prefs.driveMode(ctx)) }
    var msg by remember { mutableStateOf(Prefs.driveMsg(ctx)) }
    var pending by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, mode) {
        pending = withContext(Dispatchers.IO) { DriveSync.pending(ctx).size }
        msg = Prefs.driveMsg(ctx)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val d = r.data
            if (d == null) msg = "O Google não devolveu resposta. Tente de novo."
            else try {
                Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(d)
                Prefs.setDriveConnected(ctx, true); connected = true; msg = "Conectado ao Google Drive"
            } catch (e: Exception) { msg = "Não foi possível entrar: ${e.message}" }
        } else {
            var code = ""
            val d = r.data
            if (d != null) try {
                Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(d)
            } catch (e: com.google.android.gms.common.api.ApiException) { code = " (código ${e.statusCode})" } catch (e: Exception) { }
            msg = "Login cancelado$code. Se o Google mostrou \"acesso bloqueado\", adicione seu e-mail como usuário de teste no Google Cloud."
        }
    }
    fun connect() {
        Identity.getAuthorizationClient(ctx).authorize(DriveSync.request())
            .addOnSuccessListener { res ->
                val pi = res.pendingIntent
                if (res.hasResolution() && pi != null) launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                else { Prefs.setDriveConnected(ctx, true); connected = true; msg = "Conectado ao Google Drive" }
            }
            .addOnFailureListener { e -> msg = "Falha ao entrar: ${e.message}" }
    }
    fun resched() { if (on) DriveSync.schedule(ctx) }

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Backup no Google Drive", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (!connected) {
                Text("Entre com sua conta Google para enviar os vídeos à pasta DirecaoSegura do seu Drive.", fontSize = 14.sp)
                Button(onClick = { connect() }) { Text("Entrar com Google") }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enviar vídeos ao Drive", Modifier.weight(1f))
                    Switch(on, {
                        on = it; Prefs.setDriveOn(ctx, it)
                        if (it) { DriveSync.schedule(ctx); DriveSync.enqueueNow(ctx) } else DriveSync.cancel(ctx)
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "Tudo", "PROT" to "Só impactos").forEach { (k, l) ->
                        FilterChip(mode == k, { mode = k; Prefs.setDriveMode(ctx, k) }, { Text(l) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Só em Wi-Fi", Modifier.weight(1f))
                    Switch(wifi, { wifi = it; Prefs.setDriveWifi(ctx, it); resched() })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Apagar do celular após enviar", Modifier.weight(1f))
                    Switch(del, { del = it; Prefs.setDriveDelete(ctx, it) })
                }
                OutlinedButton(onClick = { DriveSync.enqueueNow(ctx); msg = "Envio na fila"; tick++ }) { Text("Enviar agora") }
                Text("Pendentes: $pending", color = Pal.Sub, fontSize = 13.sp)
            }
            if (msg.isNotEmpty()) Text(msg, fontSize = 13.sp, color = Pal.Text)
        }
    }
}
