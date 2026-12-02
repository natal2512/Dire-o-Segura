package br.com.direcaosegura

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("dn", Context.MODE_PRIVATE)
    fun segMin(c: Context) = sp(c).getInt("seg", 3)
    fun setSegMin(c: Context, v: Int) = sp(c).edit().putInt("seg", v).apply()
    fun quality(c: Context) = sp(c).getString("q", "AUTO") ?: "AUTO"
    fun setQuality(c: Context, v: String) = sp(c).edit().putString("q", v).apply()
    fun audio(c: Context) = sp(c).getBoolean("audio", true)
    fun setAudio(c: Context, v: Boolean) = sp(c).edit().putBoolean("audio", v).apply()
    fun limitGb(c: Context) = sp(c).getInt("limit", 0)
    fun setLimitGb(c: Context, v: Int) = sp(c).edit().putInt("limit", v).apply()
    fun camMode(c: Context) = sp(c).getString("cam", "BACK") ?: "BACK"
    fun setCamMode(c: Context, v: String) = sp(c).edit().putString("cam", v).apply()
    fun sens(c: Context) = sp(c).getString("sens", "M") ?: "M"
    fun setSens(c: Context, v: String) = sp(c).edit().putString("sens", v).apply()
    fun speedLimit(c: Context) = sp(c).getInt("speed", 110)
    fun setSpeedLimit(c: Context, v: Int) = sp(c).edit().putInt("speed", v).apply()
    fun batteryAsked(c: Context) = sp(c).getBoolean("batt", false)
    fun setBatteryAsked(c: Context) = sp(c).edit().putBoolean("batt", true).apply()
    fun driveConnected(c: Context) = sp(c).getBoolean("d_conn", false)
    fun setDriveConnected(c: Context, v: Boolean) = sp(c).edit().putBoolean("d_conn", v).apply()
    fun driveOn(c: Context) = sp(c).getBoolean("d_on", false)
    fun setDriveOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("d_on", v).apply()
    fun driveMode(c: Context) = sp(c).getString("d_mode", "ALL") ?: "ALL"
    fun setDriveMode(c: Context, v: String) = sp(c).edit().putString("d_mode", v).apply()
    fun driveWifi(c: Context) = sp(c).getBoolean("d_wifi", true)
    fun setDriveWifi(c: Context, v: Boolean) = sp(c).edit().putBoolean("d_wifi", v).apply()
    fun driveDelete(c: Context) = sp(c).getBoolean("d_del", false)
    fun setDriveDelete(c: Context, v: Boolean) = sp(c).edit().putBoolean("d_del", v).apply()
    fun driveMsg(c: Context) = sp(c).getString("d_msg", "") ?: ""
    fun setDriveMsg(c: Context, v: String) = sp(c).edit().putString("d_msg", v).apply()
    fun contactName(c: Context) = sp(c).getString("c_name", "") ?: ""
    fun setContactName(c: Context, v: String) = sp(c).edit().putString("c_name", v).apply()
    fun contactPhone(c: Context) = sp(c).getString("c_phone", "") ?: ""
    fun setContactPhone(c: Context, v: String) = sp(c).edit().putString("c_phone", v).apply()
    fun keyword(c: Context) = sp(c).getString("kw", "") ?: ""
    fun setKeyword(c: Context, v: String) = sp(c).edit().putString("kw", v).apply()
    fun mode(c: Context) = sp(c).getString("mode", "BOTH") ?: "BOTH"
    fun setMode(c: Context, v: String) = sp(c).edit().putString("mode", v).apply()
    fun retention(c: Context) = sp(c).getInt("ret", 24)
    fun setRetention(c: Context, v: Int) = sp(c).edit().putInt("ret", v).apply()
    fun cName(c: Context, i: Int) = sp(c).getString(if (i == 1) "c_name" else "c_name$i", "") ?: ""
    fun setCName(c: Context, i: Int, v: String) = sp(c).edit().putString(if (i == 1) "c_name" else "c_name$i", v).apply()
    fun cPhone(c: Context, i: Int) = sp(c).getString(if (i == 1) "c_phone" else "c_phone$i", "") ?: ""
    fun setCPhone(c: Context, i: Int, v: String) = sp(c).edit().putString(if (i == 1) "c_phone" else "c_phone$i", v).apply()
    fun msgTemplate(c: Context) = sp(c).getString("msg", SilentAlert.DEFAULT) ?: SilentAlert.DEFAULT
    fun setMsgTemplate(c: Context, v: String) = sp(c).edit().putString("msg", v).apply()
    fun voiceOn(c: Context) = sp(c).getBoolean("voice", true)
    fun setVoiceOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("voice", v).apply()
    fun driveFolder(c: Context) = sp(c).getString("d_folder", "") ?: ""
    fun setDriveFolder(c: Context, v: String) = sp(c).edit().putString("d_folder", v).apply()
    fun cEmail(c: Context, i: Int) = sp(c).getString("c_mail$i", "") ?: ""
    fun setCEmail(c: Context, i: Int, v: String) = sp(c).edit().putString("c_mail$i", v).apply()
}
