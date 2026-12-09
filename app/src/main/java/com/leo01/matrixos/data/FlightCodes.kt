package com.leo01.matrixos.data

/**
 * Numeri volo commerciali (IATA, es. SK1420) -> callsign ICAO usati dall'ADS-B (SAS1420).
 * Accetta entrambi: un codice già ICAO resta com'è.
 */
object FlightCodes {
    val IATA_TO_ICAO = mapOf(
        // Scandinavia
        "SK" to "SAS", "DY" to "NOZ", "D8" to "NSZ", "AY" to "FIN", "WF" to "WIF", "FI" to "ICE", "TF" to "SCW", "RC" to "FLI", "GL" to "GRL",
        // Europa e Italia
        "AZ" to "ITY", "LH" to "DLH", "LX" to "SWR", "OS" to "AUA", "EW" to "EWG", "SN" to "BEL", "BA" to "BAW", "AF" to "AFR", "KL" to "KLM",
        "IB" to "IBE", "VY" to "VLG", "TP" to "TAP", "LO" to "LOT", "BT" to "BTI", "EI" to "EIN", "A3" to "AEE", "JU" to "ASL", "RO" to "ROT", "OK" to "CSA",
        // low cost
        "FR" to "RYR", "RK" to "RUK", "U2" to "EZY", "EC" to "EJU", "DS" to "EZS", "W6" to "WZZ", "W4" to "WMT", "PC" to "PGT", "HV" to "TRA",
        // lungo raggio
        "TK" to "THY", "EK" to "UAE", "QR" to "QTR", "EY" to "ETD", "DL" to "DAL", "UA" to "UAL", "AA" to "AAL", "AC" to "ACA", "SQ" to "SIA",
        "NH" to "ANA", "JL" to "JAL", "CX" to "CPA", "TG" to "THA",
    )

    private val iataFlight = Regex("^([A-Z][A-Z0-9]|[0-9][A-Z])(\\d{1,4}[A-Z]?)$")

    /** "sk 1420" -> "SAS1420", "DY4312" -> "NOZ4312", "SAS51K" resta "SAS51K". */
    fun flight(raw: String): String {
        val s = raw.uppercase().replace(" ", "").replace("-", "")
        val m = iataFlight.matchEntire(s) ?: return s
        val icao = IATA_TO_ICAO[m.groupValues[1]] ?: return s
        // il numero ICAO non ha zeri iniziali (SK0123 -> SAS123)
        val num = m.groupValues[2].trimStart('0').ifEmpty { "0" }
        return icao + num
    }

    /** Compagnia: "SK" -> "SAS", "SAS" resta "SAS". */
    fun airline(raw: String): String {
        val s = raw.uppercase().trim()
        return if (s.length == 2) IATA_TO_ICAO[s] ?: s else s
    }

    /** Lista separata da virgole, normalizzata e senza doppioni. */
    fun flightList(raw: String) = raw.split(",").map { flight(it.trim()) }.filter { it.isNotBlank() }.distinct().joinToString(",")
    fun airlineList(raw: String) = raw.split(",").map { airline(it.trim()) }.filter { it.isNotBlank() }.distinct().joinToString(",")

    /** Etichetta per la UI: "SK1420 · SAS1420" quando l'utente ha scritto il numero commerciale. */
    fun label(raw: String): String {
        val s = raw.uppercase().replace(" ", "")
        val n = flight(s)
        return if (n != s) "$s · $n" else n
    }
}
