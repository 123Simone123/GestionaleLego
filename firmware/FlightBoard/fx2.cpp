// Screensaver "di Leo" (gatti, scala mobile, koi, meduse) + aurora, nebulosa e plasma rifatti.
// Stessa resa pixel per pixel del simulatore nell'app (sim/Effects.kt).
#include "app.h"

static inline float tsec(uint32_t now) { return now / 1000.0f; }
static inline uint16_t mix565(uint16_t a, uint16_t b, float k) {
  k = constrain(k, 0.0f, 1.0f);
  return rgb(r565(a) + (r565(b) - r565(a)) * k, g565(a) + (g565(b) - g565(a)) * k, b565(a) + (b565(b) - b565(a)) * k);
}
static inline int sgn(int v) { return v > 0 ? 1 : v < 0 ? -1 : 0; }
static void heart3(int x, int y, uint16_t c) {
  cv.drawPixel(x, y, c); cv.drawPixel(x + 2, y, c); cv.drawFastHLine(x, y + 1, 3, c); cv.drawPixel(x + 1, y + 2, c);
}

// ================================================================== GATTI
// Vista frontale: tigrato bianco/marrone e tuxedo su un trespolo davanti alla finestra.
// Il laser (tocco o trascinamento sull'anteprima) segue il dito e sfuma in 2,5 s;
// gli occhi verdi si spostano di 1 pixel verso il puntino.
static int laserX = 32, laserY = 6;
static uint32_t laserUntil = 0;
static int trailX[4], trailY[4], trailN = 0;

static void catTabby(int ex, int ey, bool blink) {
  const uint16_t B = rgb24(0x8C5832), S = rgb24(0x6B4024), W = rgb24(0xF5F2EE);
  cv.drawPixel(20, 8, B); cv.drawPixel(20, 9, B); cv.drawPixel(21, 9, B);   // orecchie
  cv.drawPixel(26, 8, B); cv.drawPixel(26, 9, B); cv.drawPixel(25, 9, B);
  cv.fillRect(20, 10, 7, 5, B);                                              // testa
  cv.drawPixel(22, 10, S); cv.drawPixel(24, 10, S); cv.drawPixel(23, 11, S); // striature
  cv.fillRect(22, 13, 3, 2, W);                                              // musetto
  cv.fillRect(20, 15, 7, 9, W);                                              // petto e pancia
  cv.drawFastVLine(20, 15, 9, B); cv.drawFastVLine(26, 15, 9, B);            // spalle
  cv.drawPixel(20, 18, S); cv.drawPixel(26, 19, S);
  cv.drawFastHLine(21, 24, 2, W); cv.drawFastHLine(24, 24, 2, W);            // zampette
  cv.drawPixel(19, 22, B); cv.drawPixel(18, 23, B); cv.drawPixel(18, 24, B); cv.drawPixel(19, 24, B);  // coda
  if (!blink) { cv.drawPixel(21 + ex, 12 + ey, rgb24(0xBEFF46)); cv.drawPixel(25 + ex, 12 + ey, rgb24(0xBEFF46)); }
}
static void catTux(int ex, int ey, bool blink) {
  const uint16_t K = rgb24(0x181B24), W = rgb24(0xF5F2EE);
  cv.drawPixel(35, 8, K); cv.drawPixel(35, 9, K); cv.drawPixel(36, 9, K);
  cv.drawPixel(41, 8, K); cv.drawPixel(41, 9, K); cv.drawPixel(40, 9, K);
  cv.fillRect(35, 10, 7, 5, K);
  cv.drawFastVLine(38, 13, 2, W);                                            // striscia sul naso
  cv.fillRect(35, 15, 7, 9, K);
  cv.fillRect(37, 15, 3, 8, W);                                              // pettorina
  cv.drawFastHLine(36, 24, 2, W); cv.drawFastHLine(39, 24, 2, W);
  cv.drawPixel(42, 24, K); cv.drawPixel(43, 23, K); cv.drawPixel(44, 22, K); cv.drawPixel(44, 21, K);  // coda
  if (!blink) { cv.drawPixel(36 + ex, 11 + ey, rgb24(0xBEFF46)); cv.drawPixel(40 + ex, 11 + ey, rgb24(0xBEFF46)); }
}

static void fxCats(uint32_t now) {
  float t = tsec(now);
  cv.fillScreen(rgb24(0x0A0E1E));
  cv.drawFastVLine(31, 0, 22, rgb24(0x182238));                              // montante della finestra
  static const uint8_t ST[][2] = {{4, 3}, {11, 6}, {7, 14}, {16, 2}, {27, 4}, {45, 12}, {58, 9}, {61, 3}, {53, 15}, {2, 9}, {14, 11}, {38, 2}};
  for (int i = 0; i < 12; i++) {
    float v = 0.5f + 0.5f * sinf(t * 1.6f + i * 2.3f);
    cv.drawPixel(ST[i][0], ST[i][1], dim565(rgb24(0xDCE6FF), (uint8_t)(70 + v * 185)));
  }
  // mezzaluna
  const uint16_t M = rgb24(0xFFE047);
  cv.drawFastHLine(50, 4, 2, M); cv.drawPixel(49, 5, M); cv.drawPixel(50, 5, M);
  cv.drawFastVLine(49, 6, 2, M); cv.drawPixel(50, 6, M); cv.drawPixel(50, 7, M);
  cv.drawPixel(50, 8, M); cv.drawFastHLine(50, 9, 3, M);
  // trespolo ovale con piedistallo
  cv.fillRoundRect(18, 22, 28, 7, 3, rgb24(0xDFC79E));
  cv.drawFastHLine(20, 22, 24, rgb24(0xF2E2C4));
  cv.drawFastHLine(20, 28, 24, rgb24(0x9C7E54));
  cv.fillRect(29, 29, 6, 2, rgb24(0x9C7E54));
  // laser: alpha 1 mentre trascini, poi sfuma in 2,5 s
  int32_t left = (int32_t)(laserUntil - now);
  float a = left > 0 ? constrain(left / 2500.0f, 0.0f, 1.0f) : 0;
  int ex1 = 0, ey1 = 0, ex2 = 0, ey2 = 0;
  if (a > 0) {
    ex1 = sgn(laserX - 23); ey1 = sgn(laserY - 12);
    ex2 = sgn(laserX - 38); ey2 = sgn(laserY - 11);
  }
  bool b1 = now % 3500 < 140, b2 = (now + 1700) % 3700 < 140;
  catTabby(ex1, ey1, b1);
  catTux(ex2, ey2, b2);
  // micro-cuori
  for (int i = 0; i < 2; i++) {
    float p = fmodf(t * 0.25f + i * 0.5f, 1.0f);
    int x = (i ? 37 : 23) + (int)roundf(sinf(t * 2 + i) * 1.2f), y = 7 - (int)(p * 7);
    heart3(x, y, dim565(rgb24(0xFF4D79), (uint8_t)(255 * (1 - p))));
  }
  if (a > 0) {
    for (int k = 1; k < trailN; k++) cv.drawPixel(trailX[k], trailY[k], dim565(rgb24(0x6E1426), (uint8_t)(a * (220 - k * 50))));
    uint16_t halo = dim565(rgb24(0x6E1426), (uint8_t)(a * 255));
    cv.drawPixel(laserX - 1, laserY, halo); cv.drawPixel(laserX + 1, laserY, halo);
    cv.drawPixel(laserX, laserY - 1, halo); cv.drawPixel(laserX, laserY + 1, halo);
    cv.drawPixel(laserX, laserY, dim565(rgb24(0xFF2A4B), (uint8_t)(a * 255)));
  }
}

// ======================================================== SCALA MOBILE
// Coppia abbracciata ferma sui gradini, controluce dorato; cielo, stelle, pilastri e gradini scorrono.
static int rampY(int x) { return (int)roundf(30 - x * 20.0f / 63); }

static void fxEscalator(uint32_t now) {
  float t = tsec(now);
  const uint16_t top = rgb24(0x0B132B), bot = rgb24(0xC86D3B);
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, mix565(top, bot, y / 31.0f));
  // stelle lente (parallasse lontana)
  static const uint8_t ST[][2] = {{5, 2}, {17, 5}, {29, 1}, {41, 4}, {58, 2}, {11, 8}, {36, 7}, {62, 6}, {23, 9}, {47, 9}};
  int so = (int)floorf(t * 1.5f);
  for (int i = 0; i < 10; i++) {
    int x = ((ST[i][0] - so) % MW + MW) % MW;
    cv.drawPixel(x, ST[i][1], dim565(C_WHITE, (uint8_t)(110 + 90 * (0.5f + 0.5f * sinf(t * 2 + i)))));
  }
  // luna piccola in alto a destra
  cv.fillCircle(50, 6, 3, rgb24(0xFFF3C4));
  // pilastri e luci della stazione (parallasse veloce, dietro la rampa)
  float po = fmodf(t * 9.0f, 16.0f);
  for (int i = -1; i < 6; i++) {
    int x = (int)(i * 16 - po + 16);
    int ry = rampY(constrain(x, 0, 63));
    cv.fillRect(x, 12, 2, ry - 12, rgb24(0x3B4A66));
    cv.drawPixel(x + 6, 13, rgb24(0xFFE8A3));
    cv.drawPixel(x + 10, 15, rgb24(0xFFC46B));
  }
  // corrimano con LED che salgono
  int step = (now / 75) % 8;
  for (int x = 0; x < MW; x++) {
    int y = rampY(x) - 7;
    bool led = ((x - step) % 8 + 8) % 8 == 0;
    cv.drawPixel(x, y, led ? rgb24(0xFFD166) : rgb24(0x1B2233));
  }
  // rampa: gradini metallici che avanzano verso l'alto a destra
  for (int x = 0; x < MW; x++) {
    int y = rampY(x);
    cv.drawFastVLine(x, y, MH - y, rgb24(0x2B3342));
    cv.drawPixel(x, y, rgb24(0x94A3B8));
    if (((x - step) % 8 + 8) % 8 == 0) { cv.drawPixel(x, y + 1, rgb24(0x94A3B8)); cv.drawPixel(x, y + 2, rgb24(0x475569)); }
  }
  // gradini su cui poggiano i piedi
  cv.drawFastHLine(24, 22, 7, rgb24(0x94A3B8));
  cv.drawFastHLine(30, 20, 6, rgb24(0x94A3B8));
  const uint16_t D = rgb24(0x0F1420), G = rgb24(0xFFD166);
  // persona 1 (sinistra): testa inclinata a destra, piedi sul gradino a y = 21
  cv.fillRect(27, 8, 3, 3, D);
  cv.fillRect(26, 11, 4, 1, D);
  cv.fillRect(26, 12, 5, 7, D);
  cv.drawFastVLine(26, 19, 3, D); cv.drawFastVLine(28, 19, 3, D);
  cv.drawPixel(25, 21, D); cv.drawPixel(29, 21, D);
  // persona 2 (destra), un gradino più su: piedi a y = 19, testa verso sinistra
  cv.fillRect(31, 6, 3, 3, D);
  cv.fillRect(31, 9, 4, 1, D);
  cv.fillRect(30, 10, 5, 7, D);
  cv.drawFastHLine(27, 12, 4, D); cv.drawFastHLine(27, 13, 4, D);   // braccio attorno alle spalle
  cv.drawFastVLine(31, 17, 3, D); cv.drawFastVLine(33, 17, 3, D);
  cv.drawPixel(34, 19, D); cv.drawPixel(30, 19, D);
  // controluce dorato sui profili esterni
  cv.drawPixel(27, 8, G); cv.drawPixel(26, 9, G); cv.drawFastVLine(25, 12, 6, G); cv.drawPixel(26, 11, G);
  cv.drawPixel(33, 6, G); cv.drawPixel(34, 7, G); cv.drawFastVLine(35, 10, 6, G); cv.drawPixel(35, 9, G);
  // cuore che pulsa sopra di loro
  float beat = fabsf(sinf(t * 2.6f));
  heart3(29, 2 - (beat > 0.7f ? 1 : 0), dim565(rgb24(0xFF4D79), (uint8_t)(150 + beat * 105)));
}

// ================================================================== KOI
// Due koi articolate da 7 segmenti con ondulazione che cresce verso la coda.
// Tocco o trascinamento: onde concentriche e cibo dorato verso cui virano.
static float koiCx = 32, koiCy = 16, koiTx = 32, koiTy = 16;
struct Ripple { int x, y; uint32_t t; };
static Ripple ripples[4];
struct Food { float x, y; uint32_t t; bool on; };
static Food food[6];
static uint32_t lastFood = 0;

static void koiPath(int f, float tt, float& x, float& y) {
  if (f == 0) { x = koiCx + 21 * sinf(tt * 0.45f); y = koiCy + 9 * sinf(tt * 0.9f + 0.6f); }
  else { x = koiCx + 19 * sinf(-tt * 0.39f + 2.2f); y = koiCy + 8 * sinf(tt * 0.66f + 1.3f); }
}
static void lily(int x, int y, int r, float notch, bool flower) {
  cv.fillCircle(x, y, r, rgb24(0x1E7A46));
  cv.drawCircle(x, y, r, rgb24(0x34A866));
  for (int k = 0; k <= r; k++) {  // intaglio a V
    cv.drawPixel(x + (int)roundf(k * cosf(notch)), y + (int)roundf(k * sinf(notch)), rgb24(0x051B2C));
    cv.drawPixel(x + (int)roundf(k * cosf(notch + 0.35f)), y + (int)roundf(k * sinf(notch + 0.35f)), rgb24(0x051B2C));
  }
  if (flower) {
    const uint16_t P = rgb24(0xFF8FAB);
    cv.drawPixel(x - 1, y, P); cv.drawPixel(x + 1, y, P); cv.drawPixel(x, y - 1, P); cv.drawPixel(x, y + 1, P);
    cv.drawPixel(x, y, C_YELLOW);
  }
}
static void fxKoi(uint32_t now) {
  float t = tsec(now);
  int target = -1;
  for (int i = 0; i < 6; i++) if (food[i].on && (target < 0 || food[i].t < food[target].t)) target = i;
  if (target >= 0) { koiTx = food[target].x; koiTy = food[target].y; } else { koiTx = 32; koiTy = 16; }
  koiCx += (koiTx - koiCx) * 0.025f; koiCy += (koiTy - koiCy) * 0.025f;
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float v = sinf(x * 0.31f + t * 1.1f) + sinf(y * 0.45f - t * 0.9f) + sinf((x + y) * 0.2f + t * 0.6f);
      cv.drawPixel(x, y, v > 2.2f ? rgb(24, 70, 110) : v > 1.6f ? rgb(12, 46, 78) : rgb24(0x051B2C));
    }
  lily(8, 6, 4, 0.6f + sinf(t * 0.3f) * 0.1f, false);
  lily(55, 24, 4, 3.6f, true);
  lily(57, 5, 3, 2.0f, false);
  for (auto& r : ripples) {
    if (!r.t) continue;
    uint32_t a = now - r.t;
    if (a > 1400) { r.t = 0; continue; }
    cv.drawCircle(r.x, r.y, a / 180, dim565(rgb(140, 190, 255), (uint8_t)(220 - a * 220 / 1400)));
    if (a > 400) cv.drawCircle(r.x, r.y, (a - 400) / 180, dim565(rgb(140, 190, 255), (uint8_t)(150 - (a - 400) * 150 / 1000)));
  }
  static const uint16_t SKIN[2][8] = {
    {rgb24(0xF8FAFC), rgb24(0xFF551A), rgb24(0xF8FAFC), rgb24(0xFF551A), rgb24(0xFF551A), rgb24(0xF8FAFC), rgb24(0xF8FAFC), rgb24(0xF8FAFC)},
    {rgb24(0xFFB81C), rgb24(0xFFB81C), rgb24(0x1E2430), rgb24(0xFFB81C), rgb24(0xFFB81C), rgb24(0x1E2430), rgb24(0xFFB81C), rgb24(0xFFD166)},
  };
  for (int f = 0; f < 2; f++) {
    float px[7], py[7];
    for (int i = 0; i < 7; i++) {
      float x0, y0, x1, y1;
      koiPath(f, t - i * 0.17f, x0, y0);
      koiPath(f, t - i * 0.17f - 0.05f, x1, y1);
      float dx = x0 - x1, dy = y0 - y1, l = sqrtf(dx * dx + dy * dy) + 0.001f;
      float lat = sinf(t * 7.5f - i * 0.8f + f * 2.1f) * (i * 0.38f);
      px[i] = x0 - dy / l * lat; py[i] = y0 + dx / l * lat;
    }
    for (int i = 6; i >= 0; i--) {
      float dx = i ? px[i - 1] - px[i] : px[0] - px[1], dy = i ? py[i - 1] - py[i] : py[0] - py[1];
      float l = sqrtf(dx * dx + dy * dy) + 0.001f, nx = -dy / l, ny = dx / l;
      int w = i <= 1 ? 2 : i <= 4 ? 3 : 1;   // muso 2, corpo 3, coda 1
      uint16_t c = SKIN[f][i];
      for (int k = 0; k < w; k++) {
        float o = k - (w - 1) / 2.0f;
        cv.drawPixel((int)roundf(px[i] + nx * o), (int)roundf(py[i] + ny * o), c);
      }
    }
    float dx = px[5] - px[6], dy = py[5] - py[6], l = sqrtf(dx * dx + dy * dy) + 0.001f;
    float wag = sinf(t * 9 + f * 2) * 1.5f;
    cv.drawPixel((int)roundf(px[6] - dx / l - dy / l * wag), (int)roundf(py[6] - dy / l + dx / l * wag), SKIN[f][7]);
    for (auto& fd : food) if (fd.on && fabsf(fd.x - px[0]) < 2 && fabsf(fd.y - py[0]) < 2) fd.on = false;
  }
  for (auto& fd : food) {
    if (!fd.on) continue;
    if (now - fd.t > 9000) { fd.on = false; continue; }
    cv.drawPixel((int)fd.x, (int)fd.y, ((now / 300) % 2) ? rgb24(0xFFD166) : rgb24(0xE0A82E));
  }
}

// =============================================================== MEDUSE
struct Jelly { float x, y, ph, sp; uint16_t col; };
static Jelly jel[4];
static bool jelInit = false;
static uint32_t jelLast = 0;
struct Plank { float x, y; };
static Plank plank[22];

static void fxJelly(uint32_t now) {
  float t = tsec(now);
  float dt = jelLast ? constrain((now - jelLast) / 1000.0f, 0.0f, 0.1f) : 0.03f;
  jelLast = now;
  if (!jelInit) {
    jelInit = true;
    const uint16_t cols[4] = {rgb(230, 70, 230), rgb(70, 120, 255), rgb(40, 225, 225), rgb(50, 230, 120)};
    for (int i = 0; i < 4; i++) jel[i] = {8.0f + i * 15 + random(5), (float)(i * 9 % 30) - 4, random(100) / 100.0f, 0.38f + random(15) / 100.0f, cols[i]};
    for (auto& p : plank) { p.x = random(MW); p.y = random(MH); }
  }
  cv.fillScreen(rgb(2, 3, 12));
  for (int y = 20; y < MH; y++) cv.drawFastHLine(0, y, MW, rgb(2, 4, 14 + (y - 20)));
  for (int i = 0; i < 22; i++) {
    Plank& p = plank[i];
    p.y -= dt * (0.6f + (i % 3) * 0.3f);
    p.x += sinf(t * 0.5f + i) * dt * 0.8f;
    if (p.y < 0) { p.y = MH; p.x = random(MW); }
    float v = 0.5f + 0.5f * sinf(t * 2 + i * 1.9f);
    cv.drawPixel((int)p.x & 63, (int)p.y, dim565(rgb(80, 120, 255), (uint8_t)(30 + v * 70)));
  }
  for (int i = 0; i < 4; i++) {
    Jelly& j = jel[i];
    j.ph += dt * j.sp;
    if (j.ph >= 1) j.ph -= 1;
    bool contract = j.ph < 0.28f;
    float c = contract ? sinf(j.ph / 0.28f * PI) : 0;
    j.y += (contract ? -11.0f * c : 1.3f) * dt;
    j.x += sinf(t * 0.4f + i * 1.7f) * dt * 2.0f;
    if (j.y < -14) { j.y = MH + 3; j.x = 6 + random(52); }
    int x = (int)roundf(j.x), y = (int)roundf(j.y);
    int w = 7 - (int)roundf(c * 2), h = 4 + (int)roundf(c);
    for (int k = 0; k < 4; k++) {
      int tx = x - 3 + k * 2;
      int len = 6 + (k % 2) * 2 + (int)roundf(c * 3);
      for (int s = 1; s <= len; s++) {
        float sway = sinf(t * 2.6f - s * 0.55f + k + i) * s * 0.18f;
        cv.drawPixel(tx + (int)roundf(sway), y + h - 1 + s, dim565(j.col, (uint8_t)(200 - s * 160 / len)));
      }
    }
    for (int s = 1; s <= 4; s++) cv.drawPixel(x + (int)roundf(sinf(t * 3 - s) * 0.6f), y + h - 1 + s, mix565(j.col, C_WHITE, 0.35f));
    for (int r = 0; r < h; r++) {
      int rw = r == 0 ? w - 4 : r == 1 ? w - 2 : w;
      if (rw < 1) rw = 1;
      cv.drawFastHLine(x - rw / 2, y + r, rw, dim565(j.col, r == 0 ? 255 : 170));
      cv.drawPixel(x - rw / 2, y + r, j.col);
      cv.drawPixel(x - rw / 2 + rw - 1, y + r, j.col);
    }
    for (int k = -w / 2; k <= w / 2; k += 2) cv.drawPixel(x + k, y + h, mix565(j.col, C_WHITE, 0.4f));
    cv.drawPixel(x - 1, y + 1, mix565(j.col, C_WHITE, 0.7f));
  }
}

// ============================================================== AURORA
// Tende verticali ondeggianti: smeraldo in basso, ciano e viola in alto, pini nordici davanti.
static void fxAurora2(uint32_t now) {
  float t = tsec(now);
  cv.fillScreen(rgb(2, 4, 14));
  for (int i = 0; i < 16; i++) {
    int x = (i * 37 + 11) % MW, y = (i * 13 + 3) % 14;
    if (sinf(t * 2 + i) > 0.1f) cv.drawPixel(x, y, dim565(C_WHITE, 110));
  }
  const uint16_t EM = rgb24(0x10B981), CY = rgb24(0x06B6D4), VI = rgb24(0xA855F7);
  for (int x = 0; x < MW; x++) {
    float yBase = 17 + sinf(x * 0.14f + t * 1.3f) * 3.5f + cosf(x * 0.07f - t * 0.8f) * 2.5f;
    float h = 9 + 4 * sinf(x * 0.23f + t * 0.9f) + 2 * sinf(x * 0.51f - t * 1.7f);
    float shimmer = 0.7f + 0.3f * sinf(x * 0.6f + t * 4.0f);
    for (int y = 0; y < MH; y++) {
      float d = yBase - y;
      if (d < -1 || d > h) continue;
      float k = constrain(d / h, 0.0f, 1.0f);
      uint16_t c = k < 0.5f ? mix565(EM, CY, k * 2) : mix565(CY, VI, (k - 0.5f) * 2);
      float inten = (d < 0 ? 0.5f : 1.0f - k * 0.75f) * shimmer;
      cv.drawPixel(x, y, dim565(c, (uint8_t)(inten * 255)));
    }
  }
  static const uint8_t PX[] = {2, 9, 15, 22, 30, 37, 44, 51, 58, 63};
  static const uint8_t PH[] = {6, 4, 6, 5, 4, 6, 5, 6, 4, 5};
  for (int i = 0; i < 10; i++)
    for (int k = 0; k < PH[i]; k++) cv.drawFastHLine(PX[i] - k / 2, 32 - PH[i] + k, k / 2 * 2 + 1, rgb(8, 34, 24));
  cv.drawFastHLine(0, 31, MW, rgb(30, 40, 50));
}

// ============================================================= NEBULOSA
static int novaX = 0, novaY = 0;
static uint32_t novaT = 0;
static void fxNebula2(uint32_t now) {
  float t = tsec(now);
  const uint16_t VI = rgb24(0x6D28D9), MA = rgb24(0xEC4899), CY = rgb24(0x06B6D4);
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float d = sqrtf((x - 32) * (x - 32) + (y - 16) * (y - 16) * 4.0f);
      float v1 = (sinf(x * 0.13f + t * 0.4f) + sinf((x + y) * 0.09f - t * 0.3f) + sinf(d * 0.18f - t * 0.5f) + 3) / 6;
      float v2 = (sinf(y * 0.21f - t * 0.35f) + sinf((x - y) * 0.07f + t * 0.25f) + 2) / 4;
      float cloud = constrain((v1 - 0.32f) * 2.4f, 0.0f, 1.0f);
      float cy = constrain((0.4f - v1) * 2.6f, 0.0f, 1.0f);
      uint16_t c = mix565(VI, MA, v2);
      int r = r565(c) * cloud * 0.9f + r565(CY) * cy * 0.6f + 4;
      int g = g565(c) * cloud * 0.9f + g565(CY) * cy * 0.6f + 2;
      int b = b565(c) * cloud * 0.9f + b565(CY) * cy * 0.6f + 14;
      cv.drawPixel(x, y, rgb(min(r, 255), min(g, 255), min(b, 255)));
    }
  for (int i = 0; i < 18; i++) {
    int x = (i * 41 + 7) % MW, y = (i * 23 + 5) % MH;
    float v = 0.5f + 0.5f * sinf(t * 3 + i * 1.3f);
    if (v > 0.3f) cv.drawPixel(x, y, dim565(C_WHITE, (uint8_t)(120 + v * 135)));
  }
  uint32_t ph = now % 7000;
  if (ph < 700) {
    int x = 70 - ph / 8, y = ph / 40;
    for (int k = 0; k < 6; k++) cv.drawPixel(x + k, y - k / 2, dim565(C_WHITE, 255 - k * 40));
  }
  if (novaT && now - novaT < 1500) {
    int r = (now - novaT) / 60;
    uint8_t v = 255 - (now - novaT) * 255 / 1500;
    cv.drawCircle(novaX, novaY, r, dim565(CY, v));
    cv.drawCircle(novaX, novaY, r / 2, dim565(C_WHITE, v));
    cv.fillCircle(novaX, novaY, 1, C_WHITE);
  }
}

// =============================================================== PLASMA
static void fxPlasma2(uint32_t now) {
  float t = tsec(now);
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float v = sinf(x * 0.14f + t * 1.1f) + sinf(y * 0.18f - t * 0.9f) + sinf((x + y) * 0.11f + t * 0.7f) +
                sinf(sqrtf((x - 32) * (x - 32) + (y - 16) * (y - 16)) * 0.22f - t * 1.3f);
      cv.drawPixel(x, y, rgb(128 + 127 * sinf(v), 128 + 127 * sinf(v + 2.094f), 128 + 127 * sinf(v + 4.188f)));
    }
}

// ============================================================ dispatcher
bool fx2Render(const String& n, uint32_t now) {
  if (n == "cats") fxCats(now);
  else if (n == "escalator") fxEscalator(now);
  else if (n == "koi") fxKoi(now);
  else if (n == "jelly") fxJelly(now);
  else if (n == "aurora") fxAurora2(now);
  else if (n == "nebula") fxNebula2(now);
  else if (n == "plasma") fxPlasma2(now);
  else return false;
  return true;
}

// Tocchi e trascinamenti dall'app (arrivano ogni ~60 ms mentre il dito si muove)
bool fx2Tap(const String& n, int x, int y) {
  uint32_t now = millis();
  x = constrain(x, 0, MW - 1); y = constrain(y, 0, MH - 1);
  if (n == "cats") {
    if ((int32_t)(laserUntil - now) <= 0) trailN = 0;
    for (int k = 3; k > 0; k--) { trailX[k] = trailX[k - 1]; trailY[k] = trailY[k - 1]; }
    trailX[0] = x; trailY[0] = y;
    if (trailN < 4) trailN++;
    laserX = x; laserY = y; laserUntil = now + 2500;
    return true;
  }
  if (n == "koi") {
    Ripple* slot = &ripples[0];
    for (auto& r : ripples) if (!r.t || r.t < slot->t) slot = &r;
    if (!slot->t || now - slot->t > 150) *slot = {x, y, now};
    if (now - lastFood > 350) {
      lastFood = now;
      Food* f = &food[0];
      for (auto& fd : food) if (!fd.on) { f = &fd; break; }
      *f = {(float)x, (float)y, now, true};
    }
    return true;
  }
  if (n == "nebula") {
    if (now - novaT > 500) { novaX = x; novaY = y; novaT = now; }
    return true;
  }
  if (n == "jelly") {
    int best = 0; float bd = 1e9;
    for (int i = 0; i < 4; i++) { float d = fabsf(jel[i].x - x) + fabsf(jel[i].y - y); if (d < bd) { bd = d; best = i; } }
    jel[best].ph = 0;
    return true;
  }
  return false;
}
