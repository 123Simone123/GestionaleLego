// Cinque scene: scala mobile, gatti alla finestra, lampione nella neve, lucciole, sopra le nuvole.
// Stesso codice, passo per passo, in sim/Scenes.kt dell'app.
// Si disegna a 8 bit per canale in una tela propria e si passa ai 565 solo alla fine:
// sfumature e bordi restano morbidi anche dove i LED hanno pochi livelli.
#include "app.h"

static uint8_t pic[MH][MW][3];

static inline float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
static inline float ease(float v) { v = clamp01(v); return v * v * (3 - 2 * v); }
static inline float lerpf(float a, float b, float k) { return a + (b - a) * k; }
static uint32_t mix24(uint32_t a, uint32_t b, float k) {
  k = clamp01(k);
  int r = (int)lerpf((a >> 16) & 255, (b >> 16) & 255, k), g = (int)lerpf((a >> 8) & 255, (b >> 8) & 255, k), l = (int)lerpf(a & 255, b & 255, k);
  return (uint32_t)r << 16 | (uint32_t)g << 8 | (uint32_t)l;
}
static void ink(int x, int y, uint32_t c, float a) {
  if (x < 0 || y < 0 || x >= MW || y >= MH || a <= 0) return;
  if (a > 1) a = 1;
  uint8_t* p = pic[y][x];
  p[0] = (uint8_t)(p[0] + ((int)((c >> 16) & 255) - p[0]) * a + 0.5f);
  p[1] = (uint8_t)(p[1] + ((int)((c >> 8) & 255) - p[1]) * a + 0.5f);
  p[2] = (uint8_t)(p[2] + ((int)(c & 255) - p[2]) * a + 0.5f);
}
// pixel di sfondo con retino 4x4: la sfumatura non fa gradini
static void base(int x, int y, uint32_t c) {
  static const uint8_t B[16] = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
  const float q = (B[(y & 3) * 4 + (x & 3)] - 7.5f) * 0.42f;
  for (int i = 0; i < 3; i++) pic[y][x][i] = (uint8_t)constrain((float)((c >> (16 - i * 8)) & 255) + q, 0.0f, 255.0f);
}
static void glow(float cx, float cy, float r, uint32_t c, float a) {
  for (int y = (int)floorf(cy - r); y <= (int)ceilf(cy + r); y++)
    for (int x = (int)floorf(cx - r); x <= (int)ceilf(cx + r); x++) {
      const float d = ((x - cx) * (x - cx) + (y - cy) * (y - cy)) / (r * r);
      if (d < 1) ink(x, y, c, (1 - d) * (1 - d) * a);
    }
}
static void show() {
  uint16_t* out = cv.getBuffer();
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) out[y * MW + x] = rgb(pic[y][x][0], pic[y][x][1], pic[y][x][2]);
}
static inline float lap(uint32_t now, uint32_t period) { return (now % period) * (2 * PI / period); }

// campana morbida exp(-q) da tabella: per ogni pixel costa molto meno di expf()
struct BellTable { float v[132]; BellTable() { for (int i = 0; i < 132; i++) v[i] = expf(-i / 16.0f); } };
static const BellTable BELL;
static inline float bell(float q) { if (q > 8) return 0; q *= 16; const int i = (int)q; return BELL.v[i] + (BELL.v[i + 1] - BELL.v[i]) * (q - i); }
static inline float bump(float v, float w) { return bell(v * v / (w * w)); }

// Fondali fermi: si calcolano una volta quando la scena entra in campo, poi si copiano.
static uint8_t back[MH][MW][3];
static int backOf = 0;                                                // scena a cui appartiene il fondale salvato
static bool backReady(int id) { if (backOf != id) return false; memcpy(pic, back, sizeof(pic)); return true; }
static void backSave(int id) { memcpy(back, pic, sizeof(pic)); backOf = id; }

// punto più piccolo di un LED: la luce si divide tra i quattro vicini, così scorre senza scatti
static void spark(float x, float y, uint32_t c, float a) {
  const int ix = (int)floorf(x), iy = (int)floorf(y);
  const float fx = x - ix, fy = y - iy;
  ink(ix, iy, c, (1 - fx) * (1 - fy) * a); ink(ix + 1, iy, c, fx * (1 - fy) * a);
  ink(ix, iy + 1, c, (1 - fx) * fy * a); ink(ix + 1, iy + 1, c, fx * fy * a);
}
// numero "a caso" ma sempre uguale per la stessa coppia: 0..1
static float dice(uint32_t a, uint32_t b) {
  uint32_t h = a * 374761393u + b * 668265263u;
  h = (h ^ (h >> 13)) * 1274126177u;
  return ((h ^ (h >> 16)) & 0xFFFF) / 65536.0f;
}
static inline float frac(uint32_t now, uint32_t period) { return (now % period) / (float)period; }

// Il dito: posizione inseguita e forza `k` che sale in fretta e svanisce piano. Un'istanza per scena.
struct Touch { float x, y, tx, ty, k; uint32_t t, last; bool on; };
static void press(Touch& q, int x, int y, uint32_t now) {
  q.tx = x; q.ty = y; q.t = now;
  if (!q.on || q.k < 0.02f) { q.x = x; q.y = y; }
  q.on = true;
}
static void follow(Touch& q, uint32_t now, int hold) {
  const float dt = min((uint32_t)(now - q.last), (uint32_t)100) / 1000.0f;
  q.last = now;
  if (!q.on) return;
  const bool down = (int32_t)(now - q.t) < hold;
  q.k += ((down ? 1 : 0) - q.k) * min(1.0f, dt * (down ? 6.0f : 1.8f));
  q.x += (q.tx - q.x) * min(1.0f, dt * 8); q.y += (q.ty - q.y) * min(1.0f, dt * 8);
  if (!down && q.k < 0.01f) { q.k = 0; q.on = false; }
}

// ---- volumi morbidi: capsule fuse tra loro come argilla (unione sfumata), con luce di bordo dall'alto a destra.
struct Cap { float ax, ay, ar, bx, by, br; uint32_t c; };
struct Look { uint32_t lo, rim; float loA, rimA, rimAll; };               // ombra, luce di bordo; rimAll: quota di bordo anche dove la luce non batte
static void clay(const Cap* p, int n, float k, const Look& L) {
  float x0 = 99, y0 = 99, x1 = -99, y1 = -99;
  for (int i = 0; i < n; i++) {
    const float r = max(p[i].ar, p[i].br) + 1;
    x0 = min(x0, min(p[i].ax, p[i].bx) - r); x1 = max(x1, max(p[i].ax, p[i].bx) + r);
    y0 = min(y0, min(p[i].ay, p[i].by) - r); y1 = max(y1, max(p[i].ay, p[i].by) + r);
  }
  const int ix0 = max(0, (int)floorf(x0)), ix1 = min(MW - 1, (int)ceilf(x1)), iy0 = max(0, (int)floorf(y0)), iy1 = min(MH - 1, (int)ceilf(y1));
  for (int y = iy0; y <= iy1; y++)
    for (int x = ix0; x <= ix1; x++) {
      float d = 99, nx = 0, ny = 0;
      uint32_t c = p[0].c;
      for (int i = 0; i < n; i++) {
        const Cap& q = p[i];
        const float dx = q.bx - q.ax, dy = q.by - q.ay, l2 = dx * dx + dy * dy;
        const float t = l2 > 0.0001f ? clamp01(((x - q.ax) * dx + (y - q.ay) * dy) / l2) : 0;
        const float ex = x - q.ax - dx * t, ey = y - q.ay - dy * t, m = ex * ex + ey * ey, far = lerpf(q.ar, q.br, t) + d + k;
        if (i && far > 0 && m >= far * far) continue;                        // troppo lontana per cambiare qualcosa: niente radice
        const float l = sqrtf(m) + 0.0001f, e = l - lerpf(q.ar, q.br, t);
        const float h = i ? clamp01(0.5f + 0.5f * (d - e) / k) : 1;        // 1 = vince la capsula nuova
        if (h <= 0) continue;
        d = lerpf(d, e, h) - k * h * (1 - h);
        nx = lerpf(nx, ex / l, h); ny = lerpf(ny, ey / l, h);
        if (h >= 0.5f) c = q.c;
      }
      const float cov = clamp01(0.5f - d);
      if (cov <= 0) continue;
      const float edge = 1 - clamp01(-d / 3.2f);                          // 0 al centro, 1 sul bordo
      const float lit = nx * 0.42f - ny * 0.91f;
      c = mix24(c, L.lo, clamp01(-lit) * edge * L.loA);
      c = mix24(c, L.rim, max(L.rimAll, clamp01(lit * 1.2f + 0.1f)) * clamp01(edge * 3.2f - 2.1f) * L.rimA);
      ink(x, y, c, cov);
    }
}

// ======================================================== SCALA MOBILE
// Due sagome scure abbracciate, ferme, mentre tutto il mondo luminoso corre verso il basso a sinistra: stanno salendo.
// Ordine: notte e fasci lontani > scie di luce > vetro, passamano, gradini > scie rapide > le due sagome, sempre per ultime.
// Tutto torna al punto di partenza ogni 12 s esatti, quindi il ciclo non ha giunture.
static const float ESC_C = 0.922f, ESC_S = 0.387f;               // direzione della salita (22,8 gradi)
struct Trail { float at, lane, w, len; uint32_t c; float a; };       // posto lungo la corsa, corsia, spessore, lunghezza
static const Trail TRAILS[12] = {
  {4, 4.5f, 1.0f, 40, 0xF0A84A, 0.70f}, {46, 7.5f, 0.7f, 30, 0x4AA8B8, 0.55f}, {22, 11.0f, 1.5f, 46, 0xFFE0A3, 0.62f}, {63, 14.0f, 0.8f, 28, 0xE08A78, 0.45f},
  {38, 17.0f, 1.2f, 44, 0xF0A84A, 0.80f}, {74, 20.0f, 0.8f, 34, 0xFFE0A3, 0.70f}, {12, 22.5f, 1.4f, 42, 0xF0A84A, 0.72f}, {54, 25.5f, 0.7f, 30, 0x4AA8B8, 0.50f},
  {30, 33.0f, 1.0f, 36, 0xF0A84A, 0.42f}, {68, 36.5f, 0.8f, 30, 0xB86A90, 0.30f}, {8, 40.0f, 1.2f, 38, 0xF0A84A, 0.34f}, {48, 0.5f, 0.9f, 34, 0xB86A90, 0.34f}};
static const uint8_t LANE[12] = {0, 2, 1, 0, 1, 2, 0, 2, 1, 0, 2, 1};   // velocità di ogni corsia, sfalsate tra vicine
static const Trail SPARKS[6] = {
  {6, 2.5f, 0.45f, 8, 0xFFE0A3, 0.35f}, {40, 9.0f, 0.40f, 6, 0xFFE0A3, 0.30f}, {70, 13.0f, 0.45f, 9, 0xF0A84A, 0.32f},
  {25, 44.0f, 0.45f, 8, 0xFFE0A3, 0.30f}, {58, 48.0f, 0.40f, 6, 0x9AD0DA, 0.24f}, {84, 6.0f, 0.40f, 7, 0x9AD0DA, 0.26f}};
// Testa brillante e coda lunga, come in una foto a lunga esposizione. `off` è la strada già fatta, ridotta a un solo periodo:
// lungo lo schermo `u` va da -12 a 59, quindi per restare nel giro basta al massimo una correzione.
static inline float streakOff(const Trail& t, float run, float period) { const float d = run - t.at; return d - floorf(d / period) * period; }
static inline float streak(const Trail& t, float u, float off, float period) {
  float d = u + off;
  if (d < 0) d += period; else if (d >= period) d -= period;
  if (d >= t.len) return 0;
  const float k = d / t.len, tail = 1 - k * k * (3 - 2 * k);
  return d < 2.5f ? ease(d * 0.4f) * tail : tail;
}

void fxEscalator(uint32_t now) {
  const float q = (now % 12000) / 12000.0f;
  const float mid[3] = {q * 160, q * 240, q * 320}, quick = q * 384;    // corsie a 13, 20 e 27 px/s: 2, 3 e 4 giri esatti in 12 s
  // --- 1. notte: petrolio, indaco, viola caldo; fasci e archi sfocati a 0,4x
  if (!backReady(1)) {
    for (int y = 0; y < MH; y++)
      for (int x = 0; x < MW; x++) {
        const float k = clamp01((x * 0.55f + (MH - 1 - y) * 1.0f) / 66);
        base(x, y, k < 0.55f ? mix24(0x101A30, 0x24304C, k / 0.55f) : mix24(0x24304C, 0x3D2E3A, (k - 0.55f) / 0.45f));
      }
    backSave(1);
  }
  static const float FAR[5][4] = {{0.05f, -9, 13, 0.34f}, {0.25f, 7, 11, 0.26f}, {0.45f, -14, 14, 0.30f}, {0.66f, 2, 12, 0.32f}, {0.86f, -6, 10, 0.24f}};
  static const uint32_t FARC[5] = {0xB87038, 0x3A7C90, 0x8A4A66, 0xC08A4A, 0x4A5C9A};
  for (int i = 0; i < 5; i++) {
    float f = FAR[i][0] + q; f -= floorf(f);
    const float x = 80 - f * 96, y = 13 - (x - 32) * 0.42f + FAR[i][1];
    glow(x, y, FAR[i][2], FARC[i], FAR[i][3] * ease(f * 8) * ease((1 - f) * 8));
  }
  for (int i = 0; i < 2; i++) {                                       // archi della galleria
    float f = q + i * 0.5f; f -= floorf(f);
    const float cx = 104 - f * 144, a = 0.20f * ease(f * 6) * ease((1 - f) * 6);
    for (int y = 0; y < MH; y++)
      for (int x = 0; x < MW; x++) {
        const float dx = x - cx, dy = (y - 38) * 0.85f, r2 = dx * dx + dy * dy;
        if (r2 <= 23 * 23 || r2 >= 45 * 45) continue;
        const float d = sqrtf(r2) - 34;
        ink(x, y, i ? 0x6A7FB4 : 0xC08A5A, a * bump(d, 4.2f));
      }
  }
  // --- 2. scie di luce lungo la diagonale, 1x
  const float rail = 29.3f;                                            // corsia del passamano
  float flux = 0;                                                      // luce che in questo momento passa dietro alla coppia
  for (int i = 0; i < 8; i++) flux += streak(TRAILS[i], 20, streakOff(TRAILS[i], mid[LANE[i]], 80), 80) * TRAILS[i].a;
  flux = clamp01(flux * 0.55f);
  glow(28, 15, 19, 0xE09A50, 0.34f + 0.16f * flux);                     // controluce che stacca le sagome
  for (int i = 0; i < 12; i++) {
    const Trail& t = TRAILS[i];
    const float reach = t.w * 4.2f, off = streakOff(t, mid[LANE[i]], 80);
    for (int x = 0; x < MW; x++) {                                       // si visitano solo i LED dentro la corsia
      const float vx = x * ESC_S;
      const int y0 = max(0, (int)ceilf((t.lane - reach - vx) / ESC_C)), y1 = min(MH - 1, (int)floorf((t.lane + reach - vx) / ESC_C));
      for (int y = y0; y <= y1; y++) {
        const float m = streak(t, x * ESC_C - y * ESC_S, off, 80);
        if (m <= 0) continue;
        const float d = vx + y * ESC_C - t.lane;
        ink(x, y, t.c, (bump(d, t.w) + 0.28f * bump(d, t.w * 2.4f)) * m * t.a);
      }
    }
  }
  // --- 3. vetro, passamano sottile, gradini
  const float roll = q * 221.3f;                                        // la stessa corsa vista in orizzontale
  for (int x = 0; x < MW; x++) {
    float p = (x + roll) / 22.13f; p -= floorf(p);
    const float post = bump((p - 0.5f) * 22.13f, 0.7f);
    float h = (x + roll) / 36.883f; h = (h - floorf(h) - 0.5f) * 36.883f;
    const float shine = bump(h, 7);
    const float st = floorf((x - 22.0f) / 11), top = 29.2f - st * 4.62f;
    for (int y = 0; y < MH; y++) {
      const float v = x * ESC_S + y * ESC_C, d = v - rail;
      if (d > 0) { ink(x, y, 0x0E1626, 0.46f * clamp01(d)); if (post > 0) ink(x, y, 0x5A7898, 0.30f * post * clamp01(d)); }
      if (d > -5.1f && d < 5.1f) {
        ink(x, y, 0xC78230, bump(d, 1.8f) * (0.26f + 0.26f * shine));
        ink(x, y, mix24(0xD9933B, 0xFFE0A3, shine), bump(d, 0.62f) * (0.62f + 0.38f * shine));
      }
      const float e = y - top;
      if (e > -1) {
        ink(x, y, mix24(0x26304A, 0x101626, e / 7), clamp01((e + 1) * 0.6f) * 0.82f);
        if (e < 2.2f) ink(x, y, mix24(0x7A5226, 0xF0B66A, shine), bump(e, 0.75f) * (0.45f + 0.45f * shine));
      }
    }
  }
  // --- 4. scie brevi e rapide, 1,6x, negli spazi vuoti
  for (const Trail& t : SPARKS) {
    const float off = streakOff(t, quick, 96);
    for (int x = 0; x < MW; x++) {
      const float vx = x * ESC_S;
      const int y0 = max(0, (int)ceilf((t.lane - 1.3f - vx) / ESC_C)), y1 = min(MH - 1, (int)floorf((t.lane + 1.3f - vx) / ESC_C));
      for (int y = y0; y <= y1; y++) ink(x, y, t.c, bump(vx + y * ESC_C - t.lane, t.w) * streak(t, x * ESC_C - y * ESC_S, off, 96) * t.a * 1.4f);
    }
  }
  // --- 5. le due sagome: ferme, solo un respiro lentissimo e un dondolio appena accennato
  const float b1 = 0.2f * sinf(lap(now, 4000)), b2 = 0.2f * sinf(lap(now, 4000) + 1.9f), sw = 0.18f * sinf(lap(now, 6000));
  const uint32_t C1 = 0x0C101C, C2 = 0x090D17;
  const float rimA = 0.72f + 0.28f * flux;
  const Look SH = {0x070A12, mix24(0xC08848, 0xF0B66A, flux), 0.5f, rimA, 0.30f}, AR = {0x070A12, 0xB07A40, 0.3f, 0.55f * rimA, 0.10f};
  const float ax = 25.6f + sw, ay = b1, bx = 29.9f + sw, by = b2;
  // il più alto: cappotto fino al bordo, busto, spalle, collo pieno con colletto, testa ovale (cima a y=7)
  const Cap one[] = {
    {ax + 2.3f, 18.6f, 1.5f, ax + 2.4f, 33, 2.4f, C2},
    {ax - 0.5f, 33, 2.6f, ax - 0.2f, 22.5f, 2.3f, C2},
    {ax - 0.2f, 22.5f, 2.3f, ax - 0.1f, 16.0f + ay, 2.65f, C1},
    {ax - 1.5f, 14.9f + ay, 1.4f, ax + 0.6f, 13.7f + ay, 1.55f, C1},
    {ax + 0.3f, 13.6f + ay, 1.75f, ax + 0.6f, 11.6f + ay, 1.7f, C1},
    {ax + 0.4f, 8.9f + ay, 2.15f, ax + 1.0f, 10.0f + ay, 1.95f, C1}};
  clay(one, 6, 0.8f, SH);
  // l'altro, stretto a lui: testa china verso il compagno (cima a y=10)
  const Cap two[] = {
    {bx + 0.9f, 33, 2.5f, bx + 0.6f, 24.5f, 2.15f, C2},
    {bx + 0.6f, 24.5f, 2.15f, bx + 0.6f, 18.6f + by, 2.5f, C1},
    {bx + 0.4f, 16.4f + by, 1.35f, bx + 2.0f, 17.6f + by, 1.45f, C1},
    {bx + 0.7f, 16.4f + by, 1.7f, bx + 0.5f, 14.5f + by, 1.6f, C1},
    {bx + 0.6f, 11.8f + by, 2.05f, bx - 0.1f, 12.9f + by, 1.85f, C1}};
  clay(two, 5, 0.8f, SH);
  const Cap arm1[] = {{ax + 1.2f, 16.5f + ay, 1.3f, bx + 1.0f, 18.4f + by, 1.3f, C1}, {bx + 1.0f, 18.4f + by, 1.3f, bx + 2.7f, 20.9f + by, 1.05f, C1}};
  clay(arm1, 2, 0.8f, AR);                                                 // un braccio attorno alla schiena
  const Cap arm2[] = {{bx - 0.6f, 21.5f + by, 1.15f, ax - 0.6f, 22.5f + ay, 1.15f, C1}, {ax - 0.6f, 22.5f + ay, 1.15f, ax - 2.1f, 20.7f + ay, 0.95f, C1}};
  clay(arm2, 2, 0.8f, AR);                                                 // l'altro attorno alla vita
  show();
}

// ================================================ GATTI ALLA FINESTRA
// Due gatti seduti di spalle sul davanzale guardano la pioggia sulla città. Solo sagome, code, respiro e un orecchio ogni tanto.
static Touch paneTap;
void fxCatsTap(int x, int y, uint32_t now) { press(paneTap, x, y, now); }

static const float MOON_X = 49, MOON_Y = 7;
static void catsBack() {
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      if (y >= 26) {                                                       // davanzale, sfiorato dalla luna sul bordo
        const float d = (x - 45) / 30.0f;
        base(x, y, y == 26 ? mix24(0x3B4F72, 0x526A91, 1 - d * d) : mix24(0x2A2738, 0x15131D, (y - 27) / 4.0f));
      } else if (x < 5 || x > 58 || y < 2) {
        const float in = x < 5 ? x / 4.0f : x > 58 ? (63 - x) / 4.0f : 0.5f;
        base(x, y, mix24(0x15131D, 0x211D2B, in));
      } else {
        const float k = (y - 2) / 23.0f;
        base(x, y, k < 0.5f ? mix24(0x0A1124, 0x172745, k * 2) : mix24(0x172745, 0x263B5E, k * 2 - 1));
      }
    }
  for (int y = 2; y < 26; y++)
    for (int x = 5; x < 59; x++) {
      const float dx = x - MOON_X, dy = y - MOON_Y, q = dx * dx + dy * dy;
      ink(x, y, 0x6F8FC0, 0.34f * bell(q / 70));                            // alone
      const float disc = clamp01(3.5f - sqrtf(q)), cut = clamp01(3.3f - sqrtf((dx + 1.7f) * (dx + 1.7f) + (dy + 0.9f) * (dy + 0.9f)));
      ink(x, y, 0xF2E8CC, disc * (1 - cut) * 0.95f);                        // falce
    }
}
// Una coda da 8 nodi: ogni segmento piega un po' più del precedente e l'onda corre verso la punta, in ritardo, come nelle carpe.
static void catTail(float x, float y, float a0, float curl, float len, float wave, float amp, float r, uint32_t c, const Look& L) {
  Cap t[8];
  for (int i = 0; i < 8; i++) {
    const float a = a0 + curl * i + amp * (0.25f + i * 0.125f) * sinf(wave - i * 0.55f);
    const float nx = x + cosf(a) * len, ny = y + sinf(a) * len;
    t[i] = {x, y, r - i * 0.05f, nx, ny, r - (i + 1) * 0.05f, c};
    x = nx; y = ny;
  }
  clay(t, 8, 0.6f, L);
}
// (cx) centro, (w) larghezza, (tilt) inclinazione della testa in px, (br) respiro, (earL, earR) scatto delle orecchie
static void catBack(float cx, float w, float slim, float tilt, float br, float earL, float earR, uint32_t c, const Look& L) {
  const float hx = cx + tilt, sy = 19.0f - br;
  const Cap body[] = {
    {cx - w * 0.38f, 23.4f, w * 0.60f, cx + w * 0.38f, 23.4f, w * 0.60f, c},       // fianchi seduti
    {cx, 22.0f, w * 0.74f, cx, sy, slim, c},                                         // schiena e spalle
    {cx, sy - 1.5f, slim * 0.72f, hx, 15.2f, 2.0f, c}};                              // nuca, più stretta della testa
  clay(body, 3, 0.9f, L);
  const Cap head[] = {
    {hx - 2.3f, 12.7f, 1.15f, hx - 2.9f - earL * 0.7f, 10.3f + earL * 0.9f, 0.45f, c},   // orecchie
    {hx + 2.3f, 12.7f, 1.15f, hx + 2.9f + earR * 0.7f, 10.3f + earR * 0.9f, 0.45f, c},
    {hx - 1.35f, 14.1f, 2.25f, hx + 1.35f, 14.1f, 2.25f, c}};
  clay(head, 3, 0.5f, L);
}
void fxCats(uint32_t now) {
  follow(paneTap, now, 1500);
  if (!backReady(2)) { catsBack(); backSave(2); }
  // --- fuori dal vetro
  static const uint8_t ST[6][2] = {{10, 5}, {18, 9}, {27, 4}, {36, 6}, {55, 14}, {13, 14}};
  for (int i = 0; i < 6; i++) { const float s = 0.5f + 0.5f * sinf(lap(now, 5200 + i * 870) + i * 2); ink(ST[i][0], ST[i][1], 0xC8D6F0, 0.22f + 0.38f * s); }
  static const float BK[5][3] = {{9, 23.2f, 2.6f}, {17, 24.4f, 2.1f}, {31, 23.0f, 2.4f}, {47, 24.0f, 2.8f}, {55, 22.6f, 2.2f}};
  for (int i = 0; i < 5; i++) {
    const float s = 0.85f + 0.15f * sinf(lap(now, 6100 + i * 1130) + i);
    glow(BK[i][0], BK[i][1], BK[i][2] + 0.8f, i & 1 ? 0x7E5C38 : 0xB88648, 0.85f * s);
  }
  for (int i = 0; i < 16; i++) {                                            // pioggia lenta, in diagonale
    const uint32_t per = 3300 + i * 190, at = now + i * 1717;
    const float p = frac(at, per), x0 = 6 + dice(i, at / per) * 64, a = 0.12f + 0.08f * dice(i, 77);
    for (int k = 0; k < 6; k++) {
      const float y = p * 32 - 3 - k * 0.8f, x = x0 - (p * 32 - k * 0.8f) * 0.42f;
      if (x > 5 && x < 57.5f && y > 2 && y < 24.5f) spark(x, y, 0x8FAEDC, a * (1.2f - k * 0.17f));
    }
  }
  if (paneTap.k > 0) {                                                       // un luccichio sul vetro, a quattro punte
    const float x = constrain(paneTap.x, 7.0f, 56.0f), y = constrain(paneTap.y, 4.0f, 22.0f), k = paneTap.k * (0.8f + 0.2f * sinf(lap(now, 700)));
    glow(x, y, 3.4f, 0xBFD4F4, 0.30f * k);
    for (int d = 1; d <= 2; d++) { const float a = k * (d == 1 ? 0.55f : 0.2f); spark(x + d, y, 0xDCE8FF, a); spark(x - d, y, 0xDCE8FF, a); spark(x, y + d, 0xDCE8FF, a); spark(x, y - d, 0xDCE8FF, a); }
    spark(x, y, 0xFFFFFF, k);
  }
  for (int y = 2; y < 26; y++) ink(31, y, 0x182133, 0.75f);                  // montante: passa tra le due teste
  // --- i gatti
  const float look = paneTap.k * 0.6f;
  const float tA = look * constrain((paneTap.x - 24) / 10, -1.0f, 1.0f), tB = look * constrain((paneTap.x - 37) / 10, -1.0f, 1.0f);
  const float bA = 0.25f * sinf(lap(now, 4100)), bB = 0.25f * sinf(lap(now, 3700) + 2.1f);
  const float eA = bump((float)(now % 9300) - 4000, 170), eB = bump((float)(now % 7700) - 2600, 160);
  for (int x = 17; x < 45; x++) ink(x, 27, 0x0A0810, 0.55f * max(bump(x - 24, 5), bump(x - 37, 4.4f)));     // ombra di appoggio
  const Look WARM = {0x120C0C, 0xA67C52, 0.5f, 0.95f, 0.42f}, MOON = {0x080B14, 0x6F85AC, 0.5f, 1.0f, 0.36f};
  const Look WT = {0x120C0C, 0xA67C52, 0.3f, 0.85f, 0.45f}, MT = {0x080B14, 0x6F85AC, 0.3f, 0.9f, 0.45f};
  catTail(20.5f, 25.6f, PI * 0.98f, 0.22f, 1.45f, lap(now, 6500), 0.42f, 1.15f, 0x3A281E, WT);
  catTail(40.6f, 25.4f, 0.10f, 0.16f + 0.05f * sinf(lap(now, 8300) + 1), 1.45f, lap(now, 8300), 0.34f, 1.0f, 0x161D2D, MT);
  catBack(24, 5.6f, 3.5f, tA + 0.12f * sinf(lap(now, 13000)), bA, eA, 0, 0x2A1D18, WARM);
  for (int i = 0; i < 3; i++) for (int x = 21; x < 28; x++) ink(x, 18 + i * 2, 0x140D0C, 0.55f * bump(x - 24, 1.5f + i * 0.5f));   // striature sulla schiena
  catBack(37, 4.9f, 3.0f, tB - 0.4f + 0.12f * sinf(lap(now, 11000)), bB, 0, eB, 0x111724, MOON);
  show();
}

// ============================================== LAMPIONE NELLA NEVE
static Touch gust;
void fxSnowTap(int x, int y, uint32_t now) { press(gust, x, y, now); }
static uint8_t cone[MH][MW];                                              // luce del lampione in ogni punto, 0..255
static const float LAMP_X = 28.5f;
static float snowTop(int x) { return 26.9f - 2.0f * bump(x - 22, 5) - 1.2f * bump(x - 52, 9) - 0.7f * bump(x - 3, 6) - 0.4f * sinf(x * 0.21f); }
static void snowBack() {
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      const float k = y / 25.0f, dy = y - 9.5f, w = 2.2f + max(0.0f, dy) * 0.62f, d = x - LAMP_X;
      float l = dy > 0 ? bell(d * d / (w * w)) * (0.62f - 0.013f * dy) : 0;
      l = max(l, 0.75f * bell((d * d + (y - 8) * (y - 8)) / 26));
      cone[y][x] = (uint8_t)(clamp01(l) * 255);
      base(x, y, k < 0.5f ? mix24(0x080F20, 0x121E38, k * 2) : mix24(0x121E38, 0x1E2E4E, k * 2 - 1));
    }
  // pini e ringhiera lontani
  static const float PINE[6][3] = {{47, 17, 3.2f}, {52, 13, 4.2f}, {57.5f, 16, 3.4f}, {62, 11, 4.6f}, {43, 21, 2.2f}, {4, 19, 3.4f}};
  for (int i = 0; i < 6; i++)
    for (int y = (int)PINE[i][1]; y < 28; y++)
      for (int x = 0; x < MW; x++) {
        const float g = (y - PINE[i][1]) / (27 - PINE[i][1]), step = (y - (int)PINE[i][1]) % 4 * 0.28f;
        ink(x, y, 0x0B1424, clamp01(PINE[i][2] * g + step + 0.3f - fabsf(x - PINE[i][0])) * 0.9f);
      }
  for (int x = 36; x < MW; x++) { ink(x, 23, 0x0B1424, 0.85f); if (x % 4 == 0) for (int y = 23; y < 28; y++) ink(x, y, 0x0B1424, 0.85f); }
  for (int x = 0; x < MW; x++) {                                            // manto
    const float top = snowTop(x);
    for (int y = 24; y < MH; y++) {
      const float e = y - top, a = clamp01(e + 0.5f);
      if (a <= 0) continue;
      ink(x, y, mix24(0x7389AC, 0x344666, e / 4.5f), a);
      ink(x, y, mix24(0xC9A672, 0x6F5A42, e / 4.5f), a * 0.95f * bump(x - LAMP_X, 11));
    }
  }
}
void fxSnow(uint32_t now) {
  follow(gust, now, 500);
  if (!backReady(3)) { snowBack(); backSave(3); }
  const float glowK = 1 + 0.04f * sinf(lap(now, 5300)) + 0.35f * gust.k;
  for (int y = 0; y < 27; y++)
    for (int x = 8; x < 52; x++) if (cone[y][x] > 3) ink(x, y, 0xF0AC58, cone[y][x] * (0.74f / 255) * glowK);
  // --- lampione: base, palo, braccio curvo, lanterna
  const Look IRON = {0x080C16, 0xC08A4A, 0.3f, 0.70f, 0.12f};
  const Cap post[] = {{22, 25.6f, 1.5f, 22, 23.6f, 0.9f, 0x0D121D}, {22, 24, 0.75f, 22, 6, 0.6f, 0x0D121D}, {22, 6, 0.6f, 23.4f, 3.4f, 0.55f, 0x0D121D},
    {23.4f, 3.4f, 0.55f, 26.2f, 2.7f, 0.5f, 0x0D121D}, {26.2f, 2.7f, 0.5f, LAMP_X, 4.2f, 0.5f, 0x0D121D}};
  clay(post, 5, 0.6f, IRON);
  for (int y = 6; y <= 10; y++)
    for (int x = 25; x <= 32; x++) {
      const float half = 1.9f - (y - 6) * 0.18f, a = clamp01(half + 0.5f - fabsf(x - LAMP_X));
      ink(x, y, mix24(0xF2A84B, 0xFFE4A8, 1.15f - fabsf(x - LAMP_X) * 0.35f - fabsf(y - 8) * 0.16f), a);
    }
  for (int x = 25; x <= 32; x++) { ink(x, 5, 0x0D121D, clamp01(2.9f - fabsf(x - LAMP_X))); ink(x, 4, 0x0D121D, clamp01(1.6f - fabsf(x - LAMP_X))); ink(x, 11, 0x0D121D, clamp01(1.4f - fabsf(x - LAMP_X)) * 0.8f); }
  // --- neve su tre piani; il vento è un'onda lentissima comune a tutti
  const float wind = 2.6f * sinf(lap(now, 17000)) + 1.2f * sinf(lap(now, 7300) + 1);
  for (int i = 0; i < 58; i++) {
    const int z = i < 28 ? 0 : i < 48 ? 1 : 2;                                // lontano, medio, vicino
    const uint32_t per = (z == 0 ? 12500 : z == 1 ? 7600 : 5000) + i * 83, at = now + i * 2647;
    const float p = frac(at, per), end = z == 0 ? 27 : z == 1 ? 29 : 32;
    float y = p * (end + 2) - 2, x = dice(i, at / per) * 76 - 8 + p * (z * 2 + 2) + wind * (0.4f + z * 0.35f) * (0.3f + 0.7f * p) + (0.5f + z * 0.3f) * sinf(lap(now, 2900 + i * 61) + i);
    if (gust.k > 0) {                                                        // folata: scansa i fiocchi, più forte vicino al dito
      const float dx = x - gust.x, dy = y - gust.y, q = dx * dx + dy * dy, f = gust.k * 5.5f * bell(q / 90), l = sqrtf(q) + 1.5f;
      x += (dx / l + 0.5f) * f; y += dy / l * f * 0.7f;
    }
    const int cx = constrain((int)(x + 0.5f), 0, MW - 1), cy = constrain((int)(y + 0.5f), 0, MH - 1);
    const float l = cone[cy][cx] / 255.0f, a = (z == 0 ? 0.34f : z == 1 ? 0.60f : 0.85f) * (1 + 0.5f * l) * ease(p * 12) * ease((1 - p) * 9);
    const uint32_t c = mix24(0xC4D4EE, 0xFFE09A, l * 1.7f);
    if (z < 2) spark(x, y, c, a);
    else { spark(x, y, c, a); spark(x + 0.45f, y + 0.3f, c, a * 0.55f); }
  }
  show();
}

// ========================================================== LUCCIOLE
static Touch lure;
void fxFirefliesTap(int x, int y, uint32_t now) { press(lure, x, y, now); }
static const int SHORE = 22;
static void lakeBack() {
  for (int y = 0; y < SHORE; y++)
    for (int x = 0; x < MW; x++) { const float k = y / 21.0f; base(x, y, k < 0.6f ? mix24(0x060D1A, 0x0E1C2E, k / 0.6f) : mix24(0x0E1C2E, 0x22394A, (k - 0.6f) / 0.4f)); }
  // due file di pini: quella lontana bassa e velata, quella vicina scura, più alta ai lati
  for (int row = 0; row < 2; row++)
    for (int i = 0; i < (row ? 13 : 15); i++) {
      const float cx = i * (row ? 5.5f : 4.6f) + dice(i, 31 + row) * 2.2f - 1.5f, side = clamp01(fabsf(cx - 32) / 30);
      const float top = row ? 19.6f - side * 4.6f - dice(i, 47) * 2.6f : 19.4f - dice(i, 59) * 2.8f, half = row ? 2.5f + side * 0.6f : 1.9f;
      if (row && side < 0.30f) continue;
      const uint32_t c = row ? mix24(0x0D1824, 0x04070D, side * 1.5f) : 0x0D1A26;
      for (int y = max(0, (int)top); y < SHORE; y++)
        for (int x = 0; x < MW; x++) {
          const float g = (y - top) / (SHORE - top), notch = ((y - (int)top) & 1) * 0.45f * g;        // rami a gradini
          ink(x, y, c, clamp01(half * g + notch + 0.45f - fabsf(x - cx)));
        }
    }
  for (int x = 0; x < MW; x++) ink(x, SHORE - 1, 0x1E3844, 0.45f * bump(x - 32, 17));      // foschia sulla riva
  for (int y = SHORE; y < MH; y++)                                                          // lago: cielo e alberi capovolti, più scuri
    for (int x = 0; x < MW; x++) {
      const int m = max(0, SHORE - 1 - (int)((y - SHORE) * 1.7f));
      for (int i = 0; i < 3; i++) pic[y][x][i] = pic[m][x][i];
      ink(x, y, 0x0C2230, 0.42f);
    }
}
void fxFireflies(uint32_t now) {
  follow(lure, now, 2600);
  if (!backReady(4)) { lakeBack(); backSave(4); }
  const float w1 = lap(now, 9100), w2 = lap(now, 13700), w3 = lap(now, 4300);
  float slide[MH];                                                           // quanto l'onda sposta di lato i riflessi, riga per riga
  for (int y = SHORE; y < MH; y++) {
    const float d = y - SHORE, row = sinf(d * 1.25f - w3);
    slide[y] = (0.35f + d * 0.11f) * sinf(d * 1.5f + w3 * 2);
    for (int x = 0; x < MW; x++) {
      const float v = row * sinf(x * (0.30f - d * 0.012f) + w1 + d * 0.8f) + 0.5f * sinf(x * 0.13f - w2 + d * 1.7f);
      if (v > 0) ink(x, y, 0x3C6474, v * (0.10f + d * 0.012f));
    }
  }
  for (int i = 0; i < 13; i++) {
    const float p1 = lap(now, 23000 + i * 1370) + i * 1.7f, p2 = lap(now, 31000 - i * 890) + i * 2.9f, p3 = lap(now, 9700 + i * 410) + i;
    float x = 4 + i * 4.7f + 7.0f * sinf(p1) + 3.2f * sinf(p2) + 0.9f * sinf(p3);
    float y = 13.2f + (i * 5 % 7 - 3) * 1.2f + 3.4f * sinf(p2 + 1.3f) + 1.8f * cosf(p1 * 2) + 0.7f * cosf(p3);
    float s = sinf(lap(now, 4300 + i * 370) + i * 2.4f);
    if (lure.k > 0) {                                                       // il dito le chiama: le vicine gli girano attorno, ognuna sulla sua orbita
      const float dx = x - lure.x, dy = y - lure.y, k = lure.k * bell((dx * dx + dy * dy) / 330), a = (i & 1 ? 1 : -1) * lap(now, 3100 + i * 230) + i * 2.1f, r = 3.2f + i % 4 * 0.9f;
      x = lerpf(x, lure.x + r * 1.35f * cosf(a), ease(k * 1.5f)); y = lerpf(y, lure.y + r * 0.8f * sinf(a), ease(k * 1.5f));
      s = lerpf(s, 0.75f + 0.25f * s, k);
    }
    s = (s + 0.75f) / 1.75f;
    const float g = s > 0 ? s * s * s : 0, lum = 0.05f + 0.95f * g;           // respiro di luce: lungo buio, salita morbida
    const uint32_t c = i % 3 == 0 ? 0xC9E85A : 0xFFE678;
    if (y < SHORE) {                                                          // riflesso: una scia verticale che le onde spezzano
      const float ry = SHORE + (SHORE - y) * 0.42f;
      for (int yy = SHORE; yy < MH; yy++) {
        const float a = 0.62f * g * bump(yy - ry, 2.6f) * (0.72f + 0.28f * sinf(yy * 2.1f - w3 * 3 + i));
        if (a > 0.01f) { spark(x + slide[yy], yy, c, a); ink((int)floorf(x + slide[yy] + 1.5f), yy, c, a * 0.18f); ink((int)floorf(x + slide[yy] - 0.5f), yy, c, a * 0.18f); }
      }
    }
    glow(x, y, 3.4f, mix24(0xA8B040, c, 0.6f), 0.55f * g);
    glow(x, y, 1.5f, c, 0.75f * g);
    spark(x, y, mix24(c, 0xFFFFF0, g * 0.55f), lum);
  }
  show();
}

// ================================================= SOPRA LE NUVOLE
// Ora d'oro dipinta a tempera: ogni nuvola è un mucchio di cupole morbide, illuminate una per una dal sole in alto a sinistra.
static Touch sky;
static uint32_t starT = 0; static float starX, starY; static bool starOn = false;
void fxCloudsTap(int x, int y, uint32_t now) {
  if (y < 13) { if (!starOn || now - starT > 700) { starX = x; starY = y; starT = now; starOn = true; } }     // in cielo: stella cadente
  else press(sky, x, y, now);                                                                                // più giù: la nuvola si accende d'oro
}
struct Puff { float x, y, r; };                                            // rispetto al centro della base
static const Puff TOWER[2][11] = {
  {{1, -18.0f, 2.9f}, {-2.2f, -15.6f, 3.4f}, {3.4f, -14.6f, 3.3f}, {-5.2f, -11.6f, 3.6f}, {0.6f, -11.4f, 4.6f}, {6.0f, -10.0f, 3.7f}, {-8.0f, -6.6f, 4.0f}, {8.6f, -5.6f, 4.0f}, {-2.6f, -6.4f, 5.0f}, {4.0f, -5.4f, 4.6f}, {-11.0f, -2.6f, 3.2f}},
  {{-1, -13.8f, 2.8f}, {2.2f, -12.0f, 3.0f}, {-4.0f, -10.4f, 3.3f}, {0.8f, -8.6f, 4.1f}, {5.4f, -7.6f, 3.4f}, {-7.4f, -5.6f, 3.6f}, {-2.4f, -4.8f, 4.4f}, {3.8f, -4.0f, 4.2f}, {9.0f, -3.0f, 3.2f}, {-11.0f, -2.2f, 2.8f}, {12.0f, -1.6f, 2.4f}}};
static const Puff HEAP[3][8] = {
  {{-1.5f, -8.6f, 3.4f}, {3.4f, -7.4f, 3.7f}, {-5.4f, -5.6f, 3.8f}, {0.6f, -4.6f, 4.8f}, {7.6f, -4.4f, 3.8f}, {-9.6f, -2.6f, 3.2f}, {-3.6f, -1.8f, 3.8f}, {4.6f, -1.4f, 4.0f}},
  {{2.0f, -6.4f, 3.2f}, {-2.8f, -5.2f, 3.6f}, {6.0f, -4.2f, 3.4f}, {1.4f, -3.0f, 4.0f}, {-7.0f, -2.6f, 3.2f}, {9.8f, -1.8f, 2.8f}, {-3.0f, -0.8f, 3.4f}, {5.0f, -0.4f, 3.4f}},
  {{-3.0f, -9.6f, 3.0f}, {0.8f, -8.0f, 3.8f}, {-6.0f, -6.2f, 3.6f}, {5.4f, -5.0f, 3.9f}, {-1.0f, -4.2f, 4.7f}, {-9.4f, -2.2f, 3.2f}, {9.6f, -2.0f, 3.1f}, {3.0f, -0.8f, 3.8f}}};
static uint8_t gouache[64][3];                                             // tavolozza della nuvola: 0 ombra, 63 cresta
static void cloudsBack() {
  static const uint32_t K[5] = {0x4E5E91, 0x6779AD, 0xDA9991, 0xFAD1A2, 0xFFF0CE};
  for (int i = 0; i < 64; i++) {
    const float p = i * 4 / 63.0f; const int a = min(3, (int)p); const float f = ease((p - a - 0.18f) / 0.64f);      // quattro fasce con passaggi morbidi
    const uint32_t c = mix24(K[a], K[a + 1], f);
    gouache[i][0] = c >> 16; gouache[i][1] = c >> 8; gouache[i][2] = c;
  }
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      const float k = y / 25.0f;
      uint32_t c = k < 0.36f ? mix24(0x1B3C73, 0x3C72A8, k / 0.36f) : k < 0.70f ? mix24(0x3C72A8, 0x8FB2C9, (k - 0.36f) / 0.34f) : mix24(0x8FB2C9, 0xE6BD9E, (k - 0.70f) / 0.30f);
      base(x, y, mix24(c, 0xF6D8AE, 0.22f * bell((float)(x * x + (y - 4) * (y - 4)) / 700)));                       // il sole sta fuori campo, in alto a sinistra
    }
}
// Una cupola: la luce segue la sua curva, l'altezza e il lato della nuvola (`mid`, `wide`); in basso sfuma in una base piatta.
static void puff(float cx, float cy, float r, float mid, float wide, float top, float bottom, float haze, uint32_t mist) {
  const float ir = 1 / r, iw = 1 / wide, ih = 1 / (bottom - top), rr = (r + 0.5f) * (r + 0.5f), ri = max(0.0f, r - 0.5f), r2 = ri * ri;
  const int x0 = max(0, (int)floorf(cx - r)), x1 = min(MW - 1, (int)ceilf(cx + r)), y0 = max(0, (int)floorf(cy - r)), y1 = min(MH - 1, min((int)ceilf(cy + r), (int)bottom));
  for (int y = y0; y <= y1; y++) {
    const float dy = y - cy, h = (y - top) * ih, soft = ease((bottom - y) * 0.40f);
    for (int x = x0; x <= x1; x++) {
      const float dx = x - cx, q = dx * dx + dy * dy;
      if (q >= rr) continue;
      const float cov = q <= r2 ? 1 : r + 0.5f - sqrtf(q);                   // la radice serve solo sul bordo
      static const int8_t GRAIN[16] = {-7, 1, -5, 3, 5, -3, 7, -1, -4, 4, -6, 2, 6, -2, 0, -5};
      float v = 0.70f - 0.31f * (dx * 0.6f + dy * 0.8f) * ir - 0.46f * h - 0.20f * (x - mid) * iw + GRAIN[(y & 3) * 4 + (x & 3)] * 0.004f;
      if (sky.k > 0) { const float ex = x - sky.x, ey = y - sky.y; v += 0.42f * sky.k * bell((ex * ex + ey * ey) / 38); }
      const uint8_t* g = gouache[(int)(clamp01(v) * 63)];
      ink(x, y, mix24((uint32_t)g[0] << 16 | (uint32_t)g[1] << 8 | g[2], mist, haze), cov * soft);
    }
  }
}
static void veil(int y0, int y1, uint32_t c, float a) { for (int y = y0; y <= y1; y++) for (int x = 0; x < MW; x++) ink(x, y, c, a * (y - y0 + 1) / (y1 - y0 + 1)); }
void fxClouds(uint32_t now) {
  follow(sky, now, 700);
  if (!backReady(5)) { cloudsBack(); backSave(5); }
  // --- lontano, 0,7 px/s: due torri nella foschia
  for (int i = 0; i < 2; i++) {
    const float x = 78 - fmodf(frac(now, 160000) * 112 + i * 56 + 30, 112), w = 0.35f * sinf(lap(now, 19000) + i * 2);
    for (int k = 0; k < 11; k++) { const Puff& p = TOWER[i][k]; puff(x + p.x + (k & 1 ? w : -w) * 0.6f, 27 + p.y, p.r, x, 12, i ? 10.5f : 6, 27, 0.30f, 0xC9B4B8); }
  }
  veil(18, 26, 0xE6BD9E, 0.42f);
  // --- aereo: passa davanti alle torri, poi per un po' il cielo resta vuoto
  const uint32_t leg = now % 27000;
  if (leg < 16500) {
    const float x = -8 + leg * (0.0065f), y = 11.6f - leg * 0.00014f;                        // 6,5 px/s, in lieve salita
    for (int k = 0; k < 19; k++) spark(x - 4 - k, y + 0.1f + k * 0.0215f, 0xFFF4DC, 0.62f * (1 - k / 19.0f) * (1 - k / 19.0f));
    for (int k = 0; k < 6; k++) spark(x - 3 + k, y - k * 0.02f, 0x2B2E42, k == 0 || k == 5 ? 0.75f : 1);
    spark(x - 3, y - 1, 0x2B2E42, 0.85f);                                                    // deriva
    spark(x - 0.8f, y + 1, 0x2B2E42, 0.75f); spark(x + 0.2f, y + 0.6f, 0x2B2E42, 0.55f);       // ala
    spark(x + 1, y - 0.75f, 0xFFE6BE, 0.45f);                                                // riflesso del sole
    const float st = leg % 1800, fl = max(bump(st - 60, 45), bump(st - 260, 45));               // doppio lampo ogni 1,8 s
    if (fl > 0) { glow(x - 0.8f, y + 1, 2.4f, 0xFFFFFF, 0.5f * fl); spark(x - 0.8f, y + 1, 0xFFFFFF, fl); }
  }
  // --- medio, 1,6 px/s: i cumuli scolpiti
  for (int i = 0; i < 4; i++) {
    const float x = 82 - fmodf(frac(now, 75000) * 120 + i * 30 + 9, 120), w = 0.35f * sinf(lap(now, 14000 + i * 1700) + i);
    const Puff* h = HEAP[i % 3];
    const float by = i == 1 ? 29.5f : i == 3 ? 29 : 28;
    for (int k = 0; k < 8; k++) puff(x + h[k].x + (k & 1 ? w : 0), by + h[k].y - (k & 1 ? 0 : w * 0.5f), h[k].r, x, 11, by - 12, by + 1.5f, 0.05f, 0xE6BD9E);
  }
  veil(26, 31, 0x8E88B4, 0.70f);
  // --- vicino, 3,1 px/s: sbuffi che sfiorano il bordo
  for (int i = 0; i < 9; i++) {
    const float x = 72 - fmodf(frac(now, 29000) * 90 + i * 10 + dice(i, 5) * 5, 90), r = 3.4f + dice(i, 9) * 1.8f;
    puff(x, 31.2f + dice(i, 13) * 1.6f + 0.35f * sinf(lap(now, 15000 + i * 600) + i), r, x, 6, 25, 36, 0.10f, 0xB9A6C6);
  }
  if (starOn) {                                                               // stella cadente
    const uint32_t a = now - starT;
    if (a >= 1000000) {}                                                      // il tocco è un istante più avanti di questo fotogramma
    else if (a > 900) starOn = false;
    else { const float p = a / 900.0f, e = sinf(p * PI); for (int k = 0; k < 9; k++) spark(starX + p * 22 - k * 0.9f, starY + p * 8 - k * 0.33f, 0xFFF6DE, e * (1 - k / 9.0f) * 0.95f); }
  }
  show();
}
