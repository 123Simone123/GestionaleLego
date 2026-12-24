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
// Un tigrato e un bianco e nero accucciati di fronte, zampe piegate, sul davanzale di una finestra di notte.
// Da soli respirano, sbattono gli occhi, muovono la coda e seguono le stelle cadenti con lo sguardo.
// Il laser (tocco o trascinamento sull'anteprima) segue il dito e sfuma in 2,5 s; poi tornano autonomi.
static int laserX = 32, laserY = 6;
static uint32_t laserUntil = 0;
static bool laserOn = false;
static int trailX[4], trailY[4], trailN = 0;

// B pelo, L pelo chiaro, S strisce, W bianco, P rosa, N naso, e E gli occhi (disegnati a parte)
static const int CAT_W = 19, CAT_H = 18;
static const char* const CAT_TABBY[CAT_H] = {
  "....B.........B....",
  "....BB.......BB....",
  "...BPBB.....BBPB...",
  "...BPPBBSBSBBPPB...",
  "...BBBBBSBSBBBBB...",
  "..LBBBBBBSBBBBBBL..",
  "..BBBEEBBBBBEEBBB..",
  "..SBBEEBBLBBEEBBS..",
  "..BBBBBWWNWWBBBBB..",
  "..SSBBWWWSWWWBBSS..",
  "...BBBWWWWWWWBBB...",
  "...BBBBWWWWWBBBB...",
  "..BBSBBLWWWLBBSBB..",
  ".BBSBBBWWWWWBBBSBB.",
  ".BSBBBBWWWWWBBBBSB.",
  "BBSBBLLWWWWWLLBBSBB",
  "BBBBWWWWLSLWWWWBBBB",
  ".BBBWWWWWSWWWWWBBB.",
};
static const char* const CAT_TUX[CAT_H] = {
  "...................",
  "....B.........B....",
  "...BBB.......BBB...",
  "...BPBB.....BBPB...",
  "...BBBBBBBBBBBBB...",
  "..LBBBBBBBBBBBBBL..",
  "..BBBEEBBWBBEEBBB..",
  "..BBBEEBBWBBEEBBB..",
  "..BBBBBWWNWWBBBBB..",
  "..LBBBWWWSWWWBBBL..",
  "...BBBBWWWWWBBBB...",
  "...LBBBBWWWBBBBL...",
  "..LBBBBWWWWWBBBBL..",
  ".LBBBBBWWWWWBBBBBL.",
  ".BBBBBBWWWWWBBBBBB.",
  "LBBBBBBBWWWBBBBBBBL",
  "LBBBWWWWLBLWWWWBBBL",
  ".BBBWWWWWBWWWWWBBB.",
};
struct CatPal { uint32_t B, L, S, W, P, N, iris; };
static const CatPal TABBY = {0x9A6236, 0xBF8A56, 0x5E3A20, 0xD8D0C4, 0xC47C78, 0xC86E6A, 0x9ED84A};
static const CatPal TUX = {0x3A405C, 0x626C94, 0x242838, 0xD0D2D8, 0x8A5C6C, 0xC07880, 0xE0B83C};

// Colore steso sopra ciò che c'è già, con trasparenza: ad alpha 0 il pixel resta quello della scena.
static void blend(int x, int y, uint16_t c, float a) {
  if (x < 0 || y < 0 || x >= MW || y >= MH) return;
  cv.drawPixel(x, y, mix565(cv.getPixel(x, y), c, a));
}

// numero stabile tra 0 e 255 per l'evento n
static uint32_t catRand(uint32_t n) { n = (n ^ 61) ^ (n >> 16); n *= 9; n ^= n >> 4; n *= 0x27d4eb2d; return (n ^ (n >> 15)) & 255; }

static void drawCat(const char* const* art, const CatPal& p, int x0, int y0, int gx, int gy, float lid, float breath) {
  for (int y = 0; y < CAT_H; y++)
    for (int x = 0; x < CAT_W; x++) {
      char q = art[y][x];
      if (q == '.') continue;
      uint32_t c = q == 'L' ? p.L : q == 'S' ? p.S : q == 'W' ? p.W : q == 'P' ? p.P : q == 'N' ? p.N : p.B;
      // luce della luna dall'alto: il corpo sfuma appena verso il basso
      cv.drawPixel(x0 + x, y0 + y, dim565(rgb24(c), 255 - max(0, y - 10) * 6));
    }
  // respiro: i fianchi si allargano di un pixel in modo graduale
  for (int y = 12; y < 15; y++) {
    int e = 0;
    while (art[y][e] == '.') e++;
    blend(x0 + e - 1, y0 + y, rgb24(p.B), breath);
    blend(x0 + CAT_W - e, y0 + y, rgb24(p.B), breath);
  }
  // occhi 2x2: iride e pupilla che si sposta verso il punto guardato
  for (int ex : {5, 12}) {
    int px = gx > 0 ? 1 : gx < 0 ? 0 : (ex == 5 ? 1 : 0);  // a riposo le pupille stanno verso il naso
    for (int y = 0; y < 2; y++)
      for (int x = 0; x < 2; x++) {
        bool pupil = x == px && (gy == 0 || y == (gy > 0 ? 1 : 0));
        uint16_t c = pupil ? rgb(14, 16, 22) : rgb24(p.iris);
        bool closed = lid > (y ? 0.75f : 0.25f);  // la palpebra scende dall'alto
        cv.drawPixel(x0 + ex + x, y0 + 6 + y, closed ? rgb24(y ? p.S : p.B) : c);
      }
  }
}

static float blinkLid(uint32_t now, uint32_t every, uint32_t shift) {
  uint32_t t = (now + shift) % every;
  return t < 90 ? t / 90.0f : t < 170 ? 1 : t < 260 ? 1 - (t - 170) / 90.0f : 0;
}

static void fxCats(uint32_t now) {
  const float t = tsec(now);
  // cielo
  for (int y = 0; y < 26; y++) cv.drawFastHLine(0, y, MW, mix565(rgb24(0x080C1C), rgb24(0x1C2446), y / 25.0f));
  static const uint8_t ST[][2] = {{4, 4}, {9, 10}, {5, 17}, {15, 2}, {22, 5}, {27, 2}, {29, 12}, {33, 6}, {38, 3}, {45, 5}, {51, 2}, {61, 14}, {59, 20}, {34, 17}, {3, 22}, {12, 6}};
  for (int i = 0; i < 16; i++) {
    float v = 0.5f + 0.5f * sinf(t * (0.9f + (i % 5) * 0.22f) + i * 2.3f);
    blend(ST[i][0], ST[i][1], i % 4 == 1 ? rgb24(0xFFE2B0) : rgb24(0xC8D6FF), 0.2f + 0.7f * v * v);
  }
  // falce di luna: disco meno un disco spostato
  for (int y = 2; y < 9; y++)
    for (int x = 55; x < 62; x++) {
      int dx = x - 58, dy = y - 5, ex = x - 60, ey = y - 4;
      if (dx * dx + dy * dy <= 10 && ex * ex + ey * ey > 8) cv.drawPixel(x, y, rgb24(0xE8D9A0));
    }
  // una stella cadente ogni tanto, in un punto sempre diverso
  const uint32_t EVERY = 9000, n = now / EVERY, start = 1500 + catRand(n) * 20;
  const int32_t st = (int32_t)(now % EVERY) - (int32_t)start;
  const bool dirL = catRand(n + 77) & 1;
  const float sx = 12 + catRand(n + 31) * 40 / 255.0f, sp = constrain(st / 900.0f, 0.0f, 1.0f);
  const float hx = sx + (dirL ? -1 : 1) * sp * 24, hy = 1 + sp * 9;
  if (st >= 0 && st < 900)
    for (int k = 0; k < 7; k++)
      blend((int)roundf(hx - (dirL ? -k : k)), (int)roundf(hy - k * 0.375f), rgb24(0xE6ECFF), (1 - k / 7.0f) * sinf(sp * PI));
  // telaio e davanzale beige
  const uint16_t FR = rgb24(0x3A2E28);
  cv.drawFastHLine(0, 0, MW, FR); cv.drawFastVLine(0, 0, 26, FR); cv.drawFastVLine(MW - 1, 0, 26, FR);
  cv.drawFastVLine(31, 0, 26, rgb24(0x2C2524));
  static const uint32_t SILL[6] = {0xDCC8A0, 0xCDB68A, 0xC6AE82, 0xBCA478, 0x9A8258, 0x5E4C34};
  for (int y = 0; y < 6; y++) cv.drawFastHLine(0, 26 + y, MW, rgb24(SILL[y]));
  // ombre morbide sotto i gatti
  for (int c : {17, 46})
    for (int x = -11; x <= 11; x++) {
      float a = 1 - x * x / 132.0f;
      blend(c + x, 26, rgb24(0x3A2E22), a * 0.75f);
      blend(c + x, 27, rgb24(0x3A2E22), a * 0.35f);
    }

  // dove guardano: laser, poi stella cadente, poi pensieri loro
  const int32_t left = (int32_t)(laserUntil - now);
  if (left <= 0) laserOn = false;
  const float a = laserOn ? constrain(left / 2500.0f, 0.0f, 1.0f) : 0;
  int gx[2], gy[2];
  for (int i = 0; i < 2; i++) {
    const int cx = i ? 46 : 17, cy = 15;
    int tx = cx, ty = cy;
    if (a > 0) { tx = laserX; ty = laserY; }
    else if (st >= 0 && st < 1500) { tx = (int)hx; ty = (int)hy; }
    else {
      uint32_t m = catRand((now + i * 1300) / 2800 * 2 + i);
      if (m < 60) ty = 2; else if (m < 100) { tx = cx - 12; ty = 3; } else if (m < 140) { tx = cx + 12; ty = 3; }
      else if (m < 165) tx = i ? 17 : 46;  // si guardano
    }
    gx[i] = abs(tx - cx) <= 3 ? 0 : sgn(tx - cx);
    gy[i] = abs(ty - cy) <= 3 ? 0 : sgn(ty - cy);
  }
  const float b1 = 0.5f + 0.5f * sinf(t * 1.7f), b2 = 0.5f + 0.5f * sinf(t * 1.45f + 2);
  drawCat(CAT_TABBY, TABBY, 8, 8, gx[0], gy[0], blinkLid(now, 4300, 0), b1 * 0.7f);
  drawCat(CAT_TUX, TUX, 37, 8, gx[1], gy[1], blinkLid(now, 5100, 1900), b2 * 0.7f);
  // code che pendono dal davanzale, la punta ondeggia
  for (int k = 0; k < 6; k++) {
    float w = sinf(t * 1.3f - k * 0.35f) * k * 0.4f, v = sinf(t * 1.1f + 1.5f - k * 0.35f) * k * 0.4f;
    int x1 = 27 + (int)roundf(min(k, 2) + w), x2 = 56 + (int)roundf(min(k, 2) + v);
    cv.drawFastHLine(x1, 25 + k, 2, rgb24(k % 2 ? TABBY.S : TABBY.B));
    cv.drawFastHLine(x2, 25 + k, 2, rgb24(k == 5 ? TUX.W : TUX.B));
  }

  // Laser steso in trasparenza sulla scena appena ridisegnata: sfumando ritorna il pixel di sotto, mai il nero
  if (a > 0) {
    const uint16_t H = rgb24(0xC01E3A);
    for (int k = 1; k < trailN; k++) blend(trailX[k], trailY[k], H, a * (0.75f - k * 0.18f));
    blend(laserX - 1, laserY, H, a * 0.6f); blend(laserX + 1, laserY, H, a * 0.6f);
    blend(laserX, laserY - 1, H, a * 0.6f); blend(laserX, laserY + 1, H, a * 0.6f);
    blend(laserX, laserY, rgb24(0xFF4460), a);
  }
}

// ======================================================== SCALA MOBILE
// La camera sale con la coppia: gradini e figure stanno fermi tra loro (i piedi non scivolano mai),
// mentre stazione, corrimano e fianco della scala scorrono verso il basso a sinistra.
// Ordine: cielo > pilastri > balaustra e corrimano > gradini > coppia. Davanti alla coppia non c'è nulla.
static const int STEP_W = 6, STEP_H = 2;                    // pedata e alzata, in pixel
static int treadY(int x) { return 30 - (x / STEP_W) * STEP_H; }  // piano d'appoggio sotto la colonna x

// H/h capelli e barba di lui, F pelle, N/n cappotto, T pantaloni, Q scarpe,
// R/r capelli di lei, C/c cappotto, J gambe, g luce calda sul bordo
static const int DUO_W = 13, DUO_H = 18, DUO_X = 24, DUO_Y = 4;
static const char* const DUO[DUO_H] = {
  "..HHH........",
  ".HHHH...RRR..",
  ".HHFF..RRRRR.",
  ".HFFF..FFRRR.",
  "..FFF..FFRRR.",
  "..gF....FRRr.",
  ".NNNN..CCRRr.",
  "gNNNNNCCCCRr.",
  "gNNNNNNNNnCr.",
  "gNNNCCCCCnCg.",
  "gNNNNnCCCCCg.",
  "gNNNNnCCCCCg.",
  ".NNNN.CCCCCg.",
  ".TTTT..CCCc..",
  ".TT.TT.JJ.JJ.",
  ".TT.TT.QQ.QQ.",
  ".TT.TT.......",
  ".QQ.QQ.......",
};

static void fxEscalator(uint32_t now) {
  const float t = tsec(now);
  // tramonto dietro la vetrata
  const uint16_t top = rgb24(0x0E1430), mid = rgb24(0x5A3350), bot = rgb24(0xB86A3C);
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, y < 16 ? mix565(top, mid, y / 16.0f) : mix565(mid, bot, (y - 16) / 15.0f));
  static const uint8_t ST[][2] = {{5, 2}, {17, 5}, {41, 1}, {58, 3}, {11, 8}, {62, 7}, {20, 1}, {47, 9}};
  const int so = (int)(now / 700 % MW);
  for (int i = 0; i < 8; i++) blend((ST[i][0] - so + MW) % MW, ST[i][1], rgb24(0xFFE9C8), 0.35f + 0.35f * (0.5f + 0.5f * sinf(t * 1.2f + i)));
  cv.fillCircle(11, 6, 3, rgb24(0xF2DDA4));
  // la stazione scorre a pixel interi: niente bordi che tremano
  const int slide = (int)(now / 110 % 18);
  for (int x0 = -slide; x0 < MW; x0 += 18) {
    const int d = min(max(x0, 0) / STEP_W * STEP_H, 20);
    for (int k = 0; k < 2; k++)
      if (x0 + k >= 0 && x0 + k < MW) cv.drawFastVLine(x0 + k, 9, 21 - d > 0 ? 21 - d : 0, rgb24(k ? 0x2E2A44 : 0x3E3858));
    blend(x0 + 9, 12, rgb24(0xFFD890), 0.9f); blend(x0 + 8, 12, rgb24(0xFFD890), 0.35f); blend(x0 + 10, 12, rgb24(0xFFD890), 0.35f);
  }
  // balaustra di vetro e corrimano, dietro la coppia; le luci scorrono lungo il bordo
  const int flow = (int)(now / 110 % 9);
  for (int x = 0; x < MW; x++) {
    const int ry = 22 - x / 3;                              // stessa pendenza dei gradini, 8 px più su
    for (int y = ry + 2; y < treadY(x); y++) blend(x, y, rgb24(0x8FA6C8), 0.16f);
    cv.drawPixel(x, ry, (x + flow) % 9 < 2 ? rgb24(0xFFC765) : rgb24(0x8A6A4C));
    cv.drawPixel(x, ry + 1, rgb24(0x3A2C2A));
  }
  // gradini
  for (int x = 0; x < MW; x++) {
    const int y = treadY(x), k = x % STEP_W;
    cv.drawPixel(x, y, k == 0 ? rgb24(0xE8C27A) : rgb24(0xA9A8B4));       // bordo giallo e pedata
    cv.drawPixel(x, y + 1, k == 0 ? rgb24(0x4A4652) : rgb24(0x6E6C7A));
    if (y + 2 < MH) cv.drawFastVLine(x, y + 2, MH - y - 2, rgb24(0x262433));
    if (y + 4 < MH && (x + slide) % 18 == 0) cv.drawPixel(x, y + 4, rgb24(0xD89A4E));  // luci sul fianco
  }
  // coppia: lui sul gradino x 24..29 (y 22), lei su quello dopo x 30..35 (y 20)
  for (int y = 0; y < DUO_H; y++)
    for (int x = 0; x < DUO_W; x++) {
      uint32_t c;
      switch (DUO[y][x]) {
        case 'H': c = 0x3A2418; break;
        case 'F': c = 0xE0A67E; break;
        case 'N': c = 0x2E4A86; break;
        case 'n': c = 0x20345E; break;
        case 'T': c = 0x46527A; break;
        case 'R': c = 0xA04A24; break;
        case 'r': c = 0x7A3418; break;
        case 'C': c = 0xC23A48; break;
        case 'c': c = 0x8E2834; break;
        case 'J': c = 0x86566A; break;
        case 'Q': c = 0x1C1A24; break;
        case 'g': c = 0xFFC870; break;
        default: continue;
      }
      cv.drawPixel(DUO_X + x, DUO_Y + y, rgb24(c));
    }
  // un cuore piccolo e tranquillo tra le due teste
  heart3(29, 0, dim565(rgb24(0xF0506E), (uint8_t)(165 + 60 * sinf(t * 2.2f))));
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

// ============================================================= NEBULOSA
// Nubi da rumore a più scale che scorrono a velocità diverse; stelle sparse su tre piani.
static int novaX = 0, novaY = 0;
static uint32_t novaT = 0;
static uint8_t nebLat[32][32];                  // reticolo casuale, ripetibile sui bordi
struct NebStar { uint8_t x, y; uint16_t beat; uint8_t shift; };
static NebStar nebStars[34];
static void nebSetup() {
  uint32_t s = 0x9E3779B9;
  auto rnd = [&s]() { s ^= s << 13; s ^= s >> 17; s ^= s << 5; return s >> 8; };
  for (auto& row : nebLat) for (auto& v : row) v = rnd() & 255;
  // posizioni casuali, ma mai due stelle troppo vicine
  for (int i = 0; i < 34; i++) {
    int best = -1;
    for (int tries = 0; tries < 12; tries++) {
      int x = rnd() % MW, y = rnd() % MH, near = 9999;
      for (int k = 0; k < i; k++) { int dx = x - nebStars[k].x, dy = y - nebStars[k].y; near = min(near, dx * dx + dy * dy); }
      if (near > best) { best = near; nebStars[i].x = x; nebStars[i].y = y; }
      if (near > 30 && tries > 2) break;
    }
    nebStars[i].beat = 2600 + rnd() % 5200; nebStars[i].shift = rnd() & 255;
  }
}
static float nebNoise(float x, float y) {       // 0..1, morbido tra i nodi del reticolo
  int ix = (int)floorf(x), iy = (int)floorf(y);
  float fx = x - ix, fy = y - iy;
  fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
  const uint8_t *r0 = nebLat[iy & 31], *r1 = nebLat[(iy + 1) & 31];
  float a = r0[ix & 31] + (r0[(ix + 1) & 31] - r0[ix & 31]) * fx, b = r1[ix & 31] + (r1[(ix + 1) & 31] - r1[ix & 31]) * fx;
  return (a + (b - a) * fy) / 255;
}

static void fxNebula2(uint32_t now) {
  static bool ready = false;
  if (!ready) { ready = true; nebSetup(); }
  // deriva: il reticolo ha periodo 32, quindi a fine giro la nube si richiude senza salti
  const float d1 = (now % 640000) / 20000.0f, d2 = (now % 1280000) / 40000.0f;
  const float breathe = 0.05f * lsin(turn(now, 19000));
  static const uint8_t BAYER[4][4] = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float far = nebNoise(x * 0.055f + d2, y * 0.075f + 7);
      float gas = nebNoise(x * 0.085f + d1 + far * 1.3f, y * 0.11f + 19) * 0.65f + nebNoise(x * 0.21f - d1, y * 0.25f + 3) * 0.35f;
      float dust = nebNoise(x * 0.10f + 11 + d2, y * 0.13f - d2);
      float m = constrain((gas - 0.34f + breathe) * 2.1f, 0.0f, 1.0f);   // magenta attenuato
      float c = constrain((dust - 0.48f) * 2.0f, 0.0f, 1.0f) * (1 - m * 0.6f);  // ciano polveroso
      // fondo blu notte mai nero, poi viola, magenta e ciano
      float r = 20 + 46 * far + 104 * m * m + 14 * c, g = 16 + 14 * far + 30 * m * m + 78 * c, b = 48 + 74 * far + 44 * m + 62 * c;
      // il retino nasconde i gradini tra i 32 livelli del pannello
      float q = (BAYER[y & 3][x & 3] - 7.5f) * 0.5f;
      cv.drawPixel(x, y, rgb((int)constrain(r + q, 0.0f, 200.0f), (int)constrain(g + q * 0.5f, 0.0f, 190.0f), (int)constrain(b + q, 0.0f, 205.0f)));
    }
  for (int i = 0; i < 34; i++) {
    const NebStar& s = nebStars[i];
    const int z = i < 6 ? 2 : i < 16 ? 1 : 0;   // 6 vicine, 10 medie, 18 lontane
    const float v = 0.5f + 0.5f * lsin(turn(now, s.beat) + s.shift * 0.0245f);
    blend(s.x, s.y, z == 2 ? rgb(226, 226, 236) : z == 1 ? rgb(196, 206, 236) : rgb(170, 170, 214), z == 2 ? 0.65f + 0.35f * v : z == 1 ? 0.35f + 0.4f * v : 0.18f + 0.25f * v);
    if (z == 2 && v > 0.55f) {                  // alone a croce solo sulle vicine, al massimo dello scintillio
      float h = (v - 0.55f) * 0.55f;
      blend(s.x - 1, s.y, rgb(190, 200, 235), h); blend(s.x + 1, s.y, rgb(190, 200, 235), h);
      blend(s.x, s.y - 1, rgb(190, 200, 235), h); blend(s.x, s.y + 1, rgb(190, 200, 235), h);
    }
  }
  const uint32_t ph = now % 13000;
  if (ph < 800) {
    float p = ph / 800.0f;
    for (int k = 0; k < 6; k++) blend((int)(66 - p * 60) + k, (int)(p * 16) - k / 3, rgb(224, 230, 245), (1 - k / 6.0f) * lsin(p * PI) * 0.9f);
  }
  if (novaT && now - novaT < 1500) {
    const float p = (now - novaT) / 1500.0f;
    for (int ring = 1; ring <= 2; ring++)
      for (int k = 0; k < 40; k++)
        blend((int)roundf(novaX + p * 25 / ring * lcos(k * PI / 20)), (int)roundf(novaY + p * 25 / ring * lsin(k * PI / 20)), ring == 1 ? rgb(90, 200, 214) : rgb(224, 220, 236), (1 - p) * 0.8f);
    softDot(novaX, novaY, 1.2f, rgb(236, 230, 240), 1 - p);
  }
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
    if (!laserOn || (int32_t)(laserUntil - now) <= 0) trailN = 0;
    for (int k = 3; k > 0; k--) { trailX[k] = trailX[k - 1]; trailY[k] = trailY[k - 1]; }
    trailX[0] = x; trailY[0] = y;
    if (trailN < 4) trailN++;
    laserX = x; laserY = y; laserUntil = now + 2500; laserOn = true;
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
    for (int i = 0; i < JEL_N; i++) { float d = fabsf(jel[i].x - x) + fabsf(jel[i].y - y); if (d < bd) { bd = d; best = i; } }
    jel[best].ph = 0;
    return true;
  }
  return false;
}
