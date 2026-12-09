// Cloud MQTT (es. EMQX Cloud Serverless): comandi dall'app anche fuori casa.
// Argomenti sotto <base>/:
//   cmd     app -> display  comandi JSON identici a quelli del WebSocket
//   canvas  app -> display  tela pixel art 64x32 RGB565 (4096 byte)
//   online  display -> app  "1" / "0" (retained, con last will)
//   config  display -> app  configurazione senza segreti (retained)
//   state   display -> app  stato JSON, solo mentre un'app remota è aperta
//   frame   display -> app  anteprima 64x32 RGB565 a 1 fps, solo su richiesta
//   alert   display -> app  avvisi voli
#include "app.h"
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <PubSubClient.h>

volatile bool mqttCfgDirty = true;
volatile bool mqttCfgPublish = true;
static volatile bool connectedFlag = false;
static volatile uint32_t lastHello = 0, lastLive = 0;
static String base;
// avvisi: anche all'app remota (accodati dal loop principale)
static SemaphoreHandle_t alertMux = nullptr;
static std::vector<String> alertQ;
void mqttAlert(const String& json) {
  if (!connectedFlag || !alertMux) return;
  xSemaphoreTake(alertMux, portMAX_DELAY);
  if (alertQ.size() < 8) alertQ.push_back(json);
  xSemaphoreGive(alertMux);
}

bool mqttConnected() { return connectedFlag; }

static void onMsg(char* topic, byte* payload, unsigned int len) {
  String t = topic;
  if (t.endsWith("/canvas")) {
    if (len == MW * MH * 2 && pxUpload) {
      memcpy(pxUpload, payload, len);
      pxUploadReady = true;
    }
    lastHello = millis();
    return;
  }
  if (!t.endsWith("/cmd")) return;
  String s((const char*)payload, len);
  lastHello = millis();
  // "hello": l'app remota è aperta (pubblica lo stato); "live": vuole anche l'anteprima
  if (s.indexOf("\"hello\"") > 0) return;
  if (s.indexOf("\"live\"") > 0) { lastLive = millis(); return; }
  pushCmd(s);
}

static bool publishBig(PubSubClient& mq, const String& topic, const uint8_t* data, size_t len, bool retain) {
  if (!mq.beginPublish(topic.c_str(), len, retain)) return false;
  size_t off = 0;
  while (off < len) {
    size_t n = min((size_t)1024, len - off);
    if (mq.write(data + off, n) != n) return false;
    off += n;
  }
  return mq.endPublish();
}

static void publishConfig(PubSubClient& mq) {
  JsonDocument d;
  { Lock l; cfgToJson(d.to<JsonObject>(), false); }
  String s;
  serializeJson(d, s);
  publishBig(mq, base + "/config", (const uint8_t*)s.c_str(), s.length(), true);
}

static void mqttTask(void*) {
  WiFiClientSecure net;
  net.setInsecure();  // come le altre API: niente certificati da aggiornare a mano
  PubSubClient mq(net);
  mq.setBufferSize(5120);  // la tela pixel art (4096 byte) deve stare in un messaggio
  mq.setKeepAlive(30);
  mq.setSocketTimeout(8);
  mq.setCallback(onMsg);
  uint32_t nextTry = 0, backoff = 3000, tState = 0, tFrame = 0;
  String host, user, pass;
  int port = 8883;
  bool on = false;
  static uint8_t frame[MW * MH * 2];

  for (;;) {
    uint32_t now = millis();
    if (mqttCfgDirty) {
      mqttCfgDirty = false;
      { Lock l; on = cfg.mqttOn; host = cfg.mqttHost; port = cfg.mqttPort; user = cfg.mqttUser; pass = cfg.mqttPass; base = cfg.mqttBase; }
      host.trim(); base.trim();
      while (base.endsWith("/")) base.remove(base.length() - 1);
      if (mq.connected()) mq.disconnect();
      connectedFlag = false;
      nextTry = 0; backoff = 3000;
    }
    bool usable = on && host.length() && base.length() && !ui.apMode && WiFi.status() == WL_CONNECTED;
    if (!usable) {
      if (mq.connected()) mq.disconnect();
      connectedFlag = false;
      vTaskDelay(pdMS_TO_TICKS(1000));
      continue;
    }
    if (!mq.connected()) {
      connectedFlag = false;
      if ((int32_t)(now - nextTry) < 0) { vTaskDelay(pdMS_TO_TICKS(200)); continue; }
      mq.setServer(host.c_str(), port);
      String cid = "leo01-" + WiFi.macAddress();
      cid.replace(":", "");
      String will = base + "/online";
      bool ok = mq.connect(cid.c_str(), user.c_str(), pass.c_str(), will.c_str(), 1, true, "0");
      if (!ok) {
        Serial.printf("MQTT connect fallita (%d)\n", mq.state());
        nextTry = millis() + backoff;
        backoff = min<uint32_t>(backoff * 2, 120000);
        continue;
      }
      backoff = 3000;
      mq.publish(will.c_str(), "1", true);
      mq.subscribe((base + "/cmd").c_str(), 1);
      mq.subscribe((base + "/canvas").c_str(), 0);
      connectedFlag = true;
      mqttCfgPublish = true;
    }
    mq.loop();
    now = millis();
    if (mqttCfgPublish) { mqttCfgPublish = false; publishConfig(mq); }
    {
      std::vector<String> al;
      xSemaphoreTake(alertMux, portMAX_DELAY);
      al.swap(alertQ);
      xSemaphoreGive(alertMux);
      for (auto& a : al) mq.publish((base + "/alert").c_str(), a.c_str());
    }
    bool remote = lastHello && now - lastHello < 30000;
    if (remote && now - tState > 2000) {
      tState = now;
      String s = stateSnapshot();
      publishBig(mq, base + "/state", (const uint8_t*)s.c_str(), s.length(), false);
    }
    if (lastLive && now - lastLive < 20000 && now - tFrame > 1000) {
      tFrame = now;
      if (ui.screenOff) memset(frame, 0, sizeof(frame));
      else memcpy(frame, cv.getBuffer(), sizeof(frame));
      publishBig(mq, base + "/frame", frame, sizeof(frame), false);
    }
    vTaskDelay(pdMS_TO_TICKS(20));
  }
}

void mqttBegin() {
  alertMux = xSemaphoreCreateMutex();
  xTaskCreatePinnedToCore(mqttTask, "mqtt", 10240, nullptr, 1, nullptr, 0);
}
