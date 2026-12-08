#include "app.h"
#include <Wire.h>
#include <Adafruit_VEML7700.h>
#include <Adafruit_LIS3DH.h>
#include <Adafruit_NeoPixel.h>

#define PIN_UP 6
#define PIN_DOWN 7
#define PIN_NEOPIXEL 4

static Adafruit_VEML7700 veml;
static Adafruit_LIS3DH lis;
static Adafruit_NeoPixel px(1, PIN_NEOPIXEL, NEO_GRB + NEO_KHZ800);
static bool hasVeml = false, hasLis = false;
static uint32_t ledColor = 0xFFFFFFFF;

void statusLed(uint32_t c) {
  if (c == ledColor) return;
  ledColor = c;
  // alone discreto sul muro: luminosità bassa
  px.setPixelColor(0, px.Color(((c >> 16) & 255) / 6, ((c >> 8) & 255) / 6, (c & 255) / 6));
  px.show();
}

void hwBegin() {
  pinMode(PIN_UP, INPUT_PULLUP);
  pinMode(PIN_DOWN, INPUT_PULLUP);
  px.begin();
  statusLed(0x0000FF);
  Wire.begin();
  hasVeml = veml.begin();
  if (hasVeml) {
    veml.setGain(VEML7700_GAIN_1);
    veml.setIntegrationTime(VEML7700_IT_100MS);
  }
  hasLis = lis.begin(0x19);
  if (hasLis) {
    lis.setRange(LIS3DH_RANGE_2_G);
    lis.setClick(2, 60);  // singolo + doppio tocco
  }
  Serial.printf("VEML7700:%d LIS3DH:%d\n", hasVeml, hasLis);
}

// ----------------------------------------------------------------- tasti
struct Btn { int pin; bool down = false; uint32_t since = 0; bool longDone = false; };
static Btn bUp{PIN_UP}, bDn{PIN_DOWN};
static bool comboDone = false;
static uint32_t comboSince = 0;

static void cmd(const char* json) { pushCmd(json); }

static void buttonEvent(bool isUp, bool isLong) {
  // con il pannello capovolto i tasti si invertono
  if (cfg.rotate180) isUp = !isUp;
  if (ui.game.length() && !isLong) { gameKey(isUp ? "a" : "down"); return; }
  if (!isLong) cmd(isUp ? "{\"cmd\":\"next\"}" : "{\"cmd\":\"prev\"}");
  else if (isUp) cmd(ui.pinned ? "{\"cmd\":\"pin\",\"on\":false}" : "{\"cmd\":\"pin\",\"on\":true}");
  else cmd(ui.power ? "{\"cmd\":\"power\",\"on\":false}" : "{\"cmd\":\"power\",\"on\":true}");
}

static void pollButtons(uint32_t now) {
  bool u = digitalRead(PIN_UP) == LOW, d = digitalRead(PIN_DOWN) == LOW;
  // entrambi premuti: refresh; tenuti 5 s: modalità setup (hotspot)
  if (u && d) {
    if (!comboSince) comboSince = now;
    if (!comboDone && now - comboSince > 300) { comboDone = true; cmd("{\"cmd\":\"refresh\"}"); showMessage("REFRESH", 0x00C8FF, "static", 2); }
    if (comboDone && now - comboSince > 5000 && !ui.apMode) { cmd("{\"cmd\":\"setup\"}"); comboSince = now + 600000; }
    bUp.down = bDn.down = true; bUp.longDone = bDn.longDone = true;
    return;
  }
  if (!u && !d) { comboSince = 0; comboDone = false; }
  for (Btn* b : {&bUp, &bDn}) {
    bool p = (b == &bUp) ? u : d;
    if (p && !b->down) { b->down = true; b->since = now; b->longDone = false; }
    else if (p && b->down && !b->longDone && now - b->since > 800) { b->longDone = true; buttonEvent(b == &bUp, true); }
    else if (!p && b->down) {
      b->down = false;
      if (!b->longDone && now - b->since > 30 && !comboDone) buttonEvent(b == &bUp, false);
    }
  }
}

// --------------------------------------------------------------- sensori
static uint32_t lastLux = 0, lastAcc = 0;
static int flipVotes = 0;

void hwLoop(uint32_t now) {
  pollButtons(now);
  if (hasVeml && now - lastLux > 500) {
    lastLux = now;
    float l = veml.readLux(VEML_LUX_AUTO);
    if (l >= 0) ui.lux = (ui.lux < 0) ? l : ui.lux * 0.7f + l * 0.3f;
  }
  if (hasLis && now - lastAcc > 100) {
    lastAcc = now;
    uint8_t click = lis.getClick();
    if (cfg.tap && (click & 0x30)) {
      if (click & 0x20) pushCmd("{\"cmd\":\"wake\"}");      // doppio tocco: risveglia
      else if (click & 0x10) pushCmd("{\"cmd\":\"next\"}");  // tocco singolo: vista successiva
    }
    if (cfg.autoRotate) {
      sensors_event_t e;
      lis.getEvent(&e);
      // asse Y del sensore lungo l'altezza del pannello: il segno dice se è capovolto
      bool flipped = e.acceleration.y > 4.0f;
      bool upright = e.acceleration.y < -4.0f;
      if ((flipped && !cfg.rotate180) || (upright && cfg.rotate180)) flipVotes++; else flipVotes = 0;
      if (flipVotes > 15) { cfg.rotate180 = !cfg.rotate180; flipVotes = 0; cfgSave(); }
    }
  }
}
