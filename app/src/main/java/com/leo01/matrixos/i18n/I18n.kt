package com.leo01.matrixos.i18n

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

enum class Lang(val tag: String, val label: String) {
    IT("it", "Italiano"), EN("en", "English"), SV("sv", "Svenska"), RO("ro", "Română"),
}

/** Lingua dell'app: scelta a mano (Impostazioni o menu ⋯), altrimenti quella del telefono. */
object I18n {
    val lang = mutableStateOf(Lang.EN)
    val locale: Locale get() = Locale.forLanguageTag(lang.value.tag)

    fun init(ctx: Context) {
        val saved = ctx.getSharedPreferences("matrixos", Context.MODE_PRIVATE).getString("lang", null)
        lang.value = Lang.entries.firstOrNull { it.tag == saved }
            ?: Lang.entries.firstOrNull { it.tag == Locale.getDefault().language }
            ?: Lang.EN
    }

    fun set(ctx: Context, l: Lang) {
        lang.value = l
        ctx.getSharedPreferences("matrixos", Context.MODE_PRIVATE).edit().putString("lang", l.tag).apply()
    }

    /** Numero intero con il separatore delle migliaia della lingua scelta nell'app, non di quella del telefono. */
    fun num(v: Int): String {
        val sep = when (lang.value) { Lang.EN -> ","; Lang.IT, Lang.RO -> "."; Lang.SV -> "\u00A0" }
        val d = Math.abs(v.toLong()).toString()
        return (if (v < 0) "-" else "") + d.reversed().chunked(3).joinToString(sep) { it }.reversed()
    }
}

/** Un testo nelle quattro lingue. `t` letto in un composable si aggiorna al cambio lingua. */
class L(private val it: String, private val en: String, private val sv: String, private val ro: String) {
    val t: String
        get() = when (I18n.lang.value) { Lang.IT -> it; Lang.EN -> en; Lang.SV -> sv; Lang.RO -> ro }
    fun now(): String = t
}

@Suppress("SpellCheckingInspection")
object S {
    // ---------------------------------------------------------------- generale
    val tabRadar = L("Radar", "Radar", "Radar", "Radar")
    val tabMessages = L("Messaggi", "Messages", "Meddelanden", "Mesaje")
    val tabTime = L("Tempo", "Time", "Tid", "Timp")
    val tabAmbient = L("Ambient", "Ambient", "Ambient", "Ambient")
    val settingsTitle = L("Impostazioni", "Settings", "Inställningar", "Setări")
    val connectTitle = L("Collega display", "Connect display", "Anslut display", "Conectează ecranul")
    val menuConnect = L("Collega / nuovo display", "Connect / new display", "Anslut / ny display", "Conectează / ecran nou")
    val menuRefresh = L("Aggiorna dati ora", "Refresh data now", "Uppdatera data nu", "Actualizează datele acum")
    val language = L("Lingua", "Language", "Språk", "Limbă")
    val onScreen = L("In onda", "On screen", "Visas", "Pe ecran")
    val previewLabel = L("Anteprima", "Preview", "Förhandsvisning", "Previzualizare")
    val connectShort = L("Collega", "Connect", "Anslut", "Conectează")
    val onAir = L("In onda", "On air", "Live", "Live")
    val project = L("Proietta", "Project", "Visa", "Afișează")
    val msgOnAir = L("Messaggio in onda", "Message on air", "Meddelande visas", "Mesaj afișat")
    val restore = L("Ripristina", "Restore", "Återställ", "Revino")
    val quickPlaceholder = L("Messaggio LED rapido…", "Quick LED message…", "Snabbt LED-meddelande…", "Mesaj LED rapid…")
    val send = L("Invia", "Send", "Skicka", "Trimite")
    val save = L("Salva", "Save", "Spara", "Salvează")
    val saved = L("Salvato", "Saved", "Sparat", "Salvat")
    val delete = L("Elimina", "Delete", "Radera", "Șterge")
    val cancel = L("Annulla", "Cancel", "Avbryt", "Anulează")
    val search = L("Cerca", "Search", "Sök", "Caută")
    val searching = L("Ricerca in corso…", "Searching…", "Söker…", "Se caută…")
    val waiting = L("in attesa…", "waiting…", "väntar…", "în așteptare…")
    val noData = L("Nessun dato", "No data", "Ingen data", "Nicio dată")
    val start = L("Avvia", "Start", "Starta", "Pornește")
    val off = L("Spento", "Off", "Av", "Oprit")
    val now = L("Subito", "Now", "Nu", "Acum")
    val from = L("Da", "From", "Från", "De la")
    val to = L("A", "To", "Till", "Până la")
    val views = L("Viste", "Views", "Vyer", "Vederi")
    val score = L("Punti", "Score", "Poäng", "Scor")
    val connected = L("Collegato", "Connected", "Ansluten", "Conectat")
    val cockpitNight = L("Cockpit notturno", "Cockpit night", "Cockpit natt", "Cockpit de noapte")

    // ------------------------------------------------------------------ avvisi
    val toastUnreachable = L("Display offline", "Display offline", "Displayen är offline", "Ecran offline")
    val needsDisplay = L("Serve il display collegato", "Needs a connected display", "Kräver en ansluten display", "Necesită ecranul conectat")
    val toastSavedLater = L("In coda", "Queued", "I kö", "În așteptare")
    val toastSynced = L("Inviato", "Sent", "Skickat", "Trimis")
    val displayFound = L("Display trovato: %s", "Display found: %s", "Display hittad: %s", "Ecran găsit: %s")
    val displayNotFound = L("Display non trovato: inserisci l'IP mostrato sul pannello", "Display not found: enter the IP shown on the panel", "Hittade ingen display: ange IP-adressen som visas på panelen", "Ecranul nu a fost găsit: introdu IP-ul afișat pe panou")
    val errorCode = L("Errore %d", "Error %d", "Fel %d", "Eroare %d")
    val provisionNotFound = L("Non trovo il display: sei collegato alla rete LEO-01-Setup?", "Display not found: are you on the LEO-01-Setup network?", "Hittar inte displayen: är du ansluten till LEO-01-Setup?", "Nu găsesc ecranul: ești conectat la rețeaua LEO-01-Setup?")
    val fwLoaded = L("Firmware caricato: il display si riavvia", "Firmware uploaded: the display is restarting", "Firmware laddad: displayen startar om", "Firmware încărcat: ecranul repornește")
    val fwError = L("Errore:", "Error:", "Fel:", "Eroare:")
    val fwUploadFailed = L("Caricamento non riuscito:", "Upload failed:", "Uppladdningen misslyckades:", "Încărcare eșuată:")
    val notifChannel = L("Avvisi voli", "Flight alerts", "Flyglarm", "Alerte zboruri")
    val noLocation = L("Posizione non disponibile: attiva il GPS", "Location unavailable: turn on GPS", "Position saknas: slå på GPS", "Locație indisponibilă: pornește GPS-ul")
    val locationSent = L("Posizione inviata al display", "Location sent to the display", "Position skickad till displayen", "Locație trimisă la ecran")
    val spotifyLinkedOk = L("Spotify collegato ✓", "Spotify linked ✓", "Spotify anslutet ✓", "Spotify conectat ✓")
    val invalidFile = L("File non valido", "Invalid file", "Ogiltig fil", "Fișier invalid")

    // ------------------------------------------------------------- nomi viste
    val vRadar = L("Radar sopra la testa", "Overhead radar", "Radar ovanför", "Radar deasupra")
    val vMap = L("Mini-radar tattico", "Tactical mini-radar", "Taktisk miniradar", "Mini-radar tactic")
    val vWatch = L("Flight Watch", "Flight Watch", "Flight Watch", "Flight Watch")
    val vFids = L("Tabellone FIDS", "FIDS board", "FIDS-tavla", "Panou FIDS")
    val vClock = L("Orologio e meteo", "Clock & weather", "Klocka & väder", "Ceas și vreme")
    val vSl = L("Trasporti SL", "SL transit", "SL-trafik", "Transport SL")
    val vTicker = L("Ticker EUR/SEK", "EUR/SEK ticker", "EUR/SEK-ticker", "Ticker EUR/SEK")
    val vStats = L("Statistiche cielo", "Sky stats", "Himmelsstatistik", "Statistici cer")
    // etichette brevi, usate solo nella barra in alto
    val shortRadar = L("Radar voli", "Overhead radar", "Radar ovanför", "Radar deasupra")
    val shortMap = L("Mini-radar", "Mini-radar", "Miniradar", "Mini-radar")
    val shortCats = L("Gatti", "Cozy cats", "Mysiga katter", "Pisici")
    val shortEscalator = L("Scala mobile", "Escalator", "Rulltrappa", "Scară rulantă")
    val shortJelly = L("Meduse", "Jellyfish", "Maneter", "Meduze")
    val shortFire = L("Camino", "Fireplace", "Brasa", "Șemineu")
    val shortLava = L("Lampada lava", "Lava lamp", "Lavalampa", "Lampă cu lavă")
    val shortAurora = L("Aurora", "Aurora", "Norrsken", "Aurora")
    val shortSnow = L("Lampione", "Snowy lamp", "Snölykta", "Felinar")
    val shortClouds = L("Nuvole", "Clouds", "Molnen", "Nori")
    val vAmbient = L("Ambient", "Ambient", "Ambient", "Ambient")
    val vPixel = L("Pixel art", "Pixel art", "Pixelkonst", "Pixel art")
    val vMessage = L("Messaggio", "Message", "Meddelande", "Mesaj")
    val vTimer = L("Timer", "Timer", "Timer", "Cronometru")

    // ------------------------------------------------------------------- radar
    val skyToday = L("Cielo oggi", "Sky today", "Himlen idag", "Cerul azi")
    val nFlights = L("%s voli", "%s flights", "%s flyg", "%s zboruri")
    val lowest = L("Più basso", "Lowest", "Lägst", "Cel mai jos")
    val radarTitle = L("Radar in diretta", "Live overhead radar", "Liveradar ovanför", "Radar live deasupra")
    val kmRadius = L("raggio %d km", "%d km radius", "%d km radie", "rază %d km")
    val nActive = L("%d attivi", "%d active", "%d aktiva", "%d active")
    val noPlanes = L("Nessun aereo nel raggio in questo momento.", "No aircraft in range right now.", "Inga flygplan inom radien just nu.", "Niciun avion în rază acum.")
    val mapTitle = L("Mini-radar tattico", "Tactical mini-radar", "Taktisk miniradar", "Mini-radar tactic")
    val fidsTitle = L("Tabellone FIDS (%s)", "Airport FIDS (%s)", "Flygplats-FIDS (%s)", "Panou FIDS (%s)")
    val fidsNeedKey = L("Serve la chiave gratuita Swedavia (Impostazioni → Aeroporti e dati).", "Needs the free Swedavia key (Settings → Airports & data).", "Kräver den kostnadsfria Swedavia-nyckeln (Inställningar → Flygplatser & data).", "Necesită cheia gratuită Swedavia (Setări → Aeroporturi și date).")
    val metarTitle = L("Meteo aeronautico // METAR", "Aviation weather // METAR", "Flygväder // METAR", "Meteo aviatic // METAR")
    val metarWaiting = L("In attesa del bollettino…", "Waiting for the report…", "Väntar på rapporten…", "Se așteaptă buletinul…")
    val statsTitle = L("Cielo sopra casa", "Sky above home", "Himlen över hemmet", "Cerul de deasupra casei")
    val statPasses = L("Passaggi oggi", "Passes today", "Passager idag", "Treceri azi")
    val statTopAirline = L("Compagnia top", "Top airline", "Vanligaste flygbolag", "Compania de top")
    val statLowest = L("Volo più basso", "Lowest flight", "Lägsta flyg", "Cel mai jos zbor")
    val statClosest = L("Più vicino", "Closest", "Närmast", "Cel mai apropiat")
    val privateFlight = L("Privato", "Private", "Privat", "Privat")
    val watchTitle = L("Segui un volo", "Follow a flight", "Följ ett flyg", "Urmărește un zbor")
    val callsignHint = L("es. SK1420", "e.g. SK1420", "t.ex. SK1420", "ex. SK1420")
    val radiusKm = L("Raggio: %d km", "Radius: %d km", "Radie: %d km", "Rază: %d km")
    val altitudeRange = L("Quota: %s – %s ft", "Altitude: %s – %s ft", "Höjd: %s – %s ft", "Altitudine: %s – %s ft")
    val whichPlane = L("Quale aereo mostrare", "Which aircraft to show", "Vilket flygplan som visas", "Ce avion se afișează")
    val prioNearest = L("Più vicino", "Nearest", "Närmast", "Cel mai apropiat")
    val prioLowest = L("Più basso", "Lowest", "Lägst", "Cel mai jos")
    val prioCycle = L("A rotazione", "Cycle", "Växla", "Pe rând")
    val prioFavorites = L("Preferiti", "Favourites", "Favoriter", "Favorite")
    val homePosition = L("Posizione di casa", "Home position", "Hemposition", "Poziția casei")
    val placeName = L("Nome luogo", "Place name", "Platsnamn", "Numele locului")
    val useMyLocation = L("Usa la mia posizione", "Use my location", "Använd min position", "Folosește locația mea")

    // ---------------------------------------------------------------- messaggi
    val composerTitle = L("Componi messaggio", "Message composer", "Skriv meddelande", "Compune mesaj")
    val textCount = L("Testo (%d/160)", "Text (%d/160)", "Text (%d/160)", "Text (%d/160)")
    val writeMessage = L("Scrivi il messaggio…", "Type your message…", "Skriv meddelandet…", "Scrie mesajul…")
    val animation = L("Animazione", "Animation", "Animation", "Animație")
    val animScroll = L("Scorrevole", "Marquee", "Rullande", "Derulant")
    val animStatic = L("Fisso", "Static", "Fast", "Fix")
    val animPlane = L("Striscione aereo", "Plane banner", "Flygbanderoll", "Banner avion")
    val animHeart = L("Cuore pulsante", "Pulsing heart", "Pulserande hjärta", "Inimă pulsândă")
    val animTicker = L("Ticker ATC", "ATC ticker", "ATC-ticker", "Ticker ATC")
    val ledColor = L("Colore LED", "LED colour", "LED-färg", "Culoare LED")
    val duration = L("Durata", "Duration", "Längd", "Durată")
    val whenLabel = L("Quando", "When", "När", "Când")
    val schedule = L("Programma…", "Schedule…", "Schemalägg…", "Programează…")
    val sendMessageNow = L("Invia messaggio ora", "Send message now", "Skicka meddelandet nu", "Trimite mesajul acum")
    val scheduleMessage = L("Programma messaggio", "Schedule message", "Schemalägg meddelande", "Programează mesajul")
    val messageScheduled = L("Messaggio programmato", "Message scheduled", "Meddelandet schemalagt", "Mesaj programat")
    val pendingMessages = L("Ci sono messaggi programmati in attesa.", "There are scheduled messages pending.", "Det finns schemalagda meddelanden som väntar.", "Există mesaje programate în așteptare.")
    val presets = L("Messaggi rapidi", "Quick messages", "Snabbmeddelanden", "Mesaje rapide")
    val preOnMyWay = L("ARRIVO!", "ON MY WAY!", "PÅ VÄG!", "VIN ACUM!")
    val preLoveYou = L("TI AMO!", "LOVE YOU!", "ÄLSKAR DIG!", "TE IUBESC!")
    val preTeaTime = L("UN TÈ?", "TEA TIME?", "FIKA?", "UN CEAI?")
    val preCleared = L("PRONTI AL DECOLLO", "CLEARED FOR TAKEOFF", "KLAR FÖR START", "LIBER LA DECOLARE")
    val preDinner = L("CENA PRONTA", "DINNER READY", "MIDDAGEN ÄR KLAR", "CINA E GATA")
    val preGoodNight = L("BUONANOTTE", "GOOD NIGHT", "GOD NATT", "NOAPTE BUNĂ")
    val pixelTitle = L("Studio pixel art 64×32", "64×32 Pixel Art Studio", "Pixelkonst-studio 64×32", "Studio pixel art 64×32")
    val eraser = L("Gomma", "Eraser", "Sudd", "Radieră")
    val clear = L("Pulisci", "Clear", "Rensa", "Golește")
    val fill = L("Riempi", "Fill", "Fyll", "Umple")
    val fromPhoto = L("Da foto", "From photo", "Från foto", "Din poză")
    val savedGallery = L("Salvato in galleria", "Saved to gallery", "Sparat i galleriet", "Salvat în galerie")
    val gallery = L("Galleria", "Gallery", "Galleri", "Galerie")
    val deleteDrawing = L("Eliminare il disegno?", "Delete this drawing?", "Radera teckningen?", "Ștergi desenul?")

    // ------------------------------------------------------------------- tempo
    val clockTitle = L("Orologio e meteo", "Clock & weather", "Klocka & väder", "Ceas și vreme")
    val clockWx = L("%.0f°C (percepiti %.0f°) · %s · alba %s / tramonto %s", "%.0f°C (feels %.0f°) · %s · sunrise %s / sunset %s", "%.0f°C (känns som %.0f°) · %s · sol upp %s / ner %s", "%.0f°C (resimțit %.0f°) · %s · răsărit %s / apus %s")
    val wxClear = L("Sereno", "Clear", "Klart", "Senin")
    val wxPartly = L("Poco nuvoloso", "Partly cloudy", "Halvklart", "Parțial noros")
    val wxOvercast = L("Coperto", "Overcast", "Mulet", "Înnorat")
    val wxFog = L("Nebbia", "Fog", "Dimma", "Ceață")
    val wxDrizzle = L("Pioviggine", "Drizzle", "Duggregn", "Burniță")
    val wxRain = L("Pioggia", "Rain", "Regn", "Ploaie")
    val wxSnow = L("Neve", "Snow", "Snö", "Ninsoare")
    val wxShowers = L("Rovesci", "Showers", "Skurar", "Averse")
    val wxSnowShowers = L("Rovesci di neve", "Snow showers", "Snöbyar", "Averse de ninsoare")
    val wxThunder = L("Temporale", "Thunderstorm", "Åska", "Furtună")
    val timerTitle = L("Pomodoro e timer cucina", "Pomodoro & kitchen timer", "Pomodoro & äggklocka", "Pomodoro și cronometru de bucătărie")
    val timerLeft = L("%s: %d:%02d rimasti", "%s: %d:%02d left", "%s: %d:%02d kvar", "%s: %d:%02d rămase")
    val tBreak = L("Pausa", "Break", "Paus", "Pauză")
    val tKitchen = L("Cucina", "Kitchen", "Kök", "Bucătărie")
    val minutes = L("Minuti", "Minutes", "Minuter", "Minute")
    val tickerTitle = L("Ticker EUR/SEK", "EUR/SEK ticker", "EUR/SEK-ticker", "Ticker EUR/SEK")
    val tickerRate = L("1 EUR = %.3f SEK", "1 EUR = %.3f SEK", "1 EUR = %.3f SEK", "1 EUR = %.3f SEK")
    val slTitle = L("Trasporti SL", "SL public transit", "SL kollektivtrafik", "Transport public SL")
    val noDepartures = L("Nessuna partenza", "No departures", "Inga avgångar", "Nicio plecare")
    val changeStop = L("Cambia fermata", "Change stop", "Byt hållplats", "Schimbă stația")
    val searchStation = L("Cerca stazione", "Search station", "Sök hållplats", "Caută stația")
    val slSearchFailed = L("Ricerca SL non riuscita", "SL search failed", "SL-sökningen misslyckades", "Căutarea SL a eșuat")
    val stopSet = L("Fermata: %s", "Stop: %s", "Hållplats: %s", "Stația: %s")
    val spotifyLink = L("Collega Spotify", "Link Spotify", "Anslut Spotify", "Conectează Spotify")
    val spotifyRelink = L("Ricollega account Spotify", "Re-link Spotify account", "Anslut Spotify-kontot igen", "Reconectează contul Spotify")
    val spotifySteps = L(
        "1) Crea un'app gratuita su developer.spotify.com (Web API).\n2) Come Redirect URI aggiungi esattamente: %s\n3) Incolla qui il Client ID e premi COLLEGA: si apre il browser, accetti e torni nell'app da solo.",
        "1) Create a free app on developer.spotify.com (Web API).\n2) Add exactly this Redirect URI: %s\n3) Paste the Client ID here and tap CONNECT: the browser opens, you accept and you come back to the app automatically.",
        "1) Skapa en gratis app på developer.spotify.com (Web API).\n2) Lägg till exakt denna Redirect URI: %s\n3) Klistra in Client ID här och tryck ANSLUT: webbläsaren öppnas, du godkänner och kommer tillbaka till appen automatiskt.",
        "1) Creează o aplicație gratuită pe developer.spotify.com (Web API).\n2) Adaugă exact acest Redirect URI: %s\n3) Lipește aici Client ID și apasă CONECTEAZĂ: se deschide browserul, accepți și revii automat în aplicație.",
    )
    val openSpotifyDash = L("Apri Spotify Developer Dashboard", "Open Spotify Developer Dashboard", "Öppna Spotify Developer Dashboard", "Deschide Spotify Developer Dashboard")
    val past = L("Passato", "Past", "Passerat", "Trecut")
    val daysShort = L("%d gg", "%d d", "%d d", "%d z")
    val newEvent = L("Nuovo evento", "New event", "Ny händelse", "Eveniment nou")
    val eventName = L("Nome (es. LEFT SEAT)", "Name (e.g. LEFT SEAT)", "Namn (t.ex. LEFT SEAT)", "Nume (ex. LEFT SEAT)")
    val icFlight = L("Volo", "Flight", "Flyg", "Zbor")
    val icHeart = L("Cuore", "Heart", "Hjärta", "Inimă")
    val icEvent = L("Evento", "Event", "Händelse", "Eveniment")
    val pickDateTime = L("Scegli data e ora", "Pick date & time", "Välj datum & tid", "Alege data și ora")
    val nameFirst = L("Scrivi prima il nome", "Enter a name first", "Skriv ett namn först", "Scrie mai întâi numele")
    val countdownAdded = L("Countdown aggiunto", "Countdown added", "Nedräkning tillagd", "Numărătoare adăugată")

    // ------------------------------------------------------------- ambient
    val ambientTitle = L("Screensaver", "Screensavers", "Skärmsläckare", "Screensavere")
    val fxCats = L("Gatti alla finestra", "Cozy cats", "Mysiga katter", "Pisici la fereastră")
    val fxEscalator = L("Abbraccio sulla scala mobile", "Escalator embrace", "Kram i rulltrappan", "Îmbrățișare pe scara rulantă")
    val fxKoi = L("Carpe koi", "Zen koi pond", "Koidamm", "Iaz cu crapi koi")
    val fxJelly = L("Meduse bioluminescenti", "Bioluminescent jellyfish", "Självlysande maneter", "Meduze bioluminescente")
    val fxFire = L("Camino realistico", "Realistic fireplace", "Realistisk brasa", "Șemineu realist")
    val fxLava = L("Lampada lava", "Thermal lava lamp", "Lavalampa", "Lampă cu lavă")
    val fxAurora = L("Aurora boreale", "Aurora borealis", "Norrsken", "Aurora boreală")
    val fxRipples = L("Gocce d'acqua", "Water ripples", "Vattenringar", "Valuri de apă")
    val fxSnow = L("Lampione nella neve", "Snowy lamp", "Lykta i snön", "Felinar în zăpadă")
    val fxFireflies = L("Lucciole", "Fireflies", "Eldflugor", "Licurici")
    val fxClouds = L("Sopra le nuvole", "Above the clouds", "Ovan molnen", "Deasupra norilor")
    val fxPlasma = L("Onda plasma", "Plasma wave", "Plasmavåg", "Undă de plasmă")
    val lavaAmber = L("Ambra", "Amber", "Bärnsten", "Chihlimbar")
    val lavaCyan = L("Ciano", "Cyan", "Cyan", "Cyan")
    val lavaViolet = L("Viola", "Violet", "Violett", "Violet")
    val lavaAcid = L("Acido", "Acid", "Syra", "Acid")
    val arcadeTitle = L("Sala giochi", "Retro arcade", "Retroarkad", "Jocuri retro")
    val flap = L("FLAP", "FLAP", "FLAP", "FLAP")
    val restart = L("RESTART", "RESTART", "OMSTART", "RESTART")

    // ------------------------------------------------------------ impostazioni
    val connection = L("Connessione", "Connection", "Anslutning", "Conexiune")
    val roomLight = L("Luce stanza: %s lux", "Room light: %s lux", "Rumsljus: %s lux", "Lumină în cameră: %s lux")
    val ipHint = L("es. 192.168.1.50", "e.g. 192.168.1.50", "t.ex. 192.168.1.50", "ex. 192.168.1.50")
    val searchNetwork = L("Cerca il display nella rete", "Find the display on the network", "Sök displayen i nätverket", "Caută ecranul în rețea")
    val rotationTitle = L("Viste in rotazione automatica", "Views in auto-rotation", "Vyer i automatisk rotation", "Vederi în rotație automată")
    val autoRotation = L("Rotazione automatica", "Auto-rotation", "Automatisk rotation", "Rotație automată")
    val dwell = L("Durata di ogni vista", "Time per view", "Tid per vy", "Durata fiecărei vederi")
    val displaySensors = L("Display e sensori", "Display & sensors", "Display & sensorer", "Ecran și senzori")
    val nightThreshold = L("Buio sotto", "Dark below", "Mörkt under", "Întuneric sub")
    val inTheDark = L("Di notte", "At night", "På natten", "Noaptea")
    val turnsOff = L("Si spegne", "Turns off", "Stängas av", "Se stinge")
    val normal = L("Normale", "Normal", "Normal", "Normal")
    val autoRotate = L("Auto-rotazione 180°", "Auto-flip 180°", "Automatisk vändning 180°", "Rotire automată 180°")
    val rotateNow = L("Ruota 180° ora", "Rotate 180° now", "Vänd 180° nu", "Rotește 180° acum")
    val tapCase = L("Tocco sulla scocca", "Tap on the case", "Knacka på höljet", "Atingere pe carcasă")
    val buttonsHelp = L(
        "Tasti: UP/DOWN cambiano vista · UP lungo = blocca vista · DOWN lungo = spegni · entrambi = aggiorna (5 s = hotspot di setup)",
        "Buttons: UP/DOWN change view · long UP = pin view · long DOWN = power off · both = refresh (5 s = setup hotspot)",
        "Knappar: UP/DOWN byter vy · långt UP = lås vy · långt DOWN = stäng av · båda = uppdatera (5 s = setup-hotspot)",
        "Butoane: UP/DOWN schimbă vederea · UP lung = fixează vederea · DOWN lung = oprire · ambele = actualizare (5 s = hotspot de configurare)",
    )
    val alertsTitle = L("Avvisi e preferiti", "Alerts & favourites", "Larm & favoriter", "Alerte și favorite")
    val ntfyHint = L("argomento ntfy (es. leo01-nome)", "ntfy topic (e.g. leo01-name)", "ntfy-ämne (t.ex. leo01-namn)", "subiect ntfy (ex. leo01-nume)")
    val alertEmergency = L("Squawk d'emergenza (7700/7600/7500)", "Emergency squawks (7700/7600/7500)", "Nödsquawk (7700/7600/7500)", "Squawk de urgență (7700/7600/7500)")
    val alertRare = L("Widebody e aerei rari", "Widebodies and rare aircraft", "Widebody och ovanliga flygplan", "Avioane widebody și rare")
    val alertFav = L("Voli preferiti", "Favourite flights", "Favoritflyg", "Zboruri favorite")
    val favFlights = L("Voli preferiti (SK1420 o SAS1420)", "Favourite flights (SK1420 or SAS1420)", "Favoritflyg (SK1420 eller SAS1420)", "Zboruri favorite (SK1420 sau SAS1420)")
    val favAirlines = L("Compagnie preferite (SK o SAS)", "Favourite airlines (SK or SAS)", "Favoritflygbolag (SK eller SAS)", "Companii favorite (SK sau SAS)")
    val rareTypes = L("Tipi rari", "Rare types", "Ovanliga typer", "Tipuri rare")
    val airportsTitle = L("Aeroporti e dati", "Airports & data", "Flygplatser & data", "Aeroporturi și date")
    val metarCodes = L("METAR (codici ICAO)", "METAR (ICAO codes)", "METAR (ICAO-koder)", "METAR (coduri ICAO)")
    val fidsBoard = L("Tabellone FIDS", "FIDS board", "FIDS-tavla", "Panou FIDS")
    val openSwedavia = L("Apri il portale Swedavia", "Open the Swedavia portal", "Öppna Swedavia-portalen", "Deschide portalul Swedavia")
    val keySaved = L("Chiave salvata", "Key saved", "Nyckel sparad", "Cheie salvată")
    val fwVersion = L("Versione sul display: %s", "Version on the display: %s", "Version på displayen: %s", "Versiunea de pe ecran: %s")
    val appVersion = L("Versione app: %s", "App version: %s", "Appversion: %s", "Versiunea aplicației: %s")
    val offline = L("Offline", "Offline", "Offline", "Offline")
    val openReleases = L("Apri Releases su GitHub", "Open Releases on GitHub", "Öppna Releases på GitHub", "Deschide Releases pe GitHub")
    val uploading = L("Caricamento…", "Uploading…", "Laddar upp…", "Se încarcă…")
    val uploadFw = L("Carica firmware .bin", "Upload firmware .bin", "Ladda upp firmware .bin", "Încarcă firmware .bin")
    val reboot = L("Riavvia display", "Restart display", "Starta om displayen", "Repornește ecranul")
    val wifiSetupMode = L("Modalità setup Wi-Fi", "Wi-Fi setup mode", "Wi-Fi-installationsläge", "Mod configurare Wi-Fi")
    val scheduleTitle = L("Programmazione oraria", "Schedule", "Schema", "Program orar")
    val daysLetters = L("L,M,M,G,V,S,D", "M,T,W,T,F,S,S", "M,T,O,T,F,L,S", "L,M,M,J,V,S,D")
    val newSlot = L("Nuova fascia", "New slot", "Nytt tidsfönster", "Interval nou")
    val addSlot = L("Aggiungi fascia", "Add slot", "Lägg till tidsfönster", "Adaugă interval")
    val slotAdded = L("Fascia aggiunta", "Slot added", "Tidsfönster tillagt", "Interval adăugat")

    // ------------------------------------------------ impostazioni compatte
    val sent = L("Inviato", "Sent", "Skickat", "Trimis")
    val exitGame = L("Esci dal gioco", "Exit game", "Avsluta spelet", "Ieși din joc")
    val spReconnecting = L("Riconnessione", "Reconnecting", "Återansluter", "Se reconectează")
    val spAuth = L("Da ricollegare", "Re-link needed", "Anslut igen", "Trebuie reconectat")
    val spUnlinked = L("Non collegato", "Not linked", "Inte ansluten", "Neconectat")
    val spWhenPlaying = L("Quando suona", "While playing", "När musik spelas", "Când rulează")
    val spSticky = L("Resta a schermo", "Stays on screen", "Stannar kvar", "Rămâne pe ecran")
    val spAlternate = L("Si alterna", "Alternates", "Växlar", "Alternează")
    val spOthers = L("Altre viste", "Other views", "Andra vyer", "Alte vederi")
    val spPause = L("In pausa resta", "Stays when paused", "Visas vid paus", "Rămâne la pauză")
    val cardTime = L("Durata scheda volo", "Flight card time", "Flygkortets tid", "Durata fișei de zbor")
    val cardPause = L("Pausa tra le schede", "Pause between cards", "Paus mellan kort", "Pauză între fișe")
    val cardRepeat = L("Stesso aereo dopo", "Same aircraft after", "Samma flygplan efter", "Același avion după")
    val nightClock = L("Notte e orologio", "Night & clock", "Natt & klocka", "Noapte și ceas")
    val nightByTime = L("Notte a orario", "Night by schedule", "Natt efter klockan", "Noapte după oră")
    val nightLight = L("Luce notturna", "Night brightness", "Ljus på natten", "Lumină de noapte")
    val nightNoFlights = L("Niente voli di notte", "No flights at night", "Inga flyg på natten", "Fără zboruri noaptea")
    val autoDim = L("Luminosità automatica", "Auto brightness", "Automatisk ljusstyrka", "Luminozitate automată")
    val timeZone = L("Fuso orario", "Time zone", "Tidszon", "Fus orar")
    val displayName = L("Nome del display", "Display name", "Displayens namn", "Numele ecranului")
    val arcadeIdle = L("Chiudi senza input dopo", "Close when idle after", "Stäng vid inaktivitet efter", "Închide fără comenzi după")
    val system = L("Sistema", "System", "System", "Sistem")
    val freeMemory = L("Memoria libera: %s KB (min %s)", "Free memory: %s KB (min %s)", "Ledigt minne: %s KB (min %s)", "Memorie liberă: %s KB (min %s)")
    val lastRestart = L("Ultimo riavvio: %s", "Last restart: %s", "Senaste omstart: %s", "Ultima repornire: %s")
    val rstPower = L("accensione", "power on", "påslagning", "pornire")
    val rstSoftware = L("comando", "command", "kommando", "comandă")
    val rstWatchdog = L("blocco recuperato", "recovered hang", "återhämtad låsning", "blocaj recuperat")
    val rstPanic = L("errore", "crash", "krasch", "eroare")
    val rstBrownout = L("calo di tensione", "power dip", "spänningsfall", "cădere de tensiune")
    val rstOther = L("altro", "other", "annat", "altul")
    val resetDefaults = L("Ripristina default", "Reset to defaults", "Återställ standard", "Resetează setările")
    val resetAsk = L("Ripristinare le impostazioni? Wi-Fi, account e posizione restano.", "Reset settings? Wi-Fi, accounts and location are kept.", "Återställa inställningarna? Wi-Fi, konton och position behålls.", "Resetezi setările? Wi-Fi, conturile și locația rămân.")
    val resetDone = L("Impostazioni ripristinate", "Settings reset", "Inställningarna återställda", "Setări resetate")

    // --------------------------------------------------------------- cloud
    val cloudTitle = L("Cloud (fuori casa)", "Cloud (away from home)", "Moln (borta från hemmet)", "Cloud (departe de casă)")
    val openEmqx = L("Apri EMQX Cloud", "Open EMQX Cloud", "Öppna EMQX Cloud", "Deschide EMQX Cloud")
    val cloudEnable = L("Usa il cloud quando non sono a casa", "Use the cloud when I'm away", "Använd molnet när jag är borta", "Folosește cloud-ul când nu sunt acasă")
    val cloudUser = L("Utente", "Username", "Användare", "Utilizator")
    val cloudPass = L("Password (lascia vuoto per non cambiarla)", "Password (leave empty to keep it)", "Lösenord (lämna tomt för att behålla)", "Parolă (lasă gol ca să nu o schimbi)")
    val cloudTopic = L("ARGOMENTO DI BASE (uguale su app e display)", "BASE TOPIC (same on app and display)", "BASÄMNE (samma i app och display)", "SUBIECT DE BAZĂ (același în aplicație și pe ecran)")
    val cloudSave = L("Salva e invia al display", "Save and send to display", "Spara och skicka till displayen", "Salvează și trimite la ecran")
    val cloudSaved = L("Cloud configurato sul display", "Cloud configured on the display", "Molnet konfigurerat på displayen", "Cloud configurat pe ecran")
    val cloudSavedApp = L("Cloud salvato nell'app", "Cloud saved in the app", "Molnet sparat i appen", "Cloud salvat în aplicație")
    val cloudNeedHome = L(
        "La prima volta salva da casa, con il display collegato: così riceve anche lui i dati del broker.",
        "The first time, save while at home with the display connected, so it gets the broker details too.",
        "Första gången: spara hemma med displayen ansluten, så att den också får broker-uppgifterna.",
        "Prima dată salvează de acasă, cu ecranul conectat, ca să primească și el datele broker-ului.",
    )
    val cloudActive = L("Collegato via cloud al display", "Connected to the display via cloud", "Ansluten till displayen via molnet", "Conectat la ecran prin cloud")
    val cloudBrokerOnly = L("Broker raggiunto, display non in linea", "Broker reached, display not online", "Broker nådd, displayen är inte online", "Broker accesibil, ecranul nu e online")
    val cloudError = L("Errore cloud", "Cloud error", "Molnfel", "Eroare cloud")
    val cloudOff = L("Cloud non attivo", "Cloud not active", "Molnet är inte aktivt", "Cloud inactiv")
    val cloudBoardOk = L("Il display è collegato al broker", "The display is connected to the broker", "Displayen är ansluten till brokern", "Ecranul este conectat la broker")

    // ----------------------------------------------------------- collega
    val alreadyOnWifi = L("Display già sul Wi-Fi di casa", "Display already on home Wi-Fi", "Displayen finns redan på hemmets Wi-Fi", "Ecranul e deja pe Wi-Fi-ul de acasă")
    val searchAuto = L("Cerca automaticamente", "Search automatically", "Sök automatiskt", "Caută automat")
    val orIp = L("oppure IP: 192.168.1.50", "or IP: 192.168.1.50", "eller IP: 192.168.1.50", "sau IP: 192.168.1.50")
    val newDisplay = L("Nuovo display (primo avvio)", "New display (first start)", "Ny display (första start)", "Ecran nou (prima pornire)")
    val newDisplaySteps = L(
        "1. Accendi il display: senza rete crea l'hotspot LEO-01-Setup.\n2. Collega il telefono alla rete Wi-Fi LEO-01-Setup.\n3. Inserisci qui il Wi-Fi di casa (2.4 GHz) e premi INVIA.\n4. Torna sul Wi-Fi di casa e premi CERCA AUTOMATICAMENTE.",
        "1. Power on the display: with no network it creates the LEO-01-Setup hotspot.\n2. Connect the phone to the LEO-01-Setup Wi-Fi.\n3. Enter your home Wi-Fi (2.4 GHz) here and tap SEND.\n4. Go back to the home Wi-Fi and tap SEARCH AUTOMATICALLY.",
        "1. Slå på displayen: utan nätverk skapar den hotspoten LEO-01-Setup.\n2. Anslut telefonen till Wi-Fi-nätet LEO-01-Setup.\n3. Ange hemmets Wi-Fi (2,4 GHz) här och tryck SKICKA.\n4. Gå tillbaka till hemmets Wi-Fi och tryck SÖK AUTOMATISKT.",
        "1. Pornește ecranul: fără rețea creează hotspotul LEO-01-Setup.\n2. Conectează telefonul la rețeaua Wi-Fi LEO-01-Setup.\n3. Introdu aici Wi-Fi-ul de acasă (2.4 GHz) și apasă TRIMITE.\n4. Revino pe Wi-Fi-ul de acasă și apasă CAUTĂ AUTOMAT.",
    )
    val openWifiSettings = L("Apri impostazioni Wi-Fi", "Open Wi-Fi settings", "Öppna Wi-Fi-inställningar", "Deschide setările Wi-Fi")
    val ssidHint = L("Nome rete di casa (SSID)", "Home network name (SSID)", "Hemnätverkets namn (SSID)", "Numele rețelei de acasă (SSID)")
    val wifiPassword = L("Password Wi-Fi", "Wi-Fi password", "Wi-Fi-lösenord", "Parolă Wi-Fi")
    val sendLocation = L("Invia anche la mia posizione", "Also send my location", "Skicka även min position", "Trimite și locația mea")
    val sending = L("Invio…", "Sending…", "Skickar…", "Se trimite…")
    val sendToDisplay = L("Invia al display", "Send to display", "Skicka till displayen", "Trimite la ecran")
    val provisionDone = L("Fatto! Il display si riavvia sul Wi-Fi di casa", "Done! The display restarts on the home Wi-Fi", "Klart! Displayen startar om på hemmets Wi-Fi", "Gata! Ecranul repornește pe Wi-Fi-ul de acasă")
    val credsSent = L("Credenziali inviate. Ora ricollega il telefono al Wi-Fi di casa.", "Credentials sent. Now reconnect the phone to the home Wi-Fi.", "Uppgifterna skickade. Anslut nu telefonen till hemmets Wi-Fi igen.", "Datele au fost trimise. Acum reconectează telefonul la Wi-Fi-ul de acasă.")
}
