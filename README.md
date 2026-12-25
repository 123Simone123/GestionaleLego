# LEO-01 // MATRIX OS

Flight tracker e display LED smart 64×32 con **Adafruit MatrixPortal S3** + app Android companion.

- `firmware/FlightBoard/` — firmware Arduino C++ per la scheda (Protomatter, ArduinoJson, AsyncWebServer)
- `app/` — app Android (Kotlin + Jetpack Compose) che ricalca il mockup "LEO-01 // MATRIX OS"
- Ogni push sul ramo `flight-display` compila **APK + firmware** con GitHub Actions e pubblica una release `matrixos-build-N`.

## Cosa fa

| Scheda app | Viste sul display |
|---|---|
| Radar & Voli | Radar "sopra la testa", mini-radar tattico, Flight Watch, FIDS Arlanda/Bromma (split-flap), METAR ESSA/ESSB, statistiche "cielo sopra casa", geofence/quote/priorità, "usa la mia posizione" |
| Messaggi & Arte | Messaggi (marquee, fisso, plane banner, cuore pulsante, ATC ticker) con colore, durata e programmazione; preset 1-tap; editor pixel art 64×32 live, import da foto, galleria |
| Tempo & Trasporti | SL in tempo reale (ricerca fermata), Spotify Now Playing con copertina 32×32 e comandi, orologio + meteo animato, countdown, Pomodoro/timer, ticker EUR/SEK |
| Ambient & Giochi | 12 screensaver (gatti alla finestra, abbraccio sulla scala mobile, carpe koi, meduse bioluminescenti, camino, lava lamp con 4 palette, aurora, ripples, lampione nella neve, lucciole, sopra le nuvole, plasma) e giochi Snake / Flappy Plane con D-pad |

In alto c'è sempre l'**anteprima live** del pannello (stream dei pixel via WebSocket, 10 fps); il riquadro si apre per luminosità, Cockpit Night e messaggio rapido. Senza display collegato l'app fa da **display virtuale**: screensaver, radar (traffico reale da airplanes.live), messaggi, pixel art e giochi girano nell'anteprima, e le impostazioni cambiate offline arrivano al display appena si collega.

Lingue: italiano, inglese, svedese e romeno (Impostazioni → Lingua, oppure menu ⋯).

Automazioni sul display: auto-dimming e Cockpit Notturno (VEML7700), auto-rotazione 180° e tap/doppio tap (LIS3DH), tasti UP/DOWN multifunzione, LED NeoPixel di stato (verde online, blu app collegata, ambra nessun volo, rosso errore, magenta setup), programmazione oraria, avvisi (squawk 7700/7600/7500, aerei rari, voli preferiti) con notifiche nell'app e opzionalmente su ntfy.sh.

## Collegamento app ↔ display

In casa: Wi-Fi locale, HTTP + WebSocket sulla porta 80, scoperta automatica via mDNS (`_leo01._tcp`, host `flightboard.local`). Il primo setup avviene tramite l'hotspot **LEO-01-Setup** creato dal display (dall'app: menu ⋯ → *Collega / nuovo display*, oppure dal browser su 192.168.4.1).

Fuori casa (facoltativo): broker MQTT gratuito, ad esempio **EMQX Cloud Serverless** (TLS, porta 8883). Impostazioni → *Cloud (fuori casa)*: indirizzo, utente, password e argomento di base; la prima volta si salva da casa così il display riceve gli stessi dati. Argomenti sotto `<base>/`: `cmd` e `canvas` (app → display), `online`, `config`, `state`, `frame` (1 fps, solo con l'app aperta) e `alert` (display → app).

## Primo caricamento del firmware (USB)

1. Scarica `FlightBoard-N-primo-flash.bin` dall'ultima release.
2. Collega la MatrixPortal S3 al PC via USB-C; tieni premuto **BOOT**, premi e rilascia **RESET**, rilascia BOOT.
3. Apri [Adafruit WebSerial ESPTool](https://adafruit.github.io/Adafruit_WebSerial_ESPTool/) con Chrome/Edge, *Connect*, carica il file all'indirizzo **0x0**, *Program*, poi premi RESET.

In alternativa: Arduino IDE con core ESP32 di Espressif, scheda *Adafruit MatrixPortal ESP32-S3*, le librerie elencate nel workflow e il file `firmware/FlightBoard/FlightBoard.ino`.

Gli aggiornamenti successivi si fanno via Wi-Fi: app → Impostazioni → *Carica firmware .bin* (`FlightBoard-N.bin`).

## Tasti fisici

- UP / DOWN: vista successiva / precedente
- UP lungo: blocca/sblocca la vista (pin) · DOWN lungo: spegni/riaccendi
- UP + DOWN: aggiorna i dati · tenuti 5 s: hotspot di setup Wi-Fi

## API usate (gratuite)

airplanes.live (traffico), hexdb.io (rotte e aeroporti), aviationweather.gov (METAR), open-meteo (meteo), SL Transport API (trasporti), Frankfurter (cambio), Spotify Web API (login OAuth PKCE nel browser, redirect `leo01matrixos://callback`, nessun server locale), Swedavia FlightInfo (FIDS, chiave gratuita), ntfy.sh (notifiche push opzionali).

## Note

- Luminosità limitata in firmware all'85% per restare sotto i 3 A dell'alimentatore.
- Il tabellone FIDS richiede la chiave gratuita Swedavia (Impostazioni → Aeroporti & dati).
- Spotify: crea un'app su developer.spotify.com, aggiungi il redirect URI `leo01matrixos://callback`, incolla il Client ID nell'app.
