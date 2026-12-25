// Task di rete sul core 0: interroga le API gratuite e aggiorna D
#include "app.h"
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>
#include <JPEGDEC.h>
#include <esp_heap_caps.h>
#include <esp_task_wdt.h>
#include <map>
#include <time.h>

struct SpiRamAllocator : ArduinoJson::Allocator {
  void* allocate(size_t n) override {
    void* p = heap_caps_malloc(n, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    return p ? p : malloc(n);
  }
  void deallocate(void* p) override { free(p); }
  void* reallocate(void* p, size_t n) override {
    void* q = heap_caps_realloc(p, n, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    return q ? q : realloc(p, n);
  }
};
static SpiRamAllocator spiAlloc;

static volatile uint32_t reqFlags = 0;
enum { RQ_ALL = 1, RQ_FLIGHTS = 2, RQ_SP_PLAY = 4, RQ_SP_PAUSE = 8, RQ_SP_NEXT = 16, RQ_SP_PREV = 32, RQ_WATCH = 64 };

void fetchRequest(const char* w) {
  String s = w;
  if (s == "all") reqFlags |= RQ_ALL;
  else if (s == "flights") reqFlags |= RQ_FLIGHTS;
  else if (s == "watch") reqFlags |= RQ_WATCH;
  else if (s == "spotify:play") reqFlags |= RQ_SP_PLAY;
  else if (s == "spotify:pause") reqFlags |= RQ_SP_PAUSE;
  else if (s == "spotify:next") reqFlags |= RQ_SP_NEXT;
  else if (s == "spotify:prev") reqFlags |= RQ_SP_PREV;
}

struct Ntfy { String title, body, tags; };
static std::vector<Ntfy> ntfyQ;
void queueNtfy(const String& t, const String& b, const String& tags) {
  Lock l;
  if (ntfyQ.size() < 6) ntfyQ.push_back({t, b, tags});
}

static void setErr(const char* what, int code) {
  Lock l;
  snprintf(D.err, sizeof(D.err), "%s HTTP %d", what, code);
}

// Secondi chiesti dal server con Retry-After nell'ultima risposta 429, 0 se assenti
static int lastRetryAfter = 0;
static void noteRetryAfter(HTTPClient& http, int code) { lastRetryAfter = code == 429 ? max(0L, http.header("Retry-After").toInt()) : 0; }
static const char* RETRY_HDR[] = {"Retry-After"};

// Tempi stretti per ogni connessione: il predefinito aspetterebbe il TLS per 2 minuti
static void openClient(WiFiClientSecure& cli, HTTPClient& http, int timeoutMs = 9000) {
  esp_task_wdt_reset();
  cli.setInsecure();
  cli.setHandshakeTimeout(10);
  http.useHTTP10(true);  // niente risposte a blocchi
  http.setTimeout(timeoutMs);
  http.setConnectTimeout(6000);
}

// Lettura con un tetto di byte e di tempo totale: una risposta enorme o goccia a goccia non blocca nulla
struct CappedReader {
  HTTPClient& http;
  size_t left;
  uint32_t t0 = millis();
  uint8_t buf[512];
  size_t pos = 0, len = 0;
  CappedReader(HTTPClient& h, size_t cap) : http(h), left(cap) {}
  int read() {
    if (pos == len) {
      auto* s = http.getStreamPtr();
      if (!s || !left || millis() - t0 > 15000) return -1;
      int a = s->available();
      size_t want = min(min((size_t)max(a, 1), sizeof(buf)), left);
      len = s->readBytes(buf, want);
      pos = 0;
      left -= len;
      if (!len) return -1;
    }
    return buf[pos++];
  }
  size_t readBytes(char* out, size_t n) {
    size_t k = 0;
    for (int c; k < n && (c = read()) >= 0; k++) out[k] = (char)c;
    return k;
  }
};
static const size_t JSON_MAX = 512 * 1024, JSON_MAX_FIDS = 2 * 1024 * 1024;

// GET JSON con filtro facoltativo. Restituisce il codice HTTP (o <0)
static int getJson(const String& url, JsonDocument& doc, JsonDocument* filter = nullptr,
                   const char* h1 = nullptr, const String& v1 = "", const char* h2 = nullptr, const String& v2 = "", size_t cap = JSON_MAX) {
  WiFiClientSecure cli;
  HTTPClient http;
  openClient(cli, http);
  if (!http.begin(cli, url)) return -1;
  http.addHeader("User-Agent", "LEO01-MatrixOS/" FW_VERSION);
  http.addHeader("Accept", "application/json");
  if (h1) http.addHeader(h1, v1);
  if (h2) http.addHeader(h2, v2);
  http.collectHeaders(RETRY_HDR, 1);
  int code = http.GET();
  noteRetryAfter(http, code);
  if (code == 200) {
    CappedReader in(http, http.getSize() > (int)cap ? 0 : cap);
    DeserializationError e = filter ? deserializeJson(doc, in, DeserializationOption::Filter(*filter)) : deserializeJson(doc, in);
    if (e) { Serial.printf("JSON %s: %s\n", url.c_str(), e.c_str()); code = -2; }
  }
  http.end();
  return code;
}

// Attesa crescente dopo 429, 5xx, timeout o JSON rotto: 16 s, 32 s, ... fino a 8 minuti
struct Backoff {
  uint32_t wait = 0, at = 0;
  bool blocked() const { return wait && millis() - at < wait; }
  void ok() { wait = 0; }
  void fail() { wait = wait ? min<uint32_t>(wait * 2, 480000) : 16000; at = millis(); }
};
static Backoff boPlanes, boHexdb;
static bool transientErr(int code) { return code < 0 || code == 429 || code >= 500; }

// Testo dal payload: via spazi, segnaposto ("null", "@@@@", "00000000") e caratteri non stampabili
static void cleanStr(JsonVariantConst v, char* out, size_t n) {
  String s = v | "", t;
  for (int i = 0; i < (int)s.length(); i++) if (s[i] > 32 && s[i] < 127) t += s[i];
  bool useful = false;
  for (int i = 0; i < (int)t.length(); i++) if (isalnum(t[i]) && t[i] != '0') useful = true;
  for (const char* bad : {"null", "undefined", "nan", "none", "n/a", "unknown"}) if (t.equalsIgnoreCase(bad)) useful = false;
  strlcpy(out, useful ? t.c_str() : "", n);
}

static int postForm(const String& url, const String& body, String& resp, const char* auth = nullptr) {
  WiFiClientSecure cli;
  HTTPClient http;
  openClient(cli, http);
  if (!http.begin(cli, url)) return -1;
  http.addHeader("Content-Type", "application/x-www-form-urlencoded");
  if (auth) http.addHeader("Authorization", auth);
  http.collectHeaders(RETRY_HDR, 1);
  int code = http.POST(body);
  noteRetryAfter(http, code);
  resp = "";
  if (code > 0) {
    resp.reserve(1024);
    CappedReader in(http, 16384);
    for (int c; (c = in.read()) >= 0;) resp += (char)c;
  }
  http.end();
  return code;
}

static int sendSimple(const char* method, const String& url, const String& bearer, const String& body = "") {
  WiFiClientSecure cli;
  HTTPClient http;
  openClient(cli, http, 8000);
  if (!http.begin(cli, url)) return -1;
  http.addHeader("Authorization", "Bearer " + bearer);
  http.addHeader("Content-Length", String(body.length()));
  int code = http.sendRequest(method, body);
  http.end();
  return code;
}

// ------------------------------------------------------- aeroporti (cache)
struct ApInfo { String iata; float lat = 0, lon = 0; bool ok = false; };
static std::map<String, ApInfo> apCache;

static ApInfo airport(const String& icao) {
  ApInfo r;
  if (icao.length() < 3) return r;
  const Airport* a = airportByIcao(icao.c_str());
  if (a) { r.iata = a->iata; r.lat = a->lat; r.lon = a->lon; r.ok = true; return r; }
  auto it = apCache.find(icao);
  if (it != apCache.end()) return it->second;
  if (boHexdb.blocked()) { r.iata = icao; return r; }
  JsonDocument doc(&spiAlloc);
  int code = getJson("https://hexdb.io/api/v1/airport/icao/" + icao, doc);
  if (transientErr(code)) { boHexdb.fail(); r.iata = icao; return r; }  // errore passeggero: non va in cache
  boHexdb.ok();
  if (code == 200) {
    r.iata = doc["iata"] | "";
    r.lat = doc["latitude"] | 0.0f;
    r.lon = doc["longitude"] | 0.0f;
    r.ok = r.lat != 0 || r.lon != 0;
  }
  if (!r.iata.length()) r.iata = icao;
  if (apCache.size() > 80) apCache.clear();
  apCache[icao] = r;
  return r;
}

// -------------------------------------------------------- rotte (cache)
struct RouteInfo { String from, to; uint32_t at = 0; };  // ICAO
static std::map<String, RouteInfo> routeCache;

static RouteInfo route(const String& cs, bool allowFetch) {
  auto it = routeCache.find(cs);
  if (it != routeCache.end()) return it->second;
  RouteInfo r;
  if (!allowFetch || boHexdb.blocked()) return r;
  JsonDocument doc(&spiAlloc);
  int code = getJson("https://hexdb.io/api/v1/route/icao/" + cs, doc);
  if (transientErr(code)) { boHexdb.fail(); return r; }  // errore passeggero: non va in cache
  boHexdb.ok();
  if (code == 200) {
    String rt = doc["route"] | "";
    int dash = rt.indexOf('-');
    if (dash > 0) { r.from = rt.substring(0, dash); r.to = rt.substring(rt.lastIndexOf('-') + 1); }
  }
  r.at = millis();
  if (routeCache.size() > 120) routeCache.clear();
  routeCache[cs] = r;
  return r;
}

static void fillFlight(Flight& f, JsonObjectConst a, const Config& c) {
  cleanStr(a["flight"], f.cs, sizeof(f.cs));
  String cs = f.cs;
  cleanStr(a["hex"], f.hex, sizeof(f.hex));
  cleanStr(a["t"], f.type, sizeof(f.type));
  cleanStr(a["r"], f.reg, sizeof(f.reg));
  cleanStr(a["squawk"], f.sq, sizeof(f.sq));
  JsonVariantConst alt = a["alt_baro"].is<float>() ? a["alt_baro"] : a["alt_geom"];
  f.ground = !strcmp(a["alt_baro"] | "", "ground");
  f.altOk = !f.ground && alt.is<float>() && alt.as<float>() > -1500 && alt.as<float>() < 65000;
  f.alt = f.altOk ? (int)alt.as<float>() : 0;
  f.gsOk = a["gs"].is<float>() && a["gs"].as<float>() >= (f.ground ? 0 : 1) && a["gs"].as<float>() < 1500;
  f.vr = a["baro_rate"] | (a["geom_rate"] | 0);
  f.gs = f.gsOk ? (int)a["gs"].as<float>() : 0;
  f.track = (int)(a["track"] | 0.0f);
  f.lat = a["lat"] | 0.0f;
  f.lon = a["lon"] | 0.0f;
  f.dist = distKm(c.lat, c.lon, f.lat, f.lon);
  f.brg = bearingDeg(c.lat, c.lon, f.lat, f.lon);
  // compagnia dal prefisso del callsign (3 lettere + numeri)
  f.op[0] = 0;
  if (cs.length() > 3 && isalpha(cs[0]) && isalpha(cs[1]) && isalpha(cs[2]) && isdigit(cs[3])) {
    strlcpy(f.op, cs.substring(0, 3).c_str(), sizeof(f.op));
    const char* iata = airlineIata(f.op);
    if (iata) snprintf(f.disp, sizeof(f.disp), "%s%s", iata, cs.c_str() + 3);
    else strlcpy(f.disp, f.cs, sizeof(f.disp));
  } else {
    strlcpy(f.disp, f.cs[0] ? f.cs : f.reg, sizeof(f.disp));
  }
}

static JsonDocument& acFilter() {
  static JsonDocument flt;
  static bool init = false;
  if (!init) {
    init = true;
    JsonObject o = flt["ac"][0].to<JsonObject>();
    for (const char* k : {"flight", "hex", "t", "r", "alt_baro", "alt_geom", "baro_rate", "geom_rate", "gs", "lat", "lon", "track", "squawk"}) o[k] = true;
  }
  return flt;
}

static bool statsSeen(uint32_t h) {
  Stats& s = D.stats;
  int n = min(s.count, (int)(sizeof(s.seen) / sizeof(s.seen[0])));
  for (int i = 0; i < n; i++) if (s.seen[i] == h) return true;
  return false;
}

static std::vector<String> alerted;

static void fetchFlights(const Config& c) {
  if (boPlanes.blocked()) return;
  int nm = max(1, (int)ceilf(c.radiusKm / 1.852f));
  String url = "https://api.airplanes.live/v2/point/" + String(c.lat, 4) + "/" + String(c.lon, 4) + "/" + String(nm);
  JsonDocument doc(&spiAlloc);
  int code = getJson(url, doc, &acFilter());
  if (code == 200 && !doc.as<JsonObjectConst>().size()) code = -2;  // risposta valida ma senza elenco voli
  if (code != 200) { boPlanes.fail(); setErr("airplanes.live", code); Lock l; D.netOk = false; return; }
  boPlanes.ok();
  std::vector<Flight> out;
  for (JsonObjectConst a : doc["ac"].as<JsonArrayConst>()) {
    if (!a["lat"].is<float>() || !a["lon"].is<float>()) continue;
    Flight f;
    fillFlight(f, a, c);
    if (!f.hex[0] && !f.cs[0]) continue;  // non identificabile
    if (f.dist > c.radiusKm) continue;
    if (!f.ground && f.altOk && (f.alt < c.altMin || f.alt > c.altMax)) continue;
    out.push_back(f);
  }
  std::sort(out.begin(), out.end(), [](const Flight& a, const Flight& b) { return a.dist < b.dist; });
  if (out.size() > 24) out.resize(24);
  // rotte: al massimo 3 nuove richieste per ciclo
  int budget = 3;
  for (auto& f : out) {
    if (!f.cs[0] || f.ground) continue;
    bool cached = routeCache.count(f.cs);
    if (!cached && budget <= 0) continue;
    if (!cached) budget--;
    RouteInfo r = route(f.cs, true);
    if (r.from.length()) {
      strlcpy(f.from, airport(r.from).iata.c_str(), sizeof(f.from));
      strlcpy(f.to, airport(r.to).iata.c_str(), sizeof(f.to));
    }
  }
  // statistiche + alert
  struct tm tmv;
  bool haveTime = getLocalTime(&tmv, 0);
  std::vector<std::pair<String, String>> alerts;
  std::vector<FlightCand> cands;
  {
    Lock l;
    Stats& s = D.stats;
    if (haveTime && tmv.tm_yday != s.day) {
      s.day = tmv.tm_yday; s.count = 0; s.nOps = 0; s.lowAlt = 99999; s.lowCs[0] = 0; s.closeKm = 999; s.closeCs[0] = 0;
      alerted.clear();
    }
    for (auto& f : out) {
      uint32_t h = strtoul(f.hex, nullptr, 16);
      if (!statsSeen(h)) {
        if (s.count < (int)(sizeof(s.seen) / sizeof(s.seen[0]))) s.seen[s.count] = h;
        s.count++;
        if (f.op[0]) {
          int i = 0;
          for (; i < s.nOps; i++) if (!strcmp(s.ops[i].op, f.op)) { s.ops[i].n++; break; }
          if (i == s.nOps && s.nOps < 40) { strlcpy(s.ops[i].op, f.op, 4); s.ops[i].n = 1; s.nOps++; }
        }
      }
      if (!f.ground && f.alt > 0 && f.alt < s.lowAlt) { s.lowAlt = f.alt; strlcpy(s.lowCs, f.disp, sizeof(s.lowCs)); }
      if (f.dist < s.closeKm) { s.closeKm = f.dist; strlcpy(s.closeCs, f.disp, sizeof(s.closeCs)); }
      String why;
      uint8_t pri = FP_ALERT;
      if (c.alertEmergency && (!strcmp(f.sq, "7700") || !strcmp(f.sq, "7600") || !strcmp(f.sq, "7500")))
        { why = String("EMERGENCY SQUAWK ") + f.sq; pri = FP_EMERGENCY; }
      else if (c.alertFav && (listHas(c.favFlights, f.disp) || listHas(c.favFlights, f.cs)))
        why = "Favourite flight";
      else if (c.alertRare && listHas(c.rareTypes, f.type))
        why = String("Rare aircraft ") + f.type;
      if (D.watch.on && (!strcmp(D.watch.cs, f.cs) || !strcmp(D.watch.cs, f.disp))) pri = FP_WATCH;
      // scheda sul display: la frequenza la regolano cooldown e deduplica nel loop
      if (pri == FP_WATCH || pri == FP_EMERGENCY || (why.length() && !f.ground)) { FlightCand fc; fc.f = f; fc.pri = pri; cands.push_back(fc); }
      // notifica una sola volta al giorno per aereo
      String key = f.hex[0] ? f.hex : f.cs;
      if (why.length() && std::find(alerted.begin(), alerted.end(), key) == alerted.end()) {
        alerted.push_back(key);
        String body = String(f.disp) + " " + f.type + " " + (f.from[0] ? String(f.from) + ">" + f.to + " " : "") +
                      (f.altOk ? String(f.alt) + "ft " : String("")) + String(f.dist, 1) + "km";
        alerts.push_back({why, body});
      }
    }
    std::stable_sort(cands.begin(), cands.end(), [](const FlightCand& a, const FlightCand& b) { return a.pri > b.pri; });  // già per distanza
    D.cands.swap(cands);
    D.candsNew = true;
    D.flights.swap(out);
    D.flightsAt = millis();
    D.netOk = true;
    D.err[0] = 0;
  }
  for (auto& a : alerts) {
    JsonDocument j;
    j["cmd"] = "alert"; j["title"] = a.first; j["body"] = a.second;
    String js; serializeJson(j, js);
    pushCmd(js);
    if (c.ntfyTopic.length()) queueNtfy(a.first, a.second, "airplane");
  }
}

static void fetchWatch(const Config& c, const String& cs) {
  if (boPlanes.blocked()) return;
  JsonDocument doc(&spiAlloc);
  int code = getJson("https://api.airplanes.live/v2/callsign/" + cs, doc, &acFilter());
  if (code != 200) { if (transientErr(code)) boPlanes.fail(); return; }
  JsonArrayConst ac = doc["ac"].as<JsonArrayConst>();
  WatchState w;
  { Lock l; w = D.watch; }
  if (!w.on || cs != w.cs) return;
  if (ac.size() > 0) {
    fillFlight(w.f, ac[0], c);
    w.found = true;
    w.everFound = true;
  } else {
    w.found = false;
  }
  RouteInfo r = route(cs, true);
  ApInfo a1, a2;
  if (r.from.length()) { a1 = airport(r.from); a2 = airport(r.to); }
  strlcpy(w.from, a1.iata.length() ? a1.iata.c_str() : "---", sizeof(w.from));
  strlcpy(w.to, a2.iata.length() ? a2.iata.c_str() : "---", sizeof(w.to));
  if (w.found && a1.ok && a2.ok) {
    float tot = distKm(a1.lat, a1.lon, a2.lat, a2.lon);
    float rem = distKm(w.f.lat, w.f.lon, a2.lat, a2.lon);
    w.remKm = (int)rem;
    w.pct = tot > 1 ? constrain((int)(100 * (1 - rem / tot)), 0, 100) : -1;
    if (w.f.gs > 50) {
      time_t now = time(nullptr) + (time_t)(rem / (w.f.gs * 1.852f) * 3600);
      struct tm t;
      localtime_r(&now, &t);
      strftime(w.eta, sizeof(w.eta), "%H:%M", &t);
    }
  }
  if (w.found) {
    if (w.f.ground) strlcpy(w.status, w.pct > 50 ? "LANDED" : "TAXI", sizeof(w.status));
    else if (w.f.vr > 600) strlcpy(w.status, "CLIMB", sizeof(w.status));
    else if (w.f.vr < -600) strlcpy(w.status, "DESCENT", sizeof(w.status));
    else strlcpy(w.status, "EN ROUTE", sizeof(w.status));
  } else {
    strlcpy(w.status, w.everFound ? (w.pct > 80 ? "LANDED" : "NO SIGNAL") : "SEARCHING", sizeof(w.status));
  }
  Lock l;
  if (D.watch.on && !strcmp(D.watch.cs, w.cs)) D.watch = w;
}

static void fetchMetar(const Config& c) {
  JsonDocument doc(&spiAlloc);
  String ids = c.metarIds;
  ids.replace(" ", "");
  int code = getJson("https://aviationweather.gov/api/data/metar?ids=" + ids + "&format=json", doc);
  if (code != 200) { setErr("METAR", code); return; }
  Metar m[3];
  int n = 0;
  for (JsonObjectConst o : doc.as<JsonArrayConst>()) {
    if (n >= 3) break;
    Metar& x = m[n++];
    strlcpy(x.id, o["icaoId"] | "", sizeof(x.id));
    strlcpy(x.cat, o["fltCat"] | "", sizeof(x.cat));
    if (o["wdir"].is<const char*>()) { x.vrb = true; x.wdir = 0; } else x.wdir = o["wdir"] | 0;
    x.wspd = o["wspd"] | 0;
    x.wgst = o["wgst"] | 0;
    x.qnh = (int)roundf(o["altim"] | 0.0f);
    x.temp = (int)roundf(o["temp"] | 0.0f);
    x.dewp = (int)roundf(o["dewp"] | 0.0f);
    if (o["visib"].is<const char*>()) strlcpy(x.vis, o["visib"] | "", sizeof(x.vis));
    else snprintf(x.vis, sizeof(x.vis), "%g", (double)(o["visib"] | 0.0f));
    strlcpy(x.raw, o["rawOb"] | "", sizeof(x.raw));
    if (!x.cat[0]) strlcpy(x.cat, strstr(x.raw, "CAVOK") ? "VFR" : "---", sizeof(x.cat));
  }
  Lock l;
  for (int i = 0; i < n; i++) D.metar[i] = m[i];
  D.nMetar = n;
}

static void fetchWeather(const Config& c) {
  JsonDocument doc(&spiAlloc);
  String url = "https://api.open-meteo.com/v1/forecast?latitude=" + String(c.lat, 4) + "&longitude=" + String(c.lon, 4) +
               "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&daily=sunrise,sunset&timezone=auto&forecast_days=1";
  int code = getJson(url, doc);
  if (code != 200) { setErr("open-meteo", code); return; }
  Weather w;
  w.ok = true;
  w.t = doc["current"]["temperature_2m"] | 0.0f;
  w.f = doc["current"]["apparent_temperature"] | 0.0f;
  w.code = doc["current"]["weather_code"] | 0;
  w.wind = doc["current"]["wind_speed_10m"] | 0.0f;
  String r = doc["daily"]["sunrise"][0] | "", s = doc["daily"]["sunset"][0] | "";
  if (r.length() >= 16) strlcpy(w.rise, r.c_str() + 11, 6);
  if (s.length() >= 16) strlcpy(w.set, s.c_str() + 11, 6);
  Lock l;
  D.wx = w;
}

static uint32_t slColor(const String& mode, const String& group, const String& line) {
  if (mode == "METRO") {
    if (group.indexOf("blå") >= 0 || line == "10" || line == "11") return 0x0089CA;
    if (group.indexOf("röd") >= 0 || line == "13" || line == "14") return 0xD71D24;
    return 0x179C49;
  }
  if (mode == "TRAIN") return 0xEC619F;
  if (mode == "TRAM") return 0x985141;
  if (mode == "SHIP" || mode == "FERRY") return 0x0074BF;
  return (line.toInt() < 200 && line.length() <= 3 && line.toInt() > 0 && line.toInt() < 10) ? 0x0074BF : 0xD71D24;
}

static void fetchSL(const Config& c) {
  if (!c.slSiteId.length()) return;
  JsonDocument filter;
  JsonObject f = filter["departures"][0].to<JsonObject>();
  f["destination"] = true; f["display"] = true; f["expected"] = true;
  f["line"]["designation"] = true; f["line"]["transport_mode"] = true; f["line"]["group_of_lines"] = true;
  JsonDocument doc(&spiAlloc);
  int code = getJson("https://transport.integration.sl.se/v1/sites/" + c.slSiteId + "/departures?forecast=60", doc, &filter);
  if (code != 200) { Lock l; snprintf(D.slErr, sizeof(D.slErr), "SL HTTP %d", code); return; }
  SlRow rows[8];
  int n = 0;
  for (JsonObjectConst d : doc["departures"].as<JsonArrayConst>()) {
    if (n >= 8) break;
    SlRow& r = rows[n++];
    strlcpy(r.line, d["line"]["designation"] | "", sizeof(r.line));
    strlcpy(r.dest, d["destination"] | "", sizeof(r.dest));
    strlcpy(r.disp, d["display"] | "", sizeof(r.disp));
    String mode = d["line"]["transport_mode"] | "BUS";
    strlcpy(r.mode, mode.c_str(), sizeof(r.mode));
    r.col = slColor(mode, d["line"]["group_of_lines"] | "", r.line);
  }
  Lock l;
  for (int i = 0; i < n; i++) D.sl[i] = rows[i];
  D.nSl = n;
  D.slErr[0] = 0;
}

// secondi dal 1970 per una data UTC (algoritmo dei giorni civili)
static time_t epochUtc(int y, int m, int d, int h, int mi) {
  y -= m <= 2;
  long era = (y >= 0 ? y : y - 399) / 400;
  long yoe = y - era * 400;
  long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
  long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
  long days = era * 146097 + doe - 719468;
  return (time_t)days * 86400 + h * 3600 + mi * 60;
}

static void fetchFids(const Config& c) {
  if (!c.swedaviaKey.length()) { Lock l; strlcpy(D.fidsErr, "SWEDAVIA KEY?", sizeof(D.fidsErr)); D.nFids = 0; return; }
  struct tm t;
  if (!getLocalTime(&t, 0)) return;
  char date[12];
  strftime(date, sizeof(date), "%Y-%m-%d", &t);
  JsonDocument filter;
  JsonObject f = filter["flights"][0].to<JsonObject>();
  f["flightId"] = true;
  f["departureTime"] = true;
  f["arrivalAirportEnglish"] = true;
  f["flightLegIdentifier"]["arrivalAirportIata"] = true;
  f["locationAndStatus"]["flightLegStatusEnglish"] = true;
  f["remarksEnglish"] = true;
  JsonDocument doc(&spiAlloc);
  int code = getJson("https://api.swedavia.se/flightinfo/v2/" + c.fidsAirport + "/departures/" + date, doc, &filter,
                     "Ocp-Apim-Subscription-Key", c.swedaviaKey, "Cache-Control", "no-cache", JSON_MAX_FIDS);
  if (code != 200) { Lock l; snprintf(D.fidsErr, sizeof(D.fidsErr), "SWEDAVIA HTTP %d", code); return; }
  time_t nowT = time(nullptr);
  FidsRow rows[8];
  int n = 0;
  for (JsonObjectConst fl : doc["flights"].as<JsonArrayConst>()) {
    if (n >= 8) break;
    String sched = fl["departureTime"]["scheduledUtc"] | "";
    String est = fl["departureTime"]["estimatedUtc"] | "";
    String st = fl["locationAndStatus"]["flightLegStatusEnglish"] | "";
    st.toUpperCase();
    if (st.indexOf("DEPARTED") >= 0) continue;
    if (sched.length() < 16) continue;
    time_t utc = epochUtc(sched.substring(0, 4).toInt(), sched.substring(5, 7).toInt(), sched.substring(8, 10).toInt(),
                          sched.substring(11, 13).toInt(), sched.substring(14, 16).toInt());
    if (utc < nowT - 600) continue;
    struct tm lt; localtime_r(&utc, &lt);
    FidsRow& r = rows[n++];
    strftime(r.time, sizeof(r.time), "%H:%M", &lt);
    strlcpy(r.fl, fl["flightId"] | "", sizeof(r.fl));
    String dest = fl["flightLegIdentifier"]["arrivalAirportIata"] | "";
    if (!dest.length()) dest = fl["arrivalAirportEnglish"] | "";
    strlcpy(r.dest, dest.c_str(), sizeof(r.dest));
    String rem = fl["remarksEnglish"][0]["text"] | "";
    rem.toUpperCase();
    if (!st.length() || st == "SCHEDULED") st = "ON TIME";
    if (rem.indexOf("BOARDING") >= 0) st = "BOARDING";
    else if (rem.indexOf("GATE CLOSED") >= 0) st = "GATE CLOSED";
    else if (est.length() && est != sched) st = "DELAYED";
    strlcpy(r.st, st.c_str(), sizeof(r.st));
  }
  Lock l;
  for (int i = 0; i < n; i++) D.fids[i] = rows[i];
  D.nFids = n;
  D.fidsErr[0] = 0;
}

static void fetchFx() {
  JsonDocument doc;
  int code = getJson("https://api.frankfurter.app/latest?from=EUR&to=SEK", doc);
  if (code != 200) return;
  Lock l;
  D.eurSek = doc["rates"]["SEK"] | 0.0f;
}

// ---------------------------------------------------------------- Spotify
// Il refresh token sta in NVS (cfg.spRefresh, mai in GET /api/config); l'access token solo qui in RAM.
static String spToken;
static uint32_t spTokenAt = 0, spTokenLife = 0;  // valido finché millis() - spTokenAt < spTokenLife
static String spOwner;                           // refresh token a cui appartiene spToken
static String spRotFrom, spRotTo;                // ultima rotazione, finché non risulta salvata
static String spDead;                            // credenziali rifiutate: ferme finché l'utente non ricollega
static uint8_t* jpgBuf = nullptr;
static JPEGDEC jpeg;
static const size_t JPG_MAX = 60000;  // oltre questa misura la copertina non si scarica

// Riduzione a COVER x COVER con la media dei pixel, ritagliata al quadrato centrale
struct CoverAcc { uint32_t r[COVER * COVER], g[COVER * COVER], b[COVER * COVER]; uint16_t n[COVER * COVER]; };
static CoverAcc* acc = nullptr;
static int accX0 = 0, accY0 = 0, accSide = 1;

static int jpegDraw(JPEGDRAW* p) {
  for (int y = 0; y < p->iHeight; y++)
    for (int x = 0; x < p->iWidth; x++) {
      int X = p->x + x - accX0, Y = p->y + y - accY0;
      if (X < 0 || Y < 0 || X >= accSide || Y >= accSide) continue;
      int i = (Y * COVER / accSide) * COVER + X * COVER / accSide;
      uint16_t c = p->pPixels[y * p->iWidth + x];
      acc->r[i] += r565(c); acc->g[i] += g565(c); acc->b[i] += b565(c); acc->n[i]++;
    }
  return 1;
}

// JPEG in jpgBuf -> out. false se non è un JPEG leggibile o se l'immagine è di fatto nera.
static bool decodeCover(size_t len, uint16_t* out) {
  if (len < 4 || jpgBuf[0] != 0xFF || jpgBuf[1] != 0xD8) return false;
  if (!acc) acc = (CoverAcc*)heap_caps_malloc(sizeof(CoverAcc), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
  if (!acc || !jpeg.openRAM(jpgBuf, len, jpegDraw)) return false;
  jpeg.setPixelType(RGB565_LITTLE_ENDIAN);
  int w = jpeg.getWidth(), h = jpeg.getHeight(), side = min(w, h);
  int div = side >= 512 || jpeg.getJPEGType() == JPEG_MODE_PROGRESSIVE ? 8 : side >= 256 ? 4 : side >= 128 ? 2 : 1;
  accSide = side / div;
  bool ok = accSide >= COVER;
  if (ok) {
    accX0 = (w / div - accSide) / 2; accY0 = (h / div - accSide) / 2;
    memset(acc, 0, sizeof(CoverAcc));
    ok = jpeg.decode(0, 0, div == 8 ? JPEG_SCALE_EIGHTH : div == 4 ? JPEG_SCALE_QUARTER : div == 2 ? JPEG_SCALE_HALF : 0);
  }
  jpeg.close();
  if (!ok) return false;
  int top = 0;
  for (int i = 0; i < COVER * COVER; i++) {
    if (!acc->n[i]) return false;  // immagine incompleta
    // bianchi smorzati (220/255) per non impastare il diffusore
    int r = acc->r[i] / acc->n[i] * 220 / 255, g = acc->g[i] / acc->n[i] * 220 / 255, b = acc->b[i] / acc->n[i] * 220 / 255;
    top = max(top, max(r, max(g, b)));
    out[i] = rgb(r, g, b);
  }
  return top >= 40;
}

// Un singolo intoppo di rete si perdona; al secondo di fila, o subito se è un limite o un problema di accesso,
// l'errore passa allo stato e lo schermo si libera in silenzio.
static int spFails = 0;
static uint32_t spHoldAt = 0, spHoldMs = 0;  // nessuna chiamata a Spotify finché millis() - spHoldAt < spHoldMs
static bool spHeld() { return spHoldMs && millis() - spHoldAt < spHoldMs; }

static void spFail(SpotifyErr e) {
  spFails++;
  spHoldAt = millis();
  if (e == SPERR_RATE) spHoldMs = 1000UL * (lastRetryAfter > 0 ? min(lastRetryAfter, 300) : 30);
  else spHoldMs = min(10000UL << min(spFails - 1, 4), 120000UL);  // 10, 20, 40, 80, 120 s
  if (spFails < 2 && (e == SPERR_NETWORK || e == SPERR_SERVER)) return;
  Lock l;
  D.sp.err = e;
}
static SpotifyErr spErrOf(int code) {
  return code == 429 ? SPERR_RATE : code < 0 ? SPERR_NETWORK : code == 401 || code == 403 ? SPERR_AUTH : SPERR_SERVER;
}

// Rinnova l'access token. Se fallisce ha già registrato l'errore con spFail().
static bool spRefreshToken(Config& c) {
  String resp;
  spToken = "";
  String body = "grant_type=refresh_token&refresh_token=" + c.spRefresh + "&client_id=" + c.spClientId;
  int code = postForm("https://accounts.spotify.com/api/token", body, resp);
  JsonDocument d;
  bool json = !deserializeJson(d, resp);
  if (code != 200) {
    String why = json ? d["error"] | "" : "";
    if (why == "invalid_grant" || why == "invalid_client") {
      spDead = c.spClientId + "|" + c.spRefresh;
      spFail(SPERR_AUTH);
    } else spFail(spErrOf(code) == SPERR_AUTH ? SPERR_SERVER : spErrOf(code));
    return false;
  }
  spToken = json ? d["access_token"] | "" : "";
  if (!spToken.length()) { spFail(SPERR_SERVER); return false; }
  spTokenAt = millis();
  spTokenLife = (uint32_t)max((d["expires_in"] | 3600) - 300, 60) * 1000UL;  // 5 minuti di margine
  String nr = d["refresh_token"] | "";
  if (nr.length() && nr != c.spRefresh) {  // ruotato: lo salva il loop, solo se è cambiato davvero
    spRotFrom = c.spRefresh;
    spRotTo = nr;
    c.spRefresh = nr;
    pushCmd("{\"cmd\":\"sprefresh\",\"t\":\"" + nr + "\"}");
  }
  spOwner = c.spRefresh;
  return true;
}

// Comando al player con un solo rinnovo e un solo nuovo tentativo se il token è scaduto
static void spCommand(Config& c, const char* method, const String& url) {
  if (sendSimple(method, url, spToken) == 401 && spRefreshToken(c)) sendSimple(method, url, spToken);
}

static bool downloadCover(const char* url, uint16_t* out) {
  if (!jpgBuf) jpgBuf = (uint8_t*)heap_caps_malloc(JPG_MAX, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
  if (!jpgBuf) return false;
  WiFiClientSecure cli;
  HTTPClient http;
  openClient(cli, http, 8000);
  if (!http.begin(cli, url)) return false;
  int code = http.GET();
  int len = http.getSize();
  if (code != 200 || len > (int)JPG_MAX) { http.end(); return false; }
  auto* s = http.getStreamPtr();
  size_t got = 0;
  uint32_t t0 = millis();
  while (s && got < JPG_MAX && (len < 0 || (int)got < len) && millis() - t0 < 8000) {
    int a = s->available();
    if (a > 0) {
      size_t want = min((size_t)a, JPG_MAX - got);
      if (len >= 0) want = min(want, (size_t)len - got);
      got += s->readBytes(jpgBuf + got, want);
      if (got >= 2 && (jpgBuf[0] != 0xFF || jpgBuf[1] != 0xD8)) break;  // non è un JPEG: inutile continuare
    } else if (!http.connected()) break;
    else delay(2);
  }
  http.end();
  if (len >= 0 && (int)got < len) return false;  // scaricata a metà
  return decodeCover(got, out);
}

// l'indirizzo dell'immagine più piccola dell'elenco
static const char* smallestImage(JsonVariantConst imgs) {
  const char* best = "";
  int bestW = 0;
  for (JsonVariantConst im : imgs.as<JsonArrayConst>()) {
    const char* u = im["url"] | "";
    int w = im["width"] | 0;
    if (!u[0]) continue;
    if (!best[0] || w <= 0 || w <= bestW || bestW <= 0) { best = u; bestW = w; }  // senza misure vale l'ultima
  }
  return best;
}

static void fetchSpotify(Config& c, uint32_t flags) {
  // token appena ruotato ma non ancora salvato dal loop: vale quello nuovo
  if (spRotFrom.length() && c.spRefresh == spRotFrom) {
    c.spRefresh = spRotTo;
    pushCmd("{\"cmd\":\"sprefresh\",\"t\":\"" + spRotTo + "\"}");
  } else spRotFrom = "";
  bool configured = c.spClientId.length() && c.spRefresh.length();
  {
    Lock l;
    D.sp.configured = configured;
    if (!configured) { D.sp.active = false; D.sp.err = SPERR_NONE; }
  }
  if (!configured) { spToken = ""; spDead = ""; return; }
  if (spOwner.length() && spOwner != c.spRefresh) { spToken = ""; spOwner = ""; spHoldMs = 0; spFails = 0; }  // ricollegato
  if (spDead.length()) {
    if (spDead == c.spClientId + "|" + c.spRefresh) return;  // serve l'utente
    spDead = ""; spHoldMs = 0; spFails = 0;
  }
  if (spHeld()) return;
  if ((!spToken.length() || millis() - spTokenAt >= spTokenLife) && !spRefreshToken(c)) return;

  const String base = "https://api.spotify.com/v1/me/player";
  if (flags & RQ_SP_PLAY) spCommand(c, "PUT", base + "/play");
  if (flags & RQ_SP_PAUSE) spCommand(c, "PUT", base + "/pause");
  if (flags & RQ_SP_NEXT) spCommand(c, "POST", base + "/next");
  if (flags & RQ_SP_PREV) spCommand(c, "POST", base + "/previous");
  if (!spToken.length()) return;
  if (flags & (RQ_SP_PLAY | RQ_SP_PAUSE | RQ_SP_NEXT | RQ_SP_PREV)) delay(400);

  JsonDocument filter;
  filter["is_playing"] = true; filter["progress_ms"] = true; filter["currently_playing_type"] = true;
  JsonObject fi = filter["item"].to<JsonObject>();
  fi["name"] = true; fi["uri"] = true; fi["duration_ms"] = true;
  fi["artists"][0]["name"] = true;
  for (JsonObject im : {fi["album"]["images"][0].to<JsonObject>(), fi["images"][0].to<JsonObject>(), fi["show"]["images"][0].to<JsonObject>()}) {
    im["url"] = true; im["width"] = true;
  }
  fi["show"]["name"] = true;
  JsonDocument doc(&spiAlloc);
  const String url0 = base + "?additional_types=track,episode";
  int code = getJson(url0, doc, &filter, "Authorization", "Bearer " + spToken);
  if (code == 401) {  // un solo rinnovo e un solo nuovo tentativo
    if (!spRefreshToken(c)) return;
    doc.clear();
    code = getJson(url0, doc, &filter, "Authorization", "Bearer " + spToken);
    if (code == 401) spToken = "";
  }
  if (code != 204 && code != 200) { spFail(spErrOf(code)); return; }
  spFails = 0;
  spHoldMs = 0;

  // Ogni campo ha un valore di riserva: item può mancare (pubblicità, sessione privata)
  JsonObjectConst item = doc["item"].as<JsonObjectConst>();
  String type = doc["currently_playing_type"] | "";
  bool ad = code == 200 && type == "ad";
  bool episode = type == "episode" || (type != "track" && !item["show"].isNull());
  bool active = ad || (code == 200 && type != "unknown" && !item.isNull());
  const char* title = ad ? "Spotify" : item["name"] | "";
  const char* artist = ad ? "Ad" : episode ? item["show"]["name"] | "" : item["artists"][0]["name"] | "";
  const char* url = "";
  if (active && !ad) {
    url = smallestImage(episode ? item["images"] : item["album"]["images"]);
    if (episode && !url[0]) url = smallestImage(item["show"]["images"]);
  }
  const char* uri = item["uri"] | "";
  int prog = doc["progress_ms"] | 0, dur = ad ? 0 : item["duration_ms"] | 0;

  static String coverUrl, failedUrl;  // copertina in D.sp.cover / ultima non riuscita
  static uint32_t failedAt = 0;
  bool same;  // stesso brano con la copertina già in memoria: niente download
  { Lock l; same = active && uri[0] && D.sp.hasCover && !strncmp(D.sp.uri, uri, sizeof(D.sp.uri) - 1); }
  bool want = url[0] && coverUrl != url && !same;
  bool wait = want && failedUrl == url && millis() - failedAt < 60000;  // riprova dopo un minuto
  {
    Lock l;
    SpotifyNow& s = D.sp;
    s.err = SPERR_NONE;
    s.online = true;
    s.active = active;
    s.playing = active && (doc["is_playing"] | false);
    s.at = millis();
    if (active) {
      s.prog = max(prog, 0); s.dur = max(dur, 0);
      strlcpy(s.uri, uri, sizeof(s.uri));
      utf8Copy(s.title, title, sizeof(s.title));
      utf8Copy(s.artist, artist, sizeof(s.artist));
      sanitizeText(title, s.ledTitle, sizeof(s.ledTitle), true, episode ? "Audio" : "Track");
      sanitizeText(artist, s.ledArtist, sizeof(s.ledArtist), false, episode ? "Podcast" : "Audio");
      for (char* p = s.ledArtist; *p; p++) *p = toupper(*p);
      strlcpy(s.img, strlen(url) < sizeof(s.img) ? url : "", sizeof(s.img));
      // durante il download resta la copertina precedente; senza immagine subito il vinile
      if (!url[0] || wait) { s.hasCover = false; coverUrl = ""; }
    }
  }
  if (!want || wait) return;
  static uint16_t fresh[COVER * COVER];
  bool ok = downloadCover(url, fresh);
  Lock l;
  if (ok) { memcpy(D.sp.cover, fresh, sizeof(fresh)); coverUrl = url; failedUrl = ""; }
  else { coverUrl = ""; failedUrl = url; failedAt = millis(); }
  D.sp.hasCover = ok;
}

// ogni quanto chiedere cosa suona
static uint32_t spPollMs() {
  Lock l;
  return D.sp.state == SPOTIFY_PLAYING ? 4000 : D.sp.state == SPOTIFY_PAUSED_GRACE ? 6000 : 13000;
}

static void sendNtfy() {
  Ntfy n;
  {
    Lock l;
    if (ntfyQ.empty()) return;
    n = ntfyQ.front();
    ntfyQ.erase(ntfyQ.begin());
  }
  String topic;
  { Lock l; topic = cfg.ntfyTopic; }
  if (!topic.length()) return;
  WiFiClientSecure cli;
  HTTPClient http;
  openClient(cli, http);
  if (!http.begin(cli, "https://ntfy.sh/" + topic)) return;
  http.addHeader("Title", n.title);
  http.addHeader("Tags", n.tags);
  http.POST(n.body);
  http.end();
}

// ------------------------------------------------------------------ task
static void fetchTask(void*) {
  uint32_t tFl = 0, tMetar = 0, tWx = 0, tSl = 0, tFids = 0, tFx = 0, tSp = 0, tWatch = 0;
  bool first = false, online = false;
  esp_task_wdt_add(nullptr);
  for (;;) {
    esp_task_wdt_reset();
    if (WiFi.status() != WL_CONNECTED || ui.apMode) { online = false; boPlanes.ok(); boHexdb.ok(); delay(1000); continue; }
    uint32_t now = millis();
    if (!online) {
      // appena connessi: una richiesta alla volta, distanziate, per non sommare i picchi di memoria e corrente
      online = true;
      auto in = [&](uint32_t every, uint32_t wait) { return now - every + wait + random(1000); };
      tFl = in(8000, 1500); tWatch = in(10000, 3000); tSp = in(13000, 4500); tSl = in(30000, 6500);
      tMetar = in(600000, 9000); tWx = in(600000, 11500); tFids = in(120000, 14000); tFx = in(3600000, 17000);
    }
    Config c;
    { Lock l; c = cfg; }
    uint32_t flags = reqFlags;
    reqFlags = 0;
    if (flags & RQ_ALL) { tFl = tMetar = tWx = tSl = tFids = tFx = tSp = tWatch = 0; first = true; }
    if (flags & RQ_FLIGHTS) tFl = 0;
    if (flags & RQ_WATCH) tWatch = 0;

    if (flags & (RQ_SP_PLAY | RQ_SP_PAUSE | RQ_SP_NEXT | RQ_SP_PREV)) { fetchSpotify(c, flags); tSp = millis(); }

    if (first || now - tFl > 8000) { tFl = now; fetchFlights(c); }
    String wcs;
    { Lock l; if (D.watch.on) wcs = D.watch.cs; }
    if (wcs.length() && (first || now - tWatch > 10000)) { tWatch = now; fetchWatch(c, wcs); }
    if (first || millis() - tSp >= spPollMs()) { tSp = millis(); fetchSpotify(c, 0); }
    if (first || now - tSl > 30000) { tSl = now; fetchSL(c); }
    if (first || now - tMetar > 600000) { tMetar = now; fetchMetar(c); }
    if (first || now - tWx > 600000) { tWx = now; fetchWeather(c); }
    if (first || now - tFids > 120000) { tFids = now; fetchFids(c); }
    if (first || now - tFx > 3600000) { tFx = now; fetchFx(); }
    sendNtfy();
    first = false;
    for (int i = 0; i < 20 && !reqFlags; i++) delay(50);
  }
}

void fetchBegin() {
  xTaskCreatePinnedToCore(fetchTask, "fetch", 20000, nullptr, 1, nullptr, 0);
}
