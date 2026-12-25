#include "app.h"
#include <Preferences.h>
#include <math.h>

Config cfg;
static Preferences prefs;

static const int CONFIG_VERSION = 1;
void cfgToJson(JsonObject o, bool secrets) {
  o["configVersion"] = CONFIG_VERSION;
  o["name"] = cfg.name; o["lat"] = cfg.lat; o["lon"] = cfg.lon; o["place"] = cfg.place;
  o["radiusKm"] = cfg.radiusKm; o["altMin"] = cfg.altMin; o["altMax"] = cfg.altMax;
  o["priority"] = cfg.priority; o["favAirlines"] = cfg.favAirlines; o["favFlights"] = cfg.favFlights;
  o["rareTypes"] = cfg.rareTypes; o["bri"] = cfg.bri; o["autoDim"] = cfg.autoDim; o["nightLux"] = cfg.nightLux;
  o["nightMode"] = cfg.nightMode; o["nightEnabled"] = cfg.nightEnabled; o["nightStart"] = cfg.nightStart; o["nightEnd"] = cfg.nightEnd;
  o["nightBrightness"] = cfg.nightBrightness; o["nightSuppressFlights"] = cfg.nightSuppressFlights; o["autoRotate"] = cfg.autoRotate; o["rotate180"] = cfg.rotate180; o["tap"] = cfg.tap;
  o["metarIds"] = cfg.metarIds; o["fidsAirport"] = cfg.fidsAirport;
  o["slSiteId"] = cfg.slSiteId; o["slSiteName"] = cfg.slSiteName; o["spClientId"] = cfg.spClientId;
  o["tz"] = cfg.tz; o["views"] = cfg.views; o["dwell"] = cfg.dwell; o["flightCardSec"] = cfg.flightCardSec; o["flightCooldownSec"] = cfg.flightCooldownSec; o["flightDedupeSec"] = cfg.flightDedupeSec; o["arcadeIdleTimeoutSec"] = cfg.arcadeIdleTimeoutSec; o["spotifyPriorityMode"] = cfg.spotifyPriorityMode; o["spotifyAltTrackSec"] = cfg.spotifyAltTrackSec; o["spotifyAltAmbientSec"] = cfg.spotifyAltAmbientSec; o["spotifyPauseGraceSec"] = cfg.spotifyPauseGraceSec; o["autoCycle"] = cfg.autoCycle;
  o["ntfyTopic"] = cfg.ntfyTopic; o["alertEmergency"] = cfg.alertEmergency; o["alertRare"] = cfg.alertRare;
  o["alertFav"] = cfg.alertFav; o["fx"] = cfg.fx; o["lavaPal"] = cfg.lavaPal;
  o["mqttOn"] = cfg.mqttOn; o["mqttHost"] = cfg.mqttHost; o["mqttPort"] = cfg.mqttPort;
  o["mqttUser"] = cfg.mqttUser; o["mqttBase"] = cfg.mqttBase;
  // array salvati come testo JSON
  JsonDocument tmp;
  if (!deserializeJson(tmp, cfg.schedule)) o["schedule"] = tmp; else o["schedule"].to<JsonArray>();
  JsonDocument tmp2;
  if (!deserializeJson(tmp2, cfg.countdowns)) o["countdowns"] = tmp2; else o["countdowns"].to<JsonArray>();
  JsonDocument tmp3;
  if (!deserializeJson(tmp3, cfg.msgs)) o["msgs"] = tmp3; else o["msgs"].to<JsonArray>();
  if (secrets) {
    o["swedaviaKey"] = cfg.swedaviaKey; o["spRefresh"] = cfg.spRefresh; o["mqttPass"] = cfg.mqttPass;
  } else {
    o["hasSwedaviaKey"] = cfg.swedaviaKey.length() > 0;
    o["spotifyLinked"] = cfg.spRefresh.length() > 0 && cfg.spClientId.length() > 0;
    o["hasMqttPass"] = cfg.mqttPass.length() > 0;
    o["mqttConnected"] = mqttConnected();
  }
}

// un valore del tipo sbagliato non tocca quello in uso (all'avvio: il predefinito)
static bool fits(JsonVariantConst v, const int&) { return v.is<float>(); }
static bool fits(JsonVariantConst v, const float&) { return v.is<float>(); }
static bool fits(JsonVariantConst v, const bool&) { return v.is<bool>(); }
static bool fits(JsonVariantConst v, const String&) { return v.is<const char*>(); }

template <typename T>
static bool setIf(JsonObjectConst o, const char* k, T& dst) {
  if (!fits(o[k], dst)) return false;
  T v = o[k].as<T>();
  if (v == dst) return false;
  dst = v;
  return true;
}
static bool setArr(JsonObjectConst o, const char* k, String& dst) {
  if (o[k].isNull()) return false;
  String s;
  if (o[k].is<const char*>()) s = o[k].as<String>(); else serializeJson(o[k], s);
  if (s == dst) return false;
  JsonDocument check;
  if (deserializeJson(check, s) || !check.is<JsonArray>()) return false;
  dst = s;
  return true;
}

int parseHHMM(const String& s) {
  int c = s.indexOf(':');
  if (c < 1 || c > 2 || (int)s.length() != c + 3) return -1;
  for (int i = 0; i < (int)s.length(); i++) if (i != c && !isdigit(s[i])) return -1;
  int h = s.substring(0, c).toInt(), m = s.substring(c + 1).toInt();
  return h < 24 && m < 60 ? h * 60 + m : -1;
}
static void setTime(JsonObjectConst o, const char* k, String& dst) {
  String v = o[k] | "";
  if (parseHHMM(v) >= 0) dst = v;  // un orario non valido non sostituisce quello buono
}

bool cfgFromJson(JsonObjectConst o) {
  bool data = false;
  setIf(o, "name", cfg.name);
  data |= setIf(o, "lat", cfg.lat); data |= setIf(o, "lon", cfg.lon);
  setIf(o, "place", cfg.place);
  data |= setIf(o, "radiusKm", cfg.radiusKm); data |= setIf(o, "altMin", cfg.altMin); data |= setIf(o, "altMax", cfg.altMax);
  setIf(o, "priority", cfg.priority); setIf(o, "favAirlines", cfg.favAirlines); setIf(o, "favFlights", cfg.favFlights);
  setIf(o, "rareTypes", cfg.rareTypes);
  setIf(o, "bri", cfg.bri); setIf(o, "autoDim", cfg.autoDim); setIf(o, "nightLux", cfg.nightLux);
  setIf(o, "nightEnabled", cfg.nightEnabled); setTime(o, "nightStart", cfg.nightStart); setTime(o, "nightEnd", cfg.nightEnd);
  setIf(o, "nightBrightness", cfg.nightBrightness); setIf(o, "nightSuppressFlights", cfg.nightSuppressFlights);
  setIf(o, "nightMode", cfg.nightMode); setIf(o, "autoRotate", cfg.autoRotate); setIf(o, "rotate180", cfg.rotate180);
  setIf(o, "tap", cfg.tap);
  data |= setIf(o, "metarIds", cfg.metarIds); data |= setIf(o, "fidsAirport", cfg.fidsAirport);
  data |= setIf(o, "swedaviaKey", cfg.swedaviaKey);
  data |= setIf(o, "slSiteId", cfg.slSiteId); setIf(o, "slSiteName", cfg.slSiteName);
  data |= setIf(o, "spClientId", cfg.spClientId); data |= setIf(o, "spRefresh", cfg.spRefresh);
  if (setIf(o, "tz", cfg.tz)) configTzTime(cfg.tz.c_str(), "pool.ntp.org", "time.google.com");
  setIf(o, "views", cfg.views); setIf(o, "dwell", cfg.dwell); setIf(o, "flightCardSec", cfg.flightCardSec); setIf(o, "flightCooldownSec", cfg.flightCooldownSec); setIf(o, "flightDedupeSec", cfg.flightDedupeSec); setIf(o, "arcadeIdleTimeoutSec", cfg.arcadeIdleTimeoutSec); setIf(o, "spotifyPriorityMode", cfg.spotifyPriorityMode); setIf(o, "spotifyAltTrackSec", cfg.spotifyAltTrackSec); setIf(o, "spotifyAltAmbientSec", cfg.spotifyAltAmbientSec); setIf(o, "spotifyPauseGraceSec", cfg.spotifyPauseGraceSec); setIf(o, "autoCycle", cfg.autoCycle);
  setIf(o, "ntfyTopic", cfg.ntfyTopic); setIf(o, "alertEmergency", cfg.alertEmergency);
  setIf(o, "alertRare", cfg.alertRare); setIf(o, "alertFav", cfg.alertFav);
  setIf(o, "fx", cfg.fx); setIf(o, "lavaPal", cfg.lavaPal);
  bool mq = false;
  mq |= setIf(o, "mqttOn", cfg.mqttOn); mq |= setIf(o, "mqttHost", cfg.mqttHost); mq |= setIf(o, "mqttPort", cfg.mqttPort);
  mq |= setIf(o, "mqttUser", cfg.mqttUser); mq |= setIf(o, "mqttPass", cfg.mqttPass); mq |= setIf(o, "mqttBase", cfg.mqttBase);
  if (mq) mqttCfgDirty = true;
  setArr(o, "schedule", cfg.schedule); setArr(o, "countdowns", cfg.countdowns); setArr(o, "msgs", cfg.msgs);
  cfg.bri = constrain(cfg.bri, 1, 100);
  cfg.nightBrightness = constrain(cfg.nightBrightness, 10, 40);
  cfg.dwell = constrain(cfg.dwell, 4, 600);
  cfg.flightCardSec = constrain(cfg.flightCardSec, 15, 300);
  cfg.spotifyPauseGraceSec = cfg.spotifyPauseGraceSec <= 0 ? 0 : constrain(cfg.spotifyPauseGraceSec, 30, 300);
  if (cfg.spotifyPriorityMode != "alternate") cfg.spotifyPriorityMode = "sticky";
  cfg.spotifyAltTrackSec = constrain(cfg.spotifyAltTrackSec, 10, 600);
  cfg.spotifyAltAmbientSec = constrain(cfg.spotifyAltAmbientSec, 10, 600);
  cfg.arcadeIdleTimeoutSec = constrain(cfg.arcadeIdleTimeoutSec, 15, 180);
  cfg.flightCooldownSec = constrain(cfg.flightCooldownSec, 0, 900);
  cfg.flightDedupeSec = constrain(cfg.flightDedupeSec, 60, 7200);
  cfg.radiusKm = constrain(cfg.radiusKm, 1, 50);
  cfg.altMin = constrain(cfg.altMin, 0, 60000);
  cfg.altMax = constrain(cfg.altMax, 0, 60000);
  if (cfg.altMin > cfg.altMax) std::swap(cfg.altMin, cfg.altMax);
  cfg.lat = constrain(cfg.lat, -90.0f, 90.0f);
  cfg.lon = constrain(cfg.lon, -180.0f, 180.0f);
  cfg.nightLux = constrain(cfg.nightLux, 0, 1000);
  cfg.lavaPal = constrain(cfg.lavaPal, 0, 3);
  if (cfg.fx != fxName(cfg.fx)) cfg.fx = String(fxName(cfg.fx));   // scene sostituite: dal nome vecchio a quello nuovo
  cfg.mqttPort = constrain(cfg.mqttPort, 1, 65535);
  if (cfg.nightMode != "off" && cfg.nightMode != "none") cfg.nightMode = "red";
  if (!listHas("nearest,lowest,cycle,favorites", cfg.priority.c_str())) cfg.priority = "nearest";
  if (!cfg.tz.length()) cfg.tz = Config().tz;
  return data;
}

void cfgLoad() {
  prefs.begin("leo01", true);
  String s = prefs.getString("cfg", "");
  prefs.end();
  if (s.length()) {
    JsonDocument d;
    if (!deserializeJson(d, s)) cfgFromJson(d.as<JsonObjectConst>());
    else Serial.println("[cfg] testo illeggibile: valori predefiniti");
  }
  cfgSave();  // riscrive solo se qualcosa mancava o è stato corretto
}

void cfgSave() {
  JsonDocument d;
  cfgToJson(d.to<JsonObject>(), true);
  String s;
  serializeJson(d, s);
  prefs.begin("leo01", false);
  // la flash si consuma: si scrive solo ciò che è cambiato
  if (prefs.getString("cfg", "") != s && !prefs.putString("cfg", s)) Serial.printf("[cfg] salvataggio fallito (%u byte)\n", s.length());
  prefs.end();
  mqttCfgPublish = true;
}

void wifiCredsSave(const String& ssid, const String& pass) {
  prefs.begin("wifi", false);
  prefs.putString("ssid", ssid);
  prefs.putString("pass", pass);
  prefs.end();
}
void wifiCredsLoad(String& ssid, String& pass) {
  prefs.begin("wifi", true);
  ssid = prefs.getString("ssid", "");
  pass = prefs.getString("pass", "");
  prefs.end();
}

// ------------------------------------------------------------------ util
uint16_t dim565(uint16_t c, uint8_t f) {
  return rgb(r565(c) * f / 255, g565(c) * f / 255, b565(c) * f / 255);
}
uint16_t hsv565(uint8_t h, uint8_t s, uint8_t v) {
  uint8_t region = h / 43, rem = (h - region * 43) * 6;
  uint8_t p = (v * (255 - s)) >> 8, q = (v * (255 - ((s * rem) >> 8))) >> 8, t = (v * (255 - ((s * (255 - rem)) >> 8))) >> 8;
  switch (region) {
    case 0: return rgb(v, t, p);
    case 1: return rgb(q, v, p);
    case 2: return rgb(p, v, t);
    case 3: return rgb(p, q, v);
    case 4: return rgb(t, p, v);
    default: return rgb(v, p, q);
  }
}
uint32_t parseHexColor(const String& s, uint32_t def) {
  if (s.length() < 6) return def;
  const char* p = s.c_str();
  if (*p == '#') p++;
  return strtoul(p, nullptr, 16) & 0xFFFFFF;
}

float distKm(float lat1, float lon1, float lat2, float lon2) {
  const float R = 6371.0f, d2r = PI / 180.0f;
  float dlat = (lat2 - lat1) * d2r, dlon = (lon2 - lon1) * d2r;
  float a = sinf(dlat / 2) * sinf(dlat / 2) + cosf(lat1 * d2r) * cosf(lat2 * d2r) * sinf(dlon / 2) * sinf(dlon / 2);
  return R * 2 * atan2f(sqrtf(a), sqrtf(1 - a));
}
int bearingDeg(float lat1, float lon1, float lat2, float lon2) {
  const float d2r = PI / 180.0f;
  float y = sinf((lon2 - lon1) * d2r) * cosf(lat2 * d2r);
  float x = cosf(lat1 * d2r) * sinf(lat2 * d2r) - sinf(lat1 * d2r) * cosf(lat2 * d2r) * cosf((lon2 - lon1) * d2r);
  int b = (int)(atan2f(y, x) / d2r);
  return (b + 360) % 360;
}
const char* cardinal(int deg) {
  static const char* N[] = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
  return N[((deg + 22) % 360) / 45];
}

String upper(const String& s) { String r = s; r.toUpperCase(); return r; }

bool listHas(const String& csv, const char* item) {
  if (!item || !*item) return false;
  int n = strlen(item), start = 0;
  while (start <= (int)csv.length()) {
    int end = csv.indexOf(',', start);
    if (end < 0) end = csv.length();
    String t = csv.substring(start, end);
    t.trim();
    if ((int)t.length() == n && t.equalsIgnoreCase(item)) return true;
    start = end + 1;
  }
  return false;
}

// UTF-8 -> codepage 437 del font integrato (lettere svedesi e italiane)
String utf8ToCp437(const String& s) {
  String out;
  for (int i = 0; i < (int)s.length(); i++) {
    uint8_t c = s[i];
    if (c < 0x80) { out += (char)c; continue; }
    uint32_t cp = 0; int extra = 0;
    if ((c & 0xE0) == 0xC0) { cp = c & 0x1F; extra = 1; }
    else if ((c & 0xF0) == 0xE0) { cp = c & 0x0F; extra = 2; }
    else if ((c & 0xF8) == 0xF0) { cp = c & 0x07; extra = 3; }
    for (int k = 0; k < extra && i + 1 < (int)s.length(); k++) cp = (cp << 6) | (s[++i] & 0x3F);
    char m = '?';
    switch (cp) {
      case 0xE5: m = 0x86; break; case 0xC5: m = 0x8F; break;  // å Å
      case 0xE4: m = 0x84; break; case 0xC4: m = 0x8E; break;  // ä Ä
      case 0xF6: m = 0x94; break; case 0xD6: m = 0x99; break;  // ö Ö
      case 0xFC: m = 0x81; break; case 0xDC: m = 0x9A; break;  // ü Ü
      case 0xE9: m = 0x82; break; case 0xC9: m = 0x90; break;  // é É
      case 0xE8: m = 0x8A; break; case 0xE0: m = 0x85; break;  // è à
      case 0xEC: m = 0x8D; break; case 0xF2: m = 0x95; break;  // ì ò
      case 0xF9: m = 0x97; break; case 0xE7: m = 0x87; break;  // ù ç
      case 0xF1: m = 0xA4; break; case 0xD1: m = 0xA5; break;  // ñ Ñ
      case 0xE6: m = 0x91; break; case 0xC6: m = 0x92; break;  // æ Æ
      case 0xF8: m = 0xED; break; case 0xD8: m = 0xED; break;  // ø Ø (approssimato)
      case 0xDF: m = 0xE1; break;                              // ß
      case 0xB0: m = 0xF8; break;                              // °
      case 0x2764: case 0x2665: m = 0x03; break;               // cuore
      case 0x2708: m = 0x1A; break;                            // aereo -> freccia
      case 0x2019: case 0x2018: m = '\''; break;
      case 0x201C: case 0x201D: m = '"'; break;
      case 0x2013: case 0x2014: m = '-'; break;
      default: m = (cp >= 0x1F300) ? '*' : '?';
    }
    out += m;
  }
  return out;
}
