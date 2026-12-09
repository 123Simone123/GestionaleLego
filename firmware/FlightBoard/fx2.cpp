// Screensaver "di Leo": gatti, coppia sulla scala mobile, carpe koi, meduse
#include "app.h"

static inline float tsec(uint32_t now) { return now / 1000.0f; }
static inline uint16_t mix565(uint16_t a, uint16_t b, float k) {
  k = constrain(k, 0.0f, 1.0f);
  return rgb(r565(a) + (r565(b) - r565(a)) * k, g565(a) + (g565(b) - g565(a)) * k, b565(a) + (b565(b) - b565(a)) * k);
}
static const char* HEART3[] = {"X.X", "XXX", ".X."};
static void heart3(int x, int y, uint16_t c) {
  for (int r = 0; r < 3; r++)
    for (int k = 0; k < 3; k++)
      if (HEART3[r][k] == 'X') cv.drawPixel(x + k, y + r, c);
}

// ================================================================== GATTI
// due gatti visti da dietro su un cuscino tondo, cielo stellato, luna e cuoricini.
// Tocco: puntatore laser che i gatti seguono con la testa.
static const char* CAT_TABBY[] = {
  ".O.......O.",
  ".OP.....PO.",
  ".OOOOOOOOO.",
  "OOODOOODOOO",
  "OOOODDDOOOO",
  ".OOOOOOOOO.",
  "..WWOOOWW..",
  ".WWWODOWWW.",
  "WWWOOOOOWWW",
  "WWWWODOWWWW",
  "WWWWOOOWWWW",
  "WWWWWDWWWWW",
  "WWWWWWWWWWW",
  "WWWWWWWWWWW",
};
static const char* CAT_TUX[] = {
  ".K.......K.",
  ".KP.....PK.",
  ".KKKKKKKKK.",
  "KKKKKKKKKKK",
  "KKKKKKKKKKK",
  ".KKKKKKKKK.",
  "..KKKKKKK..",
  ".WKKKKKKKW.",
  "WWKKKKKKKWW",
  "WWKKKKKKKWW",
  "WWWKKKKKWWW",
  "WWWKKKKKWWW",
  "WWWWKKKWWWW",
  "WWWWWWWWWWW",
};
static uint16_t catCol(char c) {
  switch (c) {
    case 'O': return rgb(200, 110, 45);
    case 'D': return rgb(110, 55, 20);
    case 'W': return rgb(235, 232, 220);
    case 'K': return rgb(62, 62, 78);
    case 'P': return rgb(255, 120, 150);
  }
  return 0;
}
static void drawCat(const char** spr, int x, int y, int headDx) {
  for (int r = 0; r < 14; r++)
    for (int k = 0; k < 11; k++) {
      char c = spr[r][k];
      if (c == '.') continue;
      int dx = r < 6 ? headDx : 0;
      cv.drawPixel(x + k + dx, y + r, catCol(c));
    }
}
static int laserX = 32, laserY = 10;
static uint32_t laserUntil = 0;
struct FloatHeart { float x, y; uint32_t born; bool on; };
static FloatHeart fhearts[4];
static uint32_t nextHeart = 0;

static void fxCats(uint32_t now) {
  float t = tsec(now);
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, rgb(3, 5 + y / 5, 16 + y / 2));
  // stelle
  for (int i = 0; i < 26; i++) {
    int x = (i * 29 + 5) % MW, y = (i * 17 + 2) % 21;
    float v = 0.5f + 0.5f * sinf(t * 1.7f + i * 2.1f);
    if (v < 0.25f) continue;
    uint16_t base = i % 7 == 0 ? rgb(255, 150, 200) : i % 5 == 0 ? rgb(140, 170, 255) : C_WHITE;
    cv.drawPixel(x, y, dim565(base, (uint8_t)(50 + v * 200)));
  }
  // luna crescente
  cv.fillCircle(55, 6, 4, rgb(250, 225, 90));
  cv.fillCircle(57, 5, 4, rgb(3, 5, 17));
  // stella cadente ogni 9 s
  uint32_t ph = now % 9000;
  if (ph < 600) {
    int x = 6 + ph / 20, y = 1 + ph / 90;
    for (int k = 0; k < 5; k++) cv.drawPixel(x - k, y - k / 2, dim565(C_WHITE, 255 - k * 50));
  }
  // cuscino tondo
  cv.fillRoundRect(13, 26, 38, 6, 3, rgb(205, 185, 145));
  cv.drawFastHLine(15, 26, 34, rgb(240, 225, 185));
  cv.drawFastHLine(15, 31, 34, rgb(140, 115, 80));
  // laser
  bool laser = (int32_t)(laserUntil - now) > 0;
  int lx = laserX + (laser ? (int)(2 * sinf(t * 9)) : 0), ly = laserY + (laser ? (int)(1.5f * cosf(t * 7)) : 0);
  int hd1 = 0, hd2 = 0;
  if (laser) {
    hd1 = lx < 22 ? -1 : lx > 30 ? 1 : 0;
    hd2 = lx < 34 ? -1 : lx > 42 ? 1 : 0;
  } else {
    // ogni tanto si guardano
    float g = sinf(t * 0.35f);
    if (g > 0.85f) { hd1 = 1; hd2 = -1; }
  }
  // code che ondeggiano, appoggiate sul cuscino ai lati
  for (int k = 0; k < 7; k++) {
    float s = sinf(t * 1.8f + k * 0.55f) * (k * 0.25f);
    cv.drawPixel(18 - k, 25 + (int)roundf(s) + (k > 3 ? 1 : 0), catCol(k % 3 == 2 ? 'D' : 'O'));
    cv.drawPixel(46 + k, 25 - (int)roundf(s) + (k > 3 ? 1 : 0), catCol('K'));
  }
  drawCat(CAT_TABBY, 19, 13, hd1);
  drawCat(CAT_TUX, 34, 13, hd2);
  // orecchie che si muovono ogni tanto
  if ((now / 1700) % 5 == 0) cv.drawPixel(20 + hd1, 13, rgb(3, 5, 17));
  if ((now / 2300) % 4 == 1) cv.drawPixel(44 + hd2, 13, rgb(3, 5, 17));
  // cuoricini che salgono tra i due
  if ((int32_t)(now - nextHeart) > 0) {
    nextHeart = now + 2200 + random(2000);
    for (auto& h : fhearts) if (!h.on) { h = {30.0f + random(5) - 2, 13, now, true}; break; }
  }
  for (auto& h : fhearts) {
    if (!h.on) continue;
    float a = (now - h.born) / 1000.0f;
    if (a > 4) { h.on = false; continue; }
    int x = (int)(h.x + sinf(a * 3) * 1.5f), y = (int)(h.y - a * 3.2f);
    heart3(x, y, dim565(C_PINK, (uint8_t)(255 - a * 55)));
  }
  if (laser) { cv.drawPixel(lx, ly, C_RED); cv.drawPixel(lx + 1, ly, dim565(C_RED, 120)); cv.drawPixel(lx, ly + 1, dim565(C_RED, 120)); }
}

// ======================================================== SCALA MOBILE
// coppia abbracciata su due gradini, controluce sulla luna, mentre la stazione scorre.
static const char* COUPLE[] = {
  "...##.......",
  "..####..##..",
  "..####.####.",
  "...##..####.",
  "..######.##.",
  ".###########",
  ".###########",
  ".##########.",
  "..#########.",
  "..########..",
  "..########..",
  "...#######..",
  "...###.###..",
  "...###.###..",
  "...##...##..",
  "...##...##..",
  "...##...##..",
  "...##...##..",
  "..###...##..",
  "........###.",
};
static float escY(float x) { return 31.5f - (x - 4) * 0.47f; }  // superficie della scala

static void fxEscalator(uint32_t now) {
  float t = tsec(now);
  // cielo a bande (blu -> azzurro -> giallo -> arancio)
  static const uint32_t BANDS[] = {0x1A2C8C, 0x2448B4, 0x3A78D8, 0x62B4EE, 0xA8DCF0, 0xF4E08A, 0xF8C84A, 0xF4A830, 0xEE8A1E, 0xE07014, 0xD0600E};
  for (int y = 0; y < MH; y++) cv.drawFastHLine(0, y, MW, rgb24(BANDS[min(10, y / 3)]));
  // la stazione scorre: pilastri, luci e pannelli che vanno verso il basso a sinistra
  float off = fmodf(t * 7.0f, 18.0f);
  for (int i = -1; i < 6; i++) {
    float x0 = i * 18 + 18 - off;
    int x = (int)x0;
    int top = (int)escY(x0) - 18;
    cv.fillRect(x, max(0, top), 2, 31 - max(0, top), rgb(150, 175, 210));
    cv.drawPixel(x + 4, top + 3, rgb(255, 245, 190));
    cv.drawPixel(x + 7, top + 6, rgb(255, 210, 120));
    cv.fillRect(x + 9, top + 1, 5, 3, rgb(190, 215, 235));
  }
  // luna grande
  cv.fillCircle(29, 13, 13, rgb(246, 238, 205));
  for (int k = 0; k < 5; k++) cv.drawCircle(29, 13, 13 - k, mix565(rgb(222, 210, 170), rgb(246, 238, 205), k / 5.0f));
  cv.fillCircle(31, 11, 9, rgb(248, 242, 215));
  // corpo della scala mobile
  for (int x = 0; x < MW; x++) {
    int ys = (int)escY(x);
    for (int y = ys + 1; y < MH; y++) cv.drawPixel(x, y, y - ys < 3 ? rgb(38, 34, 48) : rgb(16, 14, 26));
    cv.drawPixel(x, ys - 8, rgb(30, 28, 36));  // corrimano
  }
  // luci del piano di sotto che scorrono
  float lo = fmodf(t * 7.0f, 11.0f);
  for (float lx = -lo; lx < 70; lx += 11) {
    int x = (int)lx, y = (int)escY(lx) + 6;
    if (y < MH) cv.drawPixel(x, y, rgb(90, 120, 170));
  }
  // gradini luminosi che scorrono
  float so = fmodf(t * 6.0f, 6.0f);
  for (float s = -so; s < 70; s += 6) {
    int x = (int)s, y = (int)escY(s);
    cv.drawPixel(x, y, rgb(255, 190, 60));
    cv.drawPixel(x + 1, y, rgb(200, 130, 30));
  }
  // la coppia (sagoma)
  int cx = 26;
  int base = (int)escY(cx + 4);
  for (int r = 0; r < 20; r++)
    for (int k = 0; k < 12; k++)
      if (COUPLE[r][k] == '#') cv.drawPixel(cx + k, base - 19 + r, rgb(12, 10, 20));
  // capelli con riflesso
  cv.drawPixel(cx + 3, base - 19, rgb(60, 40, 40));
  // cuore che pulsa sopra le teste
  float beat = fabsf(sinf(t * 2.6f));
  uint16_t hc = dim565(rgb(255, 40, 80), (uint8_t)(150 + beat * 105));
  int hy = base - 23 - (beat > 0.7f ? 1 : 0);
  heart3(cx + 5, hy, hc);
}

// ================================================================== KOI
// stagno notturno: riflessi dell'acqua, ninfee e due carpe che nuotano.
// Tocco: briciola e onda, le carpe si avvicinano.
static float koiCx = 32, koiCy = 16, koiTx = 32, koiTy = 16;
static uint32_t koiFoodUntil = 0;
static int foodX = 0, foodY = 0;
static void koiPos(int fish, float tt, float& x, float& y) {
  if (fish == 0) { x = koiCx + 22 * sinf(tt * 0.42f); y = koiCy + 10 * sinf(tt * 0.84f + 0.6f); }
  else { x = koiCx + 20 * sinf(-tt * 0.37f + 2.2f); y = koiCy + 9 * sinf(tt * 0.61f + 1.3f); }
}
static void drawPad(int x, int y, int r, float notch, bool flower) {
  cv.fillCircle(x, y, r, rgb(25, 120, 60));
  cv.drawCircle(x, y, r, rgb(40, 170, 85));
  for (int k = 0; k <= r; k++) cv.drawPixel(x + (int)roundf(k * cosf(notch)), y + (int)roundf(k * sinf(notch)), rgb(4, 14, 42));
  if (flower) {
    cv.drawPixel(x - 1, y - 1, rgb(255, 130, 190)); cv.drawPixel(x + 1, y - 1, rgb(255, 130, 190));
    cv.drawPixel(x, y - 2, rgb(255, 160, 210)); cv.drawPixel(x, y, rgb(255, 130, 190));
    cv.drawPixel(x, y - 1, C_YELLOW);
  }
}
static void fxKoi(uint32_t now) {
  float t = tsec(now);
  float k = 0.02f;
  koiCx += (koiTx - koiCx) * k; koiCy += (koiTy - koiCy) * k;
  if ((int32_t)(koiFoodUntil - now) <= 0) { koiTx = 32; koiTy = 16; }
  // acqua con caustiche
  for (int y = 0; y < MH; y++)
    for (int x = 0; x < MW; x++) {
      float v = sinf(x * 0.33f + t * 1.1f) + sinf(y * 0.47f - t * 0.9f) + sinf((x + y) * 0.21f + t * 0.6f);
      uint16_t c = v > 2.15f ? rgb(22, 62, 120) : v > 1.5f ? rgb(12, 38, 86) : rgb(4, 14, 42);
      cv.drawPixel(x, y, c);
    }
  // ninfee
  drawPad(9, 6, 4, 0.6f + sinf(t * 0.3f) * 0.1f, false);
  drawPad(54, 24, 5, 3.6f, true);
  drawPad(58, 5, 2, 2.0f, false);
  // briciola + onda
  if ((int32_t)(koiFoodUntil - now) > 0) {
    uint32_t a = 4000 - (koiFoodUntil - now);
    if (a < 1200) cv.drawCircle(foodX, foodY, a / 200, dim565(rgb(120, 180, 255), 255 - a / 5));
    cv.drawPixel(foodX, foodY, rgb(230, 190, 120));
  }
  // carpe
  static const uint16_t SKIN[2][8] = {
    {rgb(250, 250, 245), rgb(250, 250, 245), rgb(240, 70, 30), rgb(250, 250, 245), rgb(240, 90, 30), rgb(240, 70, 30), rgb(250, 250, 245), rgb(255, 140, 60)},
    {rgb(255, 200, 40), rgb(255, 190, 40), rgb(255, 170, 30), rgb(30, 30, 30), rgb(255, 170, 30), rgb(255, 150, 20), rgb(255, 170, 30), rgb(255, 210, 90)},
  };
  for (int f = 0; f < 2; f++) {
    float px[8], py[8];
    for (int s = 0; s < 8; s++) koiPos(f, t - s * 0.11f, px[s], py[s]);
    // pinna caudale che sbatte
    float dx = px[6] - px[7], dy = py[6] - py[7];
    float len = sqrtf(dx * dx + dy * dy) + 0.001f;
    float nx = -dy / len, ny = dx / len, flap = sinf(t * 8 + f) * 1.4f;
    cv.drawPixel((int)roundf(px[7] + nx * (1.5f + flap)), (int)roundf(py[7] + ny * (1.5f + flap)), SKIN[f][7]);
    cv.drawPixel((int)roundf(px[7] - nx * (1.5f - flap)), (int)roundf(py[7] - ny * (1.5f - flap)), SKIN[f][7]);
    for (int s = 7; s >= 0; s--) {
      int x = (int)roundf(px[s]), y = (int)roundf(py[s]);
      cv.drawPixel(x, y, SKIN[f][s]);
      if (s <= 5) {  // corpo largo 2-3 pixel
        int a = s == 0 ? 0 : s - 1, b = s == 0 ? 1 : s;
        float ddx = px[a] - px[b], ddy = py[a] - py[b];
        float l = sqrtf(ddx * ddx + ddy * ddy) + 0.001f;
        float w = s <= 3 ? 1.0f : 0.6f;
        cv.drawPixel((int)roundf(px[s] - ddy / l * w), (int)roundf(py[s] + ddx / l * w), SKIN[f][s]);
        if (s >= 1 && s <= 3) cv.drawPixel((int)roundf(px[s] + ddy / l * w), (int)roundf(py[s] - ddx / l * w), SKIN[f][s]);
      }
    }
    // occhi
    cv.drawPixel((int)roundf(px[0]), (int)roundf(py[0]), f == 0 ? rgb(255, 255, 255) : rgb(255, 230, 120));
  }
}

// =============================================================== MEDUSE
// quattro meduse bioluminescenti con propulsione a due fasi e tentacoli fluttuanti.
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
    float c = contract ? sinf(j.ph / 0.28f * PI) : 0;  // 0..1 contrazione
    j.y += (contract ? -11.0f * c : 1.3f) * dt;
    j.x += sinf(t * 0.4f + i * 1.7f) * dt * 2.0f;
    if (j.y < -14) { j.y = MH + 3; j.x = 6 + random(52); }
    int x = (int)roundf(j.x), y = (int)roundf(j.y);
    int w = 7 - (int)roundf(c * 2);  // campana larga 7 (5 quando contratta)
    int h = 4 + (int)roundf(c);
    // tentacoli (dietro la campana)
    for (int k = 0; k < 4; k++) {
      int tx = x - 3 + k * 2;
      int len = 6 + (k % 2) * 2 + (int)roundf(c * 3);
      for (int s = 1; s <= len; s++) {
        float sway = sinf(t * 2.6f - s * 0.55f + k + i) * s * 0.18f;
        cv.drawPixel(tx + (int)roundf(sway), y + h - 1 + s, dim565(j.col, (uint8_t)(200 - s * 160 / len)));
      }
    }
    // braccia orali centrali, più luminose
    for (int s = 1; s <= 4; s++) cv.drawPixel(x + (int)roundf(sinf(t * 3 - s) * 0.6f), y + h - 1 + s, mix565(j.col, C_WHITE, 0.35f));
    // campana
    for (int r = 0; r < h; r++) {
      int rw = r == 0 ? w - 4 : r == 1 ? w - 2 : w;
      if (rw < 1) rw = 1;
      cv.drawFastHLine(x - rw / 2, y + r, rw, dim565(j.col, r == 0 ? 255 : 170));
      cv.drawPixel(x - rw / 2, y + r, j.col);
      cv.drawPixel(x - rw / 2 + rw - 1, y + r, j.col);
    }
    // orlo con puntini e riflesso
    for (int k = -w / 2; k <= w / 2; k += 2) cv.drawPixel(x + k, y + h, mix565(j.col, C_WHITE, 0.4f));
    cv.drawPixel(x - 1, y + 1, mix565(j.col, C_WHITE, 0.7f));
  }
}

// ============================================================ dispatcher
bool fx2Render(const String& n, uint32_t now) {
  if (n == "cats") fxCats(now);
  else if (n == "escalator") fxEscalator(now);
  else if (n == "koi") fxKoi(now);
  else if (n == "jelly") fxJelly(now);
  else return false;
  return true;
}

bool fx2Tap(const String& n, int x, int y) {
  if (n == "cats") { laserX = x; laserY = y; laserUntil = millis() + 4500; return true; }
  if (n == "koi") { foodX = x; foodY = y; koiTx = x; koiTy = y; koiFoodUntil = millis() + 4000; return true; }
  if (n == "jelly") {
    int best = 0; float bd = 1e9;
    for (int i = 0; i < 4; i++) { float d = fabsf(jel[i].x - x) + fabsf(jel[i].y - y); if (d < bd) { bd = d; best = i; } }
    jel[best].ph = 0;
    return true;
  }
  return false;
}
