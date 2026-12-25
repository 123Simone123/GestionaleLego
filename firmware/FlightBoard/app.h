// LEO-01 // MATRIX OS — firmware per Adafruit MatrixPortal S3 + pannello 64x32
#pragma once
#include <Arduino.h>
#include <Adafruit_GFX.h>
#include <ArduinoJson.h>
#include <vector>
#include <freertos/FreeRTOS.h>
#include <freertos/semphr.h>

#if __has_include("build_num.h")
#include "build_num.h"
#endif
#ifndef BUILD_NUM
#define BUILD_NUM "dev"
#endif
#define FW_VERSION "1.0." BUILD_NUM

#define MW 64
#define MH 32

// ---------------------------------------------------------------- colori
static inline uint16_t rgb(uint8_t r, uint8_t g, uint8_t b) {
  return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3);
}
static inline uint16_t rgb24(uint32_t c) { return rgb((c >> 16) & 255, (c >> 8) & 255, c & 255); }
static inline uint8_t r565(uint16_t c) { return ((c >> 11) & 31) * 255 / 31; }
static inline uint8_t g565(uint16_t c) { return ((c >> 5) & 63) * 255 / 63; }
static inline uint8_t b565(uint16_t c) { return (c & 31) * 255 / 31; }
uint16_t dim565(uint16_t c, uint8_t f);      // f 0..255
uint16_t hsv565(uint8_t h, uint8_t s, uint8_t v);
uint32_t parseHexColor(const String& s, uint32_t def);

#define C_WHITE rgb(235, 235, 235)
#define C_AMBER rgb(255, 170, 0)
#define C_CYAN rgb(0, 200, 255)
#define C_GREEN rgb(40, 220, 90)
#define C_RED rgb(255, 40, 40)
#define C_PINK rgb(255, 60, 140)
#define C_GREY rgb(110, 110, 120)
#define C_DGREY rgb(40, 40, 50)
#define C_YELLOW rgb(255, 230, 40)
#define C_BLUE rgb(40, 110, 255)
#define C_VIOLET rgb(170, 80, 255)

// --------------------------------------------------------- canvas con clip
class ClipCanvas : public GFXcanvas16 {
 public:
  ClipCanvas(uint16_t w, uint16_t h) : GFXcanvas16(w, h) { noClip(); }
  int16_t cx0, cy0, cx1, cy1;
  void clip(int16_t x0, int16_t y0, int16_t x1, int16_t y1) { cx0 = x0; cy0 = y0; cx1 = x1; cy1 = y1; }
  void noClip() { cx0 = 0; cy0 = 0; cx1 = MW - 1; cy1 = MH - 1; }
  void drawPixel(int16_t x, int16_t y, uint16_t c) override {
    if (x < cx0 || x > cx1 || y < cy0 || y > cy1) return;
    GFXcanvas16::drawPixel(x, y, c);
  }
  void drawFastHLine(int16_t x, int16_t y, int16_t w, uint16_t c) override {
    if (y < cy0 || y > cy1) return;
    int16_t a = max<int16_t>(x, cx0), b = min<int16_t>(x + w - 1, cx1);
    if (b >= a) GFXcanvas16::drawFastHLine(a, y, b - a + 1, c);
  }
  void drawFastVLine(int16_t x, int16_t y, int16_t h, uint16_t c) override {
    if (x < cx0 || x > cx1) return;
    int16_t a = max<int16_t>(y, cy0), b = min<int16_t>(y + h - 1, cy1);
    if (b >= a) GFXcanvas16::drawFastVLine(x, a, b - a + 1, c);
  }
  void fillRect(int16_t x, int16_t y, int16_t w, int16_t h, uint16_t c) override {
    for (int16_t i = 0; i < h; i++) drawFastHLine(x, y + i, w, c);
  }
};
extern ClipCanvas cv;

// ------------------------------------------------------------ configurazione
struct Config {
  String name = "LEO-01";
  float lat = 59.3617f, lon = 17.9700f;
  String place = "SUNDBYBERG";
  int radiusKm = 25, altMin = 0, altMax = 45000;
  String priority = "nearest";  // nearest | lowest | cycle | favorites
  String favAirlines = "SAS,NOZ,FIN";
  String favFlights = "";
  String rareTypes = "A359,A35K,B77W,B772,B77L,B789,B788,B78X,A388,B748,B744,A346,A343,A333,A332,A339,B763,A124,C17,AN22";
  int bri = 100;  // percento nell'app (100 = 215/255 di PWM)
  bool autoDim = true;
  int nightLux = 3;
  String nightMode = "red";  // red | off | none
  bool nightEnabled = true;             // notte anche a orario, oltre che con sensore e programmazione
  String nightStart = "23:30", nightEnd = "07:30";  // ora locale; può scavalcare la mezzanotte
  int nightBrightness = 15;             // percento, stessa scala di bri (10..40): sotto 10 i toni medi spariscono
  bool nightSuppressFlights = true;     // di notte niente schede volo automatiche
  bool autoRotate = true, rotate180 = false, tap = true;
  String metarIds = "ESSA,ESSB";
  String fidsAirport = "ARN";
  String swedaviaKey = "";
  String slSiteId = "9325", slSiteName = "Sundbyberg";
  String spClientId = "", spRefresh = "";
  String tz = "CET-1CEST,M3.5.0,M10.5.0/3";
  String views = "radar,map,metar,clock,sl,spotify";
  int dwell = 12;
  int flightCardSec = 90;    // durata della scheda volo automatica, secondi (15..300)
  int flightCooldownSec = 240;  // pausa dopo la chiusura di una scheda, secondi (0..900)
  int flightDedupeSec = 1200;   // lo stesso aereo non riapre una scheda, secondi (60..7200)
  bool autoCycle = true;
  int arcadeIdleTimeoutSec = 45;  // gioco senza input (anche dopo Game Over): si chiude dopo questi secondi (15..180)
  String spotifyPriorityMode = "sticky";  // sticky: resta finché suona | alternate: si alterna con la rotazione
  int spotifyAltTrackSec = 60, spotifyAltAmbientSec = 30;  // turni di "alternate", secondi (10..600)
  int spotifyPauseGraceSec = 120;  // Spotify in pausa resta a schermo per questi secondi (30..300, 0 = esce subito)
  String schedule = "[]";    // [{"d":"12345","s":"07:00","e":"08:30","v":"sl,clock"}], v: elenco viste | night | off
  String countdowns = "[]";  // [{"n":"LEFT SEAT","t":1767225600,"i":"plane"}]
  String msgs = "[]";        // messaggi programmati [{"t":epoch,"text":..,"color":..,"anim":..,"dur":..}]
  String ntfyTopic = "";
  bool alertEmergency = true, alertRare = true, alertFav = true;
  String fx = "fire";
  int lavaPal = 0;
  // cloud MQTT (es. EMQX Cloud) per comandare il display fuori casa
  bool mqttOn = false;
  String mqttHost = "", mqttUser = "", mqttPass = "", mqttBase = "";
  int mqttPort = 8883;
};
extern Config cfg;
void cfgLoad();
void cfgSave();
int parseHHMM(const String& s);  // minuti dalla mezzanotte, -1 se non è un orario
void cfgToJson(JsonObject o, bool secrets);
bool cfgFromJson(JsonObjectConst o);  // true se servono nuovi dati
void wifiCredsSave(const String& ssid, const String& pass);
void wifiCredsLoad(String& ssid, String& pass);

// ------------------------------------------------------------------- dati
struct Flight {
  char cs[10] = "";     // callsign ICAO (SAS1420)
  char disp[10] = "";   // numero volo IATA (SK1420)
  char hex[8] = "";
  char type[6] = "";
  char reg[10] = "";
  char op[4] = "";      // prefisso ICAO compagnia
  char from[5] = "", to[5] = "";  // IATA (o ICAO)
  char sq[6] = "";
  int alt = 0, vr = 0, gs = 0, track = 0;
  float lat = 0, lon = 0, dist = 0;
  int brg = 0;
  bool ground = false;
  bool altOk = true, gsOk = true;  // false = dato assente o non plausibile nel payload
};
// Volo che merita una scheda: lo prepara il fetch (core 0), decide il loop (core 1)
enum { FP_ALERT = 1, FP_EMERGENCY = 2, FP_WATCH = 3, FP_MANUAL = 4 };  // da FP_WATCH in su ignora il cooldown
struct FlightCand { Flight f; uint8_t pri = FP_ALERT; };
static const uint32_t PENDING_FLIGHT_TTL_S = 75;
struct Metar {
  char id[6] = "";
  char cat[6] = "";
  int wdir = 0, wspd = 0, wgst = 0, qnh = 0, temp = 0, dewp = 0;
  bool vrb = false;
  char vis[8] = "";
  char raw[180] = "";
};
struct FidsRow { char time[6]; char fl[9]; char dest[20]; char st[14]; };
struct SlRow { char line[6]; char dest[28]; char disp[10]; char mode[8]; uint32_t col; };
struct Weather { bool ok = false; float t = 0, f = 0, wind = 0; int code = 0; char rise[6] = "", set[6] = ""; };
static const int COVER = 26;  // lato in px della copertina Spotify
enum SpotifySubstate : uint8_t { SPOTIFY_IDLE, SPOTIFY_PLAYING, SPOTIFY_PAUSED_GRACE, SPOTIFY_ERROR_SILENT };
enum SpotifyErr : uint8_t { SPERR_NONE, SPERR_NETWORK, SPERR_RATE, SPERR_SERVER, SPERR_AUTH };
// La rete (core 0) scrive i dati e err; il loop (core 1) ricava state. Sempre sotto mutex.
struct SpotifyNow {
  SpotifySubstate state = SPOTIFY_IDLE;
  SpotifyErr err = SPERR_NONE;
  bool online = false;  // almeno una risposta valida dall'avvio
  char uri[64] = "";  // identifica il brano
  bool configured = false, active = false, playing = false;
  char title[64] = "", artist[48] = "";
  uint32_t prog = 0, dur = 0, at = 0;
  char img[180] = "";
  char ledTitle[64] = "", ledArtist[48] = "";  // testi già ripuliti per il pannello
  bool hasCover = false;
  uint16_t cover[COVER * COVER] = {0};
};
struct WatchState {
  bool on = false, found = false, everFound = false;
  char cs[10] = "";
  Flight f;
  char from[5] = "", to[5] = "";  // IATA
  int pct = -1, remKm = -1;
  char eta[6] = "";
  char status[12] = "SEARCHING";
};
struct Stats {
  int day = -1, count = 0;
  uint32_t seen[700];
  struct { char op[4]; int n; } ops[40];
  int nOps = 0;
  int lowAlt = 99999; char lowCs[10] = "";
  float closeKm = 999; char closeCs[10] = "";
};
struct Data {
  std::vector<Flight> flights;
  std::vector<FlightCand> cands;  // dal più importante e vicino; candsNew = da valutare
  bool candsNew = false;
  Metar metar[3]; int nMetar = 0;
  FidsRow fids[8]; int nFids = 0; char fidsErr[40] = "";
  SlRow sl[8]; int nSl = 0; char slErr[40] = "";
  Weather wx;
  SpotifyNow sp;
  WatchState watch;
  float eurSek = 0;
  Stats stats;
  bool netOk = false;
  char err[60] = "";
  uint32_t flightsAt = 0;
};
extern Data D;
extern SemaphoreHandle_t mux;
struct Lock { Lock() { xSemaphoreTake(mux, portMAX_DELAY); } ~Lock() { xSemaphoreGive(mux); } };

// --------------------------------------------------------------- stato UI
struct UiState {
  String view = "radar";
  bool pinned = false, power = true, nightForced = false, nightActive = false, screenOff = false;
  uint32_t viewSince = 0;
  int pinSec = 0; uint32_t pinAt = 0;  // durata del blocco, 0 = senza scadenza
  char focusHex[8] = "";  // volo scelto dall'app o da un alert
  uint32_t focusUntil = 0;
  uint32_t wakeUntil = 0;
  bool manualOn = false; uint32_t manualAt = 0;  // ultima azione esplicita dell'utente
  float lux = -1;
  int effBri = 85;
  bool apMode = false;
  String schedViews = "";  // viste imposte dallo scheduler ("" = nessuna)
  String schedMode = "";   // night | off | ""
  // messaggio
  bool msgOn = false; String msgText; uint16_t msgColor = C_AMBER; String msgAnim = "scroll";
  uint32_t msgStart = 0, msgUntil = 0;
  // timer
  bool timerOn = false; uint32_t timerStart = 0, timerTotal = 0; String timerLabel = "TIMER";
  // gioco
  String game = ""; int score = 0; bool over = false;
};
extern UiState ui;

// ------------------------------------------------------------------- API
// Scheda volo automatica (FlightBoard.ino). Da usare solo dal loop (core 1).
bool hasActiveFlight();               // una scheda volo è in corso
int getActiveFlightDurationSec();     // durata totale della scheda in corso, 0 se non ce n'è
void onFlightDismissed();             // chiude la scheda e rilascia lo schermo (si può richiamare più volte)
bool activeFlightSnapshot(Flight& out);  // copia aggiornata del volo in scheda

// spotify.cpp
void sanitizeText(const char* in, char* out, size_t n, bool cp437, const char* fallback);
void utf8Copy(char* out, const char* in, size_t n);
// Stato di Spotify: solo dal loop (core 1)
void spotifyTick(uint32_t now, bool isNightMode);  // a ogni giro, anche mentre un volo o un messaggio copre lo schermo
SpotifySubstate getSpotifySubstate();
bool isSpotifyActive();        // in riproduzione o in pausa recente: può occupare lo schermo
bool shouldSpotifyPreempt();   // solo la riproduzione merita di prendersi lo schermo
void onSpotifyInterrupted();   // un volo o un messaggio ha coperto la vista
void onSpotifyResumed();       // la vista è tornata visibile
uint32_t spotifyResumeCount();
const char* spotifyStateName();  // per lo stato JSON

// Notte e luminosità (FlightBoard.ino), solo dal loop (core 1)
bool isNightModeActive();         // fascia oraria, sensore, programmazione o comando
int getEffectiveMaxBrightness();  // tetto attuale in percento

// Tempo passato da `at`. Se `at` è stato preso un attimo dopo `now`, nello stesso giro, vale 0 e non 49 giorni.
inline uint32_t since(uint32_t now, uint32_t at) { return (int32_t)(now - at) > 0 ? now - at : 0; }

// DisplayArbiter (arbiter.cpp), solo dal loop (core 1)
void arbiterTick(uint32_t now);
const String& arbiterScene();    // la vista da disegnare in questo momento
void stepView(int dir);
void setPin(bool on, int sec = 0);
void restartRotation();
void flightTick(uint32_t now);   // FlightBoard.ino: cooldown, coda e fine della scheda volo

// Giochi (fx.cpp e arbiter.cpp), solo dal loop (core 1)
bool isArcadeActive();
void exitArcade();          // chiude la partita e torna alla vista di prima
void gameReset();           // azzera la sessione, senza cambiare vista
uint32_t gameLastInputMs();

// net.cpp
void netBegin();
void netLoop();
void wsPushState(const String& json);
void wsPushFrame(const uint16_t* buf);
void wsPushAlert(const String& title, const String& body);
int wsClients();
void netStartSetup();
extern String ipStr;
void pushCmd(const String& json);  // thread-safe: comandi elaborati nel loop
bool popCmd(String& out);
extern uint16_t* pxCanvas;          // tela pixel art 64x32
extern volatile bool pxUploadReady;
extern uint16_t* pxUpload;

String stateSnapshot();             // ultimo stato JSON (thread-safe)

// mqtt.cpp
void mqttBegin();
extern volatile bool mqttCfgDirty;    // ricollega con i nuovi parametri
extern volatile bool mqttCfgPublish;  // ripubblica la configurazione
bool mqttConnected();
void mqttAlert(const String& json);

// fetch.cpp
void fetchBegin();
void fetchRequest(const char* what);  // "all", "flights", "spotify:play" ...
void queueNtfy(const String& title, const String& body, const String& tags);

// render.cpp
void renderFrame(uint32_t now);
String viewLabel(const String& v);
const Flight* pickFlight(const std::vector<Flight>& fl);
void showMessage(const String& text, uint32_t color, const String& anim, int durSec);

// fx.cpp
void fxRender(const String& name, uint32_t now);
void fxTap(int x, int y);
bool fx2Render(const String& name, uint32_t now);  // fx2.cpp: koi, meduse, aurora, plasma
const char* fxName(const String& name);           // nome attuale di una scena, anche se arriva col nome vecchio
void fxEscalator(uint32_t now);                  // fx3.cpp
void fxCats(uint32_t now);
void fxCatsTap(int x, int y, uint32_t now);
void fxSnow(uint32_t now);
void fxSnowTap(int x, int y, uint32_t now);
void fxFireflies(uint32_t now);
void fxFirefliesTap(int x, int y, uint32_t now);
void fxClouds(uint32_t now);
void fxCloudsTap(int x, int y, uint32_t now);
bool fx2Tap(const String& name, int x, int y);
void gameStart(const String& name);
void gameKey(const String& k);
void gameRender(uint32_t now);

// hw.cpp
void hwBegin();
void hwLoop(uint32_t now);
void statusLed(uint32_t rgb);

// airports.cpp
struct Airport { const char* icao; const char* iata; float lat, lon; };
const Airport* airportByIcao(const char* icao);
const Airport* airportByIata(const char* iata);
const char* airlineIata(const char* icaoPrefix);
uint32_t airlineColor(const char* icaoPrefix, bool second);

// util
float distKm(float lat1, float lon1, float lat2, float lon2);
int bearingDeg(float lat1, float lon1, float lat2, float lon2);
const char* cardinal(int deg);
String utf8ToCp437(const String& s);
String upper(const String& s);
bool listHas(const String& csv, const char* item);
void viewsList(std::vector<String>& out);
void setView(const String& v, bool pin = false, int sec = 0);
void handleCmd(JsonObjectConst c);
String buildState();
