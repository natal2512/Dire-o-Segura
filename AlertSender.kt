package br.com.direcaosegura

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Avisos permitidos pela Play Store (sem a permissão de SMS):
 * 1) automático e silencioso: o Google Drive envia um e-mail aos contatos com o texto do alerta e o link das provas;
 * 2) um toque: uma notificação sem som abre WhatsApp ou SMS já com a mensagem pronta.
 */
object AlertSender {
    fun dispatch(ctx: Context, loc: Location?, test: Boolean) {
        val text = SilentAlert.build(ctx, loc, test)
        val emails = SilentAlert.contactList(ctx).map { it.email }.filter { it.contains("@") }
        val auto = Prefs.driveConnected(ctx) && emails.isNotEmpty()
        if (auto) {
            val req = OneTimeWorkRequestBuilder<AlertWorker>()
                .setInputData(workDataOf("text" to text, "emails" to emails.joinToString(",")))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
        quickNotification(ctx, text, auto)
    }

    private fun quickNotification(ctx: Context, text: String, auto: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("quick", "Aviso rápido", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false)
        })
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("alert_msg", text)
        }
        val pi = PendingIntent.getActivity(ctx, (System.currentTimeMillis() % 100000).toInt(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(4, NotificationCompat.Builder(ctx, "quick")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Alerta registrado")
            .setContentText(if (auto) "Aviso por e-mail na fila. Toque para avisar também por WhatsApp ou SMS." else "Toque para avisar por WhatsApp ou SMS.")
            .setContentIntent(pi).setSilent(true).setAutoCancel(true).build())
    }
}

class AlertWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        val c = applicationContext
        val text = inputData.getString("text") ?: return Result.failure()
        val emails = (inputData.getString("emails") ?: "").split(",").filter { it.contains("@") }
        return try {
            val tk = DriveSync.token(c)
            if (tk == null) { Prefs.setDriveMsg(c, "Entre novamente com o Google para os avisos por e-mail"); return Result.failure() }
            val root = DriveApi.folder(tk, "DirecaoSegura", null)
            Prefs.setDriveFolder(c, root)
            val stamp = SimpleDateFormat("dd-MM-yyyy HH.mm.ss", Locale("pt", "BR")).format(Date())
            val f = File(c.cacheDir, "ALERTA.txt")
            f.writeText(text)
            val id = DriveApi.upload(tk, f, root, "text/plain", "ALERTA $stamp.txt")
            f.delete()
            for (e in emails) {
                try { DriveApi.share(tk, root, e, null) } catch (x: Exception) { }
                try { DriveApi.share(tk, id, e, text) } catch (x: Exception) { }
            }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }
}

@Composable
fun QuickSendDialog(msg: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val list = remember { SilentAlert.contactList(ctx).filter { it.phone.count { ch -> ch.isDigit() } >= 8 } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Avisar agora") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (list.isEmpty()) Text("Cadastre o celular de um contato em Ajustes para usar WhatsApp ou SMS.")
                list.forEach { c ->
                    Text(c.name.ifBlank { c.phone }, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${SilentAlert.intl(c.phone)}?text=${Uri.encode(msg)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) { }
                        }) { Text("WhatsApp") }
                        OutlinedButton(onClick = {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${c.phone}")).putExtra("sms_body", msg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) { }
                        }) { Text("SMS") }
                    }
                }
                Text("O app abre a conversa com a mensagem pronta. Falta só tocar em enviar.", modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClose) { Text("Fechar") } }
    )
}
