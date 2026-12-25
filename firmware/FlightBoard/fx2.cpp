// Screensaver koi, meduse, aurora e plasma. Le altre scene disegnate stanno in fx3.cpp.
// Stessa resa pixel per pixel del simulatore nell'app (sim/Effects.kt).
#include "app.h"

static inline uint16_t mix565(uint16_t a, uint16_t b, float k) {
  k = constrain(k, 0.0f, 1.0f);
  return rgb(r565(a) + (r565(b) - r565(a)) * k, g565(a) + (g565(b) - g565(a)) * k, b565(a) + (b565(b) - b565(a)) * k);
}

// Colore steso sopra ciò che c'è già, con trasparenza: ad alpha 0 il pixel resta quello della scena.
static void blend(int x, int y, uint16_t c, float a) {
  if (x < 0 || y < 0 || x >= MW || y >= MH) return;
  cv.drawPixel(x, y, mix565(cv.getPixel(x, y), c, a));
}

// ------------------------------------------------- strumenti per le scene
// Seno da tabella (1 KB, una volta sola) con interpolazione: molto più leggero di sinf() per ogni pixel.
static float lsin(float a) {
  static float T[257];
  static bool ready = false;
  if (!ready) { for (int i = 0; i <= 256; i++) T[i] = sinf(i * 2 * PI / 256); ready = true; }
  float p = a * (256 / (2 * PI));
  int i = (int)floorf(p);
  float f = p - i;
  i &= 255;
  return T[i] + (T[i + 1] - T[i]) * f;
}
static inline float lcos(float a) { return lsin(a + PI / 2); }
// Angolo che fa un giro ogni `period` ms: resta preciso anche dopo settimane di accensione
static inline float turn(uint32_t now, uint32_t period) { return (now % period) * (2 * PI / period); }

// ================================================================== KOI
// Due carpe da 10 nodi in danza Yin-Yang: opposte sulla stessa ellisse, si inseguono la coda.
// La testa sterza con un raggio minimo, gli altri nodi la seguono a distanza fissa.
// Ordine: acqua e onde > ombre > carpe > cibo > ninfee.
// Tocco o trascinamento: onde concentriche e cibo dorato; ci va la carpa più vicina.
static const int KOI_N = 10;
static const float KOI_SEG = 1.55f;                      // distanza tra i nodi
struct Koi { float x[KOI_N], y[KOI_N], ang, bend; };
static Koi koi[2];
static bool koiInit = false;
static uint32_t koiLast = 0;
struct Ripple { int x, y; uint32_t t; };
static Ripple ripples[4];
struct Food { float x, y; uint32_t t; bool on; };
static Food food[6];
static uint32_t lastFood = 0;

static void koiMove(Koi& k, float tx, float ty, float dt) {
  float want = atan2f(ty - k.y[0], tx - k.x[0]), d = want - k.ang;
  while (d > PI) d -= 2 * PI;
  while (d < -PI) d += 2 * PI;
  float turnBy = constrain(d * 3.0f, -1.9f, 1.9f);        // rad/s: niente curve a gomito
  k.bend += (turnBy - k.bend) * min(1.0f, dt * 4);
  k.ang += k.bend * dt;
  if (k.ang > PI) k.ang -= 2 * PI; else if (k.ang < -PI) k.ang += 2 * PI;
  float far = sqrtf((tx - k.x[0]) * (tx - k.x[0]) + (ty - k.y[0]) * (ty - k.y[0]));
  float v = constrain(far * 1.3f, 3.5f, 11.0f);
  k.x[0] += lcos(k.ang) * v * dt; k.y[0] += lsin(k.ang) * v * dt;
  for (int i = 1; i < KOI_N; i++) {
    float dx = k.x[i] - k.x[i - 1], dy = k.y[i] - k.y[i - 1], l = sqrtf(dx * dx + dy * dy);
    if (l < 0.01f) { dx = -lcos(k.ang); dy = -lsin(k.ang); l = 1; }
    k.x[i] = k.x[i - 1] + dx / l * KOI_SEG; k.y[i] = k.y[i - 1] + dy / l * KOI_SEG;
  }
}

static void softDot(float x, float y, float r, uint16_t c, float a) {
  for (int py = (int)floorf(y - r); py <= (int)ceilf(y + r); py++)
    for (int px = (int)floorf(x - r); px <= (int)ceilf(x + r); px++) {
      float e = r + 0.5f - sqrtf((px - x) * (px - x) + (py - y) * (py - y));
      if (e > 0) blend(px, py, c, min(e, 1.0f) * a);
    }
}
static void softLine(float x0, float y0, float x1, float y1, uint16_t c, float a) {
  int n = max(1, (int)ceilf(max(fabsf(x1 - x0), fabsf(y1 - y0))));
  for (int i = 0; i <= n; i++) blend((int)roundf(x0 + (x1 - x0) * i / n), (int)roundf(y0 + (y1 - y0) * i / n), c, a * (1 - 0.45f * i / n));
}

// foglia con l'intaglio a V davvero trasparente: sotto si vedono l'acqua e le carpe
static void lily(float x, float y, float r, float notch, bool flower) {
  float nx = lcos(notch), ny = lsin(notch);
  for (int py = (int)(y - r - 1); py <= (int)(y + r + 1); py++)
    for (int px = (int)(x - r - 1); px <= (int)(x + r + 1); px++) {
      float dx = px - x, dy = py - y, d = sqrtf(dx * dx + dy * dy), e = r + 0.5f - d;
      if (e <= 0) continue;
      if (d > 0.8f && (dx * nx + dy * ny) / d > 0.90f) continue;
      float light = 0.5f - (dx + dy) / (3.2f * r);        // luce da in alto a sinistra
      blend(px, py, mix565(rgb(18, 84, 54), rgb(70, 160, 96), light), min(e, 1.0f));
    }
  if (flower) {
    softDot(x, y, 1.7f, rgb(226, 132, 160), 0.95f);
    blend((int)roundf(x), (int)roundf(y), rgb(244, 208, 120), 1);
  }
}

static void fxKoi(uint32_t now) {
  float dt = koiLast ? constrain((now - koiLast) / 1000.0f, 0.0f, 0.05f) : 0.025f;
  koiLast = now;
  const float orbit = turn(now, 15000);
  if (!koiInit) {
    koiInit = true;
    for (int f = 0; f < 2; f++) {
      koi[f].ang = f ? -PI / 2 : PI / 2;
      for (int i = 0; i < KOI_N; i++) { koi[f].x[i] = f ? 16 : 48; koi[f].y[i] = 16 + (f ? i : -i) * KOI_SEG; }
    }
  }
  // movimento: bersagli opposti sull'ellisse; il cibo chiama la più vicina
  int bite = -1;
  for (int i = 0; i < 6; i++) {
    if (food[i].on && now - food[i].t > 9000) food[i].on = false;
    if (food[i].on && (bite < 0 || (int32_t)(food[i].t - food[bite].t) < 0)) bite = i;
  }
  int hungry = -1;
  if (bite >= 0) {
    float d[2];
    for (int f = 0; f < 2; f++) d[f] = fabsf(koi[f].x[0] - food[bite].x) + fabsf(koi[f].y[0] - food[bite].y);
    hungry = d[1] < d[0];
  }
  const float breathe = 1 + 0.12f * lsin(turn(now, 23000));
  for (int f = 0; f < 2; f++) {
    float a = orbit + f * PI + 0.45f;                      // un poco avanti alla testa
    float tx = 32 + 18 * breathe * lcos(a), ty = 16 + 9 * breathe * lsin(a);
    if (f == hungry) { tx = food[bite].x; ty = food[bite].y; }
    koiMove(koi[f], tx, ty, dt);
    for (auto& fd : food) if (fd.on && fabsf(fd.x - koi[f].x[0]) < 2.5f && fabsf(fd.y - koi[f].y[0]) < 2.5f) fd.on = false;
  }

  // acqua con riflessi morbidi
  const float w1 = turn(now, 5700), w2 = turn(now, 7100), w3 = turn(now, 10500);
  const uint16_t DEEP = rgb(5, 26, 44), LIT = rgb(26, 86, 112);
  float sx[MW];
  for (int x = 0; x < MW; x++) sx[x] = lsin(x * 0.31f + w1);
  for (int y = 0; y < MH; y++) {
    float sy = lsin(y * 0.45f - w2);
    for (int x = 0; x < MW; x++) {
      float v = (sx[x] + sy + lsin((x + y) * 0.2f + w3)) * 0.333f;
      cv.drawPixel(x, y, mix565(DEEP, LIT, v > 0 ? v * v * 0.9f : 0));
    }
  }
  for (auto& r : ripples) {
    if (!r.t) continue;
    uint32_t a = now - r.t;
    if (a > 1400) { r.t = 0; continue; }
    for (int ring = 0; ring < 2; ring++) {
      int32_t age = (int32_t)a - ring * 400;
      if (age < 0) continue;
      float rad = age / 170.0f, al = (1 - a / 1400.0f) * (ring ? 0.4f : 0.65f);
      for (int k = 0; k < 24; k++) blend((int)roundf(r.x + rad * lcos(k * PI / 12)), (int)roundf(r.y + rad * lsin(k * PI / 12)), rgb(150, 200, 230), al);
    }
  }

  // corpo disegnato: nodi spostati di lato da un'onda che cresce verso la coda
  static const float RAD[KOI_N] = {0.9f, 1.45f, 1.75f, 1.8f, 1.65f, 1.4f, 1.1f, 0.8f, 0.55f, 0.4f};
  static float bx[2][KOI_N], by[2][KOI_N];
  const float swim = turn(now, 1150);
  for (int f = 0; f < 2; f++)
    for (int i = 0; i < KOI_N; i++) {
      const Koi& k = koi[f];
      int p = max(i - 1, 0), q = min(i + 1, KOI_N - 1);
      float dx = k.x[p] - k.x[q], dy = k.y[p] - k.y[q], l = sqrtf(dx * dx + dy * dy) + 0.001f;
      float lat = lsin(swim - i * 0.62f + f * 2.1f) * i * i * 0.021f;
      bx[f][i] = k.x[i] - dy / l * lat; by[f][i] = k.y[i] + dx / l * lat;
    }
  // ombre sul fondale: si sommano in una maschera, così le parti sovrapposte non si scuriscono due volte
  static uint8_t shade[MH][MW];
  memset(shade, 0, sizeof(shade));
  for (int f = 0; f < 2; f++)
    for (int i = 0; i < KOI_N; i++) {
      float cx = bx[f][i] + 2.5f, cy = by[f][i] + 3.0f, r = RAD[i] + 0.4f;
      for (int y = max(0, (int)(cy - r)); y <= min(MH - 1, (int)(cy + r + 1)); y++)
        for (int x = max(0, (int)(cx - r)); x <= min(MW - 1, (int)(cx + r + 1)); x++) {
          float e = r + 0.5f - sqrtf((x - cx) * (x - cx) + (y - cy) * (y - cy));
          if (e > 0) shade[y][x] = max<int>(shade[y][x], (int)(min(e, 1.0f) * 175));
        }
    }
  for (int y = 0; y < MH; y++) for (int x = 0; x < MW; x++) if (shade[y][x]) blend(x, y, rgb(1, 7, 14), shade[y][x] / 255.0f);

  // livree: yang avorio e corallo, yin ardesia e oro
  static const uint32_t SKIN[2][KOI_N] = {
    {0xE2D8CC, 0xE2D8CC, 0xE0603A, 0xE0603A, 0xE2D8CC, 0xE2D8CC, 0xE0603A, 0xE2D8CC, 0xE2D8CC, 0xD8CCC0},
    {0xE8AA3C, 0x5C5A92, 0x5C5A92, 0xE8AA3C, 0x5C5A92, 0x5C5A92, 0x5C5A92, 0xE8AA3C, 0x7674AC, 0x8E8CC0}};
  for (int f = 0; f < 2; f++) {
    const uint16_t FIN = f ? rgb(150, 146, 200) : rgb(236, 206, 190);
    // coda a ventaglio
    float dx = bx[f][KOI_N - 1] - bx[f][KOI_N - 3], dy = by[f][KOI_N - 1] - by[f][KOI_N - 3];
    float ta = atan2f(dy, dx) + lsin(swim - 6.0f + f * 2.1f) * 0.45f;
    for (int s = -1; s <= 1; s += 2)
      softLine(bx[f][KOI_N - 1], by[f][KOI_N - 1], bx[f][KOI_N - 1] + lcos(ta + s * 0.45f) * 3, by[f][KOI_N - 1] + lsin(ta + s * 0.45f) * 3, FIN, 0.8f);
    // pinne pettorali: remano, e in curva quella interna si apre di più
    float ha = atan2f(by[f][1] - by[f][3], bx[f][1] - bx[f][3]);
    for (int s = -1; s <= 1; s += 2) {
      float open = 2.0f + 0.32f * lsin(swim * 1 + (s > 0 ? 0 : 0.9f) + f) - s * koi[f].bend * 0.22f;
      float rx = bx[f][2] - lsin(ha) * s * 1.6f, ry = by[f][2] + lcos(ha) * s * 1.6f;
      softLine(rx, ry, rx + lcos(ha + s * open) * 2.8f, ry + lsin(ha + s * open) * 2.8f, FIN, 0.8f);
    }
    for (int i = KOI_N - 1; i >= 0; i--) softDot(bx[f][i], by[f][i], RAD[i], rgb24(SKIN[f][i]), 1);
  }
  for (auto& fd : food)
    if (fd.on) blend((int)fd.x, (int)fd.y, rgb(255, 209, 102), 0.75f + 0.25f * lsin(turn(now, 900)));

  const float bob = lsin(turn(now, 6100)) * 0.4f;
  lily(7, 5 + bob, 4.6f, 0.7f, false);
  lily(56, 26 - bob, 5.0f, 3.7f, true);
  lily(60, 4 + bob, 3.2f, 2.2f, false);
}

// =============================================================== MEDUSE
// Nuoto a due tempi: contrazione rapida che spinge, poi campana che si riapre e lunga planata.
// Ogni medusa ha 5 tentacoli da 7 nodi (Verlet, passo fisso di 25 ms, 3 giri di vincoli).
static const int JEL_N = 3, TEN_N = 5, TEN_K = 7, TEN_ITER = 3;
static const float TEN_SEG = 1.45f;
struct Jelly { float x, y, vy, ph, sp, size; uint32_t col; float tx[TEN_N][TEN_K], ty[TEN_N][TEN_K], ox[TEN_N][TEN_K], oy[TEN_N][TEN_K]; };
static Jelly jel[JEL_N];
static bool jelInit = false;
static uint32_t jelLast = 0;
static float jelRest = 0;
struct Plank { float x, y; };
static Plank plank[27];

static float jelSqueeze(float ph) {  // 0 aperta .. 1 stretta
  if (ph < 0.2f) return lsin(ph / 0.2f * PI / 2);
  float k = (ph - 0.2f) / 0.8f;
  return (1 - k) * (1 - k) * (1 - k * 0.5f);
}
static void jelAnchor(const Jelly& j, int k, float c, float& ax, float& ay) {
  float a = j.size * (1 - 0.30f * c);
  ax = j.x + (k - (TEN_N - 1) / 2.0f) * a * 0.42f;
  ay = j.y + 0.5f;
}
static void jelHang(Jelly& j) {  // tentacoli distesi sotto la campana, fermi
  for (int k = 0; k < TEN_N; k++) {
    float ax, ay;
    jelAnchor(j, k, 0, ax, ay);
    for (int s = 0; s < TEN_K; s++) { j.tx[k][s] = j.ox[k][s] = ax; j.ty[k][s] = j.oy[k][s] = ay + s * TEN_SEG; }
  }
}

static void jelStep(Jelly& j, int i, uint32_t now, float dt) {
  j.ph += dt * j.sp;
  if (j.ph >= 1) j.ph -= 1;
  const float c = jelSqueeze(j.ph);
  if (j.ph < 0.2f) j.vy -= 46 * dt;             // spinta
  j.vy += (1.1f - j.vy) * dt * 1.25f;            // l'acqua frena, poi affonda piano
  j.y += j.vy * dt;
  j.x += lsin(turn(now, 13000 + i * 2900) + i * 1.7f) * dt * 1.6f;
  j.x = constrain(j.x, 6.0f, 57.0f);
  if (j.y < -14) { j.y = MH + 5; j.vy = -2; jelHang(j); }
  else if (j.y > MH + 8) { j.y = MH + 5; j.vy = -4; }
  const float drift = lsin(turn(now, 4700) + i * 2.0f) * 5;
  for (int k = 0; k < TEN_N; k++) {
    for (int s = 1; s < TEN_K; s++) {
      float vx = (j.tx[k][s] - j.ox[k][s]) * 0.90f, vy = (j.ty[k][s] - j.oy[k][s]) * 0.90f;
      j.ox[k][s] = j.tx[k][s]; j.oy[k][s] = j.ty[k][s];
      j.tx[k][s] += vx + (drift + (k - 2) * 1.2f) * dt * dt * s;
      j.ty[k][s] += vy + 16 * dt * dt;
    }
    jelAnchor(j, k, c, j.tx[k][0], j.ty[k][0]);
    for (int n = 0; n < TEN_ITER; n++)
      for (int s = 1; s < TEN_K; s++) {
        float dx = j.tx[k][s] - j.tx[k][s - 1], dy = j.ty[k][s] - j.ty[k][s - 1];
        float l = sqrtf(dx * dx + dy * dy) + 0.0001f, e = (l - TEN_SEG) / l;
        if (s == 1) { j.tx[k][s] -= dx * e; j.ty[k][s] -= dy * e; }
        else { j.tx[k][s] -= dx * e * 0.5f; j.ty[k][s] -= dy * e * 0.5f; j.tx[k][s - 1] += dx * e * 0.5f; j.ty[k][s - 1] += dy * e * 0.5f; }
      }
    // rete di sicurezza: un nodo finito lontano (o NaN) rimette a posto tutta la medusa
    float far = fabsf(j.tx[k][TEN_K - 1] - j.x) + fabsf(j.ty[k][TEN_K - 1] - j.y);
    if (!(far < 30)) { jelHang(j); return; }
  }
}

static void fxJelly(uint32_t now) {
  float dt = jelLast ? min((now - jelLast) / 1000.0f, 0.05f) : 0.025f;  // al massimo 50 ms
  jelLast = now;
  if (!jelInit) {
    jelInit = true;
    static const uint32_t COL[JEL_N] = {0x62D2DE, 0xA98CF0, 0x56C8AE};
    for (int i = 0; i < JEL_N; i++) {
      jel[i].x = 12 + i * 20; jel[i].y = 10 + (i * 9) % 20; jel[i].vy = 0;
      jel[i].ph = i * 0.37f; jel[i].sp = 0.30f + i * 0.035f; jel[i].size = 5.4f - i * 0.6f; jel[i].col = COL[i];
      jelHang(jel[i]);
    }
    for (int i = 0; i < 27; i++) { plank[i].x = random(MW * 10) / 10.0f; plank[i].y = random(MH * 10) / 10.0f; }
  }
  jelRest += dt;
  while (jelRest >= 0.025f) {
    jelRest -= 0.025f;
    for (int i = 0; i < JEL_N; i++) jelStep(jel[i], i, now, 0.025f);
  }
  // abisso
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, mix565(rgb(10, 20, 62), rgb(4, 5, 26), y / 31.0f));
  // plancton su tre profondità: più lontano, più lento e più fioco
  for (int i = 0; i < 27; i++) {
    Plank& p = plank[i];
    const int z = i % 3;
    p.y -= dt * (0.35f + z * 0.35f);
    p.x += lsin(turn(now, 9000 + i * 370) + i) * dt * (0.3f + z * 0.3f);
    if (p.y < 0) { p.y += MH; p.x = random(MW * 10) / 10.0f; }
    if (p.x < 0) p.x += MW; else if (p.x >= MW) p.x -= MW;
    float v = 0.5f + 0.5f * lsin(turn(now, 3100 + i * 230) + i * 1.9f);
    blend((int)p.x, (int)p.y, z == 2 ? rgb(120, 220, 220) : rgb(100, 130, 230), (0.18f + z * 0.13f) * (0.4f + 0.6f * v));
  }
  for (int i = 0; i < JEL_N; i++) {
    const Jelly& j = jel[i];
    const float c = jelSqueeze(j.ph), glow = 0.62f + 0.38f * c;  // la luce respira con la spinta
    const uint16_t col = rgb24(j.col), pale = mix565(col, rgb(214, 232, 240), 0.55f);
    for (int k = 0; k < TEN_N; k++) {
      const bool arm = k == 2;                                    // braccio centrale, più chiaro
      for (int s = 1; s < TEN_K; s++) {
        float a = (arm ? 0.85f : 0.62f) * (1 - s / (float)(TEN_K + 1)) * (0.6f + 0.4f * glow);
        blend((int)roundf(j.tx[k][s]), (int)roundf(j.ty[k][s]), arm ? pale : col, a);
      }
    }
    // campana: mezza ellisse velata, bordo luminoso, cuore chiaro
    const float a = j.size * (1 - 0.30f * c), b = j.size * (0.82f + 0.24f * c);
    for (int py = (int)floorf(j.y - b - 1); py <= (int)ceilf(j.y); py++)
      for (int px = (int)floorf(j.x - a - 1); px <= (int)ceilf(j.x + a + 1); px++) {
        float dx = (px - j.x) / a, dy = (py - j.y) / b, d = sqrtf(dx * dx + dy * dy);
        float edge = constrain((1.12f - d) * 4, 0.0f, 1.0f);
        if (edge <= 0) continue;
        blend(px, py, col, edge * (0.30f + 0.55f * d * d) * (0.75f + 0.25f * glow));
        if (d < 0.5f) blend(px, py, pale, (0.5f - d) * 1.3f * glow);
      }
    for (int k = 0; k < TEN_N; k++) blend((int)roundf(j.tx[k][0]), (int)roundf(j.ty[k][0]), pale, 0.55f + 0.3f * c);
  }
}

// ============================================================== AURORA
// Due sipari di luce appesi in cielo. Per ogni colonna: un orlo inferiore netto, smeraldo, e raggi verticali
// che salgono sfumando in ciano, viola e indaco. Le pieghe nascono da onde lente a passi diversi lungo X.
static void fxAurora2(uint32_t now) {
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, mix565(rgb(4, 6, 22), rgb(6, 16, 30), y / 31.0f));
  static const uint8_t ST[][2] = {{4, 3}, {13, 1}, {19, 6}, {27, 2}, {36, 4}, {43, 1}, {50, 6}, {57, 2}, {61, 8}, {9, 9}};
  for (int i = 0; i < 10; i++) blend(ST[i][0], ST[i][1], rgb(200, 210, 235), 0.28f + 0.22f * lsin(turn(now, 4200 + i * 510) + i * 2.0f));
  // tempi lenti: un respiro completo dura da 17 a 47 secondi
  const float a1 = turn(now, 31000), a2 = turn(now, 19000), a3 = turn(now, 47000), a4 = turn(now, 23000), a5 = turn(now, 17000);
  for (int x = 0; x < MW; x++) {
    float r[MH] = {0}, g[MH] = {0}, b[MH] = {0};
    for (int s = 0; s < 2; s++) {
      const float o = s * 2.4f, u = x + 5 * lsin(x * 0.07f + a1 + o);   // la stoffa si stira e si addensa
      const float base = (s ? 18.0f : 24.5f) + 2.6f * lsin(x * 0.085f + a2 + o) + 1.3f * lsin(x * 0.19f - a4 + o);
      const float high = (s ? 14.0f : 20.0f) + 3.0f * lsin(x * 0.12f - a3 + o);
      const float fold = 0.5f + 0.5f * lsin(u * 0.42f + a5 + o), ray = 0.5f + 0.5f * lsin(u * 1.15f - a2 * 2 + o);
      const float drape = 0.5f + 0.5f * lsin(x * 0.055f - a1 + o * 1.7f);
      const float power = (0.22f + 0.58f * fold * fold + 0.20f * ray) * (0.35f + 0.65f * drape) * (s ? 0.95f : 1.45f);
      for (int y = max(0, (int)(base - high)); y <= min(MH - 1, (int)base + 1); y++) {
        float k = (base - y) / high;                                    // 0 all'orlo, 1 in cima
        float v = k < 0 ? max(0.0f, 1 + k * high) * 0.7f : (1 - k) * (1 - k * 0.12f);
        v *= power;
        if (k < 0) k = 0;
        // smeraldo -> acquamarina -> ciano -> viola -> indaco
        float cr, cg, cb;
        if (k < 0.30f) { float q = k / 0.30f; cr = 30 + 8 * q; cg = 190 - 24 * q; cb = 112 + 66 * q; }
        else if (k < 0.55f) { float q = (k - 0.30f) / 0.25f; cr = 38 + 112 * q; cg = 166 - 86 * q; cb = 178 + 42 * q; }
        else { float q = (k - 0.55f) / 0.45f; cr = 150 - 50 * q; cg = 80 - 26 * q; cb = 220 - 40 * q; }
        r[y] += cr * v; g[y] += cg * v; b[y] += cb * v;
      }
    }
    for (int y = 0; y < MH; y++) {
      if (r[y] + g[y] + b[y] < 1) continue;
      uint16_t p = cv.getPixel(x, y);
      cv.drawPixel(x, y, rgb(min(205, r565(p) + (int)r[y]), min(215, g565(p) + (int)g[y]), min(210, b565(p) + (int)b[y])));
    }
  }
  // bosco in silhouette
  static const uint8_t PX[] = {2, 9, 15, 22, 30, 37, 44, 51, 58, 63};
  static const uint8_t PH[] = {6, 4, 6, 5, 4, 6, 5, 6, 4, 5};
  for (int i = 0; i < 10; i++)
    for (int k = 0; k < PH[i]; k++) cv.drawFastHLine(PX[i] - k / 2, 32 - PH[i] + k, k / 2 * 2 + 1, rgb(5, 22, 20));
  cv.drawFastHLine(0, 31, MW, rgb(20, 34, 40));
}

// =============================================================== PLASMA
// Quattro onde a passi diversi, tarate sui 64x32: orizzontale 38 px, verticale 22 px, diagonale 27 px,
// radiale 17 px da un centro che si sposta. La somma percorre una tavolozza ciclica.
static void fxPlasma2(uint32_t now) {
  static uint8_t PAL[256][3];
  static bool ready = false;
  if (!ready) {
    ready = true;
    static const uint8_t K[6][3] = {{14, 26, 92}, {18, 96, 142}, {30, 140, 146}, {104, 56, 150}, {176, 70, 122}, {206, 122, 72}};
    for (int i = 0; i < 256; i++) {
      float p = i * 6 / 256.0f;
      int a = (int)p % 6, b = (a + 1) % 6;
      float f = p - (int)p;
      f = f * f * (3 - 2 * f);
      for (int c = 0; c < 3; c++) PAL[i][c] = K[a][c] + (K[b][c] - K[a][c]) * f;
    }
  }
  const float a1 = turn(now, 21000), a2 = turn(now, 17000), a3 = turn(now, 26000), a4 = turn(now, 13000);
  const float cx = 32 + 17 * lsin(turn(now, 37000)), cy = 16 + 9 * lsin(turn(now, 29000) + 1);
  const float cyc = (now % 48000) * 256.0f / 48000;
  float h[MW];
  for (int x = 0; x < MW; x++) h[x] = lsin(x * (2 * PI / 38) + a1);
  for (int y = 0; y < MH; y++) {
    const float v = lsin(y * (2 * PI / 22) - a2);
    for (int x = 0; x < MW; x++) {
      const float d = sqrtf((x - cx) * (x - cx) + (y - cy) * (y - cy));
      const float s = h[x] + v + lsin((x + y) * 0.7071f * (2 * PI / 27) + a3) + lsin(d * (2 * PI / 17) - a4);
      const uint8_t* p = PAL[(int)(s * 30 + cyc + 512) & 255];   // -4..4 copre poco meno di un giro
      cv.drawPixel(x, y, rgb(p[0], p[1], p[2]));
    }
  }
}

// ============================================================ dispatcher
bool fx2Render(const String& n, uint32_t now) {
  if (n == "cats") fxCats(now);
  else if (n == "escalator") fxEscalator(now);
  else if (n == "koi") fxKoi(now);
  else if (n == "jelly") fxJelly(now);
  else if (n == "aurora") fxAurora2(now);
  else if (n == "snow" || n == "matrix") fxSnow(now);           // dopo "||" il nome che la scena sostituisce
  else if (n == "fireflies" || n == "starfield") fxFireflies(now);
  else if (n == "clouds" || n == "nebula") fxClouds(now);
  else if (n == "plasma") fxPlasma2(now);
  else return false;
  return true;
}

// Tocchi e trascinamenti dall'app (arrivano ogni ~60 ms mentre il dito si muove)
bool fx2Tap(const String& n, int x, int y) {
  uint32_t now = millis();
  x = constrain(x, 0, MW - 1); y = constrain(y, 0, MH - 1);
  if (n == "cats") { fxCatsTap(x, y, now); return true; }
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
  if (n == "snow" || n == "matrix") { fxSnowTap(x, y, now); return true; }
  if (n == "fireflies" || n == "starfield") { fxFirefliesTap(x, y, now); return true; }
  if (n == "clouds" || n == "nebula") { fxCloudsTap(x, y, now); return true; }
  if (n == "jelly") {
    int best = 0; float bd = 1e9;
    for (int i = 0; i < JEL_N; i++) { float d = fabsf(jel[i].x - x) + fabsf(jel[i].y - y); if (d < bd) { bd = d; best = i; } }
    jel[best].ph = 0;
    return true;
  }
  return false;
}
