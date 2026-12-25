package com.leo01.matrixos.data

import org.json.JSONArray
import org.json.JSONObject

data class Flight(
    val cs: String, val fl: String, val hex: String, val type: String, val reg: String, val op: String,
    val alt: Int, val vr: Int, val gs: Int, val dist: Double, val brg: String, val trk: Int,
    val from: String, val to: String, val sq: String, val ground: Boolean, val color: Int,
    val brgDeg: Int = -1,
)

data class Watch(
    val on: Boolean, val cs: String, val found: Boolean, val from: String, val to: String, val pct: Int,
    val rem: Int, val eta: String, val status: String, val alt: Int, val gs: Int, val type: String, val fl: String,
)

data class Metar(
    val id: String, val cat: String, val wdir: Int, val wspd: Int, val wgst: Int, val vis: String,
    val qnh: Int, val temp: Int, val dewp: Int, val raw: String,
)

data class FidsRow(val time: String, val fl: String, val dest: String, val st: String)
data class SlRow(val line: String, val dest: String, val disp: String, val mode: String, val color: Int)

data class BoardState(
    val fw: String = "",
    val name: String = "LEO-01",
    val view: String = "",
    val shown: String = "",
    val label: String = "",
    val auto: Boolean = true,
    val pinned: Boolean = false,
    val power: Boolean = true,
    val off: Boolean = false,
    val night: Boolean = false,
    val nightForced: Boolean = false,
    val bri: Int = Fw.BRI,
    val lux: Double = -1.0,
    val ip: String = "",
    val rssi: Int = 0,
    val net: Boolean = false,
    val err: String = "",
    val fx: String = Fw.FX,
    val lavaPal: Int = 0,
    val place: String = "",
    val radius: Int = 25,
    val focus: String = "",
    val views: String = "",
    val sched: String = "",
    val flights: List<Flight> = emptyList(),
    val watch: Watch? = null,
    val metar: List<Metar> = emptyList(),
    val fidsAirport: String = "ARN",
    val fidsErr: String = "",
    val fids: List<FidsRow> = emptyList(),
    val slSite: String = "",
    val slErr: String = "",
    val sl: List<SlRow> = emptyList(),
    val wxOk: Boolean = false,
    val wxT: Double = 0.0,
    val wxF: Double = 0.0,
    val wxCode: Int = 0,
    val wxWind: Double = 0.0,
    val sunrise: String = "",
    val sunset: String = "",
    val spCfg: Boolean = false,
    /** connected | reconnecting | auth_required | unconfigured */
    val spState: String = "unconfigured",
    val spOn: Boolean = false,
    val spPlay: Boolean = false,
    val spTitle: String = "",
    val spArtist: String = "",
    val spDur: Long = 0,
    val spProg: Long = 0,
    val spImg: String = "",
    val eurSek: Double = 0.0,
    val statCount: Int = 0,
    val statTop: String = "",
    val statTopN: Int = 0,
    val statLow: String = "",
    val statLowAlt: Int = 0,
    val statClose: String = "",
    val statCloseKm: Double = 0.0,
    val timerOn: Boolean = false,
    val timerLabel: String = "",
    val timerLeft: Int = 0,
    val timerTotal: Int = 0,
    val game: String = "",
    val score: Int = 0,
    val over: Boolean = false,
    val msgOn: Boolean = false,
    val msgLeft: Int = -1,
    val msgsPending: Boolean = false,
    val cloud: Boolean = false,
    val freeHeap: Int = 0,
    val minFreeHeap: Int = 0,
    val resetReason: String = "",
) {
    companion object {
        fun color(s: String?, def: Int = 0xFF5AC8FA.toInt()): Int = try {
            if (s.isNullOrBlank()) def else (0xFF000000 or s.removePrefix("#").toLong(16)).toInt()
        } catch (e: Exception) { def }

        private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { optJSONObject(it)?.let(f) }
        }

        fun parse(o: JSONObject): BoardState {
            val w = o.optJSONObject("watch")
            val fi = o.optJSONObject("fids")
            val sl = o.optJSONObject("sl")
            val wx = o.optJSONObject("wx")
            val sp = o.optJSONObject("sp")
            val st = o.optJSONObject("stats")
            val tm = o.optJSONObject("timer")
            val g = o.optJSONObject("game")
            val ms = o.optJSONObject("msg")
            return BoardState(
                fw = o.optString("fw"), name = o.optString("name", "LEO-01"), view = o.optString("view"),
                shown = o.optString("shown"), label = o.optString("label"), auto = o.optBoolean("auto", true),
                pinned = o.optBoolean("pinned"), power = o.optBoolean("power", true), off = o.optBoolean("off"),
                night = o.optBoolean("night"), nightForced = o.optBoolean("nightForced"), bri = o.optInt("bri", Fw.BRI),
                lux = o.optDouble("lux", -1.0), ip = o.optString("ip"), rssi = o.optInt("wifiRssi", o.optInt("rssi")), net = o.optBoolean("net"),
                err = o.optString("err"), fx = Fw.fxName(o.optString("fx", Fw.FX)), lavaPal = o.optInt("lavaPal"),
                place = o.optString("place"), radius = o.optInt("radius", 25), focus = o.optString("focus"),
                views = o.optString("views"), sched = o.optString("sched"),
                flights = o.optJSONArray("flights").map {
                    Flight(
                        it.optString("cs"), it.optString("fl"), it.optString("hex"), it.optString("t"), it.optString("r"),
                        it.optString("op"), it.optInt("alt"), it.optInt("vr"), it.optInt("gs"), it.optDouble("d", 0.0),
                        it.optString("brg"), it.optInt("trk"), it.optString("from"), it.optString("to"), it.optString("sq"),
                        it.optBoolean("gnd"), color(it.optString("col")),
                    )
                },
                watch = w?.let {
                    Watch(
                        it.optBoolean("on"), it.optString("cs"), it.optBoolean("found"), it.optString("from"), it.optString("to"),
                        it.optInt("pct", -1), it.optInt("rem", -1), it.optString("eta"), it.optString("status"),
                        it.optInt("alt"), it.optInt("gs"), it.optString("t"), it.optString("fl"),
                    )
                },
                metar = o.optJSONArray("metar").map {
                    Metar(
                        it.optString("id"), it.optString("cat"), it.optInt("wdir"), it.optInt("wspd"), it.optInt("wgst"),
                        it.optString("vis"), it.optInt("qnh"), it.optInt("temp"), it.optInt("dewp"), it.optString("raw"),
                    )
                },
                fidsAirport = fi?.optString("ap") ?: "ARN", fidsErr = fi?.optString("err") ?: "",
                fids = fi?.optJSONArray("rows").map { FidsRow(it.optString("time"), it.optString("fl"), it.optString("dest"), it.optString("st")) },
                slSite = sl?.optString("site") ?: "", slErr = sl?.optString("err") ?: "",
                sl = sl?.optJSONArray("rows").map {
                    SlRow(it.optString("line"), it.optString("dest"), it.optString("disp"), it.optString("mode"), color(it.optString("col")))
                },
                wxOk = wx?.optBoolean("ok") ?: false, wxT = wx?.optDouble("t", 0.0) ?: 0.0, wxF = wx?.optDouble("f", 0.0) ?: 0.0,
                wxCode = wx?.optInt("code") ?: 0, wxWind = wx?.optDouble("wind", 0.0) ?: 0.0,
                sunrise = wx?.optString("rise") ?: "", sunset = wx?.optString("set") ?: "",
                spCfg = sp?.optBoolean("cfg") ?: false,
                spState = o.optString("spState").ifBlank { if (sp?.optBoolean("cfg") == true) "connected" else "unconfigured" },
                spOn = sp?.optBoolean("on") ?: false, spPlay = sp?.optBoolean("play") ?: false,
                spTitle = sp?.optString("title") ?: "", spArtist = sp?.optString("artist") ?: "",
                spDur = sp?.optLong("dur") ?: 0, spProg = sp?.optLong("prog") ?: 0, spImg = sp?.optString("img") ?: "",
                eurSek = o.optDouble("fxr", 0.0),
                statCount = st?.optInt("count") ?: 0, statTop = st?.optString("top") ?: "", statTopN = st?.optInt("topN") ?: 0,
                statLow = st?.optString("low") ?: "", statLowAlt = st?.optInt("lowAlt") ?: 0,
                statClose = st?.optString("close") ?: "", statCloseKm = st?.optDouble("closeKm", 0.0) ?: 0.0,
                timerOn = tm?.optBoolean("on") ?: false, timerLabel = tm?.optString("label") ?: "",
                timerLeft = tm?.optInt("left") ?: 0, timerTotal = tm?.optInt("total") ?: 0,
                game = g?.optString("name") ?: "", score = g?.optInt("score") ?: 0, over = g?.optBoolean("over") ?: false,
                msgOn = ms?.optBoolean("on") ?: false, msgLeft = ms?.optInt("left", -1) ?: -1,
                msgsPending = o.optBoolean("msgsPending"),
                cloud = o.optBoolean("cloud"),
                freeHeap = o.optInt("freeHeap"), minFreeHeap = o.optInt("minFreeHeap"), resetReason = o.optString("resetReason"),
            )
        }
    }
}

/** Sigla compagnia (ICAO) -> nome leggibile per le schede dell'app. */
object Airlines {
    private val names = mapOf(
        "SAS" to "SAS", "NOZ" to "Norwegian", "NSZ" to "Norwegian", "NAX" to "Norwegian", "IBK" to "Norwegian",
        "RYR" to "Ryanair", "RUK" to "Ryanair UK", "DLH" to "Lufthansa", "FIN" to "Finnair", "KLM" to "KLM",
        "AFR" to "Air France", "BAW" to "British Airways", "EZY" to "easyJet", "EJU" to "easyJet Europe",
        "WZZ" to "Wizz Air", "UAE" to "Emirates", "QTR" to "Qatar Airways", "THY" to "Turkish Airlines",
        "SWR" to "Swiss", "AUA" to "Austrian", "LOT" to "LOT", "ICE" to "Icelandair", "BRA" to "BRA",
        "BTI" to "airBaltic", "AEE" to "Aegean", "ITY" to "ITA Airways", "IBE" to "Iberia", "VLG" to "Vueling",
        "TAP" to "TAP", "EIN" to "Aer Lingus", "UAL" to "United", "DAL" to "Delta", "AAL" to "American",
        "ETD" to "Etihad", "SIA" to "Singapore", "CPA" to "Cathay Pacific", "THA" to "Thai", "EWG" to "Eurowings",
        "CFG" to "Condor", "TRA" to "Transavia", "SXS" to "SunExpress", "PGT" to "Pegasus", "DHK" to "DHL",
        "FDX" to "FedEx", "UPS" to "UPS", "CCA" to "Air China", "KAL" to "Korean Air", "JAL" to "Japan Airlines",
        "ANA" to "ANA", "ACA" to "Air Canada", "WIF" to "Widerøe", "FPO" to "ASL Airlines", "SVA" to "Saudia",
    )
    fun name(op: String, privateLabel: String = "—") = names[op] ?: op.ifBlank { privateLabel }

    /** Stesso colore "stabile" del firmware per le compagnie non in tabella. */
    fun color(op: String): Int {
        var h = 2166136261L
        for (c in op) h = ((h xor (c.code.toLong() and 0xFF)) * 16777619L) and 0xFFFFFFFFL
        return (0xFF000000L or 0x404040L or (h and 0xBFBFBFL)).toInt()
    }
}
