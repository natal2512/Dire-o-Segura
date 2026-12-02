package br.com.direcaosegura

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.io.File

data class TripItem(val start: Long, val end: Long, val distM: Double)

data class EventItem(val t: Long, val type: String, val speed: Int, val lat: Double, val lon: Double)

/** Eventos e viagens ficam em arquivos .jsonl na mesma pasta dos vídeos. */
object Store {
    fun dir(c: Context) = File(c.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "DirecaoSegura").apply { mkdirs() }
    private fun evFile(c: Context) = File(dir(c), "eventos.jsonl")
    private fun tripFile(c: Context) = File(dir(c), "viagens.jsonl")

    fun addEvent(c: Context, type: String, lat: Double, lon: Double, speed: Int, t: Long) {
        val o = JSONObject().put("t", t).put("type", type).put("speed", speed).put("lat", lat).put("lon", lon)
        evFile(c).appendText(o.toString() + "\n")
    }

    fun events(c: Context): List<EventItem> {
        val f = evFile(c)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull {
            try {
                val o = JSONObject(it)
                EventItem(o.getLong("t"), o.getString("type"), o.getInt("speed"), o.getDouble("lat"), o.getDouble("lon"))
            } catch (e: Exception) { null }
        }.reversed()
    }

    fun addTrip(c: Context, start: Long, end: Long, distM: Double, maxKmh: Int, events: Int) {
        val o = JSONObject().put("start", start).put("end", end).put("dist", distM).put("max", maxKmh).put("events", events)
        tripFile(c).appendText(o.toString() + "\n")
    }

    /** Retorna (viagens, segundos totais, km totais). */
    fun totals(c: Context): Triple<Int, Long, Double> {
        val f = tripFile(c)
        if (!f.exists()) return Triple(0, 0L, 0.0)
        var n = 0; var sec = 0L; var m = 0.0
        f.readLines().forEach {
            try {
                val o = JSONObject(it)
                n++; sec += (o.getLong("end") - o.getLong("start")) / 1000; m += o.getDouble("dist")
            } catch (e: Exception) { }
        }
        return Triple(n, sec, m / 1000.0)
    }

    fun trips(c: Context): List<TripItem> {
        val f = tripFile(c)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull {
            try {
                val o = JSONObject(it)
                TripItem(o.getLong("start"), o.getLong("end"), o.getDouble("dist"))
            } catch (e: Exception) { null }
        }
    }
}
