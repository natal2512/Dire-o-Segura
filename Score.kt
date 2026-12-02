package br.com.direcaosegura

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Score {
    private const val DAY = 86_400_000L
    private fun weight(t: String) = when (t) { "COLISAO" -> 15.0; "FREADA" -> 4.0; "PALAVRA" -> 0.0; else -> 3.0 }

    /** Nota de 0 a 100: pontos perdidos por 100 km rodados, com peso por tipo de alerta. */
    fun raw(km: Double, events: List<EventItem>): Int {
        val w = events.sumOf { weight(it.type) }
        return (100.0 - w * 100.0 / km * 0.8).coerceIn(0.0, 100.0).roundToInt()
    }

    fun label(s: Int) = when { s >= 90 -> "Excelente"; s >= 75 -> "Bom"; s >= 60 -> "Regular"; else -> "Atenção" }

    fun tip(km: Double, events: List<EventItem>): String {
        if (km < 5) return "Faça ao menos 5 km de viagem com a gravação ligada para gerar sua nota."
        val top = events.groupingBy { it.type }.eachCount().maxByOrNull { it.value }?.key
        return when (top) {
            "FREADA" -> "Mantenha mais distância do carro da frente para frear com suavidade."
            "ACELERACAO" -> "Acelere de forma gradual nas saídas e retomadas."
            "VELOCIDADE" -> "Fique abaixo do limite de velocidade configurado."
            "COLISAO" -> "Houve impacto detectado. Revise os vídeos protegidos."
            else -> "Continue assim: nenhum alerta nos últimos 30 dias."
        }
    }

    fun dayStart(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun window(): Long = DAY
}

@Composable
fun ScoreTab() {
    val ctx = LocalContext.current
    val rec by RecorderState.recording.collectAsState()
    var trips by remember { mutableStateOf(listOf<TripItem>()) }
    var events by remember { mutableStateOf(listOf<EventItem>()) }
    LaunchedEffect(rec) { trips = Store.trips(ctx); events = Store.events(ctx) }

    val now = System.currentTimeMillis()
    val from = now - 30 * Score.window()
    val t30 = trips.filter { it.start >= from }
    val e30 = events.filter { it.t >= from }
    val km30 = t30.sumOf { it.distM } / 1000.0
    val score = if (km30 >= 5) Score.raw(km30, e30) else 0
    val kmAll = trips.sumOf { it.distM } / 1000.0

    val today = Score.dayStart()
    val days = (6 downTo 0).map { today - it * Score.window() }
    val dayScores = days.map { d ->
        val km = trips.filter { it.start >= d && it.start < d + Score.window() }.sumOf { it.distM } / 1000.0
        if (km < 1) null else Score.raw(km, events.filter { it.t >= d && it.t < d + Score.window() })
    }
    val wd = remember { SimpleDateFormat("EEE", Locale("pt", "BR")) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp).padding(bottom = 110.dp)) {
        Text("Pontuação", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Últimos 30 dias", color = Pal.Sub, fontSize = 13.sp)
                Box(Modifier.size(170.dp).padding(8.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 18.dp.toPx()
                        val sz = Size(size.width - w, size.height - w)
                        val tl = Offset(w / 2, w / 2)
                        drawArc(Pal.Line, 0f, 360f, false, tl, sz, style = Stroke(w))
                        if (score > 0) drawArc(Pal.Ok, -90f, score * 3.6f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Text("$score", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
                }
                Text(if (km30 >= 5) Score.label(score) else "Sem dados suficientes", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("%.1f km nos últimos 30 dias".format(km30), color = Pal.Sub, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
            Column(Modifier.padding(20.dp)) {
                Text("Últimos 7 dias", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                    days.forEachIndexed { i, d ->
                        val s = dayScores[i]
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(s?.toString() ?: "-", fontSize = 11.sp, color = Pal.Sub)
                            Box(Modifier.width(22.dp).height(if (s == null) 4.dp else (s * 0.7f).dp.coerceAtLeast(4.dp))
                                .background(if (s == null) Pal.Line else Pal.Ok, RoundedCornerShape(6.dp)))
                            Text(wd.format(Date(d)).take(1).uppercase(), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dica", fontWeight = FontWeight.Bold)
                Text(Score.tip(km30, e30))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Pal.Card)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Conquistas", fontWeight = FontWeight.Bold)
                val list = listOf(
                    "Primeira viagem" to trips.isNotEmpty(),
                    "100 km rodados" to (kmAll >= 100),
                    "Direção limpa (50 km sem alertas)" to (km30 >= 50 && e30.isEmpty())
                )
                list.forEach { (n, ok) ->
                    Text((if (ok) "✔ " else "○ ") + n, color = if (ok) Pal.Ok else Pal.Sub)
                }
            }
        }
    }
}
