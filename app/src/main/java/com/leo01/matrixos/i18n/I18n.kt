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
    val toastUnreachable = L("Display non raggiungibile", "Display unreachable", "Displayen svarar inte", "Ecranul nu răspunde")
    val toastSavedLater = L("Salvato: arriverà al display appena collegato", "Saved: it will reach the display once connected", "Sparat: skickas till displayen när den är ansluten", "Salvat: va ajunge la ecran când e conectat")
    val toastSynced = L("Modifiche inviate al display", "Changes sent to the display", "Ändringar skickade till displayen", "Modificări trimise la ecran")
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
    val vAmbient = L("Ambient", "Ambient", "Ambient", "Ambient")
    val vPixel = L("Pixel art", "Pixel art", "Pixelkonst", "Pixel art")
    val vMessage = L("Messaggio", "Message", "Meddelande", "Mesaj")
    val vTimer = L("Timer", "Timer", "Timer", "Cronometru")

    // ------------------------------------------------------------------- radar
    val skyToday = L("Cielo oggi", "Sky today", "Himlen idag", "Cerul azi")
    val nFlights = L("%d voli", "%d flights", "%d flyg", "%d zboruri")
    val lowest = L("Più basso", "Lowest", "Lägst", "Cel mai jos")
    val radarTitle = L("Radar in diretta", "Live overhead radar", "Liveradar ovanför", "Radar live deasupra")
    val kmRadius = L("raggio %d km", "%d km radius", "%d km radie", "rază %d km")
    val nActive = L("%d attivi", "%d active", "%d aktiva", "%d active")
    val noPlanes = L("Nessun aereo nel raggio in questo momento.", "No aircraft in range right now.", "Inga flygplan inom radien just nu.", "Niciun avion în rază acum.")
    val mapTitle = L("Mini-radar tattico", "Tactical mini-radar", "Taktisk miniradar", "Mini-radar tactic")
    val mapSub = L("Vista dall'alto con cerchi di distanza, Nord e colori per quota", "Top-down view with range rings, north and altitude colours", "Vy uppifrån med avståndsringar, norr och höjdfärger", "Vedere de sus cu cercuri de distanță, nord și culori după altitudine")
    val fidsTitle = L("Tabellone FIDS (%s)", "Airport FIDS (%s)", "Flygplats-FIDS (%s)", "Panou FIDS (%s)")
    val fidsSub = L("Partenze in stile tabellone split-flap", "Departures in split-flap style", "Avgångar i split-flap-stil", "Plecări în stil split-flap")
    val fidsNeedKey = L("Serve la chiave gratuita Swedavia (Impostazioni → Aeroporti e dati).", "Needs the free Swedavia key (Settings → Airports & data).", "Kräver den kostnadsfria Swedavia-nyckeln (Inställningar → Flygplatser & data).", "Necesită cheia gratuită Swedavia (Setări → Aeroporturi și date).")
    val metarTitle = L("Meteo aeronautico // METAR", "Aviation weather // METAR", "Flygväder // METAR", "Meteo aviatic // METAR")
    val metarWaiting = L("In attesa del bollettino…", "Waiting for the report…", "Väntar på rapporten…", "Se așteaptă buletinul…")
    val statsTitle = L("Cielo sopra casa", "Sky above home", "Himlen över hemmet", "Cerul de deasupra casei")
    val statsSub = L("Statistiche del giorno: passaggi, compagnia più frequente, record", "Today's stats: passes, top airline, records", "Dagens statistik: passager, vanligaste flygbolag, rekord", "Statisticile zilei: treceri, compania de top, recorduri")
    val statPasses = L("Passaggi oggi", "Passes today", "Passager idag", "Treceri azi")
    val statTopAirline = L("Compagnia top", "Top airline", "Vanligaste flygbolag", "Compania de top")
    val statLowest = L("Volo più basso", "Lowest flight", "Lägsta flyg", "Cel mai jos zbor")
    val statClosest = L("Più vicino", "Closest", "Närmast", "Cel mai apropiat")
    val privateFlight = L("Privato", "Private", "Privat", "Privat")
    val watchTitle = L("Flight Watch (segui un volo)", "Flight Watch (pin a flight)", "Flight Watch (följ ett flyg)", "Flight Watch (urmărește un zbor)")
    val watchSub = L("Segue un solo volo dal decollo all'atterraggio: rotta, avanzamento, quota ed ETA", "Follows one flight from take-off to landing: route, progress, altitude and ETA", "Följer ett flyg från start till landning: rutt, förlopp, höjd och ETA", "Urmărește un zbor de la decolare la aterizare: rută, progres, altitudine și ETA")
    val callsignHint = L("Volo es. SK1420 o SAS1420", "Flight e.g. SK1420 or SAS1420", "Flyg t.ex. SK1420 eller SAS1420", "Zbor ex. SK1420 sau SAS1420")
    val callsignNote = L(
        "Vanno bene sia il numero volo commerciale (SK1420, DY4312, AZ204) sia il callsign ICAO (SAS1420): l'app li converte. Se la compagnia usa un callsign diverso dal numero (es. SAS51K), scrivi quello.",
        "Both the commercial flight number (SK1420, DY4312, AZ204) and the ICAO callsign (SAS1420) work: the app converts them. If the airline flies under a different callsign (e.g. SAS51K), enter that one.",
        "Både det kommersiella flygnumret (SK1420, DY4312, AZ204) och ICAO-anropssignalen (SAS1420) fungerar: appen konverterar dem. Om flygbolaget använder en annan anropssignal (t.ex. SAS51K), ange den.",
        "Merg atât numărul de zbor comercial (SK1420, DY4312, AZ204), cât și indicativul ICAO (SAS1420): aplicația le convertește. Dacă compania folosește alt indicativ (ex. SAS51K), scrie-l pe acela.",
    )
    val geofenceTitle = L("Zona e priorità", "Area & priority", "Område & prioritet", "Zonă și prioritate")
    val radiusKm = L("Raggio: %d km", "Radius: %d km", "Radie: %d km", "Rază: %d km")
    val altitudeRange = L("Quota: %,d – %,d ft", "Altitude: %,d – %,d ft", "Höjd: %,d – %,d ft", "Altitudine: %,d – %,d ft")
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
    val composerSub = L("Testo fisso o scorrevole, con colore, animazione e durata. Anche programmabile.", "Static or scrolling text with colour, animation and duration. Can be scheduled.", "Fast eller rullande text med färg, animation och längd. Kan schemaläggas.", "Text fix sau derulant, cu culoare, animație și durată. Se poate programa.")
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
    val presets = L("Messaggi rapidi (1 tocco)", "Quick 1-tap presets", "Snabbmeddelanden (1 tryck)", "Mesaje rapide (o atingere)")
    val preOnMyWay = L("ARRIVO!", "ON MY WAY!", "PÅ VÄG!", "VIN ACUM!")
    val preLoveYou = L("TI AMO!", "LOVE YOU!", "ÄLSKAR DIG!", "TE IUBESC!")
    val preTeaTime = L("UN TÈ?", "TEA TIME?", "FIKA?", "UN CEAI?")
    val preCleared = L("PRONTI AL DECOLLO", "CLEARED FOR TAKEOFF", "KLAR FÖR START", "LIBER LA DECOLARE")
    val preDinner = L("CENA PRONTA", "DINNER READY", "MIDDAGEN ÄR KLAR", "CINA E GATA")
    val preGoodNight = L("BUONANOTTE", "GOOD NIGHT", "GOD NATT", "NOAPTE BUNĂ")
    val pixelTitle = L("Studio pixel art 64×32", "64×32 Pixel Art Studio", "Pixelkonst-studio 64×32", "Studio pixel art 64×32")
    val pixelSub = L("Tocca o trascina sulla griglia per dipingere in diretta sulla matrice LED", "Tap or drag on the grid to paint live on the LED matrix", "Tryck eller dra på rutnätet för att måla direkt på LED-matrisen", "Atinge sau trage pe grilă ca să pictezi live pe matricea LED")
    val eraser = L("Gomma", "Eraser", "Sudd", "Radieră")
    val clear = L("Pulisci", "Clear", "Rensa", "Golește")
    val fill = L("Riempi", "Fill", "Fyll", "Umple")
    val fromPhoto = L("Da foto", "From photo", "Från foto", "Din poză")
    val savedGallery = L("Salvato in galleria", "Saved to gallery", "Sparat i galleriet", "Salvat în galerie")
    val gallery = L("Galleria", "Gallery", "Galleri", "Galerie")
    val deleteDrawing = L("Eliminare il disegno?", "Delete this drawing?", "Radera teckningen?", "Ștergi desenul?")

    // ------------------------------------------------------------------- tempo
    val clockTitle = L("Orologio e meteo", "Clock & weather", "Klocka & väder", "Ceas și vreme")
    val clockSub = L("Ora NTP, data e icone meteo animate", "NTP time, date and animated weather icons", "NTP-tid, datum och animerade väderikoner", "Oră NTP, dată și pictograme meteo animate")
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
    val timerSub = L("Barra grafica e lampeggio morbido al termine", "Progress bar and a soft blink when done", "Förloppsstapel och mjuk blinkning när klar", "Bară de progres și clipire ușoară la final")
    val timerLeft = L("%s: %d:%02d rimasti", "%s: %d:%02d left", "%s: %d:%02d kvar", "%s: %d:%02d rămase")
    val tBreak = L("Pausa", "Break", "Paus", "Pauză")
    val tKitchen = L("Cucina", "Kitchen", "Kök", "Bucătărie")
    val minutes = L("Minuti", "Minutes", "Minuter", "Minute")
    val tickerTitle = L("Ticker EUR/SEK", "EUR/SEK ticker", "EUR/SEK-ticker", "Ticker EUR/SEK")
    val tickerRate = L("1 EUR = %.3f SEK · con le statistiche del cielo", "1 EUR = %.3f SEK · with today's sky stats", "1 EUR = %.3f SEK · med dagens himmelsstatistik", "1 EUR = %.3f SEK · cu statisticile cerului")
    val tickerSub = L("Cambio in tempo reale (Frankfurter)", "Live exchange rate (Frankfurter)", "Växelkurs i realtid (Frankfurter)", "Curs valutar live (Frankfurter)")
    val slTitle = L("Trasporti SL", "SL public transit", "SL kollektivtrafik", "Transport public SL")
    val slSub = L("Pendeltåg, tunnelbana, tvärbana e bus in tempo reale", "Commuter rail, metro, light rail and buses in real time", "Pendeltåg, tunnelbana, tvärbana och buss i realtid", "Pendeltåg, metrou, tramvai și autobuz în timp real")
    val noDepartures = L("Nessuna partenza", "No departures", "Inga avgångar", "Nicio plecare")
    val changeStop = L("Cambia fermata", "Change stop", "Byt hållplats", "Schimbă stația")
    val searchStation = L("Cerca stazione (es. Sundbyberg)", "Search station (e.g. Sundbyberg)", "Sök hållplats (t.ex. Sundbyberg)", "Caută stația (ex. Sundbyberg)")
    val slSearchFailed = L("Ricerca SL non riuscita", "SL search failed", "SL-sökningen misslyckades", "Căutarea SL a eșuat")
    val stopSet = L("Fermata: %s", "Stop: %s", "Hållplats: %s", "Stația: %s")
    val spotifySub = L("Copertina in pixel-art 32×32, titolo scorrevole, equalizzatore e avanzamento", "32×32 pixel-art cover, scrolling title, equaliser and progress", "32×32 pixelomslag, rullande titel, equalizer och förlopp", "Copertă pixel-art 32×32, titlu derulant, egalizator și progres")
    val spotifyIdle = L("Collegato · niente in riproduzione", "Linked · nothing playing", "Ansluten · inget spelas", "Conectat · nu rulează nimic")
    val spotifyLink = L("Collega Spotify", "Link Spotify", "Anslut Spotify", "Conectează Spotify")
    val spotifyRelink = L("Ricollega account Spotify", "Re-link Spotify account", "Anslut Spotify-kontot igen", "Reconectează contul Spotify")
    val spotifySteps = L(
        "1) Crea un'app gratuita su developer.spotify.com (Web API).\n2) Come Redirect URI aggiungi esattamente: %s\n3) Incolla qui il Client ID e premi COLLEGA: si apre il browser, accetti e torni nell'app da solo.",
        "1) Create a free app on developer.spotify.com (Web API).\n2) Add exactly this Redirect URI: %s\n3) Paste the Client ID here and tap CONNECT: the browser opens, you accept and you come back to the app automatically.",
        "1) Skapa en gratis app på developer.spotify.com (Web API).\n2) Lägg till exakt denna Redirect URI: %s\n3) Klistra in Client ID här och tryck ANSLUT: webbläsaren öppnas, du godkänner och kommer tillbaka till appen automatiskt.",
        "1) Creează o aplicație gratuită pe developer.spotify.com (Web API).\n2) Adaugă exact acest Redirect URI: %s\n3) Lipește aici Client ID și apasă CONECTEAZĂ: se deschide browserul, accepți și revii automat în aplicație.",
    )
    val openSpotifyDash = L("Apri Spotify Developer Dashboard", "Open Spotify Developer Dashboard", "Öppna Spotify Developer Dashboard", "Deschide Spotify Developer Dashboard")
    val countdownSub = L("Conto alla rovescia verso il prossimo volo o una data speciale", "Count down to the next flight or a special date", "Nedräkning till nästa flyg eller ett speciellt datum", "Numărătoare inversă până la următorul zbor sau o dată specială")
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
    val ambientTitle = L("Screensaver ambient (%d modalità)", "Ambient screensavers (%d modes)", "Ambient-skärmsläckare (%d lägen)", "Screensavere ambient (%d moduri)")
    val ambientSub = L("Luce d'atmosfera serale. Gli effetti interattivi reagiscono al tocco sull'anteprima LED in alto.", "Evening mood lighting. Interactive effects react when you tap the LED preview above.", "Stämningsljus för kvällen. Interaktiva effekter reagerar när du trycker på LED-förhandsvisningen.", "Lumină ambientală de seară. Efectele interactive reacționează când atingi previzualizarea LED de sus.")
    val fxCats = L("Gatti sul cuscino (interattivo)", "Cozy cats (interactive)", "Mysiga katter (interaktiv)", "Pisici pe pernă (interactiv)")
    val fxCatsDesc = L("Un tigrato e un tuxedo sul trespolo: tocca o trascina sull'anteprima e seguono il laser con gli occhi", "A tabby and a tuxedo cat on their perch: tap or drag on the preview and their eyes follow the laser", "En tigrerad katt och en smokingkatt på sin pinne: tryck eller dra på förhandsvisningen så följer ögonen lasern", "O pisică tigrată și una tuxedo pe stinghie: atinge sau trage pe previzualizare și ochii urmăresc laserul")
    val fxEscalator = L("Abbraccio sulla scala mobile", "Escalator embrace", "Kram i rulltrappan", "Îmbrățișare pe scara rulantă")
    val fxEscalatorDesc = L("Coppia abbracciata su due gradini, controluce sulla luna, mentre la stazione scorre", "A couple hugging on two steps against the moon while the station scrolls by", "Ett par kramas på två trappsteg i månljuset medan stationen glider förbi", "Un cuplu îmbrățișat pe două trepte, în lumina lunii, în timp ce stația trece")
    val fxKoi = L("Stagno delle carpe koi (interattivo)", "Zen koi pond (interactive)", "Koidamm (interaktiv)", "Iaz cu crapi koi (interactiv)")
    val fxKoiDesc = L("Ninfee, riflessi dell'acqua e due koi articolate: tocca o trascina per onde e cibo", "Lily pads, water caustics and two swimming koi: tap or drag for ripples and food", "Näckrosor, vattenreflexer och två simmande koi: tryck eller dra för ringar och mat", "Nuferi, reflexe în apă și doi koi care înoată: atinge sau trage pentru valuri și mâncare")
    val fxJelly = L("Meduse bioluminescenti", "Bioluminescent jellyfish", "Självlysande maneter", "Meduze bioluminescente")
    val fxJellyDesc = L("Quattro meduse ipnotiche con spinta a due fasi e tentacoli fluttuanti", "Four hypnotic jellyfish with two-phase propulsion and flowing tentacles", "Fyra hypnotiska maneter med tvåfasig simning och böljande tentakler", "Patru meduze hipnotice cu propulsie în două faze și tentacule unduitoare")
    val fxFire = L("Camino realistico", "Realistic fireplace", "Realistisk brasa", "Șemineu realist")
    val fxFireDesc = L("Fuoco ad automa cellulare stile DOOM: braci e scintille", "DOOM-style cellular-automaton fire: embers and sparks", "Eld i DOOM-stil: glöd och gnistor", "Foc în stil DOOM: jar și scântei")
    val fxLava = L("Lampada lava", "Thermal lava lamp", "Lavalampa", "Lampă cu lavă")
    val fxLavaDesc = L("Metaball 2D con galleggiamento e calore che pulsa", "2D metaballs with buoyancy and a glowing heater", "2D-metabollar med flytkraft och glödande värme", "Metaball 2D cu plutire și căldură pulsândă")
    val fxAurora = L("Aurora boreale", "Aurora borealis", "Norrsken", "Aurora boreală")
    val fxAuroraDesc = L("Tende smeraldo e viola sopra i pini innevati", "Emerald and violet curtains above snowy pines", "Smaragdgröna och violetta draperier över snöiga tallar", "Perdele de smarald și violet peste pini înzăpeziți")
    val fxRipples = L("Gocce d'acqua (interattivo)", "Water ripples (interactive)", "Vattenringar (interaktiv)", "Valuri de apă (interactiv)")
    val fxRipplesDesc = L("Equazione d'onda 2D: tocca lo schermo LED per le gocce", "2D wave equation: tap the LED screen for drops", "2D-vågekvation: tryck på LED-skärmen för droppar", "Ecuația undei 2D: atinge ecranul LED pentru picături")
    val fxNebula = L("Nebulosa cosmica (interattivo)", "Cosmic nebula (interactive)", "Kosmisk nebulosa (interaktiv)", "Nebuloasă cosmică (interactiv)")
    val fxNebulaDesc = L("Gas magenta e ciano, stelle cadenti: tocca per una supernova", "Magenta and cyan gas, shooting stars: tap for a supernova", "Magenta och cyan gas, stjärnfall: tryck för en supernova", "Gaz magenta și cyan, stele căzătoare: atinge pentru o supernovă")
    val fxMatrix = L("Pioggia Matrix", "Matrix rain", "Matrix-regn", "Ploaie Matrix")
    val fxMatrixDesc = L("Glifi digitali verdi a cascata", "Cascading green digital glyphs", "Fallande gröna digitala tecken", "Glife digitale verzi în cascadă")
    val fxPlasma = L("Onda plasma", "Plasma wave", "Plasmavåg", "Undă de plasmă")
    val fxPlasmaDesc = L("Onde di colore ipnotiche", "Hypnotic colour waves", "Hypnotiska färgvågor", "Valuri de culoare hipnotice")
    val fxStarfield = L("Volo tra le stelle", "Warp starfield", "Stjärnfärd", "Zbor printre stele")
    val fxStarfieldDesc = L("Volo a curvatura tra le stelle", "Warp-speed flight through the stars", "Färd i ljusets hastighet genom stjärnorna", "Zbor cu viteza luminii printre stele")
    val lavaAmber = L("Ambra", "Amber", "Bärnsten", "Chihlimbar")
    val lavaCyan = L("Ciano", "Cyan", "Cyan", "Cyan")
    val lavaViolet = L("Viola", "Violet", "Violett", "Violet")
    val lavaAcid = L("Acido", "Acid", "Syra", "Acid")
    val arcadeTitle = L("Sala giochi (64×32)", "Retro arcade (64×32)", "Retroarkad (64×32)", "Jocuri retro (64×32)")
    val arcadeSub = L("Gioca dal vivo sulla matrice LED qui sopra", "Play live on the LED matrix above", "Spela live på LED-matrisen ovan", "Joacă live pe matricea LED de sus")
    val gameOver = L("GAME OVER — premi FLAP / RESTART", "GAME OVER — press FLAP / RESTART", "GAME OVER — tryck FLAP / RESTART", "GAME OVER — apasă FLAP / RESTART")
    val flapRestart = L("FLAP /\nRESTART", "FLAP /\nRESTART", "FLAP /\nOMSTART", "FLAP /\nRESTART")

    // ------------------------------------------------------------ impostazioni
    val connection = L("Connessione", "Connection", "Anslutning", "Conexiune")
    val roomLight = L("Luce stanza: %.0f lux", "Room light: %.0f lux", "Rumsljus: %.0f lux", "Lumină în cameră: %.0f lux")
    val ipHint = L("IP del display (es. 192.168.1.50)", "Display IP (e.g. 192.168.1.50)", "Displayens IP (t.ex. 192.168.1.50)", "IP-ul ecranului (ex. 192.168.1.50)")
    val searchNetwork = L("Cerca il display nella rete", "Find the display on the network", "Sök displayen i nätverket", "Caută ecranul în rețea")
    val rotationTitle = L("Viste in rotazione automatica", "Views in auto-rotation", "Vyer i automatisk rotation", "Vederi în rotație automată")
    val autoRotation = L("Rotazione automatica", "Auto-rotation", "Automatisk rotation", "Rotație automată")
    val autoRotationSub = L("Le viste selezionate si alternano da sole", "The selected views take turns automatically", "De valda vyerna växlar automatiskt", "Vederile selectate se alternează singure")
    val dwell = L("Durata di ogni vista: %d s", "Time per view: %d s", "Tid per vy: %d s", "Durata fiecărei vederi: %d s")
    val displaySensors = L("Display e sensori", "Display & sensors", "Display & sensorer", "Ecran și senzori")
    val autoDimSub = L("Luminosità in base al sensore VEML7700", "Brightness from the VEML7700 light sensor", "Ljusstyrka från ljussensorn VEML7700", "Luminozitate după senzorul VEML7700")
    val nightThreshold = L("Soglia Cockpit notturno: %d lux", "Cockpit night threshold: %d lux", "Gräns för cockpit natt: %d lux", "Prag cockpit de noapte: %d lux")
    val inTheDark = L("Al buio il display…", "In the dark the display…", "I mörker ska displayen…", "Pe întuneric ecranul…")
    val dimRed = L("Rosso tenue", "Dim red", "Dämpat rött", "Roșu slab")
    val turnsOff = L("Si spegne", "Turns off", "Stängas av", "Se stinge")
    val normal = L("Normale", "Normal", "Normal", "Normal")
    val autoRotate = L("Auto-rotazione 180°", "Auto-flip 180°", "Automatisk vändning 180°", "Rotire automată 180°")
    val autoRotateSub = L("Accelerometro LIS3DH: capovolgi il pannello", "LIS3DH accelerometer: flip the panel over", "Accelerometer LIS3DH: vänd på panelen", "Accelerometru LIS3DH: întoarce panoul")
    val rotateNow = L("Ruota 180° ora", "Rotate 180° now", "Vänd 180° nu", "Rotește 180° acum")
    val tapCase = L("Tocco sulla scocca", "Tap on the case", "Knacka på höljet", "Atingere pe carcasă")
    val tapCaseSub = L("Tocco = vista successiva, doppio tocco = risveglia", "Tap = next view, double tap = wake up", "Knack = nästa vy, dubbelknack = väck", "Atingere = vederea următoare, dublă atingere = trezire")
    val buttonsHelp = L(
        "Tasti: UP/DOWN cambiano vista · UP lungo = blocca vista · DOWN lungo = spegni · entrambi = aggiorna (5 s = hotspot di setup)",
        "Buttons: UP/DOWN change view · long UP = pin view · long DOWN = power off · both = refresh (5 s = setup hotspot)",
        "Knappar: UP/DOWN byter vy · långt UP = lås vy · långt DOWN = stäng av · båda = uppdatera (5 s = setup-hotspot)",
        "Butoane: UP/DOWN schimbă vederea · UP lung = fixează vederea · DOWN lung = oprire · ambele = actualizare (5 s = hotspot de configurare)",
    )
    val alertsTitle = L("Avvisi e preferiti", "Alerts & favourites", "Larm & favoriter", "Alerte și favorite")
    val alertsSub = L(
        "Con l'app aperta ricevi le notifiche dal display. Per riceverle sempre installa l'app gratuita ntfy e iscriviti allo stesso argomento.",
        "With the app open you get notifications from the display. To always get them, install the free ntfy app and subscribe to the same topic.",
        "Med appen öppen får du aviseringar från displayen. För att alltid få dem, installera gratisappen ntfy och prenumerera på samma ämne.",
        "Cu aplicația deschisă primești notificări de la ecran. Ca să le primești mereu, instalează aplicația gratuită ntfy și abonează-te la același subiect.",
    )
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
    val swedaviaHelp = L(
        "Il tabellone usa l'API FlightInfo di Swedavia: registrati gratis su apideveloper.swedavia.se, iscriviti al prodotto FlightInfo e incolla la chiave.",
        "The board uses Swedavia's FlightInfo API: sign up for free at apideveloper.swedavia.se, subscribe to FlightInfo and paste the key.",
        "Tavlan använder Swedavias FlightInfo-API: registrera dig gratis på apideveloper.swedavia.se, prenumerera på FlightInfo och klistra in nyckeln.",
        "Panoul folosește API-ul FlightInfo de la Swedavia: înregistrează-te gratuit pe apideveloper.swedavia.se, abonează-te la FlightInfo și lipește cheia.",
    )
    val openSwedavia = L("Apri il portale Swedavia", "Open the Swedavia portal", "Öppna Swedavia-portalen", "Deschide portalul Swedavia")
    val keySaved = L("Chiave salvata", "Key saved", "Nyckel sparad", "Cheie salvată")
    val firmwareTitle = L("Firmware (OTA)", "Firmware (OTA)", "Firmware (OTA)", "Firmware (OTA)")
    val fwVersion = L("Versione sul display: %s", "Version on the display: %s", "Version på displayen: %s", "Versiunea de pe ecran: %s")
    val fwHelp = L(
        "Scarica FlightBoard-N.bin dalla pagina Releases del repository, poi caricalo qui: il display si aggiorna via Wi-Fi senza aprire la scocca.",
        "Download FlightBoard-N.bin from the repository's Releases page, then upload it here: the display updates over Wi-Fi without opening the case.",
        "Ladda ner FlightBoard-N.bin från repots Releases-sida och ladda upp den här: displayen uppdateras via Wi-Fi utan att öppna höljet.",
        "Descarcă FlightBoard-N.bin de pe pagina Releases a repository-ului, apoi încarcă-l aici: ecranul se actualizează prin Wi-Fi fără să deschizi carcasa.",
    )
    val openReleases = L("Apri Releases su GitHub", "Open Releases on GitHub", "Öppna Releases på GitHub", "Deschide Releases pe GitHub")
    val uploading = L("Caricamento…", "Uploading…", "Laddar upp…", "Se încarcă…")
    val uploadFw = L("Carica firmware .bin", "Upload firmware .bin", "Ladda upp firmware .bin", "Încarcă firmware .bin")
    val reboot = L("Riavvia display", "Restart display", "Starta om displayen", "Repornește ecranul")
    val wifiSetupMode = L("Modalità setup Wi-Fi", "Wi-Fi setup mode", "Wi-Fi-installationsläge", "Mod configurare Wi-Fi")
    val scheduleTitle = L("Programmazione oraria", "Schedule", "Schema", "Program orar")
    val scheduleSub = L("Cambia modalità in base all'ora e al giorno. Vince la prima fascia che corrisponde.", "Switch mode by time and day. The first matching slot wins.", "Byt läge efter tid och dag. Första matchande tidsfönster gäller.", "Schimbă modul după oră și zi. Câștigă primul interval potrivit.")
    val daysLetters = L("L,M,M,G,V,S,D", "M,T,W,T,F,S,S", "M,T,O,T,F,L,S", "L,M,M,J,V,S,D")
    val newSlot = L("Nuova fascia", "New slot", "Nytt tidsfönster", "Interval nou")
    val addSlot = L("Aggiungi fascia", "Add slot", "Lägg till tidsfönster", "Adaugă interval")
    val slotAdded = L("Fascia aggiunta", "Slot added", "Tidsfönster tillagt", "Interval adăugat")

    // --------------------------------------------------------------- cloud
    val cloudTitle = L("Cloud (fuori casa)", "Cloud (away from home)", "Moln (borta från hemmet)", "Cloud (departe de casă)")
    val cloudSub = L(
        "L'IP locale funziona solo sul Wi-Fi di casa. Con un broker MQTT gratuito (EMQX Cloud Serverless) puoi mandare messaggi, cuori e voli al display da ovunque. Crea un deployment, aggiungi un utente in Authentication e copia indirizzo e porta (8883, TLS).",
        "The local IP only works on the home Wi-Fi. With a free MQTT broker (EMQX Cloud Serverless) you can send messages, hearts and flights to the display from anywhere. Create a deployment, add a user under Authentication and copy the address and port (8883, TLS).",
        "Den lokala IP-adressen fungerar bara på hemmets Wi-Fi. Med en gratis MQTT-broker (EMQX Cloud Serverless) kan du skicka meddelanden, hjärtan och flyg till displayen var du än är. Skapa en deployment, lägg till en användare under Authentication och kopiera adress och port (8883, TLS).",
        "IP-ul local funcționează doar pe Wi-Fi-ul de acasă. Cu un broker MQTT gratuit (EMQX Cloud Serverless) poți trimite mesaje, inimi și zboruri la ecran de oriunde. Creează un deployment, adaugă un utilizator în Authentication și copiază adresa și portul (8883, TLS).",
    )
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
    val alreadyOnWifiSub = L("Il display mostra il suo indirizzo IP all'accensione. L'app può anche trovarlo da sola.", "The display shows its IP address at start-up. The app can also find it by itself.", "Displayen visar sin IP-adress vid start. Appen kan också hitta den själv.", "Ecranul își afișează adresa IP la pornire. Aplicația îl poate găsi și singură.")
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
    val sendLocationSub = L("Centra il radar su dove ti trovi ora", "Centres the radar on where you are now", "Centrerar radarn där du är nu", "Centrează radarul unde te afli acum")
    val sending = L("Invio…", "Sending…", "Skickar…", "Se trimite…")
    val sendToDisplay = L("Invia al display", "Send to display", "Skicka till displayen", "Trimite la ecran")
    val provisionDone = L("Fatto! Il display si riavvia sul Wi-Fi di casa", "Done! The display restarts on the home Wi-Fi", "Klart! Displayen startar om på hemmets Wi-Fi", "Gata! Ecranul repornește pe Wi-Fi-ul de acasă")
    val credsSent = L("Credenziali inviate. Ora ricollega il telefono al Wi-Fi di casa.", "Credentials sent. Now reconnect the phone to the home Wi-Fi.", "Uppgifterna skickade. Anslut nu telefonen till hemmets Wi-Fi igen.", "Datele au fost trimise. Acum reconectează telefonul la Wi-Fi-ul de acasă.")
}
