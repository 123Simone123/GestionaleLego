package com.leo01.matrixos.data

import org.json.JSONArray
import org.json.JSONObject

/** Valori predefiniti e limiti del firmware (Config in app.h, cfgFromJson in config.cpp): unica copia nell'app. */
object Fw {
    const val LAT = 59.3617
    const val LON = 17.97
    const val PLACE = "SUNDBYBERG"
    const val BRI = 100
    const val FX = "fire"

    /** Nome attuale di una scena: le tre sostituite nella release 12 possono arrivare ancora col nome vecchio. */
    fun fxName(n: String) = when (n) { "matrix" -> "snow"; "starfield" -> "fireflies"; "nebula" -> "clouds"; else -> n }
    const val VIEWS = "radar,map,metar,clock,sl,spotify"
    const val AIRLINES = "SAS,NOZ,FIN"
    const val RARE = "A359,A35K,B77W,B772,B77L,B789,B788,B78X,A388,B748,B744,A346,A343,A333,A332,A339,B763,A124,C17,AN22"
    const val TZ = "CET-1CEST,M3.5.0,M10.5.0/3"
    const val ALT_MAX = 45000
    const val ALT_LIMIT = 60000

    /** Fusi pronti, con l'ora legale già dentro la stringa POSIX. */
    val ZONES = listOf(
        "Stockholm · Roma" to TZ,
        "București · Helsinki" to "EET-2EEST,M3.5.0/3,M10.5.0/4",
        "London · Dublin" to "GMT0BST,M3.5.0/1,M10.5.0",
        "UTC" to "UTC0",
    )

    /** Solo le impostazioni: Wi-Fi, account, chiavi, posizione, fermata, eventi e messaggi restano come sono. */
    fun settings(): JSONObject = JSONObject()
        .put("radiusKm", 25).put("altMin", 0).put("altMax", ALT_MAX).put("priority", "nearest")
        .put("favAirlines", AIRLINES).put("favFlights", "").put("rareTypes", RARE)
        .put("bri", BRI).put("autoDim", true).put("nightLux", 3).put("nightMode", "red")
        .put("nightEnabled", true).put("nightStart", "23:30").put("nightEnd", "07:30")
        .put("nightBrightness", 15).put("nightSuppressFlights", true)
        .put("autoRotate", true).put("rotate180", false).put("tap", true)
        .put("metarIds", "ESSA,ESSB").put("fidsAirport", "ARN").put("tz", TZ)
        .put("views", VIEWS).put("dwell", 12).put("autoCycle", true).put("schedule", JSONArray())
        .put("flightCardSec", 90).put("flightCooldownSec", 240).put("flightDedupeSec", 1200)
        .put("spotifyPriorityMode", "sticky").put("spotifyAltTrackSec", 60).put("spotifyAltAmbientSec", 30)
        .put("spotifyPauseGraceSec", 120).put("arcadeIdleTimeoutSec", 45)
        .put("alertEmergency", true).put("alertRare", true).put("alertFav", true)
        .put("fx", FX).put("lavaPal", 0)
}
