package hu.leicar4.bt

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.roundToInt

data class LensItem(
    val name: String,
    val focalMm: Int,
    val maxAperture: Double
) {
    fun label(): String = "$name (${focalMm}mm f/$maxAperture)"
}

data class FilmStock(
    val name: String,
    val iso: Int,
    val pFactor: Double, // t_corr = t^p for t >= 1s (1.0 = no correction)
    val note: String
)

data class FilmFrame(
    val frameNo: Int,
    val timestamp: String,
    val lens: String,
    val mode: String,
    val aperture: String,
    val shutter: String,
    val ev: String,
    val iso: String,
    val note: String = ""
)

class FilmRollStore(context: Context) {
    private val prefs = context.getSharedPreferences("leicar4_film_v4", Context.MODE_PRIVATE)

    val filmStocks = listOf(
        FilmStock("Fomapan 100 / 200 / 400", 400, 1.36, "Erős Schwarzschild 1s felett"),
        FilmStock("Ilford HP5 Plus 400", 400, 1.31, "t^1.31 korrekció"),
        FilmStock("Ilford FP4 Plus 125", 125, 1.26, "t^1.26 korrekció"),
        FilmStock("Kodak Tri-X 400", 400, 1.33, "t^1.33 korrekció"),
        FilmStock("Kodak Portra 400 / Gold 200", 400, 1.30, "t^1.30 korrekció"),
        FilmStock("Fuji Acros 100 II", 100, 1.00, "120s-ig nincs korrekció"),
        FilmStock("Egyedi (korrekció nélkül)", 100, 1.00, "Lineáris idő")
    )

    var rollName: String
        get() = prefs.getString("roll_name", "Tekercs #01") ?: "Tekercs #01"
        set(v) = prefs.edit().putString("roll_name", v).apply()

    var rollCapacity: Int
        get() = prefs.getInt("roll_cap", 36)
        set(v) = prefs.edit().putInt("roll_cap", v).apply()

    var selectedFilmIndex: Int
        get() = prefs.getInt("film_idx", 1).coerceIn(0, filmStocks.lastIndex)
        set(v) = prefs.edit().putInt("film_idx", v).apply()

    var selectedLensIndex: Int
        get() = prefs.getInt("lens_idx", 0)
        set(v) = prefs.edit().putInt("lens_idx", v).apply()

    var autoLogShots: Boolean
        get() = prefs.getBoolean("auto_log", true)
        set(v) = prefs.edit().putBoolean("auto_log", v).apply()

    var autoReconnect: Boolean
        get() = prefs.getBoolean("auto_reconn", true)
        set(v) = prefs.edit().putBoolean("auto_reconn", v).apply()

    var nightMode: Boolean
        get() = prefs.getBoolean("night_mode", false)
        set(v) = prefs.edit().putBoolean("night_mode", v).apply()

    fun loadLenses(): MutableList<LensItem> {
        val raw = prefs.getString("lenses_json", null)
        if (raw == null) {
            val defaults = mutableListOf(
                LensItem("Summilux-R 50", 50, 1.4),
                LensItem("Summicron-R 50", 50, 2.0),
                LensItem("Elmarit-R 28", 28, 2.8),
                LensItem("Elmarit-R 35", 35, 2.8),
                LensItem("Elmarit-R 90", 90, 2.8),
                LensItem("Elmarit-R 135", 135, 2.8)
            )
            saveLenses(defaults)
            return defaults
        }
        val list = mutableListOf<LensItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(LensItem(o.getString("n"), o.getInt("f"), o.getDouble("a")))
            }
        } catch (_: Exception) {}
        if (list.isEmpty()) list.add(LensItem("Summilux-R 50", 50, 1.4))
        return list
    }

    fun saveLenses(list: List<LensItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("n", it.name).put("f", it.focalMm).put("a", it.maxAperture))
        }
        prefs.edit().putString("lenses_json", arr.toString()).apply()
    }

    fun activeLens(): LensItem {
        val list = loadLenses()
        val idx = selectedLensIndex.coerceIn(0, list.lastIndex)
        return list[idx]
    }

    fun activeFilm(): FilmStock = filmStocks[selectedFilmIndex]

    fun loadFrames(): MutableList<FilmFrame> {
        val raw = prefs.getString("frames_json", "[]") ?: "[]"
        val list = mutableListOf<FilmFrame>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    FilmFrame(
                        frameNo = o.optInt("no", i + 1),
                        timestamp = o.optString("ts", ""),
                        lens = o.optString("lens", ""),
                        mode = o.optString("mod", ""),
                        aperture = o.optString("f", ""),
                        shutter = o.optString("t", ""),
                        ev = o.optString("ev", ""),
                        iso = o.optString("iso", ""),
                        note = o.optString("note", "")
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun saveFrames(list: List<FilmFrame>) {
        val arr = JSONArray()
        list.forEach { fr ->
            arr.put(
                JSONObject()
                    .put("no", fr.frameNo)
                    .put("ts", fr.timestamp)
                    .put("lens", fr.lens)
                    .put("mod", fr.mode)
                    .put("f", fr.aperture)
                    .put("t", fr.shutter)
                    .put("ev", fr.ev)
                    .put("iso", fr.iso)
                    .put("note", fr.note)
            )
        }
        prefs.edit().putString("frames_json", arr.toString()).apply()
    }

    fun exportCsv(frames: List<FilmFrame>): String {
        val sb = StringBuilder()
        sb.appendLine("# Leica R4 Tekercsnaplo: $rollName | Film: ${activeFilm().name} | Kapacitas: $rollCapacity")
        sb.appendLine("Kocka,Idopont,Objektiv,Mod,Blende,Zarido,EV100,ISO,Megjegyzes")
        frames.forEach { fr ->
            val cleanNote = fr.note.replace(",", ";").replace("\n", " ")
            sb.appendLine("${fr.frameNo},${fr.timestamp},${fr.lens},${fr.mode},${fr.aperture},${fr.shutter},${fr.ev},${fr.iso},$cleanNote")
        }
        return sb.toString()
    }

    fun reciprocityHint(shutterStr: String): String? {
        val film = activeFilm()
        if (film.pFactor <= 1.01) return null
        val sec = parseSeconds(shutterStr) ?: return null
        if (sec < 1.0) return null
        val corr = sec.pow(film.pFactor)
        val corrStr = if (corr >= 60.0) {
            val m = (corr / 60.0).toInt()
            val s = (corr % 60.0).roundToInt()
            "${m}m ${s}s"
        } else if (corr >= 10.0) {
            "${corr.roundToInt()}s"
        } else {
            String.format("%.1fs", corr)
        }
        return "Schwarzschild (${film.name.substringBefore(" ")}): $shutterStr → $corrStr"
    }

    private fun parseSeconds(t: String): Double? {
        val s = t.trim().removeSuffix("*").removeSuffix("s")
        if (s.contains("/")) return null
        return s.toDoubleOrNull()
    }
}
