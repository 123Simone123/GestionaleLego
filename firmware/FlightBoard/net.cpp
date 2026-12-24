// Wi-Fi, hotspot di configurazione, server HTTP + WebSocket, mDNS, OTA
#include "app.h"
#include <WiFi.h>
#include <ESPmDNS.h>
#include <DNSServer.h>
#include <ArduinoOTA.h>
#include <Update.h>
#include <ESPAsyncWebServer.h>
#include <esp_heap_caps.h>

static AsyncWebServer server(80);
static AsyncWebSocket ws("/ws");
static DNSServer dns;
String ipStr = "";
uint16_t* pxCanvas = nullptr;
uint16_t* pxUpload = nullptr;
volatile bool pxUploadReady = false;

// ------------------------------------------------------- coda comandi
static std::vector<String> cmdQ;
static SemaphoreHandle_t qmux;
void pushCmd(const String& json) {
  xSemaphoreTake(qmux, portMAX_DELAY);
  if (cmdQ.size() < 64) cmdQ.push_back(json);
  xSemaphoreGive(qmux);
}
bool popCmd(String& out) {
  xSemaphoreTake(qmux, portMAX_DELAY);
  bool ok = !cmdQ.empty();
  if (ok) { out = cmdQ.front(); cmdQ.erase(cmdQ.begin()); }
  xSemaphoreGive(qmux);
  return ok;
}

// ------------------------------------------------------------ WebSocket
static String stateCache = "{}";
static SemaphoreHandle_t smux;

int wsClients() { return ws.count(); }
String stateSnapshot() {
  xSemaphoreTake(smux, portMAX_DELAY);
  String s = stateCache;
  xSemaphoreGive(smux);
  return s;
}
void wsPushState(const String& json) {
  xSemaphoreTake(smux, portMAX_DELAY);
  stateCache = json;
  xSemaphoreGive(smux);
  if (ws.count() && ws.availableForWriteAll()) ws.textAll(json);
}
void wsPushFrame(const uint16_t* buf) {
  if (ws.count() && ws.availableForWriteAll()) ws.binaryAll((const uint8_t*)buf, MW * MH * 2);
}
void wsPushAlert(const String& title, const String& body) {
  JsonDocument d;
  d["type"] = "alert"; d["title"] = title; d["body"] = body;
  String s; serializeJson(d, s);
  if (ws.count()) ws.textAll(s);
  mqttAlert(s);
}

static uint8_t* wsBin = nullptr;
static void onWs(AsyncWebSocket*, AsyncWebSocketClient* client, AwsEventType type, void* arg, uint8_t* data, size_t len) {
  if (type == WS_EVT_CONNECT) {
    xSemaphoreTake(smux, portMAX_DELAY);
    String s = stateCache;
    xSemaphoreGive(smux);
    client->text(s);
    return;
  }
  if (type != WS_EVT_DATA) return;
  AwsFrameInfo* info = (AwsFrameInfo*)arg;
  if (info->opcode == WS_TEXT || (info->message_opcode == WS_TEXT && info->num > 0)) {
    if (info->final && info->index == 0 && info->len == len) {
      String s((const char*)data, len);
      pushCmd(s);
    }
  } else if (info->message_opcode == WS_BINARY || info->opcode == WS_BINARY) {
    // tela completa 64x32 RGB565 (4096 byte), anche spezzata in più frame
    if (info->len != MW * MH * 2) return;
    if (info->index + len > (size_t)MW * MH * 2) return;
    memcpy(wsBin + info->index, data, len);
    if (info->final && info->index + len == info->len) {
      memcpy(pxUpload, wsBin, MW * MH * 2);
      pxUploadReady = true;
    }
  }
}

// ------------------------------------------------------- pagine HTML
static const char SETUP_HTML[] PROGMEM = R"HTML(<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1">
<title>LEO-01 Setup</title><style>body{background:#0b0f17;color:#dfe6f0;font-family:monospace;padding:20px}input,select,button{width:100%;padding:12px;margin:6px 0;border-radius:10px;border:1px solid #2a3446;background:#121826;color:#fff;font-family:monospace}
button{background:#5ac8fa;color:#001;font-weight:bold}h2{color:#5ac8fa}</style></head><body>
<h2>LEO-01 // MATRIX OS</h2><p>Collega il display al Wi-Fi di casa (2.4 GHz).</p>
<form method=POST action=/wifi><select name=ssid id=s>%OPTS%</select><input name=ssid2 placeholder="...oppure scrivi il nome della rete">
<input name=pass type=password placeholder=Password><button>SALVA E RIAVVIA</button></form></body></html>)HTML";

static const char HOME_HTML[] PROGMEM = R"HTML(<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1">
<title>LEO-01</title><style>body{background:#0b0f17;color:#dfe6f0;font-family:monospace;padding:20px}a,button,input{display:block;margin:10px 0;color:#5ac8fa}
button{padding:12px;border-radius:10px;border:0;background:#5ac8fa;color:#001;font-weight:bold;width:100%}</style></head><body>
<h2>LEO-01 // MATRIX OS</h2><p>Firmware %FW% &middot; IP %IP%</p><p>Usa l'app Android per controllare il display.</p>
<a href=/api/state>Stato (JSON)</a><h3>Aggiornamento firmware</h3>
<form method=POST action=/update enctype=multipart/form-data><input type=file name=fw accept=.bin><button>CARICA FIRMWARE</button></form></body></html>)HTML";

static String setupPage() {
  String opts;
  int n = WiFi.scanComplete();
  if (n == WIFI_SCAN_FAILED) { WiFi.scanNetworks(true); n = 0; }
  for (int i = 0; i < n; i++) {
    String s = WiFi.SSID(i);
    s.replace("<", "&lt;");
    opts += "<option>" + s + "</option>";
  }
  if (n > 0) { WiFi.scanDelete(); WiFi.scanNetworks(true); }
  String p = FPSTR(SETUP_HTML);
  p.replace("%OPTS%", opts);
  return p;
}

static void jsonBody(AsyncWebServerRequest* req, uint8_t* data, size_t len, size_t index, size_t total) {
  // accumula il corpo nella richiesta
  if (index == 0) req->_tempObject = calloc(1, total + 1);
  if (req->_tempObject && index + len <= total) memcpy((uint8_t*)req->_tempObject + index, data, len);
}
static String bodyOf(AsyncWebServerRequest* req) {
  return req->_tempObject ? String((const char*)req->_tempObject) : String("");
}

static bool updOk = false;
static void setupRoutes() {
  ws.onEvent(onWs);
  server.addHandler(&ws);

  server.on("/", HTTP_GET, [](AsyncWebServerRequest* r) {
    if (ui.apMode) { r->send(200, "text/html", setupPage()); return; }
    String p = FPSTR(HOME_HTML);
    p.replace("%FW%", FW_VERSION);
    p.replace("%IP%", ipStr);
    r->send(200, "text/html", p);
  });
  server.on("/wifi", HTTP_POST, [](AsyncWebServerRequest* r) {
    String ssid = r->hasParam("ssid2", true) ? r->getParam("ssid2", true)->value() : "";
    if (!ssid.length() && r->hasParam("ssid", true)) ssid = r->getParam("ssid", true)->value();
    String pass = r->hasParam("pass", true) ? r->getParam("pass", true)->value() : "";
    if (!ssid.length()) { r->send(400, "text/plain", "SSID mancante"); return; }
    wifiCredsSave(ssid, pass);
    r->send(200, "text/html", "<body style='background:#0b0f17;color:#5ac8fa;font-family:monospace;padding:20px'><h2>Salvato. Riavvio...</h2>");
    pushCmd("{\"cmd\":\"reboot\"}");
  });
  server.on("/api/state", HTTP_GET, [](AsyncWebServerRequest* r) {
    xSemaphoreTake(smux, portMAX_DELAY);
    String s = stateCache;
    xSemaphoreGive(smux);
    r->send(200, "application/json", s);
  });
  server.on("/api/config", HTTP_GET, [](AsyncWebServerRequest* r) {
    JsonDocument d;
    { Lock l; cfgToJson(d.to<JsonObject>(), false); }
    String s; serializeJson(d, s);
    r->send(200, "application/json", s);
  });
  server.on("/api/frame", HTTP_GET, [](AsyncWebServerRequest* r) {
    r->send(200, "application/octet-stream", (const uint8_t*)cv.getBuffer(), MW * MH * 2);
  });
  auto postJson = [](const char* wrap) {
    return [wrap](AsyncWebServerRequest* r) {
      String b = bodyOf(r);
      if (!b.length()) { r->send(400, "application/json", "{\"ok\":false}"); return; }
      if (wrap) {
        // /api/config -> {"cmd":"config","cfg":{...}}
        pushCmd(String("{\"cmd\":\"") + wrap + "\",\"cfg\":" + b + "}");
      } else pushCmd(b);
      r->send(200, "application/json", "{\"ok\":true}");
    };
  };
  server.on("/api/config", HTTP_POST, postJson("config"), nullptr, jsonBody);
  server.on("/api/cmd", HTTP_POST, postJson(nullptr), nullptr, jsonBody);
  // le credenziali Wi-Fi arrivano anche dall'app (in modalità hotspot): {"ssid":..,"pass":..,"lat":..,"lon":..}
  server.on("/api/wifi", HTTP_POST, [](AsyncWebServerRequest* r) {
    JsonDocument d;
    if (deserializeJson(d, bodyOf(r)) || !d["ssid"].is<const char*>()) { r->send(400, "application/json", "{\"ok\":false}"); return; }
    wifiCredsSave(d["ssid"].as<String>(), d["pass"] | "");
    if (!d["cfg"].isNull()) {
      String c; serializeJson(d["cfg"], c);
      pushCmd("{\"cmd\":\"config\",\"cfg\":" + c + "}");
    }
    r->send(200, "application/json", "{\"ok\":true}");
    pushCmd("{\"cmd\":\"reboot\",\"delay\":1500}");
  }, nullptr, jsonBody);
  server.on("/api/scan", HTTP_GET, [](AsyncWebServerRequest* r) {
    int n = WiFi.scanComplete();
    JsonDocument d;
    JsonArray a = d.to<JsonArray>();
    if (n == WIFI_SCAN_FAILED) WiFi.scanNetworks(true);
    for (int i = 0; i < n; i++) { JsonObject o = a.add<JsonObject>(); o["ssid"] = WiFi.SSID(i); o["rssi"] = WiFi.RSSI(i); }
    if (n >= 0) { WiFi.scanDelete(); WiFi.scanNetworks(true); }
    String s; serializeJson(d, s);
    r->send(200, "application/json", s);
  });
  // aggiornamento firmware via HTTP (dall'app o dal browser)
  server.on("/update", HTTP_POST,
    [](AsyncWebServerRequest* r) {
      AsyncWebServerResponse* res = r->beginResponse(updOk ? 200 : 500, "text/plain", updOk ? "OK, riavvio" : String("ERRORE ") + Update.errorString());
      res->addHeader("Connection", "close");
      r->send(res);
      if (updOk) pushCmd("{\"cmd\":\"reboot\",\"delay\":1200}");
    },
    [](AsyncWebServerRequest* r, const String& fn, size_t index, uint8_t* data, size_t len, bool final) {
      if (index == 0) {
        updOk = false;
        showMessage("UPDATE...", 0x00C8FF, "static", 120);
        Update.begin(UPDATE_SIZE_UNKNOWN);
      }
      if (Update.isRunning()) Update.write(data, len);
      if (final) updOk = Update.end(true);
    });
  server.onNotFound([](AsyncWebServerRequest* r) {
    if (ui.apMode) r->redirect("http://192.168.4.1/");
    else r->send(404, "text/plain", "not found");
  });
  DefaultHeaders::Instance().addHeader("Access-Control-Allow-Origin", "*");
}

// -------------------------------------------------------------- Wi-Fi
static void startAP() {
  ui.apMode = true;
  WiFi.disconnect();
  WiFi.mode(WIFI_AP_STA);
  String ap = "LEO-01-Setup";
  WiFi.softAP(ap.c_str());
  delay(200);
  dns.start(53, "*", WiFi.softAPIP());
  WiFi.scanNetworks(true);
  ipStr = WiFi.softAPIP().toString();
  showMessage("WIFI SETUP: LEO-01-SETUP  192.168.4.1", 0x00C8FF, "scroll", 0);
  statusLed(0xFF00FF);
}

void netBegin() {
  qmux = xSemaphoreCreateMutex();
  smux = xSemaphoreCreateMutex();
  pxCanvas = (uint16_t*)heap_caps_calloc(MW * MH, 2, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
  if (!pxCanvas) pxCanvas = (uint16_t*)calloc(MW * MH, 2);
  pxUpload = (uint16_t*)calloc(MW * MH, 2);
  wsBin = (uint8_t*)calloc(MW * MH, 2);

  String ssid, pass;
  wifiCredsLoad(ssid, pass);
  WiFi.setHostname("flightboard");
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(false);  // i tentativi li scandisce netLoop()
  // Con una rete già salvata non si aspetta e non si apre l'hotspot: il pannello parte subito
  // e la connessione arriva quando arriva. L'hotspot resta sui due tasti tenuti 5 secondi.
  if (ssid.length()) WiFi.begin(ssid.c_str(), pass.c_str());
  else startAP();
  setupRoutes();
  server.begin();
}

static uint32_t lastWifiCheck = 0, tryAt = 0;
static int tries = 0;
static bool wasUp = false, servicesUp = false;

// a ogni connessione riuscita
static void onWifiUp() {
  WiFi.setSleep(false);
  ipStr = WiFi.localIP().toString();
  configTzTime(cfg.tz.c_str(), "pool.ntp.org", "time.google.com");
  if (servicesUp) return;
  servicesUp = true;
  MDNS.begin("flightboard");
  MDNS.addService("http", "tcp", 80);
  MDNS.addService("leo01", "tcp", 80);
  ArduinoOTA.setHostname("flightboard");
  ArduinoOTA.onStart([]() { showMessage("OTA...", 0x00C8FF, "static", 300); });
  ArduinoOTA.begin();
  if (millis() < 60000) showMessage(ipStr, 0x28DC5A, "static", 6);  // solo se il router era già pronto
}

void netLoop() {
  if (ui.apMode) { dns.processNextRequest(); return; }
  if (servicesUp) ArduinoOTA.handle();
  uint32_t now = millis();
  if (now - lastWifiCheck <= 1000) return;
  lastWifiCheck = now;
  ws.cleanupClients();
  bool up = WiFi.status() == WL_CONNECTED;
  if (up && !wasUp) { tries = 0; onWifiUp(); }
  if (!up && wasUp) { tries = 0; tryAt = now; }
  wasUp = up;
  if (up) return;
  static const uint32_t WAIT[] = {10000, 30000, 60000};  // poi sempre ogni minuto
  if (now - tryAt >= WAIT[min(tries, 2)]) { tryAt = now; tries++; WiFi.reconnect(); }
}

void netStartSetup() { startAP(); }
