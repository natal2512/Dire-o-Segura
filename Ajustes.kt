package br.com.direcaosegura

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Section(title: String, note: String?, content: @Composable ColumnScope.() -> Unit) {
    CardBox(Modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Pal.Text)
        if (note != null) Text(note, color = Pal.Sub, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun ContactFields(i: Int) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Prefs.cName(ctx, i)) }
    var phone by remember { mutableStateOf(Prefs.cPhone(ctx, i)) }
    var mail by remember { mutableStateOf(Prefs.cEmail(ctx, i)) }
    Text(if (i == 1) "Contato 1 (principal)" else "Contato $i (opcional)", color = Pal.Sub, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            name, { name = it; Prefs.setCName(ctx, i, it) }, label = { Text("Nome") }, singleLine = true,
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            phone, { phone = it; Prefs.setCPhone(ctx, i, it) }, label = { Text("Celular com DDD") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.weight(1.2f)
        )
    }
    OutlinedTextField(
        mail, { mail = it; Prefs.setCEmail(ctx, i, it) }, label = { Text("E-mail (recebe o aviso automático)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun SettingsTab() {
    val ctx = LocalContext.current
    val handler = remember { Handler(Looper.getMainLooper()) }
    var kw by remember { mutableStateOf(Prefs.keyword(ctx)) }
    var showKw by remember { mutableStateOf(false) }
    var voiceOn by remember { mutableStateOf(Prefs.voiceOn(ctx)) }
    var model by remember { mutableStateOf(VoiceModel.ready(ctx)) }
    var dl by remember { mutableStateOf("") }
    var tpl by remember { mutableStateOf(Prefs.msgTemplate(ctx)) }
    var status by remember { mutableStateOf("") }
    var quick by remember { mutableStateOf(false) }
    var legal by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(Prefs.mode(ctx)) }
    var ret by remember { mutableIntStateOf(Prefs.retention(ctx)) }

    if (quick) QuickSendDialog(SilentAlert.build(ctx, SilentAlert.bestLocation(ctx, null), true)) { quick = false }
    if (legal) LegalDialog { legal = false }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Ajustes", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pal.Text)

        Section(
            "Contatos de emergência",
            "Até 3 pessoas. O e-mail recebe o aviso automático (e passa a ver a pasta com as provas no seu Drive). O celular é usado para avisar por WhatsApp ou SMS. Preencha ao menos 1."
        ) {
            (1..3).forEach { ContactFields(it) }
        }

        Section(
            "Mensagem de alerta",
            "Este texto é enviado a cada vez que você falar a palavra secreta. {data_hora}, {local} e {pasta} são trocados sozinhos. Se você apagar {data_hora} ou {local}, o app acrescenta no final."
        ) {
            OutlinedTextField(
                tpl, { tpl = it; Prefs.setMsgTemplate(ctx, it) }, label = { Text("Texto da mensagem") },
                minLines = 4, modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { tpl = SilentAlert.DEFAULT; Prefs.setMsgTemplate(ctx, SilentAlert.DEFAULT) }, modifier = Modifier.fillMaxWidth()) {
                Text("Restaurar mensagem padrão")
            }
            Button(onClick = {
                status = "Enviando..."
                Thread {
                    val loc = SilentAlert.bestLocation(ctx, null)
                    AlertSender.dispatch(ctx, loc, true)
                    handler.post {
                        status = when {
                            !Prefs.driveConnected(ctx) -> "Para o aviso automático por e-mail, entre com o Google na seção Google Drive."
                            SilentAlert.contactList(ctx).none { it.email.contains("@") } -> "Preencha o e-mail de pelo menos um contato."
                            else -> "Alerta de teste na fila. Os contatos recebem um e-mail do Google Drive."
                        }
                    }
                }.start()
            }, modifier = Modifier.fillMaxWidth()) { Text("Enviar alerta de teste") }
            OutlinedButton(onClick = { quick = true }, modifier = Modifier.fillMaxWidth()) { Text("Testar aviso por WhatsApp ou SMS") }
            if (status.isNotEmpty()) Text(status, color = Pal.Cyan, fontSize = 13.sp)
        }

        Section(
            "Palavra secreta",
            "Com a proteção ligada, fale a palavra em voz normal: o app registra o alerta, avisa os contatos e protege o vídeo, sem som nem tela. Escreva por extenso (ex.: salmo noventa e um); números como 91 também funcionam."
        ) {
            OutlinedTextField(
                kw, { kw = it; Prefs.setKeyword(ctx, it) }, label = { Text("Palavra ou frase") }, singleLine = true,
                visualTransformation = if (showKw) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKw = !showKw }) {
                        Icon(if (showKw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Mostrar ou ocultar")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Escutar a palavra", Modifier.weight(1f), color = Pal.Text)
                Switch(voiceOn, { voiceOn = it; Prefs.setVoiceOn(ctx, it) })
            }
            Text(
                if (model) "Modelo de voz: pronto" else "Modelo de voz: não baixado (cerca de 31 MB, precisa de internet)",
                color = if (model) Pal.Ok else Pal.Warn, fontSize = 13.sp
            )
            if (!model) Button(onClick = {
                dl = "Baixando... 0%"
                Thread {
                    val ok = VoiceModel.download(ctx) { p -> handler.post { dl = "Baixando... $p%" } }
                    handler.post { model = ok; dl = if (ok) "Pronto." else "Não foi possível baixar. Tente com Wi-Fi." }
                }.start()
            }, modifier = Modifier.fillMaxWidth()) { Text("Baixar modelo de voz") }
            if (dl.isNotEmpty()) Text(dl, color = Pal.Cyan, fontSize = 13.sp)
        }

        Section("O que gravar", "Usado a partir da próxima atualização.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUDIO" to "Só áudio", "IMAGE" to "Só imagem", "BOTH" to "Imagem e som").forEach { (k, l) ->
                    FilterChip(mode == k, { mode = k; Prefs.setMode(ctx, k) }, { Text(l) })
                }
            }
        }

        Section("Guardar no Drive por", "Arquivos mais antigos são apagados do Drive. Usado a partir da próxima atualização.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(24 to "24 horas", 72 to "72 horas").forEach { (h, l) ->
                    FilterChip(ret == h, { ret = h; Prefs.setRetention(ctx, h) }, { Text(l) })
                }
            }
        }

        Section("Gravação e alertas", null) { RecordingSettings() }

        DriveCard()

        Section("Privacidade e termos", "Seus dados ficam no seu celular e no seu Google Drive. O app não envia nada para servidores do desenvolvedor.") {
            OutlinedButton(onClick = { legal = true }, modifier = Modifier.fillMaxWidth()) { Text("Ler resumo de privacidade e termos") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LegalDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Privacidade e termos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("O que o app usa: câmera, microfone, localização e sensores de movimento, só para gravar, detectar eventos de direção e montar o alerta.")
                Text("Onde ficam os dados: no seu celular e, se você ativar, na pasta DirecaoSegura do seu Google Drive. Nada é enviado a servidores do desenvolvedor.")
                Text("Voz: a palavra secreta é reconhecida no próprio aparelho, sem internet. O áudio da escuta não é guardado.")
                Text("Contatos: nome, celular e e-mail ficam só no seu celular. Quem recebe o aviso por e-mail passa a ver a pasta com as provas.")
                Text("Pessoas gravadas: avise que há gravação no veículo (por exemplo, com um adesivo). Você é responsável pelo uso das imagens.")
                Text("Em emergência, ligue 190 (polícia) ou 192 (SAMU). O app é uma ajuda e não garante o envio nem a leitura do aviso.")
                Text("Para apagar tudo: desinstale o app, apague a pasta no Drive e retire o acesso em myaccount.google.com/permissions.")
                Text("Os textos completos estão na Política de Privacidade e nos Termos de Uso, disponíveis na página do app.")
            }
        },
        confirmButton = { TextButton(onClose) { Text("Fechar") } }
    )
}

@Composable
private fun RecordingSettings() {
    val ctx = LocalContext.current
    var seg by remember { mutableIntStateOf(Prefs.segMin(ctx)) }
    var q by remember { mutableStateOf(Prefs.quality(ctx)) }
    var audio by remember { mutableStateOf(Prefs.audio(ctx)) }
    var limit by remember { mutableIntStateOf(Prefs.limitGb(ctx)) }
    Text("Duração de cada trecho", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 3, 5).forEach { m -> FilterChip(seg == m, { seg = m; Prefs.setSegMin(ctx, m) }, { Text("$m min") }) }
    }
    Text("Qualidade (480p gasta menos bateria e espaço)", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("AUTO" to "Auto", "SD" to "480p", "HD" to "720p", "FHD" to "1080p", "UHD" to "4K").forEach { (k, l) ->
            FilterChip(q == k, { q = k; Prefs.setQuality(ctx, k) }, { Text(l) })
        }
    }
    Text("Espaço máximo no celular", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 2, 8, 16, 32).forEach { g -> FilterChip(limit == g, { limit = g; Prefs.setLimitGb(ctx, g) }, { Text(if (g == 0) "Auto" else "$g GB") }) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Gravar áudio no vídeo", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(audio, { audio = it; Prefs.setAudio(ctx, it) })
    }
    ExtraSettings()
    Text("As mudanças valem na próxima gravação.", color = Pal.Sub, fontSize = 13.sp)
}
