// Screensaver ambientali e giochi
#include "app.h"
#include <esp_heap_caps.h>
#include <deque>

static void* pmalloc(size_t n) {
  void* p = heap_caps_calloc(1, n, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
  return p ? p : calloc(1, n);
}
static uint32_t lastT = 0;
static float frameDt(uint32_t now) {
  float dt = lastT ? (now - lastT) / 1000.0f : 0.03f;
  lastT = now;
  return constrain(dt, 0.0f, 0.1f);
}

// ------------------------------------------------------------------ fire
static uint8_t* heat = nullptr;
static uint16_t firePal[37];
static void fxFire(uint32_t) {
  if (!heat) {
    heat = (uint8_t*)pmalloc(MW * (MH + 1));
    for (int i = 0; i < 37; i++) {
      float f = i / 36.0f;
      uint8_t r = (uint8_t)constrain(f * 3.0f * 255, 0.0f, 255.0f);
      uint8_t g = (uint8_t)constrain((f - 0.33f) * 2.2f * 255, 0.0f, 255.0f);
      uint8_t b = (uint8_t)constrain((f - 0.8f) * 5.0f * 255, 0.0f, 255.0f);
      firePal[i] = rgb(r, g, b);
    }
  }
  if (!heat) return;
  for (int x = 0; x < MW; x++) heat[MH * MW + x] = random(100) < 85 ? 36 : 20 + random(16);
  for (int y = 1; y <= MH; y++)
    for (int x = 0; x < MW; x++) {
      int src = y * MW + x;
      int r = random(4);
      int dx = (x - (r & 1) + 1 + MW) % MW;
      int v = heat[src] - (r == 3 ? 2 : r > 0 ? 1 : 0);
      heat[(y - 1) * MW + dx] = v < 0 ? 0 : v;
    }
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) cv.drawPixel(x, y, firePal[heat[y * MW + x]]);
}

// ---------------------------------------------------------------- matrix
struct Drop { float y, v; uint8_t len; };
static Drop drops[MW];
static bool dropsInit = false;
static void fxMatrix(uint32_t now) {
  float dt = frameDt(now);
  if (!dropsInit) { dropsInit = true; for (auto& d : drops) { d.y = -random(40); d.v = 8 + random(18); d.len = 4 + random(10); } }
  for (int x = 0; x < MW; x++) {
    Drop& d = drops[x];
    d.y += d.v * dt;
    if (d.y - d.len > MH) { d.y = -random(20); d.v = 8 + random(18); d.len = 4 + random(10); }
    int hy = (int)d.y;
    for (int k = 0; k < d.len; k++) {
      int y = hy - k;
      if (y < 0 || y >= MH) continue;
      uint8_t v = 255 - k * 230 / d.len;
      cv.drawPixel(x, y, k == 0 ? rgb(190, 255, 190) : rgb(0, v, v / 6));
    }
  }
}

// ---------------------------------------------------------------- aurora
static void fxAurora(uint32_t now) {
  float t = now / 1000.0f;
  for (int i = 0; i < 18; i++) {
    int x = (i * 37 + 11) % MW, y = (i * 13 + 3) % 12;
    if ((sinf(t * 2 + i) > 0.2f)) cv.drawPixel(x, y, dim565(C_WHITE, 120));
  }
  for (int x = 0; x < MW; x++) {
    float c1 = 11 + 4 * sinf(x * 0.11f + t * 0.6f) + 2 * sinf(x * 0.29f - t * 1.1f);
    float c2 = c1 + 6 + 2 * sinf(x * 0.17f + t * 0.9f);
    for (int y = 0; y < MH; y++) {
      float d1 = fabsf(y - c1), d2 = fabsf(y - c2);
      float g = d1 < 4 ? (1 - d1 / 4) : 0;
      float v = d2 < 3 ? (1 - d2 / 3) : 0;
      float shimmer = 0.75f + 0.25f * sinf(x * 0.5f + t * 3);
      if (g > 0 || v > 0) {
        uint8_t r = (uint8_t)(v * 150 * shimmer), gg = (uint8_t)(g * 230 * shimmer), b = (uint8_t)((v * 220 + g * 90) * shimmer);
        cv.drawPixel(x, y, rgb(r, gg, b));
      }
    }
  }
  // pini in silhouette
  for (int i = 0; i < 9; i++) {
    int cx = (i * 7 + 3) % MW, h = 4 + (i * 5) % 5;
    for (int k = 0; k < h; k++) cv.drawFastHLine(cx - k / 2, MH - h + k, k / 2 * 2 + 1, rgb(4, 20, 10));
  }
  cv.drawFastHLine(0, MH - 1, MW, rgb(4, 20, 10));
}

// -------------------------------------------------------------- lava lamp
struct Ball { float x, y, vx, vy, r; };
static Ball balls[5];
static bool ballsInit = false;
static void fxLava(uint32_t now) {
  float dt = frameDt(now);
  if (!ballsInit) {
    ballsInit = true;
    for (int i = 0; i < 5; i++) balls[i] = {(float)random(8, 56), (float)random(4, 28), (random(20) - 10) / 4.0f, (random(20) - 10) / 3.0f, 4.5f + random(30) / 10.0f};
  }
  for (auto& b : balls) {
    b.vy += (b.y > 20 ? -6 : 6) * dt * 0.4f;  // calore sotto, raffreddamento sopra
    b.x += b.vx * dt; b.y += b.vy * dt;
    if (b.x < 3 || b.x > 60) b.vx = -b.vx;
    if (b.y < 2 || b.y > 30) b.vy = -b.vy * 0.8f;
    b.vy = constrain(b.vy, -8.0f, 8.0f);
  }
  static const uint32_t PAL[4][2] = {{0xFF6A00, 0xFFD000}, {0x00A0FF, 0x80FFFF}, {0x9B30FF, 0xFF60FF}, {0x60FF00, 0xFFFF40}};
  int p = constrain(cfg.lavaPal, 0, 3);
  uint16_t base = rgb24(PAL[p][0]), hot = rgb24(PAL[p][1]);
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float s = 0;
      for (auto& b : balls) { float dx = x - b.x, dy = (y - b.y) * 1.3f; s += b.r * b.r / (dx * dx + dy * dy + 0.5f); }
      if (s > 1.6f) cv.drawPixel(x, y, s > 3 ? hot : base);
      else if (s > 1.0f) cv.drawPixel(x, y, dim565(base, (uint8_t)((s - 1.0f) / 0.6f * 160)));
    }
  cv.drawFastHLine(0, MH - 1, MW, dim565(hot, 90));
}

// ---------------------------------------------------------------- ripples
static int16_t *wa = nullptr, *wb = nullptr;
static uint32_t nextDrop = 0;
static void dropAt(int x, int y, int16_t v) {
  if (!wa) return;
  for (int dy = -1; dy <= 1; dy++)
    for (int dx = -1; dx <= 1; dx++) {
      int X = x + dx, Y = y + dy;
      if (X > 0 && X < MW - 1 && Y > 0 && Y < MH - 1) wa[Y * MW + X] = v;
    }
}
static void fxRipples(uint32_t now) {
  if (!wa) { wa = (int16_t*)pmalloc(MW * MH * 2); wb = (int16_t*)pmalloc(MW * MH * 2); }
  if (!wa || !wb) return;
  if (now > nextDrop) { nextDrop = now + 900 + random(1500); dropAt(random(4, 60), random(4, 28), 600 + random(500)); }
  for (int y = 1; y < MH - 1; y++)
    for (int x = 1; x < MW - 1; x++) {
      int i = y * MW + x;
      int v = ((wa[i - 1] + wa[i + 1] + wa[i - MW] + wa[i + MW]) >> 1) - wb[i];
      v -= v >> 5;
      wb[i] = v;
    }
  int16_t* t = wa; wa = wb; wb = t;
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      int v = wa[y * MW + x];
      int b = constrain(40 + v / 3, 0, 255), g = constrain(20 + v / 4, 0, 255), w = constrain(v / 2 - 60, 0, 255);
      cv.drawPixel(x, y, rgb(w, max(g, w), max(b, w)));
    }
}

// ---------------------------------------------------------------- nebula
struct Nova { int x, y; uint32_t t; };
static Nova nova = {0, 0, 0};
static void fxNebula(uint32_t now) {
  float t = now / 1000.0f;
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float v = sinf(x * 0.13f + t * 0.4f) + sinf((x + y) * 0.09f - t * 0.3f) + sinf(sqrtf((x - 32) * (x - 32) + (y - 16) * (y - 16) * 4) * 0.18f - t * 0.5f);
      v = (v + 3) / 6;
      float m = constrain((v - 0.45f) * 2.2f, 0.0f, 1.0f), c = constrain((0.55f - v) * 2.0f, 0.0f, 1.0f);
      cv.drawPixel(x, y, rgb((uint8_t)(m * 150), (uint8_t)(c * 60), (uint8_t)(m * 120 + c * 140)));
    }
  for (int i = 0; i < 22; i++) {
    int x = (i * 41 + 7) % MW, y = (i * 23 + 5) % MH;
    if (sinf(t * 3 + i * 1.3f) > -0.3f) cv.drawPixel(x, y, C_WHITE);
  }
  uint32_t ph = now % 7000;
  if (ph < 700) {  // stella cadente
    int x = 70 - ph / 8, y = ph / 40;
    for (int k = 0; k < 6; k++) cv.drawPixel(x + k, y - k / 2, dim565(C_WHITE, 255 - k * 40));
  }
  if (nova.t && now - nova.t < 1500) {
    int r = (now - nova.t) / 60;
    uint8_t v = 255 - (now - nova.t) * 255 / 1500;
    cv.drawCircle(nova.x, nova.y, r, dim565(C_CYAN, v));
    cv.drawCircle(nova.x, nova.y, r / 2, dim565(C_WHITE, v));
    cv.fillCircle(nova.x, nova.y, 1, C_WHITE);
  }
}

// ---------------------------------------------------------------- plasma
static void fxPlasma(uint32_t now) {
  float t = now / 1000.0f;
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float v = sinf(x * 0.12f + t) + sinf(y * 0.2f + t * 1.3f) + sinf((x + y) * 0.08f + t * 0.7f);
      cv.drawPixel(x, y, hsv565((uint8_t)((v + 3) * 42 + t * 20), 255, 170));
    }
}

// ------------------------------------------------------------- starfield
struct Star { float x, y, z; };
static Star stars[60];
static bool starsInit = false;
static void fxStarfield(uint32_t now) {
  float dt = frameDt(now);
  if (!starsInit) { starsInit = true; for (auto& s : stars) { s.x = random(-100, 100) / 10.0f; s.y = random(-100, 100) / 10.0f; s.z = random(1, 100) / 10.0f; } }
  for (auto& s : stars) {
    s.z -= dt * 4;
    if (s.z < 0.2f) { s.x = random(-100, 100) / 10.0f; s.y = random(-100, 100) / 10.0f; s.z = 10; }
    int x = 32 + (int)(s.x / s.z * 12), y = 16 + (int)(s.y / s.z * 12);
    if (x < 0 || x >= MW || y < 0 || y >= MH) { s.z = 0; continue; }
    uint8_t v = (uint8_t)constrain(255 - s.z * 22, 40.0f, 255.0f);
    cv.drawPixel(x, y, rgb(v, v, 255));
  }
}

void fxRender(const String& n, uint32_t now) {
  if (fx2Render(n, now)) return;
  if (n == "fire") fxFire(now);
  else if (n == "matrix") fxMatrix(now);
  else if (n == "aurora") fxAurora(now);
  else if (n == "lava") fxLava(now);
  else if (n == "ripples") fxRipples(now);
  else if (n == "nebula") fxNebula(now);
  else if (n == "plasma") fxPlasma(now);
  else if (n == "starfield") fxStarfield(now);
  else fxFire(now);
}

void fxTap(int x, int y) {
  x = constrain(x, 1, MW - 2); y = constrain(y, 1, MH - 2);
  if (fx2Tap(cfg.fx, x, y)) return;
  if (cfg.fx == "ripples") dropAt(x, y, 1200);
  else if (cfg.fx == "nebula") nova = {x, y, millis()};
  else if (cfg.fx == "lava") { balls[random(5)].x = x; }
}

// ================================================================= giochi
// SNAKE su griglia 32x16 (celle 2x2)
static std::deque<std::pair<int, int>> snake;
static int sdx = 1, sdy = 0, ndx = 1, ndy = 0, foodX = 20, foodY = 8;
static uint32_t sTick = 0;
// FLAPPY PLANE
static float by = 16, bvy = 0;
struct Pipe { float x; int gap; bool scored; };
static Pipe pipes[3];
static uint32_t gameT = 0;
static uint32_t lastInputMs = 0;

static void placeFood() {
  for (int k = 0; k < 50; k++) {
    foodX = random(32); foodY = random(16);
    bool on = false;
    for (auto& s : snake) if (s.first == foodX && s.second == foodY) on = true;
    if (!on) return;
  }
}

void gameStart(const String& name) {
  ui.game = name;
  ui.score = 0;
  ui.over = false;
  gameT = 0;
  lastInputMs = millis();
  if (name == "snake") {
    snake.clear();
    for (int i = 0; i < 4; i++) snake.push_back({10 - i, 8});
    sdx = ndx = 1; sdy = ndy = 0;
    placeFood();
  } else {
    by = 14; bvy = 0;
    for (int i = 0; i < 3; i++) pipes[i] = {70.0f + i * 24, 8 + (int)random(14), false};
  }
}

void gameReset() {
  ui.game = "";
  ui.score = 0;
  ui.over = false;
  gameT = 0;
  snake.clear();
}
uint32_t gameLastInputMs() { return lastInputMs; }

void gameKey(const String& k) {
  if (!ui.game.length()) return;
  if (k == "a" || k == "up" || k == "down" || k == "left" || k == "right") lastInputMs = millis();
  if (ui.over && (k == "a" || k == "up")) { gameStart(ui.game); return; }
  if (ui.game == "snake") {
    if (k == "up" && sdy == 0) { ndx = 0; ndy = -1; }
    else if (k == "down" && sdy == 0) { ndx = 0; ndy = 1; }
    else if (k == "left" && sdx == 0) { ndx = -1; ndy = 0; }
    else if (k == "right" && sdx == 0) { ndx = 1; ndy = 0; }
  } else if (ui.game == "flappy") {
    if (k == "a" || k == "up") bvy = -26;
  }
}

static void scoreText() {
  cv.setFont(NULL); cv.setTextSize(1);
  String s = String(ui.score);
  cv.setTextColor(C_WHITE);
  cv.setCursor(MW - s.length() * 6, 0);
  cv.print(s);
}
static void overText() {
  cv.fillRect(8, 9, 48, 14, rgb(30, 0, 0));
  cv.drawRect(8, 9, 48, 14, C_RED);
  cv.setFont(NULL); cv.setTextSize(1); cv.setTextColor(C_AMBER);
  cv.setCursor(11, 12); cv.print("GAME OVER");
}

void gameRender(uint32_t now) {
  if (!ui.game.length()) gameStart(ui.view);
  float dt = gameT ? constrain((now - gameT) / 1000.0f, 0.0f, 0.05f) : 0;
  gameT = now;
  if (ui.game == "snake") {
    if (!ui.over && now - sTick > (uint32_t)max(70, 140 - ui.score * 3)) {
      sTick = now;
      sdx = ndx; sdy = ndy;
      int hx = (snake.front().first + sdx + 32) % 32, hy = (snake.front().second + sdy + 16) % 16;
      for (auto& s : snake) if (s.first == hx && s.second == hy) ui.over = true;
      if (!ui.over) {
        snake.push_front({hx, hy});
        if (hx == foodX && hy == foodY) { ui.score++; placeFood(); }
        else snake.pop_back();
      }
    }
    cv.drawRect(0, 0, MW, MH, rgb(10, 30, 20));
    bool head = true;
    for (auto& s : snake) { cv.fillRect(s.first * 2, s.second * 2, 2, 2, head ? C_YELLOW : C_GREEN); head = false; }
    if ((now / 250) % 2) cv.fillRect(foodX * 2, foodY * 2, 2, 2, C_RED);
    else cv.drawPixel(foodX * 2, foodY * 2, C_RED);
    scoreText();
  } else {
    if (!ui.over) {
      bvy += 70 * dt;
      by += bvy * dt;
      if (by < 0) { by = 0; bvy = 0; }
      for (auto& p : pipes) {
        p.x -= 18 * dt;
        if (p.x < -5) { float mx = 0; for (auto& q : pipes) mx = max(mx, q.x); p.x = mx + 24; p.gap = 6 + random(16); p.scored = false; }
        if (!p.scored && p.x + 4 < 12) { p.scored = true; ui.score++; }
        if (12 + 4 > p.x && 12 < p.x + 4 && (by < p.gap - 6 || by + 3 > p.gap + 6)) ui.over = true;
      }
      if (by > MH - 3) ui.over = true;
    }
    for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, rgb(0, 10 + y, 30 + y * 2));
    for (auto& p : pipes) {
      int x = (int)p.x;
      cv.fillRect(x, 0, 4, p.gap - 6, C_GREEN);
      cv.fillRect(x, p.gap + 6, 4, MH - p.gap - 6, C_GREEN);
      cv.drawFastVLine(x, 0, p.gap - 6, rgb(120, 255, 120));
    }
    int y = (int)by;
    cv.drawFastHLine(10, y + 1, 6, C_WHITE);  // aereo
    cv.drawPixel(10, y, C_RED);
    cv.drawFastVLine(13, y, 3, dim565(C_WHITE, 160));
    cv.drawPixel(15, y + 1, C_CYAN);
    scoreText();
  }
  if (ui.over) overText();
}
