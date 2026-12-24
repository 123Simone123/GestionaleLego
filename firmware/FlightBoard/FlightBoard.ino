// LEO-01 // MATRIX OS
// Flight tracker & smart LED display — Adafruit MatrixPortal S3 + pannello RGB 64x32
#include "app.h"
#include <WiFi.h>
#include <Adafruit_Protomatter.h>
#include <time.h>

// Pin HUB75 della MatrixPortal S3
uint8_t rgbPins[] = {42, 41, 40, 38, 39, 37};
uint8_t addrPins[] = {45, 36, 48, 35, 21};
uint8_t clockPin = 2, latchPin = 47, oePin = 14;
Adafruit_Protomatter matrix(MW, 5, 1, rgbPins, 4, addrPins, clockPin, latchPin, oePin, true);

ClipCanvas cv(MW, MH);
Data D;
UiState ui;
SemaphoreHandle_t mux;

static uint32_t rebootAt = 0, saveAt = 0;

// --------------------------------------------------- scheda volo automatica
// Stato usato solo dal loop (core 1); da D.flights (core 0) si copia sempre sotto mutex.
static Flight cardFlight;
static int cardSec = 0;
static bool cooling = false;      // pausa tra due schede automatiche, parte alla chiusura
static uint32_t cooldownAt = 0;

bool hasActiveFlight() {
  return cardSec > 0 && ui.interruptView == "radar" && (int32_t)(ui.interruptUntil - millis()) > 0;
}

int getActiveFlightDurationSec() { return hasActiveFlight() ? cardSec : 0; }

void onFlightDismissed() {
  if (!cardSec) return;
  cardSec = 0;
  cooling = true;
  cooldownAt = millis();
  ui.interruptView = "";
  if (ui.focusUntil) { ui.focusHex[0] = 0; ui.focusUntil = 0; }  // non tocca un volo scelto dall'app
  ui.viewSince = millis();  // la vista che torna sotto riparte con il suo tempo pieno
}

static bool sameFlight(const char* hexA, const char* csA, const Flight& b) {
  if (hexA[0] && b.hex[0]) return !strcmp(hexA, b.hex);
  return csA[0] && !strcmp(csA, b.cs);
}

// Ultimi aerei già mostrati (o scartati dalla coda). Le voci scadute si liberano a ogni giro,
// quindi le differenze tra millis() restano corrette anche dopo il rollover.
struct SeenFlight { char hex[8]; char cs[10]; uint32_t at; bool used; };
static SeenFlight seenRing[16];
static int seenNext = 0;

static bool recentlySeen(const Flight& f) {
  for (auto& s : seenRing) if (s.used && sameFlight(s.hex, s.cs, f)) return true;
  return false;
}

static void markSeen(const Flight& f, uint32_t now) {
  SeenFlight* slot = nullptr;
  for (auto& s : seenRing) if (s.used && sameFlight(s.hex, s.cs, f)) slot = &s;
  if (!slot) { slot = &seenRing[seenNext]; seenNext = (seenNext + 1) % 16; }
  strlcpy(slot->hex, f.hex, sizeof(slot->hex));
  strlcpy(slot->cs, f.cs, sizeof(slot->cs));
  slot->at = now;
  slot->used = true;
}

static struct { bool on = false; FlightCand c; uint32_t at = 0; } pendingFlight;

static void startFlightCard(const Flight& f) {
  uint32_t now = millis();
  cardFlight = f;
  cardSec = cfg.flightCardSec;
  uint32_t until = now + (uint32_t)cardSec * 1000UL;
  strlcpy(ui.focusHex, f.hex, sizeof(ui.focusHex));
  ui.focusUntil = until;
  ui.interruptView = "radar";
  ui.interruptUntil = until;
  markSeen(f, now);
}

// di notte o a schermo spento nessuna scheda
static bool flightsSuppressed() { return !ui.power || (isNightModeActive() && cfg.nightSuppressFlights); }

// schermo occupato; il blocco (pin) ferma solo le schede automatiche
static bool screenBusy(uint8_t pri) { return ui.msgOn || ui.game.length() || (ui.pinned && pri < FP_WATCH); }

// Un solo posto in coda: vince il più importante, a parità il più vicino. Il TTL conta dal primo rilevamento.
static void offerPending(const FlightCand& c, uint32_t now) {
  if (pendingFlight.on) {
    if (sameFlight(pendingFlight.c.f.hex, pendingFlight.c.f.cs, c.f)) {
      pendingFlight.c.f = c.f;
      pendingFlight.c.pri = max(pendingFlight.c.pri, c.pri);
      return;
    }
    const FlightCand& p = pendingFlight.c;
    bool better = c.pri > p.pri || (c.pri == p.pri && (c.pri == FP_MANUAL || c.f.dist < p.f.dist));
    if (!better) return;
  }
  pendingFlight.on = true;
  pendingFlight.c = c;
  pendingFlight.at = now;
}

static void flightTick(uint32_t now) {
  for (auto& s : seenRing) if (s.used && now - s.at >= (uint32_t)cfg.flightDedupeSec * 1000UL) s.used = false;
  if (cooling && now - cooldownAt >= (uint32_t)cfg.flightCooldownSec * 1000UL) cooling = false;

  std::vector<FlightCand> cands;
  {
    Lock l;
    if (D.candsNew) { cands.swap(D.cands); D.candsNew = false; }
  }
  bool quiet = flightsSuppressed();
  if (!quiet && !hasActiveFlight()) {
    for (auto& c : cands) {
      if (recentlySeen(c.f) || (cooling && c.pri < FP_WATCH)) continue;
      if (screenBusy(c.pri)) offerPending(c, now);
      else startFlightCard(c.f);
      break;
    }
  }

  if (!pendingFlight.on) return;
  const FlightCand& p = pendingFlight.c;
  if (now - pendingFlight.at >= PENDING_FLIGHT_TTL_S * 1000UL) {
    // scaduto: non deve rientrare in coda al prossimo fetch
    if (p.pri != FP_MANUAL) markSeen(p.f, now);
    pendingFlight.on = false;
  } else if (p.pri != FP_MANUAL && (quiet || recentlySeen(p.f))) {
    pendingFlight.on = false;
  } else if (!quiet && !hasActiveFlight() && !screenBusy(p.pri) && !(cooling && p.pri < FP_WATCH)) {
    pendingFlight.on = false;
    startFlightCard(p.f);
  }
}

static bool findFlight(const char* hex, Flight& out) {
  Lock l;
  for (auto& x : D.flights) if (hex[0] && !strcmp(x.hex, hex)) { out = x; return true; }
  return false;
}

// Dati freschi finché l'aereo è nel raggio; se esce restano gli ultimi noti fino a fine scheda.
bool activeFlightSnapshot(Flight& out) {
  if (!hasActiveFlight()) return false;
  {
    Lock l;
    for (auto& x : D.flights) {
      if (!sameFlight(cardFlight.hex, cardFlight.cs, x)) continue;
      Flight prev = cardFlight;
      cardFlight = x;
      if (!x.from[0] && !strcmp(prev.cs, x.cs)) {  // la rotta può mancare per un ciclo di fetch
        strlcpy(cardFlight.from, prev.from, sizeof(cardFlight.from));
        strlcpy(cardFlight.to, prev.to, sizeof(cardFlight.to));
      }
      break;
    }
  }
  out = cardFlight;
  return true;
}

// ---------------------------------------------------------------- viste
void viewsList(std::vector<String>& out) {
  out.clear();
  const String& src = ui.schedViews.length() ? ui.schedViews : cfg.views;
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

static bool viewUsable(const String& v) {
  Lock l;
  if (v == "watch") return D.watch.on;
  if (v == "spotify") return isSpotifyActive();
  if (v == "timer") return ui.timerOn;
  return true;
}

static bool isGame(const String& v) { return v == "snake" || v == "flappy"; }
static String beforeGame = "";      // dove tornare a fine partita
static bool beforeGamePin = false;

void setView(const String& v, bool pin) {
  if (isGame(v) && !isGame(ui.view)) { beforeGame = ui.view; beforeGamePin = ui.pinned; }
  onFlightDismissed();
  ui.view = v;
  ui.viewSince = millis();
  ui.pinned = pin;
  ui.msgOn = false;
  ui.interruptView = "";
  if (isGame(v)) { if (ui.game != v) gameStart(v); }
  else gameReset();
}

bool isArcadeActive() { return ui.game.length() > 0; }

void exitArcade() {
  if (!isArcadeActive() && !isGame(ui.view)) return;
  String v = beforeGame;
  if (!v.length() || isGame(v) || !viewUsable(v)) {
    std::vector<String> vs;
    viewsList(vs);
    v = vs[0];
    for (auto& x : vs) if (!isGame(x) && viewUsable(x)) { v = x; break; }
    if (isGame(v)) v = "clock";
    beforeGamePin = false;
  }
  setView(v, beforeGamePin);
  ui.manualOn = false;  // di notte si torna subito alla luce notturna
}

// Nessuna partita resta ferma sullo schermo; sotto un messaggio si aspetta che finisca
static void arcadeTick(uint32_t now) {
  if (isArcadeActive() && !ui.msgOn && now - gameLastInputMs() >= (uint32_t)cfg.arcadeIdleTimeoutSec * 1000UL) exitArcade();
}

static void stepView(int dir) {
  if (isArcadeActive()) { exitArcade(); return; }
  std::vector<String> vs;
  viewsList(vs);
  int i = -1;
  for (int k = 0; k < (int)vs.size(); k++) if (vs[k] == ui.view) i = k;
  for (int tries = 0; tries < (int)vs.size(); tries++) {
    i = (i + dir + vs.size()) % vs.size();
    if (viewUsable(vs[i])) break;
  }
  bool pin = ui.pinned;
  setView(vs[i < 0 ? 0 : i], pin);
}

// ------------------------------------------------------------- comandi
// Azioni con cui l'utente chiede di vedere qualcosa: di notte alzano un poco la luce per un minuto
static bool isManualAction(const String& cmd, JsonObjectConst c) {
  if (cmd == "pin") return ui.pinned;
  for (const char* k : {"view", "focus", "watch", "fx", "fxtap", "px", "pxclear", "pxfill", "game", "key", "timer", "wake"})
    if (cmd == k) return true;
  return false;
}

void handleCmd(JsonObjectConst c) {
  String cmd = c["cmd"] | "";
  uint32_t now = millis();
  if (cmd == "view") setView(c["v"] | "clock", c["pin"] | true);
  else if (cmd == "next") stepView(1);
  else if (cmd == "prev") stepView(-1);
  else if (cmd == "auto") { cfg.autoCycle = c["on"] | true; if (cfg.autoCycle) ui.pinned = false; saveAt = now + 1500; }
  else if (cmd == "pin") ui.pinned = c["on"] | !ui.pinned;
  else if (cmd == "bri") { cfg.bri = constrain((int)(c["v"] | 85), 1, 100); saveAt = now + 2000; }
  else if (cmd == "night") ui.nightForced = c["on"] | !ui.nightForced;
  else if (cmd == "power") ui.power = c["on"] | !ui.power;
  else if (cmd == "wake") { ui.wakeUntil = now + 60000; ui.power = true; }
  else if (cmd == "msg") {
    long long at = c["at"] | 0LL;
    if (at > (long long)time(nullptr) + 5) {
      JsonDocument d;
      deserializeJson(d, cfg.msgs);
      if (!d.is<JsonArray>()) d.to<JsonArray>();
      JsonObject o = d.as<JsonArray>().add<JsonObject>();
      o["t"] = at; o["text"] = c["text"] | ""; o["color"] = c["color"] | "#FFAA00";
      o["anim"] = c["anim"] | "scroll"; o["dur"] = c["dur"] | 20;
      String s; serializeJson(d, s);
      { Lock l; cfg.msgs = s; }
      cfgSave();
    } else {
      showMessage(c["text"] | "", parseHexColor(c["color"] | "#FFAA00", 0xFFAA00), c["anim"] | "scroll", c["dur"] | 20);
    }
  }
  else if (cmd == "restore") { onFlightDismissed(); ui.msgOn = false; ui.interruptView = ""; ui.focusHex[0] = 0; }
  else if (cmd == "focus" && ui.game.length()) {  // partita in corso: il volo scelto aspetta in coda
    FlightCand fc;
    fc.pri = FP_MANUAL;
    if (findFlight(c["hex"] | "", fc.f)) offerPending(fc, now);
  }
  else if (cmd == "focus") { strlcpy(ui.focusHex, c["hex"] | "", sizeof(ui.focusHex)); ui.focusUntil = 0; setView("radar", true); }
  else if (cmd == "alert") wsPushAlert(c["title"] | "", c["body"] | "");
  else if (cmd == "watch") {
    String cs = upper(c["cs"] | "");
    cs.replace(" ", "");
    if (!cs.length()) return;
    { Lock l; D.watch = WatchState(); D.watch.on = true; strlcpy(D.watch.cs, cs.c_str(), sizeof(D.watch.cs)); }
    setView("watch", true);
    fetchRequest("watch");
  }
  else if (cmd == "unwatch") {
    { Lock l; D.watch.on = false; }
    if (ui.view == "watch") { ui.pinned = false; stepView(1); }
  }
  else if (cmd == "fx") {
    { Lock l; cfg.fx = c["name"] | cfg.fx; if (!c["pal"].isNull()) cfg.lavaPal = c["pal"]; }
    setView("ambient", true);
    saveAt = now + 1500;
  }
  else if (cmd == "fxtap") fxTap(c["x"] | 32, c["y"] | 16);
  else if (cmd == "px") {
    JsonArrayConst p = c["p"];
    for (size_t i = 0; i + 2 < p.size(); i += 3) {
      int x = p[i], y = p[i + 1];
      if (x >= 0 && x < MW && y >= 0 && y < MH) pxCanvas[y * MW + x] = rgb24(p[i + 2].as<uint32_t>());
    }
    if (ui.view != "pixel" || ui.msgOn) setView("pixel", true);
  }
  else if (cmd == "pxclear" || cmd == "pxfill") {
    uint16_t col = cmd == "pxfill" ? rgb24(c["c"] | 0) : 0;
    for (int i = 0; i < MW * MH; i++) pxCanvas[i] = col;
    setView("pixel", true);
  }
  else if (cmd == "game") setView(c["name"] | "snake", true);
  else if (cmd == "gameexit") exitArcade();
  else if (cmd == "key") gameKey(c["k"] | "a");
  else if (cmd == "timer") {
    ui.timerOn = true; ui.timerStart = now; ui.timerTotal = (uint32_t)(c["sec"] | 1500) * 1000UL;
    ui.timerLabel = c["label"] | "TIMER";
    setView("timer", true);
  }
  else if (cmd == "timerstop") { ui.timerOn = false; if (ui.view == "timer") { ui.pinned = false; stepView(1); } }
  else if (cmd == "sp") fetchRequest((String("spotify:") + (c["a"] | "play")).c_str());
  else if (cmd == "refresh") fetchRequest("all");
  else if (cmd == "reboot") rebootAt = now + (c["delay"] | 500);
  else if (cmd == "setup") netStartSetup();
  else if (cmd == "config") {
    bool data;
    { Lock l; data = cfgFromJson(c["cfg"].as<JsonObjectConst>()); }
    cfgSave();
    if (data) fetchRequest("all");
  }
  else if (cmd == "loc") {
    { Lock l; cfg.lat = c["lat"] | cfg.lat; cfg.lon = c["lon"] | cfg.lon; if (c["place"].is<const char*>()) cfg.place = c["place"].as<String>(); }
    cfgSave();
    fetchRequest("all");
  }
  else if (cmd == "savecfg") cfgSave();
  else if (cmd == "sprefresh") {
    String t = c["t"] | "";
    if (t.length() && t != cfg.spRefresh) { { Lock l; cfg.spRefresh = t; } cfgSave(); }
  }
  if (isManualAction(cmd, c)) { ui.manualOn = true; ui.manualAt = millis(); }
}

// ---------------------------------------------------------------- stato
String buildState() {
  JsonDocument d;
  uint32_t now = millis();
  String shown = ui.msgOn ? String("message") : (ui.interruptView.length() && (int32_t)(ui.interruptUntil - now) > 0) ? ui.interruptView : ui.view;
  d["type"] = "state";
  d["fw"] = FW_VERSION;
  d["name"] = cfg.name;
  d["view"] = ui.view;
  d["shown"] = shown;
  d["label"] = viewLabel(shown);
  d["auto"] = cfg.autoCycle;
  d["pinned"] = ui.pinned;
  d["power"] = ui.power;
  d["off"] = ui.screenOff;
  d["night"] = isNightModeActive();
  d["nightForced"] = ui.nightForced;
  d["bri"] = cfg.bri;
  d["effBri"] = ui.effBri;
  d["lux"] = ui.lux;
  d["ip"] = ipStr;
  d["rssi"] = WiFi.RSSI();
  d["ap"] = ui.apMode;
  d["rot"] = cfg.rotate180;
  d["fx"] = cfg.fx;
  d["lavaPal"] = cfg.lavaPal;
  d["place"] = cfg.place;
  d["radius"] = cfg.radiusKm;
  d["focus"] = ui.focusHex;
  d["views"] = cfg.views;
  d["sched"] = ui.schedViews.length() ? ui.schedViews : ui.schedMode;
  d["cloud"] = mqttConnected();
  {
    Lock l;
    d["net"] = D.netOk;
    d["err"] = D.err;
    JsonArray fl = d["flights"].to<JsonArray>();
    for (auto& f : D.flights) {
      JsonObject o = fl.add<JsonObject>();
      o["cs"] = f.cs; o["fl"] = f.disp; o["hex"] = f.hex; o["t"] = f.type; o["r"] = f.reg; o["op"] = f.op;
      o["alt"] = f.alt; o["vr"] = f.vr; o["gs"] = f.gs; o["d"] = roundf(f.dist * 10) / 10; o["brg"] = cardinal(f.brg);
      o["trk"] = f.track; o["from"] = f.from; o["to"] = f.to; o["sq"] = f.sq; o["gnd"] = f.ground;
      char col[8]; snprintf(col, sizeof(col), "#%06lX", (unsigned long)airlineColor(f.op, false)); o["col"] = col;
    }
    JsonObject w = d["watch"].to<JsonObject>();
    w["on"] = D.watch.on; w["cs"] = D.watch.cs; w["found"] = D.watch.found; w["from"] = D.watch.from; w["to"] = D.watch.to;
    w["pct"] = D.watch.pct; w["rem"] = D.watch.remKm; w["eta"] = D.watch.eta; w["status"] = D.watch.status;
    w["alt"] = D.watch.f.alt; w["gs"] = D.watch.f.gs; w["t"] = D.watch.f.type; w["fl"] = D.watch.f.disp;
    JsonArray m = d["metar"].to<JsonArray>();
    for (int i = 0; i < D.nMetar; i++) {
      Metar& x = D.metar[i];
      JsonObject o = m.add<JsonObject>();
      o["id"] = x.id; o["cat"] = x.cat; o["wdir"] = x.vrb ? -1 : x.wdir; o["wspd"] = x.wspd; o["wgst"] = x.wgst;
      o["vis"] = x.vis; o["qnh"] = x.qnh; o["temp"] = x.temp; o["dewp"] = x.dewp; o["raw"] = x.raw;
    }
    JsonObject fi = d["fids"].to<JsonObject>();
    fi["ap"] = cfg.fidsAirport; fi["err"] = D.fidsErr;
    JsonArray fr = fi["rows"].to<JsonArray>();
    for (int i = 0; i < D.nFids; i++) {
      JsonObject o = fr.add<JsonObject>();
      o["time"] = D.fids[i].time; o["fl"] = D.fids[i].fl; o["dest"] = D.fids[i].dest; o["st"] = D.fids[i].st;
    }
    JsonObject sl = d["sl"].to<JsonObject>();
    sl["site"] = cfg.slSiteName; sl["err"] = D.slErr;
    JsonArray sr = sl["rows"].to<JsonArray>();
    for (int i = 0; i < D.nSl; i++) {
      JsonObject o = sr.add<JsonObject>();
      o["line"] = D.sl[i].line; o["dest"] = D.sl[i].dest; o["disp"] = D.sl[i].disp; o["mode"] = D.sl[i].mode;
      char col[8]; snprintf(col, sizeof(col), "#%06lX", (unsigned long)D.sl[i].col); o["col"] = col;
    }
    JsonObject wx = d["wx"].to<JsonObject>();
    wx["ok"] = D.wx.ok; wx["t"] = D.wx.t; wx["f"] = D.wx.f; wx["code"] = D.wx.code; wx["wind"] = D.wx.wind;
    wx["rise"] = D.wx.rise; wx["set"] = D.wx.set;
    JsonObject sp = d["sp"].to<JsonObject>();
    sp["cfg"] = D.sp.configured; sp["on"] = D.sp.active; sp["play"] = D.sp.playing && D.sp.err == SPERR_NONE; sp["state"] = spotifyStateName(); sp["title"] = D.sp.title;
    sp["artist"] = D.sp.artist; sp["dur"] = D.sp.dur; sp["prog"] = min(D.sp.prog + (D.sp.playing ? millis() - D.sp.at : 0), D.sp.dur ? D.sp.dur : UINT32_MAX);
    sp["img"] = D.sp.img;
    d["spState"] = !D.sp.configured ? "unconfigured" : D.sp.err == SPERR_AUTH ? "auth_required" : D.sp.err != SPERR_NONE || !D.sp.online ? "reconnecting" : "connected";
    d["fxr"] = D.eurSek;
    JsonObject st = d["stats"].to<JsonObject>();
    st["count"] = D.stats.count;
    int top = -1;
    for (int i = 0; i < D.stats.nOps; i++) if (top < 0 || D.stats.ops[i].n > D.stats.ops[top].n) top = i;
    if (top >= 0) { st["top"] = D.stats.ops[top].op; st["topN"] = D.stats.ops[top].n; }
    st["low"] = D.stats.lowCs; st["lowAlt"] = D.stats.lowAlt < 99999 ? D.stats.lowAlt : 0;
    st["close"] = D.stats.closeCs; st["closeKm"] = D.stats.closeKm < 999 ? D.stats.closeKm : 0;
  }
  JsonObject t = d["timer"].to<JsonObject>();
  t["on"] = ui.timerOn; t["label"] = ui.timerLabel;
  t["left"] = ui.timerOn && millis() - ui.timerStart < ui.timerTotal ? (ui.timerTotal - (millis() - ui.timerStart)) / 1000 : 0;
  t["total"] = ui.timerTotal / 1000;
  JsonObject g = d["game"].to<JsonObject>();
  g["name"] = ui.game; g["score"] = ui.score; g["over"] = ui.over;
  JsonObject ms = d["msg"].to<JsonObject>();
  ms["on"] = ui.msgOn;
  if (ui.msgOn) { ms["anim"] = ui.msgAnim; ms["left"] = ui.msgUntil ? ((int32_t)(ui.msgUntil - now)) / 1000 : -1; }
  d["msgsPending"] = cfg.msgs.length() > 4;
  String s;
  serializeJson(d, s);
  return s;
}

// ------------------------------------------------------------ scheduler
static void evalSchedule() {
  struct tm t;
  if (!getLocalTime(&t, 0)) return;
  int m = t.tm_hour * 60 + t.tm_min;
  char wd = '0' + (t.tm_wday == 0 ? 7 : t.tm_wday);  // 1 = lunedì ... 7 = domenica
  String views = "", mode = "";
  JsonDocument d;
  if (!deserializeJson(d, cfg.schedule)) {
    for (JsonObjectConst s : d.as<JsonArrayConst>()) {
      String days = s["d"] | "1234567";
      String a = s["s"] | "00:00", b = s["e"] | "00:00";
      int sm = a.substring(0, 2).toInt() * 60 + a.substring(3, 5).toInt();
      int em = b.substring(0, 2).toInt() * 60 + b.substring(3, 5).toInt();
      bool in = sm <= em ? (m >= sm && m < em) : (m >= sm || m < em);
      // fascia a cavallo della mezzanotte: dopo le 00:00 conta il giorno di inizio
      char dayToCheck = wd;
      if (sm > em && m < em) dayToCheck = wd == '1' ? '7' : wd - 1;
      if (!in || days.indexOf(dayToCheck) < 0) continue;
      String v = s["v"] | "";
      if (v == "night" || v == "off") mode = v; else views = v;
      break;
    }
  }
  // con una scheda volo in corso il cambio di fascia aspetta la sua fine (si ricontrolla ogni 10 s)
  if (views != ui.schedViews && !hasActiveFlight()) {
    ui.schedViews = views;
    if (views.length() && !ui.pinned) { std::vector<String> vs; viewsList(vs); setView(vs[0], false); }
  }
  ui.schedMode = mode;
}

static void checkScheduledMsgs() {
  if (cfg.msgs.length() < 5) return;
  time_t nowT = time(nullptr);
  if (nowT < 1700000000) return;
  JsonDocument d;
  if (deserializeJson(d, cfg.msgs)) return;
  JsonArray a = d.as<JsonArray>();
  bool changed = false;
  for (size_t i = 0; i < a.size(); i++) {
    JsonObject o = a[i];
    long long t = o["t"] | 0LL;
    if (t <= (long long)nowT) {
      if ((long long)nowT - t < 300)
        showMessage(o["text"] | "", parseHexColor(o["color"] | "#FFAA00", 0xFFAA00), o["anim"] | "scroll", o["dur"] | 20);
      a.remove(i);
      changed = true;
      break;
    }
  }
  if (changed) { String s; serializeJson(d, s); { Lock l; cfg.msgs = s; } cfgSave(); }
}

// --------------------------------------------------------- uscita LED
static void pushToMatrix(bool off) {
  uint16_t* src = cv.getBuffer();
  uint16_t* dst = matrix.getBuffer();
  const int N = MW * MH;
  if (off) { memset(dst, 0, N * 2); matrix.show(); return; }
  bool red = ui.nightActive && cfg.nightMode == "red";
  // 100% nell'app = 215/255 di PWM: tetto sicuro per l'alimentazione USB-C
  int f = red ? 60 : ui.effBri * 215 / 100;
  for (int i = 0; i < N; i++) {
    uint16_t c = src[i];
    int idx = cfg.rotate180 ? N - 1 - i : i;
    if (!c) { dst[idx] = 0; continue; }
    int r = r565(c), g = g565(c), b = b565(c);
    if (red) { r = (r * 3 + g * 6 + b) / 10; g = b = 0; }
    dst[idx] = rgb(r * f / 255, g * f / 255, b * f / 255);
  }
  matrix.show();
}

// ------------------------------------------------------- notte e luminosità
static const int NIGHT_BOOST = 10;             // punti in più mentre l'utente sta usando il display di notte
static const int UNSYNCED_BRI = 20;            // ora ancora sconosciuta: luce prudente
static const int RED_MAX = 60 * 100 / 215;     // il rosso di pushToMatrix() equivale al 27% di bri
static const int32_t MANUAL_HOLD_MS = 60000, RAMP_MS = 2000;
static bool nightOn = false;
static int maxBri = 100;
static float level = -1;                       // luminosità in uscita adesso, percento

bool isNightModeActive() { return nightOn; }
int getEffectiveMaxBrightness() { return maxBri; }

static bool clockReady() { return time(nullptr) > 1700000000; }

// Inizio compreso, fine esclusa. Se coincidono la fascia è vuota.
static bool inNightWindow() {
  int a = parseHHMM(cfg.nightStart), b = parseHHMM(cfg.nightEnd);
  if (!cfg.nightEnabled || a < 0 || b < 0 || !clockReady()) return false;
  time_t t = time(nullptr);
  struct tm tmv;
  localtime_r(&t, &tmv);  // ora legale già applicata dalla stringa TZ
  int m = tmv.tm_hour * 60 + tmv.tm_min;
  return a <= b ? m >= a && m < b : m >= a || m < b;
}

// L'ora di rete si ritenta da sola, senza aspettare
static void ntpTick(uint32_t now) {
  static uint32_t last = 0;
  if (clockReady() || WiFi.status() != WL_CONNECTED || now - last < 30000) return;
  last = now;
  configTzTime(cfg.tz.c_str(), "pool.ntp.org", "time.google.com");
}

static void updateBrightness(uint32_t now) {
  // buio visto dal sensore, con un margine in uscita per non oscillare sulla soglia
  static bool dark = false;
  bool sensor = cfg.autoDim && ui.lux >= 0 && cfg.nightMode != "none";
  dark = sensor && (ui.lux < cfg.nightLux || (dark && ui.lux < cfg.nightLux + max(1.0f, cfg.nightLux * 0.5f)));
  nightOn = ui.nightForced || ui.schedMode == "night" || ui.schedMode == "off" || dark || inNightWindow();

  // luce di giorno
  int day = cfg.bri;
  if (cfg.autoDim && ui.lux >= 0) {
    float k = constrain(log10f(ui.lux + 1) / 2.5f, 0.0f, 1.0f);  // ~300 lux = pieno
    day = min(cfg.bri, 6) + (int)((cfg.bri - min(cfg.bri, 6)) * k);
  }

  if (ui.manualOn && (int32_t)(now - ui.manualAt) >= MANUAL_HOLD_MS) ui.manualOn = false;
  // un messaggio senza scadenza non tiene acceso lo schermo tutta la notte
  bool msg = ui.msgOn && (ui.apMode || ui.msgUntil || (int32_t)(now - ui.msgStart) < MANUAL_HOLD_MS);
  bool manual = ui.manualOn || isArcadeActive() || msg;
  bool awake = manual || (int32_t)(ui.wakeUntil - now) > 0 || ((int32_t)(ui.interruptUntil - now) > 0 && ui.interruptView.length());
  bool blind = !clockReady() && (cfg.nightEnabled || cfg.schedule.length() > 2) && ui.lux < 50;  // potrebbe essere notte fonda

  enum { L_OFF, L_NIGHT, L_MANUAL, L_BLIND, L_DAY };
  int kind;
  if (!awake && (ui.schedMode == "off" || (nightOn && cfg.nightMode == "off"))) { kind = L_OFF; maxBri = 1; }
  else if (nightOn && manual) { kind = L_MANUAL; maxBri = min(cfg.bri, cfg.nightBrightness + NIGHT_BOOST); }
  else if (nightOn) { kind = L_NIGHT; maxBri = min(cfg.bri, cfg.nightBrightness); }
  else if (blind) { kind = L_BLIND; maxBri = min(cfg.bri, UNSYNCED_BRI); }
  else { kind = L_DAY; maxBri = cfg.bri; }
  int target = nightOn ? maxBri : min(day, maxBri);

  // i passaggi di regime durano 2 s; di giorno il cursore dell'app risponde subito
  static int lastKind = -1;
  static bool ramp = false;
  static float from = 0;
  static uint32_t rampAt = 0;
  if (kind != lastKind) {
    ramp = lastKind >= 0;
    from = level; rampAt = now; lastKind = kind;
  }
  if (!ui.power) { level = 1; from = 1; rampAt = now; ramp = true; }
  else {
    float p = constrain((int32_t)(now - rampAt) / (float)RAMP_MS, 0.0f, 1.0f);
    if (p >= 1) ramp = false;
    level = ramp ? from + (target - from) * p : target;
  }
  ui.effBri = constrain((int)lroundf(level), 1, 100);
  ui.screenOff = !ui.power || (kind == L_OFF && !ramp);

  // il rosso entra ed esce quando i due modi hanno la stessa luce, così non c'è scalino
  if (cfg.nightMode != "red") ui.nightActive = nightOn;
  else if (nightOn) ui.nightActive = !ramp || level <= RED_MAX;
  else ui.nightActive = ui.nightActive && ramp && level <= RED_MAX;
}

// pushToMatrix() in rosso ha luce fissa: per seguire nightBrightness si attenua il disegno, poi lo si ripristina
static void pushFrame() {
  float k = level * 215 / (100 * 60);
  if (ui.screenOff || !ui.nightActive || cfg.nightMode != "red" || k >= 1) { pushToMatrix(ui.screenOff); return; }
  static uint16_t keep[MW * MH];
  uint16_t* px = cv.getBuffer();
  memcpy(keep, px, sizeof(keep));
  int k8 = (int)(k * 256);
  for (int i = 0; i < MW * MH; i++)
    if (px[i]) px[i] = rgb(r565(px[i]) * k8 >> 8, g565(px[i]) * k8 >> 8, b565(px[i]) * k8 >> 8);
  pushToMatrix(false);
  memcpy(px, keep, sizeof(keep));
}

static void autoCycle(uint32_t now) {
  if (ui.msgOn && ui.msgUntil && (int32_t)(now - ui.msgUntil) > 0) ui.msgOn = false;
  if (!hasActiveFlight()) onFlightDismissed();  // scheda scaduta: rilascia lo schermo
  if (ui.interruptView.length() && (int32_t)(now - ui.interruptUntil) > 0) ui.interruptView = "";
  if (ui.focusUntil && (int32_t)(now - ui.focusUntil) > 0) { ui.focusHex[0] = 0; ui.focusUntil = 0; }
  if (!cfg.autoCycle || ui.pinned || ui.msgOn || ui.game.length() || hasActiveFlight()) return;
  if ((int32_t)(now - ui.viewSince) > cfg.dwell * 1000) {  // viewSince può essere più recente di now
    std::vector<String> vs;
    viewsList(vs);
    bool known = false;
    for (auto& v : vs) if (v == ui.view) known = true;
    if (!known) setView(vs[0], false);
    else stepView(1);
    ui.viewSince = now;
  }
}

// Segue Spotify e, con la rotazione attiva, lascia lo schermo appena non c'è più nulla da mostrare
static void spotifyStep(uint32_t now) {
  spotifyTick(now, isNightModeActive());
  static bool covered = false;
  bool cov = ui.view == "spotify" && (ui.msgOn || hasActiveFlight());
  if (cov != covered) { covered = cov; cov ? onSpotifyInterrupted() : onSpotifyResumed(); }
  if (ui.view != "spotify" || cov || ui.pinned || !cfg.autoCycle || viewUsable("spotify")) return;
  stepView(1);
  if (ui.view == "spotify") setView("clock", false);  // in rotazione non c'è altro
}

static void updateLed() {
  bool noFlights;
  bool err;
  { Lock l; noFlights = D.flights.empty(); err = !D.netOk && D.flightsAt == 0 ? false : !D.netOk; }
  if (ui.apMode) statusLed(0xFF00FF);
  else if (WiFi.status() != WL_CONNECTED || err) statusLed(0xFF0000);
  else if (wsClients() > 0 || mqttConnected()) statusLed(0x0040FF);
  else if (noFlights) statusLed(0xFF8000);
  else statusLed(0x00FF00);
}

// ===================================================================== setup
void setup() {
  Serial.begin(115200);
  mux = xSemaphoreCreateMutex();
  cfgLoad();
  ProtomatterStatus st = matrix.begin();
  Serial.printf("Protomatter: %d\n", (int)st);
  hwBegin();
  showMessage("LEO-01 MATRIX OS", 0x00C8FF, "ticker", 4);
  updateBrightness(millis());  // prima di accendere: dopo un blackout potrebbe essere notte
  renderFrame(millis());
  pushFrame();
  netBegin();
  fetchBegin();
  mqttBegin();
  ui.viewSince = millis();
  std::vector<String> vs;
  viewsList(vs);
  ui.view = vs[0];
}

void loop() {
  uint32_t now = millis();
  static uint32_t tFrame = 0, tWs = 0, tState = 0, tSched = 0, tMsg = 0, tLed = 0;

  String c;
  int n = 0;
  while (n++ < 12 && popCmd(c)) {
    JsonDocument d;
    if (!deserializeJson(d, c)) handleCmd(d.as<JsonObjectConst>());
  }
  if (pxUploadReady) {
    pxUploadReady = false;
    memcpy(pxCanvas, pxUpload, MW * MH * 2);
    setView("pixel", true);
    ui.manualOn = true; ui.manualAt = millis();
  }
  hwLoop(now);
  netLoop();
  if (now - tSched > 10000) { tSched = now; evalSchedule(); }
  if (now - tMsg > 1000) { tMsg = now; checkScheduledMsgs(); }
  if (now - tLed > 500) { tLed = now; updateLed(); }
  autoCycle(now);
  ntpTick(now);
  updateBrightness(millis());
  arcadeTick(millis());
  flightTick(millis());  // non `now`: cooldown e coda possono partire a giro già iniziato
  spotifyStep(millis());

  if (now - tFrame >= 25) {  // ~40 fps
    tFrame = now;
    renderFrame(now);
    pushFrame();
  }
  if (wsClients() > 0 && now - tWs >= 100) {  // anteprima live nell'app: 10 fps
    tWs = now;
    if (ui.screenOff) { static uint16_t blank[MW * MH]; wsPushFrame(blank); }
    else wsPushFrame(cv.getBuffer());
  }
  if (now - tState >= 1000) { tState = now; wsPushState(buildState()); }
  if (saveAt && (int32_t)(now - saveAt) > 0) { saveAt = 0; cfgSave(); }
  if (rebootAt && (int32_t)(now - rebootAt) > 0) ESP.restart();
  delay(1);
}
