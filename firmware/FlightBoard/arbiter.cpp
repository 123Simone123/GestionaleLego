// DisplayArbiter: l'unico posto in cui si decide cosa mostra il pannello.
// Dall'alto: gioco > messaggio > scheda volo > vista bloccata > Spotify > rotazione.
// La notte è trasversale: luce e soppressione dei voli stanno in updateBrightness() e flightTick().
// Una scheda volo sopra una vista bloccata esiste solo per il volo seguito: gli altri li ferma screenBusy().
#include "app.h"

enum Layer { LAYER_ARCADE, LAYER_MESSAGE, LAYER_FLIGHT, LAYER_PIN, LAYER_SPOTIFY, LAYER_ROTATION };
static const char* const LAYER_NAME[] = {"gioco", "messaggio", "volo", "bloccata", "spotify", "rotazione"};
static Layer layer = LAYER_ROTATION;
static String scene = "message";  // avvio: il messaggio di benvenuto

const String& arbiterScene() { return scene; }

// ---------------------------------------------------------------- viste
void viewsList(std::vector<String>& out) {
  const String& src = ui.schedViews.length() ? ui.schedViews : cfg.views;
  out.clear();
  int start = 0;
  while (start < (int)src.length()) {
    int e = src.indexOf(',', start);
    if (e < 0) e = src.length();
    String t = src.substring(start, e);
    t.trim();
    if (t.length()) out.push_back(t);
    start = e + 1;
  }
  if (out.empty()) out.push_back("clock");
}

static bool isGame(const String& v) { return v == "snake" || v == "flappy"; }

// può comparire nella rotazione? Spotify ha un livello suo e qui si salta sempre
static bool viewUsable(const String& v) {
  if (v == "spotify" || isGame(v)) return false;
  if (v == "timer") return ui.timerOn;
  if (v == "watch") { Lock l; return D.watch.on; }
  return true;
}

// ---------------------------------------------------------------- blocco
void setPin(bool on, int sec) {
  ui.pinned = on;
  ui.pinSec = on ? max(sec, 0) : 0;
  ui.pinAt = millis();
}

// vista di prima della partita, con il suo blocco
static struct { String view; bool pinned = false; int pinSec = 0; uint32_t pinAt = 0; } before;

// Scelta esplicita dell'utente: toglie di mezzo messaggio e scheda volo
void setView(const String& v, bool pin, int sec) {
  if (isGame(v) && !isGame(ui.view)) { before.view = ui.view; before.pinned = ui.pinned; before.pinSec = ui.pinSec; before.pinAt = ui.pinAt; }
  onFlightDismissed();
  ui.msgOn = false;
  ui.view = v;
  ui.viewSince = millis();
  setPin(pin, sec);
  if (isGame(v)) { if (ui.game != v) gameStart(v); }
  else gameReset();
}

// ------------------------------------------------------------- rotazione
// Cambia la vista di fondo senza toccare ciò che le sta sopra
static void rotateTo(const String& v) {
  if (isArcadeActive()) { if (!before.pinned) before.view = v; return; }
  ui.view = v;
  ui.viewSince = millis();
}

static String neighbour(int dir) {
  std::vector<String> vs;
  viewsList(vs);
  int n = vs.size(), i = dir > 0 ? -1 : n;
  for (int k = 0; k < n; k++) if (vs[k] == ui.view) i = k;
  for (int t = 0; t < n; t++) {
    i = (i + dir + n) % n;
    if (viewUsable(vs[i])) return vs[i];
  }
  return "clock";  // rete di sicurezza: l'orologio c'è sempre
}

void restartRotation() {
  if (ui.pinned && !isArcadeActive()) return;
  std::vector<String> vs;
  viewsList(vs);
  for (auto& v : vs) if (viewUsable(v)) { rotateTo(v); return; }
  rotateTo("clock");
}

static bool skipMusic = false;  // l'utente ha chiesto altro mentre Spotify era a schermo
static uint32_t skipAt = 0;

// avanti / indietro dell'utente
void stepView(int dir) {
  if (isArcadeActive()) { exitArcade(); return; }
  if (layer == LAYER_SPOTIFY) { skipMusic = true; skipAt = millis(); }
  onFlightDismissed();
  ui.msgOn = false;
  rotateTo(neighbour(dir));
}

// ---------------------------------------------------------------- giochi
bool isArcadeActive() { return ui.game.length() > 0; }

void exitArcade() {
  if (!isArcadeActive()) return;
  gameReset();
  ui.view = before.view;
  ui.pinned = before.pinned; ui.pinSec = before.pinSec; ui.pinAt = before.pinAt;
  ui.viewSince = millis();
  ui.manualOn = false;  // di notte si torna subito alla luce notturna
  if (ui.msgOn) {       // arrivato durante la partita: parte adesso, per intero
    uint32_t dur = ui.msgUntil ? ui.msgUntil - ui.msgStart : 0;
    ui.msgStart = millis();
    ui.msgUntil = dur ? ui.msgStart + dur : 0;
  }
}

// --------------------------------------------------------------- Spotify
// Può prendersi lo schermo? Deve essere tra le viste scelte dall'utente.
static bool musicTurn(uint32_t now) {
  static bool rest = false;       // "alternate": true mentre tocca alla rotazione
  static uint32_t spent = 0, last = 0;
  uint32_t dt = now - last;
  last = now;
  if (skipMusic && since(now, skipAt) >= (uint32_t)cfg.spotifyAltAmbientSec * 1000UL) skipMusic = false;
  bool wanted = isSpotifyActive() && listHas(ui.schedViews.length() ? ui.schedViews : cfg.views, "spotify");
  if (!wanted) { rest = false; spent = 0; skipMusic = false; return false; }
  if (cfg.spotifyPriorityMode != "alternate") { rest = false; spent = 0; }
  else {
    if (layer >= LAYER_SPOTIFY) spent += dt;  // sotto un volo o un messaggio il turno resta fermo
    if (spent >= (uint32_t)(rest ? cfg.spotifyAltAmbientSec : cfg.spotifyAltTrackSec) * 1000UL) { rest = !rest; spent = 0; }
  }
  return !rest && !skipMusic;
}

// -------------------------------------------------------------- decisione
void arbiterTick(uint32_t now) {
  // 1. scadenze
  if (isArcadeActive() && since(now, gameLastInputMs()) >= (uint32_t)cfg.arcadeIdleTimeoutSec * 1000UL) exitArcade();
  if (ui.msgOn && !isArcadeActive() && ui.msgUntil && (int32_t)(now - ui.msgUntil) >= 0) ui.msgOn = false;
  if (ui.focusUntil && (int32_t)(now - ui.focusUntil) > 0) { ui.focusHex[0] = 0; ui.focusUntil = 0; }
  if (ui.pinned && ui.pinSec && !isArcadeActive() && since(now, ui.pinAt) >= (uint32_t)ui.pinSec * 1000UL) {
    setPin(false);
    rotateTo(neighbour(1));  // anche sotto un volo: al blocco scaduto non si torna
  }
  // timer finito (15 s di avviso compresi): si libera anche il suo blocco
  static bool timerWas = false;
  if (ui.timerOn && since(now, ui.timerStart) > ui.timerTotal + 15000) ui.timerOn = false;
  if (timerWas && !ui.timerOn && ui.view == "timer") { setPin(false); rotateTo(neighbour(1)); }
  timerWas = ui.timerOn;
  flightTick(now);
  spotifyTick(now, isNightModeActive());
  bool music = musicTurn(now);

  // 2. rotazione di fondo
  if (!isArcadeActive() && !ui.pinned) {
    bool due = cfg.autoCycle && layer == LAYER_ROTATION && since(now, ui.viewSince) >= (uint32_t)cfg.dwell * 1000UL;
    if (due || !viewUsable(ui.view)) rotateTo(neighbour(1));
  }

  // 3. chi vince
  Layer next = isArcadeActive() ? LAYER_ARCADE : ui.msgOn ? LAYER_MESSAGE : hasActiveFlight() ? LAYER_FLIGHT
             : ui.pinned ? LAYER_PIN : music ? LAYER_SPOTIFY : LAYER_ROTATION;
  const char* want = next == LAYER_MESSAGE ? "message" : next == LAYER_FLIGHT ? "radar" : next == LAYER_SPOTIFY ? "spotify" : ui.view.c_str();
  if (next == layer && scene == want) return;
  if (next != layer) Serial.printf("[arbiter] %s -> %s (%s)\n", LAYER_NAME[layer], LAYER_NAME[next], want);
  if (next == LAYER_ROTATION && layer != LAYER_ROTATION) ui.viewSince = now;  // torna visibile con il suo tempo pieno
  bool was = scene == "spotify";
  layer = next;
  scene = want;
  bool is = scene == "spotify";
  if (was && !is) onSpotifyInterrupted();
  if (is && !was) onSpotifyResumed();
}
