// Tutte le schermate 64x32
#include "app.h"
#include <Fonts/TomThumb.h>
#include <time.h>

// ------------------------------------------------------------- testo
// Il risultato sta in uno di 4 testi fissi che si riusano: vale fino a 4 chiamate dopo.
static const String& fold(const char* in) {  // TomThumb ha solo ASCII: å ä ö -> A A O
  static String ring[4];
  static int next = 0;
  String& s = ring[next];
  next = (next + 1) % 4;
  s.reserve(64);
  s = "";
  const int n = strlen(in);
  for (int i = 0; i < n; i++) {
    uint8_t c = in[i];
    if (c == 0xC3 && i + 1 < n) {
      uint8_t d = in[++i];
      if (d == 0xA5 || d == 0xA4 || d == 0x85 || d == 0x84 || d == 0xA0 || d == 0x80) s += 'A';
      else if (d == 0xB6 || d == 0x96 || d == 0xB2 || d == 0xB8 || d == 0x98) s += 'O';
      else if (d == 0xA9 || d == 0xA8 || d == 0x89) s += 'E';
      else if (d == 0xBC || d == 0x9C || d == 0xB9) s += 'U';
      else if (d == 0xAC) s += 'I';
      else s += '?';
    } else if (c < 0x80) s += (char)c;
  }
  s.toUpperCase();
  return s;
}
static const String& fold(const String& in) { return fold(in.c_str()); }
// decimale in un testo corto: String(float, n) prende memoria ogni volta
struct Dec { char s[16]; Dec(float v, int n) { snprintf(s, sizeof(s), "%.*f", n, v); } };
static void txtS(int x, int y, const char* s, uint16_t c) {
  cv.setFont(&TomThumb); cv.setTextSize(1); cv.setTextColor(c); cv.setCursor(x, y + 5); cv.print(s);
}
static void txtS(int x, int y, const String& s, uint16_t c) { txtS(x, y, s.c_str(), c); }
static void txtB(int x, int y, const char* s, uint16_t c, int size = 1) {
  cv.setFont(NULL); cv.setTextSize(size); cv.setTextColor(c); cv.setCursor(x, y); cv.print(s);
}
static void txtB(int x, int y, const String& s, uint16_t c, int size = 1) { txtB(x, y, s.c_str(), c, size); }
static int wS(const String& s) { return s.length() * 4; }
static int wB(const String& s, int size = 1) { return s.length() * 6 * size; }
static void txtSR(int xr, int y, const String& s, uint16_t c) { txtS(xr - wS(s) + 1, y, s, c); }
static void txtSC(int y, const String& s, uint16_t c) { txtS((MW - wS(s)) / 2 + 1, y, s, c); }
static void txtBC(int y, const String& s, uint16_t c, int size = 1) { txtB((MW - wB(s, size)) / 2 + 1, y, s, c, size); }

// scorrimento orizzontale nella zona x0..x1: il testo entra dal bordo destro ed esce a sinistra.
// `now` può essere il tempo dall'inizio del messaggio, così la prima passata parte sempre da destra.
static void marquee(int x0, int x1, int y, const String& s, uint16_t c, bool big, uint32_t now, int speed = 22, int size = 1, bool always = false) {
  int w = big ? wB(s, size) : wS(s);
  int span = x1 - x0 + 1;
  cv.setTextWrap(false);
  cv.clip(x0, 0, x1, MH - 1);
  if (w <= span && !always) {
    big ? txtB(x0, y, s, c, size) : txtS(x0, y, s, c);
  } else {
    int period = span + w;
    int off = (int)((uint64_t)now * speed / 1000 % period);
    int x = x1 + 1 - off;
    big ? txtB(x, y, s, c, size) : txtS(x, y, s, c);
  }
  cv.noClip();
}

// ------------------------------------------------------------- sprite
static const char* PLANE_SIDE[] = {
  "TT...........",
  "TTT..........",
  ".TTT...WW....",
  "BBBBBBBBBBBB.",
  "BBBBBBBBBBBBB",
  "......WWW....",
  ".....EE......",
};
static void drawLogo(int x, int y, const char* op) {
  uint16_t c1 = rgb24(airlineColor(op, false)), c2 = rgb24(airlineColor(op, true));
  if (c1 == c2) c2 = C_GREY;
  for (int r = 0; r < 7; r++)
    for (int k = 0; PLANE_SIDE[r][k]; k++) {
      char ch = PLANE_SIDE[r][k];
      uint16_t col = ch == 'T' ? c1 : ch == 'B' ? (r == 4 ? dim565(c2, 200) : c2) : ch == 'W' ? dim565(c1, 170) : ch == 'E' ? C_GREY : 0;
      if (ch != '.') cv.drawPixel(x + k, y + r, col);
    }
}
static const char* PLANE_TOP[] = {"..X..", "..XX.", "XXXXX", "..XX.", "..X.."};
static void drawPlaneTop(int x, int y, uint16_t c) {
  for (int r = 0; r < 5; r++)
    for (int k = 0; k < 5; k++)
      if (PLANE_TOP[r][k] == 'X') cv.drawPixel(x + k, y + r, c);
}
static const char* HEART[] = {".XX...XX.", "XXXX.XXXX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "...XXX...", "....X...."};
static void drawHeart(int x, int y, uint16_t c, int scale = 1) {
  for (int r = 0; r < 8; r++)
    for (int k = 0; k < 9; k++)
      if (HEART[r][k] == 'X') cv.fillRect(x + k * scale, y + r * scale, scale, scale, c);
}
static void arrowUpDown(int x, int y, int vr) {
  if (vr > 300) { cv.drawPixel(x + 2, y, C_GREEN); cv.drawFastHLine(x + 1, y + 1, 3, C_GREEN); cv.drawFastHLine(x, y + 2, 5, C_GREEN); cv.drawFastVLine(x + 2, y + 3, 3, C_GREEN); }
  else if (vr < -300) { cv.drawFastVLine(x + 2, y, 3, C_RED); cv.drawFastHLine(x, y + 3, 5, C_RED); cv.drawFastHLine(x + 1, y + 4, 3, C_RED); cv.drawPixel(x + 2, y + 5, C_RED); }
  else cv.drawFastHLine(x, y + 3, 5, C_GREY);
}
static uint16_t altColor(int alt, bool ground) {
  if (ground) return C_GREY;
  if (alt < 5000) return C_GREEN;
  if (alt < 15000) return C_CYAN;
  return C_YELLOW;
}
static String thousands(int v) {
  String s = String(v);
  if (v >= 1000) s = String(v / 1000) + "," + (v % 1000 < 100 ? (v % 1000 < 10 ? "00" : "0") : "") + String(v % 1000);
  return s;
}

// ---------------------------------------------------- scelta del volo
const Flight* pickFlight(const std::vector<Flight>& fl) {
  if (fl.empty()) return nullptr;
  if (ui.focusHex[0])
    for (auto& f : fl) if (!strcmp(f.hex, ui.focusHex)) return &f;
  const String& p = cfg.priority;
  if (p == "lowest") {
    const Flight* best = nullptr;
    for (auto& f : fl) if (!f.ground && f.altOk && (!best || f.alt < best->alt)) best = &f;
    return best ? best : &fl[0];
  }
  if (p == "cycle") return &fl[(millis() / 6000) % fl.size()];
  if (p == "favorites") {
    for (auto& f : fl) if (listHas(cfg.favFlights, f.disp) || listHas(cfg.favFlights, f.cs)) return &f;
    for (auto& f : fl) if (listHas(cfg.rareTypes, f.type)) return &f;
    for (auto& f : fl) if (listHas(cfg.favAirlines, f.op)) return &f;
  }
  return &fl[0];
}

// ============================================================== viste
// Scheda volo a 3 righe: y 2..8 (5x7), y 13..19 (5x7), y 24..28 (TomThumb 3x5).
static const int RADAR_Y1 = 2, RADAR_Y2 = 13, RADAR_Y3 = 24;
static const int RADAR_SPEED = 14;  // px/s, solo per le righe che non entrano

// colore compagnia schiarito quanto basta per vedersi sui LED (molti blu di livrea sono quasi neri)
static uint16_t airlineAccent(const char* op) {
  uint32_t c = airlineColor(op, false);
  int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
  int m = max(r, max(g, b));
  if (m > 0 && m < 200) { r = r * 200 / m; g = g * 200 / m; b = b * 200 / m; }
  return rgb(r, g, b);
}

static void vRadar(uint32_t now) {
  Flight sel;
  bool have = activeFlightSnapshot(sel);
  if (!have) {
    static std::vector<Flight> fl;  // statico: la memoria si riusa
    { Lock l; fl = D.flights; }
    const Flight* p = pickFlight(fl);
    if (p) { sel = *p; have = true; }
  }
  if (!have) {
    // spazzata radar vuota
    int cx = 52, cy = 16;
    cv.drawCircle(cx, cy, 10, C_DGREY);
    cv.drawCircle(cx, cy, 5, C_DGREY);
    float a = (now % 3000) / 3000.0f * 2 * PI;
    cv.drawLine(cx, cy, cx + (int)(10 * sinf(a)), cy - (int)(10 * cosf(a)), C_GREEN);
    txtS(1, 4, "CLEAR SKIES", C_AMBER);
    txtS(1, 13, fold(cfg.place), C_CYAN);
    txtS(1, 22, String(cfg.radiusKm) + "KM RADIUS", C_GREY);
    return;
  }
  const Flight* f = &sel;
  const uint16_t SOFT = rgb(165, 165, 180);
  bool emergency = !strcmp(f->sq, "7700") || !strcmp(f->sq, "7600") || !strcmp(f->sq, "7500");

  // riga 1: numero volo (grande) + modello (piccolo, a destra, allineato in basso)
  String type = f->type;
  uint16_t typeCol = SOFT;
  if (emergency && (now / 1200) % 2) { type = f->sq; typeCol = C_RED; }
  int x1 = 63;
  if (type.length()) { txtSR(63, RADAR_Y1 + 2, type, typeCol); x1 = 63 - wS(type); }
  marquee(0, x1, RADAR_Y1, f->disp[0] ? f->disp : f->hex, rgb(215, 215, 225), true, now, RADAR_SPEED);

  // riga 2: aereo con i colori della compagnia + rotta
  drawLogo(0, RADAR_Y2, f->op);
  if (!f->from[0] != !f->to[0]) {
    txtB(16, RADAR_Y2, f->from[0] ? f->from : f->to, C_CYAN);  // un solo capo noto: niente freccia
  } else if (f->from[0]) {
    String from = f->from, to = f->to;
    if (wB(from) + 6 + wB(to) - 1 <= 64 - 16) {
      txtB(16, RADAR_Y2, from, C_CYAN);
      txtB(16 + wB(from), RADAR_Y2, "\x1A", airlineAccent(f->op));  // freccia del font cp437
      txtB(16 + wB(from) + 6, RADAR_Y2, to, C_CYAN);
    } else {
      marquee(16, 63, RADAR_Y2, from + "\x1A" + to, C_CYAN, true, now, RADAR_SPEED);
    }
  } else {
    // rotta sconosciuta: immatricolazione
    marquee(16, 63, RADAR_Y2, f->reg[0] ? f->reg : f->hex, SOFT, true, now, RADAR_SPEED);
  }

  // riga 3: quota (piedi arrotondati sotto 10.000, poi livello di volo), velocità, distanza
  String alt;
  if (f->ground) alt = "GND";
  else if (!f->altOk || f->alt < 50) alt = "";  // quota ignota: niente "0FT"
  else if (f->alt < 9950) alt = String((f->alt + 50) / 100 * 100) + "FT";
  else alt = "FL" + String((f->alt + 50) / 100);
  String gs = f->gsOk ? String(f->gs) + "KT" : String("");
  String dist = f->dist < 1 ? String("<1KM") : String((int)roundf(f->dist)) + "KM";
  uint16_t altCol = altColor(f->alt, f->ground);
  int wa = max(0, wS(alt) - 1), wg = max(0, wS(gs) - 1), wd = wS(dist) - 1;
  if (wa + wg + wd + 6 <= 64) {
    txtS(0, RADAR_Y3, alt, altCol);
    txtS(wa + (64 - wa - wg - wd) / 2, RADAR_Y3, gs, SOFT);
    txtS(64 - wd, RADAR_Y3, dist, C_AMBER);
  } else {
    marquee(0, 63, RADAR_Y3, alt + " " + gs + " " + dist, altCol, false, now, RADAR_SPEED);
  }

  if (emergency && (now / 400) % 2) cv.drawRect(0, 0, MW, MH, C_RED);
}

static void vMap(uint32_t now) {
  static std::vector<Flight> fl;
  { Lock l; fl = D.flights; }
  const int cx = 15, cy = 16, R = 15;
  cv.drawCircle(cx, cy, R, dim565(C_GREEN, 70));
  cv.drawCircle(cx, cy, R / 2, dim565(C_GREEN, 50));
  cv.drawFastHLine(cx - R, cy, 2 * R + 1, dim565(C_GREEN, 30));
  cv.drawFastVLine(cx, cy - R, 2 * R + 1, dim565(C_GREEN, 30));
  cv.drawPixel(cx, cy - R, C_RED);  // Nord
  txtS(cx + 2, 0, "N", C_RED);
  float a = (now % 4000) / 4000.0f * 2 * PI;
  cv.drawLine(cx, cy, cx + (int)(R * sinf(a)), cy - (int)(R * cosf(a)), dim565(C_GREEN, 110));
  cv.drawPixel(cx, cy, C_WHITE);
  for (auto& f : fl) {
    float r = f.dist / cfg.radiusKm * R;
    float br = f.brg * PI / 180;
    int x = cx + (int)roundf(r * sinf(br)), y = cy - (int)roundf(r * cosf(br));
    float tr = f.track * PI / 180;
    uint16_t c = altColor(f.alt, f.ground);
    cv.drawLine(x, y, x + (int)roundf(3 * sinf(tr)), y - (int)roundf(3 * cosf(tr)), dim565(c, 110));
    cv.drawPixel(x, y, c);
  }
  txtS(34, 0, "RADAR", C_CYAN);
  txtSR(63, 0, String(fl.size()), C_WHITE);
  const Flight* f = pickFlight(fl);
  if (f) {
    txtS(34, 8, f->disp, C_WHITE);
    txtS(34, 15, f->ground ? String("GND") : String(f->alt / 100 < 10 ? "0" : "") + String(f->alt / 100) + "FL", altColor(f->alt, f->ground));
    txtS(34, 22, String(Dec(f->dist, 1).s) + "KM", C_AMBER);
  } else txtS(34, 12, "EMPTY", C_GREY);
  // legenda quote
  cv.fillRect(34, 29, 3, 2, C_GREEN); cv.fillRect(40, 29, 3, 2, C_CYAN); cv.fillRect(46, 29, 3, 2, C_YELLOW);
}

static void vWatch(uint32_t now) {
  WatchState w;
  { Lock l; w = D.watch; }
  if (!w.on) { txtSC(6, "FLIGHT WATCH", C_AMBER); txtSC(16, "PIN A FLIGHT", C_GREY); txtSC(23, "FROM THE APP", C_GREY); return; }
  drawLogo(0, 0, w.f.op[0] ? w.f.op : "???");
  marquee(15, 63, 0, w.found ? String(w.f.disp) : String(w.cs), C_WHITE, true, now);
  txtS(0, 9, String(w.from) + ">" + w.to, C_CYAN);
  if (w.pct >= 0) txtSR(63, 9, String(w.pct) + "%", C_WHITE);
  // barra di avanzamento con aereo
  int pct = w.pct < 0 ? 0 : w.pct;
  int px = 2 + (57 * pct) / 100;
  for (int x = 1; x < 62; x += 2) cv.drawPixel(x, 17, dim565(C_CYAN, 80));
  cv.drawFastHLine(1, 17, px - 1, C_CYAN);
  cv.drawPixel(0, 17, C_WHITE); cv.drawPixel(63, 17, C_WHITE);
  drawPlaneTop(px - 2, 15, C_WHITE);
  uint16_t sc = !strcmp(w.status, "SEARCHING") || !strcmp(w.status, "NO SIGNAL") ? C_AMBER : C_GREEN;
  txtB(0, 21, w.status, sc);
  static String det;
  det = "";
  if (w.found) { det += thousands(w.f.alt); det += "FT "; det += w.f.gs; det += "KT"; }
  if (w.remKm >= 0) { det += " "; det += w.remKm; det += "KM"; }
  if (w.eta[0]) { det += " ETA "; det += w.eta; }
  marquee(0, 63, 29 - 2, det, C_AMBER, false, now);
}

// ---- FIDS con effetto split-flap
static uint32_t flapStart = 0;
static int fidsPage = -1;
static void flapText(int x, int y, const String& s, uint16_t c, uint32_t now, int colOff) {
  static const char* CH = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  String o = s;
  for (int i = 0; i < (int)o.length(); i++) {
    uint32_t settle = flapStart + 120 + (i + colOff) * 45;
    if (now < settle && o[i] != ' ') o[i] = CH[(now / 40 + i * 7 + colOff) % 36];
  }
  txtS(x, y, o, c);
}
static void vFids(uint32_t now) {
  FidsRow rows[8];
  int n;
  char err[40];
  { Lock l; n = D.nFids; memcpy(rows, D.fids, sizeof(rows)); strlcpy(err, D.fidsErr, sizeof(err)); }
  txtS(0, 0, "DEP " + fold(cfg.fidsAirport), C_AMBER);
  struct tm t;
  if (getLocalTime(&t, 0)) { char b[6]; strftime(b, 6, "%H:%M", &t); txtSR(63, 0, b, C_GREY); }
  cv.drawFastHLine(0, 6, MW, C_DGREY);
  if (!n) { txtSC(14, err[0] ? fold(err) : String("NO DATA"), C_GREY); return; }
  int pages = (n + 3) / 4, page = (now / 6000) % pages;
  if (page != fidsPage) { fidsPage = page; flapStart = now; }
  for (int i = 0; i < 4; i++) {
    int k = page * 4 + i;
    if (k >= n) break;
    FidsRow& r = rows[k];
    String st = r.st;
    uint16_t sc = st.indexOf("DELAY") >= 0 || st.indexOf("CANC") >= 0 ? C_RED : st.indexOf("BOARD") >= 0 || st.indexOf("GATE") >= 0 ? C_YELLOW : C_GREEN;
    int y = 8 + i * 6;
    String fl = String(r.fl).substring(0, 6), dest = fold(r.dest).substring(0, 3);
    while (fl.length() < 6) fl += ' ';
    flapText(0, y, fl, C_AMBER, now, i * 3);
    flapText(25, y, dest, C_WHITE, now, i * 3 + 6);
    bool showSt = (now / 3000) % 2;
    flapText(42, y, showSt ? fold(st).substring(0, 5) : String(r.time), showSt ? sc : C_CYAN, now, i * 3 + 9);
  }
}

static void vMetar(uint32_t now) {
  Metar m[3];
  int n;
  { Lock l; n = D.nMetar; for (int i = 0; i < 3; i++) m[i] = D.metar[i]; }
  if (!n) { txtSC(12, "METAR...", C_GREY); return; }
  Metar& x = m[(now / (cfg.dwell * 500 + 1)) % n];
  String cat = x.cat;
  uint16_t cc = cat == "VFR" ? C_GREEN : cat == "MVFR" ? C_BLUE : cat == "IFR" ? C_RED : cat == "LIFR" ? rgb(255, 0, 255) : C_GREY;
  txtB(0, 0, x.id, C_WHITE);
  cv.fillRect(27, 2, 4, 4, cc);
  txtB(33, 0, cat, cc);
  String wind = x.vrb ? String("VRB") : String(x.wdir < 100 ? "0" : "") + (x.wdir < 10 ? "0" : "") + String(x.wdir);
  wind += "/" + String(x.wspd) + "KT";
  txtS(0, 10, wind, C_CYAN);
  String vis = String(x.vis);
  bool cavok = strstr(x.raw, "CAVOK");
  txtS(0, 17, cavok ? String("CAVOK") : "VIS " + (vis == "6+" || vis == "10+" ? String("10KM+") : vis + "SM"), C_CYAN);
  txtS(0, 24, "Q" + String(x.qnh) + " " + String(x.temp) + "/" + String(x.dewp), C_AMBER);
  if (x.wgst) txtSR(46, 10, "G" + String(x.wgst), C_RED);
  // bussola vento
  int cx = 56, cy = 21, R = 7;
  cv.drawCircle(cx, cy, R, C_DGREY);
  cv.drawPixel(cx, cy - R, C_RED);
  if (!x.vrb && x.wspd > 0) {
    float a = x.wdir * PI / 180;  // da dove soffia: freccia verso il centro
    int x0 = cx + (int)roundf(R * sinf(a)), y0 = cy - (int)roundf(R * cosf(a));
    cv.drawLine(x0, y0, cx - (int)roundf(3 * sinf(a)), cy + (int)roundf(3 * cosf(a)), C_YELLOW);
    cv.drawPixel(x0, y0, C_WHITE);
  } else if (x.vrb) {
    float a = (now % 2000) / 2000.0f * 2 * PI;
    cv.drawPixel(cx + (int)(5 * sinf(a)), cy - (int)(5 * cosf(a)), C_YELLOW);
  }
}

// ---- orologio + meteo animato
struct Particle { float x, y, v; };
static Particle parts[24];
static bool partsInit = false;
static void weatherAnim(int code, uint32_t now, float dt) {
  if (!partsInit) {
    partsInit = true;
    for (auto& p : parts) { p.x = random(64); p.y = random(32); p.v = 4 + random(100) / 25.0f; }
  }
  bool snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
  bool rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
  if (snow || rain) {
    int count = snow ? 24 : 18;
    for (int i = 0; i < count; i++) {
      Particle& p = parts[i];
      p.y += p.v * dt * (rain ? 5 : 1);
      if (snow) p.x += sinf(now / 700.0f + i) * dt * 3;
      if (p.y > 32) { p.y = -1; p.x = random(64); }
      if (snow) cv.drawPixel((int)p.x & 63, (int)p.y, dim565(C_WHITE, 140));
      else cv.drawFastVLine((int)p.x & 63, (int)p.y, 2, dim565(C_BLUE, 170));
    }
    if (code >= 95 && (now / 100) % 37 == 0) cv.fillRect(0, 0, MW, MH, dim565(C_WHITE, 60));
  } else if (code <= 1) {
    int cx = 56, cy = 26;
    cv.fillCircle(cx, cy, 3, C_YELLOW);
    for (int i = 0; i < 8; i++) {
      float a = i * PI / 4 + now / 3000.0f;
      cv.drawPixel(cx + (int)roundf(6 * cosf(a)), cy + (int)roundf(6 * sinf(a)), C_AMBER);
    }
  } else {
    int off = (now / 120) % 80;
    for (int k = 0; k < 2; k++) {
      int x = 64 - off + k * 40;
      x = ((x % 80) + 80) % 80 - 12;
      uint16_t c = code == 45 || code == 48 ? dim565(C_GREY, 120) : dim565(C_WHITE, 110);
      cv.fillCircle(x + 4, 28, 3, c); cv.fillCircle(x + 8, 27, 4, c); cv.fillRect(x + 3, 28, 10, 3, c);
    }
  }
}
static const char* wxDesc(int c) {
  if (c == 0) return "CLEAR";
  if (c <= 2) return "PARTLY CLOUDY";
  if (c == 3) return "OVERCAST";
  if (c == 45 || c == 48) return "FOG";
  if (c <= 57) return "DRIZZLE";
  if (c <= 67) return "RAIN";
  if (c <= 77) return c <= 71 ? "LIGHT SNOW" : "SNOW";
  if (c <= 82) return "SHOWERS";
  if (c <= 86) return "SNOW SHOWERS";
  return "THUNDER";
}
static uint32_t lastFrame = 0;
static void vClock(uint32_t now) {
  float dt = lastFrame ? (now - lastFrame) / 1000.0f : 0.03f;
  Weather w;
  { Lock l; w = D.wx; }
  weatherAnim(w.code, now, dt);
  struct tm t;
  if (!getLocalTime(&t, 0)) { txtSC(12, "SYNC TIME...", C_GREY); return; }
  char hm[6];
  strftime(hm, 6, (now / 1000) % 2 ? "%H:%M" : "%H %M", &t);
  txtB(0, 0, hm, C_WHITE, 2);
  // gradi a destra in piccolo? no: data + temperatura sotto
  char d[16];
  strftime(d, sizeof(d), "%a %d %b", &t);
  txtS(0, 17, upper(d), C_GREY);
  if (w.ok) {
    String tt = String((int)roundf(w.t)) + "C";
    txtSR(63, 17, tt, w.t < 0 ? C_CYAN : C_AMBER);
    bool showSun = (now / 4000) % 2;
    if (showSun && w.rise[0]) {
      txtS(0, 25, String(w.rise) + "-" + w.set, C_AMBER);
    } else {
      txtS(0, 25, wxDesc(w.code), C_CYAN);
    }
  }
}

static void vSL(uint32_t now) {
  SlRow r[8];
  int n;
  char err[40];
  { Lock l; n = D.nSl; memcpy(r, D.sl, sizeof(r)); strlcpy(err, D.slErr, sizeof(err)); }
  txtS(0, 0, fold(cfg.slSiteName).substring(0, 12), C_WHITE);
  struct tm t;
  if (getLocalTime(&t, 0)) { char b[6]; strftime(b, 6, "%H:%M", &t); txtSR(63, 0, b, C_GREY); }
  if (!n) { txtSC(14, err[0] ? fold(err) : String("NO DEPARTURES"), C_GREY); return; }
  int pages = (n + 2) / 3, page = (now / 7000) % pages;
  for (int i = 0; i < 3; i++) {
    int k = page * 3 + i;
    if (k >= n) break;
    int y = 8 + i * 8;
    uint16_t lc = rgb24(r[k].col);
    cv.fillRect(0, y - 1, 13, 7, lc);
    txtS(1 + (12 - wS(r[k].line)) / 2, y, r[k].line, C_WHITE);
    String disp = fold(r[k].disp);
    disp.replace(" MIN", "M");
    if (disp == "NU") disp = "NOW";
    int dw = wS(disp);
    marquee(15, 62 - dw - 2, y, fold(r[k].dest), C_WHITE, false, now, 14);
    txtSR(63, y, disp, C_AMBER);
  }
}

// Copertina x 0..25, y 3..28 | 2 px vuoti | testo x 28..63 (36 px):
// titolo y 4..10, artista y 14..18, avanzamento x 28..53 y 27..28, barrette x 56..63 y 23..28.
static const int SP_CY = 3, SP_TX = 28;

// Riga di Spotify. Tre casi, decisi una volta sola quando il testo cambia:
//  entra                        -> ferma a x0
//  esce di 4 px o meno, oppure
//  basta stringere le lettere   -> ferma e intera, partendo da xTight (margine più stretto)
//  più lunga                    -> ciclo: 2 s ferma, scorre a 16 px/s, 1,5 s in fondo, breve dissolvenza, da capo
static const int SP_CHARS = 16;                 // oltre questa lunghezza non può stare ferma
struct SpLine { char s[64] = ""; bool ready = false, still = false; int8_t from = -1; int over = 0; int8_t x[SP_CHARS]; };

// colonne accese di una lettera, dalla vera mappa del font: bit 0 = riga più alta
static int inkOf(char ch, bool big, uint8_t* col) {
  static GFXcanvas1 g(8, 8);
  g.fillScreen(0); g.cp437(true); g.setTextWrap(false); g.setTextColor(1);
  g.setFont(big ? NULL : &TomThumb); g.setCursor(0, big ? 0 : 5); g.write((uint8_t)ch);
  int a = 8, b = -1;
  for (int x = 0; x < 8; x++) {
    col[x] = 0;
    for (int y = 0; y < 8; y++) if (g.getPixel(x, y)) col[x] |= 1 << y;
    if (col[x]) { a = min(a, x); b = x; }
  }
  if (b < 0) return 0;                          // spazio
  for (int x = 0; x + a < 8; x++) col[x] = col[x + a];
  for (int x = 8 - a; x < 8; x++) col[x] = 0;
  return (b - a + 1) | (a << 4);
}

static void spFit(SpLine& l, const char* s, bool big, int x0, int x1, int xTight) {
  if (l.ready && l.from == xTight && !strncmp(l.s, s, sizeof(l.s) - 1)) return;
  strlcpy(l.s, s, sizeof(l.s));
  l.ready = true; l.from = xTight;
  const int n = strlen(s), adv = big ? 6 : 4;
  l.over = n * adv - 1 - (x1 - x0 + 1);
  l.still = l.over <= 0;
  if (l.still || n > SP_CHARS) return;
  // lettere accostate: larghezza vera di ognuna più 1 px, spazi da 2 px
  uint8_t ink[SP_CHARS][8]; int w[SP_CHARS], lead[SP_CHARS], total = 0;
  for (int i = 0; i < n; i++) {
    int q = inkOf(s[i], big, ink[i]);
    w[i] = q & 15; lead[i] = q >> 4;
    total += w[i] ? w[i] + (i < n - 1 ? 1 : 0) : 2;
  }
  int gap[SP_CHARS];
  for (int i = 0; i < n; i++) gap[i] = w[i] && i < n - 1 ? 1 : 0;
  int extra = total - (x1 - xTight + 1);
  if (extra > 0 && l.over > 4) return;          // non basta: scorre
  // ultimi pixel: si toglie lo spazio tra le coppie che si toccano meno
  while (extra > 0) {
    int best = -1, bc = 99;
    for (int i = 0; i + 1 < n; i++) {
      if (!gap[i] || !w[i + 1]) continue;
      uint8_t r = ink[i + 1][0], a = ink[i][w[i] - 1];
      int c = __builtin_popcount(a & (r | (r << 1) | (r >> 1)));
      if (c < bc) { bc = c; best = i; }
    }
    if (best < 0) return;
    gap[best] = 0; extra--;
  }
  l.still = true;
  for (int i = 0, x = xTight; i < n; i++) { l.x[i] = x - lead[i]; x += w[i] ? w[i] + gap[i] : 2; }
}

static void spLine(SpLine& l, int x0, int x1, int xTight, int y, const char* s, uint16_t c, bool big, uint32_t t) {
  spFit(l, s, big, x0, x1, xTight);
  if (l.still && l.over <= 0) { big ? txtB(x0, y, s, c) : txtS(x0, y, s, c); return; }
  if (l.still) {
    char one[2] = "";
    for (int i = 0; s[i]; i++) if (s[i] != ' ') { one[0] = s[i]; big ? txtB(l.x[i], y, one, c) : txtS(l.x[i], y, one, c); }
    return;
  }
  const uint32_t HOLD = 2000, END = 1500, FADE = 200, SPEED = 16;
  const int dist = l.over + 2;
  const uint32_t travel = (uint32_t)dist * 1000 / SPEED;
  const uint32_t p = t % (HOLD + travel + END + FADE);
  int off = p < HOLD ? 0 : p < HOLD + travel ? (int)((p - HOLD) * SPEED / 1000) : dist;
  int lum = 255;
  if (p >= HOLD + travel + END) lum = 255 - (int)((p - HOLD - travel - END) * 255 / FADE);
  else if (p < FADE && t >= HOLD) lum = (int)(p * 255 / FADE);   // rientro morbido, non al primo passaggio
  cv.clip(x0, 0, x1, MH - 1);
  if (lum > 0) big ? txtB(x0 - off, y, s, dim565(c, lum)) : txtS(x0 - off, y, s, dim565(c, lum));
  cv.noClip();
}

// senza copertina: un vinile con raggio più piccolo di 1 px, così resta più posto al testo
static const int VINYL = COVER - 2;
static void drawVinyl(int x0, int y0) {
  for (int y = 0; y < VINYL; y++)
    for (int x = 0; x < VINYL; x++) {
      int dx = 2 * x - (VINYL - 1), dy = 2 * y - (VINYL - 1);  // distanze doppie: centro tra i pixel
      int d = dx * dx + dy * dy;
      if (d > 23 * 23) continue;
      uint16_t c = d <= 2 ? 0 : d < 9 * 9 ? rgb(24, 130, 70) : (d > 12 * 12 && d < 14 * 14) || (d > 17 * 17 && d < 19 * 19) ? rgb(74, 74, 92) : rgb(40, 40, 52);
      cv.drawPixel(x0 + x, y0 + y, c);
    }
}

static void vSpotify(uint32_t now) {
  static SpotifyNow s;  // istantanea del core 1
  { Lock l; s = D.sp; }
  if (!s.configured) { txtSC(6, "SPOTIFY", C_GREEN); txtSC(16, "LINK FROM", C_GREY); txtSC(23, "THE APP", C_GREY); return; }
  SpotifySubstate st = getSpotifySubstate();
  if (!isSpotifyActive()) { txtSC(8, "SPOTIFY", C_GREEN); txtSC(18, "NOT PLAYING", C_GREY); return; }

  // lo scorrimento riparte da capo a ogni brano e al rientro da un'interruzione
  static char shown[sizeof(s.ledTitle)] = "";
  static uint32_t textAt = 0, seenResume = 0;
  if (strcmp(shown, s.ledTitle) || seenResume != spotifyResumeCount()) {
    strlcpy(shown, s.ledTitle, sizeof(shown));
    seenResume = spotifyResumeCount();
    textAt = now;
  }

  const uint16_t TITLE = rgb(205, 205, 215);
  if (s.hasCover) cv.drawRGBBitmap(0, SP_CY, s.cover, COVER, COVER);
  else drawVinyl(0, SP_CY + 1);
  static SpLine title, artist;
  // il testo fermo finisce al massimo a x = 62: resta 1 px di margine. Il vinile all'altezza del titolo è già curvo
  const int tight = s.hasCover ? COVER + 1 : VINYL;
  spLine(title, SP_TX, 62, tight, 4, s.ledTitle, TITLE, true, now - textAt);
  spLine(artist, SP_TX, 62, s.hasCover ? tight : VINYL + 1, 14, s.ledArtist, dim565(TITLE, 166), false, now - textAt);

  if (s.dur > 0) {
    int32_t since = (int32_t)(now - s.at);  // può essere appena negativo: s.at lo scrive l'altro core
    uint32_t prog = min(s.prog + (s.playing && since > 0 ? since : 0), s.dur);
    cv.fillRect(SP_TX, 27, 26, 2, rgb(34, 34, 42));
    cv.fillRect(SP_TX, 27, (int)((uint64_t)prog * 26 / s.dur), 2, rgb(24, 170, 80));
  }
  if (st == SPOTIFY_PLAYING) {
    for (int i = 0; i < 3; i++) {
      int h = 2 + (int)((sinf(now / (170.0f + i * 45) + i * 2.1f) * 0.5f + 0.5f) * 4.99f);
      cv.fillRect(56 + i * 3, 29 - h, 2, h, rgb(24, 170, 80));
    }
  } else {
    // in pausa: simbolo || fermo e tutto attenuato a circa 2/3
    cv.fillRect(57, 23, 2, 6, TITLE);
    cv.fillRect(61, 23, 2, 6, TITLE);
    uint16_t* px = cv.getBuffer();
    for (int i = 0; i < MW * MH; i++) if (px[i]) px[i] = dim565(px[i], 172);
  }
}

// ---- countdown
struct Cd { String n; time_t t; String icon; };
static std::vector<Cd> cds;
static String cdsSrc;
static void vCountdown(uint32_t now) {
  if (cdsSrc != cfg.countdowns) {
    cdsSrc = cfg.countdowns;
    cds.clear();
    JsonDocument d;
    if (!deserializeJson(d, cdsSrc))
      for (JsonObjectConst o : d.as<JsonArrayConst>()) cds.push_back({o["n"] | "EVENT", (time_t)(o["t"] | 0LL), o["i"] | "plane"});
  }
  time_t nowT = time(nullptr);
  const Cd* best = nullptr;
  for (auto& c : cds) if (c.t > nowT && (!best || c.t < best->t)) best = &c;
  if (!best) { txtSC(8, "COUNTDOWN", C_AMBER); txtSC(18, "NO EVENTS", C_GREY); return; }
  long left = best->t - nowT;
  if (best->icon == "heart") drawHeart(0, 0, C_PINK); else if (best->icon == "star") cv.fillCircle(4, 3, 3, C_YELLOW); else drawLogo(0, 0, "SAS");
  marquee(15, 63, 1, fold(best->n), C_CYAN, false, now);
  long days = left / 86400;
  char b[16];
  if (days > 0) {
    String num = String(days);
    txtB(0, 10, num, C_WHITE, 2);
    txtS(wB(num, 2) + 2, 18, days == 1 ? "DAY" : "DAYS", C_AMBER);
    snprintf(b, sizeof(b), "%02ld:%02ld:%02ld", (left % 86400) / 3600, (left % 3600) / 60, left % 60);
    txtS(0, 27, b, C_GREY);
  } else {
    snprintf(b, sizeof(b), "%02ld:%02ld", left / 3600, (left % 3600) / 60);
    txtBC(10, b, C_WHITE, 2);
    snprintf(b, sizeof(b), "%02ld SEC", left % 60);
    txtSC(27, b, C_AMBER);
  }
}

static void vTimer(uint32_t now) {
  txtSC(1, fold(ui.timerLabel), C_AMBER);
  if (!ui.timerOn) { txtBC(12, "--:--", C_GREY, 2); return; }
  uint32_t el = millis() - ui.timerStart;
  if (el >= ui.timerTotal) {
    uint8_t v = 80 + (uint8_t)(175 * (0.5f + 0.5f * sinf(now / 300.0f)));
    txtBC(10, "DONE", dim565(C_GREEN, v), 2);
    cv.fillRect(0, 28, MW, 3, dim565(C_GREEN, v));
    if (el > ui.timerTotal + 15000) { ui.timerOn = false; pushCmd("{\"cmd\":\"restore\"}"); }
    return;
  }
  uint32_t left = (ui.timerTotal - el + 999) / 1000;
  char b[8];
  snprintf(b, sizeof(b), "%02lu:%02lu", (unsigned long)(left / 60), (unsigned long)(left % 60));
  txtBC(9, b, C_WHITE, 2);
  int w = (int)((uint64_t)el * 62 / ui.timerTotal);
  cv.drawRect(0, 27, MW, 5, C_DGREY);
  cv.fillRect(1, 28, w, 3, C_CYAN);
}

static void vTicker(uint32_t now) {
  float r;
  static Stats st;
  { Lock l; r = D.eurSek; st = D.stats; }
  txtS(0, 1, "EUR/SEK", C_CYAN);
  struct tm t;
  if (getLocalTime(&t, 0)) { char b[6]; strftime(b, 6, "%H:%M", &t); txtSR(63, 1, b, C_GREY); }
  txtBC(8, r > 0 ? String(Dec(r, 2).s) : String("--.--"), C_AMBER, 2);
  static String s;
  s = "TODAY "; s += st.count; s += " FLIGHTS OVERHEAD";
  int top = -1;
  for (int i = 0; i < st.nOps; i++) if (top < 0 || st.ops[i].n > st.ops[top].n) top = i;
  if (top >= 0) { s += " - TOP "; s += st.ops[top].op; }
  if (st.lowCs[0]) { s += " - LOWEST "; s += st.lowCs; s += " "; s += st.lowAlt; s += "FT"; }
  marquee(0, 63, 26, s, C_GREY, false, now);
}

static void vStats(uint32_t now) {
  static Stats st;
  { Lock l; st = D.stats; }
  txtS(0, 0, "SKY TODAY", C_CYAN);
  txtB(0, 8, String(st.count), C_WHITE, 2);
  txtS(wB(String(st.count), 2) + 2, 16, "FLIGHTS", C_GREY);
  int top = -1;
  for (int i = 0; i < st.nOps; i++) if (top < 0 || st.ops[i].n > st.ops[top].n) top = i;
  static String s;
  s = "";
  if (top >= 0) {
    const char* ia = airlineIata(st.ops[top].op);
    s += "TOP "; s += ia ? ia : st.ops[top].op; s += " x"; s += st.ops[top].n; s += "  ";
  }
  if (st.lowCs[0]) { s += "LOWEST "; s += st.lowCs; s += " "; s += thousands(st.lowAlt); s += "FT  "; }
  if (st.closeCs[0]) { s += "CLOSEST "; s += st.closeCs; s += " "; s += Dec(st.closeKm, 1).s; s += "KM"; }
  if (!s.length()) s = "WAITING...";
  marquee(0, 63, 26, s, C_AMBER, false, now);
}

// ---- messaggi
void showMessage(const String& text, uint32_t color, const String& anim, int durSec) {
  ui.msgOn = true;
  ui.msgText = utf8ToCp437(text);
  ui.msgColor = rgb24(color);
  ui.msgAnim = anim.length() ? anim : "scroll";
  ui.msgStart = millis();
  ui.msgUntil = durSec > 0 ? millis() + durSec * 1000UL : 0;
}
static const char* BANNER_PLANE[] = {
  "................BBB.",
  "...............BBBB.",
  "........WW....BBBBB.",
  ".......WWW...BBBBBB.",
  "...CCWWWWWWWWWWWWWW.",
  ".WWWWWWWWWWWWWWWWWW.",
  "WWWWWWWWWWWWWWWWWW..",
  "...GGGGGGGGGGGGGGG..",
  ".......GGGG.........",
  "........BBB.........",
  ".........BB.........",
};
static void vMessage(uint32_t now) {
  const String& s = ui.msgText;
  uint16_t c = ui.msgColor;
  uint32_t t = now - ui.msgStart;
  int n = s.length();
  if (ui.msgAnim == "plane") {
    // Convoglio rigido: tutto è disegnato rispetto a X (muso dell'aereo) e Y (riga alta dello sprite).
    //   aereo X..X+18 (fusoliera, riga Y+5) | cavo X+19..X+21, riga Y+5 | striscione da X+22, testo da X+24
    const int len = n * 6 - 1;                 // l'ultima colonna del carattere è vuota
    const int total = 24 + len + 2;            // muso -> fine striscione
    const uint32_t pass = (uint32_t)(MW + total) * 1000 / 24;  // un passaggio a 24 px/s
    // la frase non si taglia mai: la durata chiesta si arrotonda al passaggio intero
    if (ui.msgUntil) ui.msgUntil = ui.msgStart + (ui.msgUntil - ui.msgStart + pass - 1) / pass * pass;
    uint32_t p = t % pass;
    int X = MW - (int)(p * 24 / 1000);         // da 64 fino a -total: a quel punto non resta un pixel
    int Y = 10 + (int)lroundf(sinf(p * 2 * PI / 2600));  // beccheggio di 1 px, uguale per tutti i pezzi
    for (int r = 0; r < 11; r++)
      for (int k = 0; k < 20; k++) {
        char q = BANNER_PLANE[r][k];
        if (q == '.') continue;
        cv.drawPixel(X + k, Y + r, q == 'W' ? rgb(208, 214, 224) : q == 'C' ? rgb(38, 78, 140) : q == 'B' ? rgb24(0x38BDF8) : rgb(128, 142, 164));
      }
    cv.drawFastHLine(X + 19, Y + 5, 3, rgb(150, 160, 176));
    if (X + 22 < MW) {
      cv.clip(max(0, X + 22), 0, MW - 1, MH - 1);  // le lettere non toccano mai cavo e aereo
      cv.fillRect(X + 22, Y + 1, len + 4, 9, dim565(c, 40));
      txtB(X + 24, Y + 2, s, c);
      cv.noClip();
    }
  } else if (ui.msgAnim == "heart") {
    float beat = fabsf(sinf(t / 260.0f));
    drawHeart(2, beat > 0.6f ? 11 : 12, dim565(C_RED, 120 + (int)(135 * beat)), 1);
    marquee(13, 63, 9, s, c, true, t, 26, 2, true);
  } else if (ui.msgAnim == "ticker") {
    txtSC(0, "ATC DISPATCH", C_GREEN);
    for (int x = 0; x < MW; x += 2) cv.drawPixel(x, 7, ((x / 2 + t / 120) % 4) ? dim565(C_AMBER, 90) : C_AMBER);
    marquee(0, 63, 13, s, c, true, t, 26, 2, true);
  } else if (ui.msgAnim == "static") {
    if (n <= 5) txtBC(9, s, c, 2);
    else if (n <= 10) txtBC(12, s, c);
    else {
      for (int line = 0; line < 4 && line * 10 < n; line++) txtB(1, line * 8, s.substring(line * 10, line * 10 + 10), c);
    }
  } else {  // scroll
    if (n <= 5) txtBC(9, s, c, 2);
    else marquee(0, 63, 9, s, c, true, t, 30, 2, true);
  }
}

static void vPixel(uint32_t) {
  if (pxCanvas) memcpy(cv.getBuffer(), pxCanvas, MW * MH * 2);
}

// ================================================================ dispatcher
String viewLabel(const String& v) {
  if (v == "radar") return "RADAR SPOTTER";
  if (v == "map") return "TACTICAL RADAR";
  if (v == "watch") return "FLIGHT WATCH";
  if (v == "fids") return "FIDS " + cfg.fidsAirport;
  if (v == "metar") return "METAR " + cfg.metarIds;
  if (v == "clock") return "CLOCK & WEATHER";
  if (v == "sl") return "SL " + upper(cfg.slSiteName);
  if (v == "spotify") return "SPOTIFY";
  if (v == "countdown") return "COUNTDOWN";
  if (v == "timer") return "TIMER";
  if (v == "ticker") return "EUR/SEK TICKER";
  if (v == "stats") return "SKY STATS";
  if (v == "message") return "MESSAGE";
  if (v == "pixel") return "64x32 PIXEL ART";
  if (v == "ambient") return upper(cfg.fx);
  if (v == "snake") return "SNAKE";
  if (v == "flappy") return "FLAPPY PLANE";
  return upper(v);
}

void renderFrame(uint32_t now) {
  cv.fillScreen(0);
  cv.setTextWrap(false);
  cv.cp437(true);
  cv.noClip();
  const String& v = arbiterScene();
  if (v == "radar") vRadar(now);
  else if (v == "map") vMap(now);
  else if (v == "watch") vWatch(now);
  else if (v == "fids") vFids(now);
  else if (v == "metar") vMetar(now);
  else if (v == "clock") vClock(now);
  else if (v == "sl") vSL(now);
  else if (v == "spotify") vSpotify(now);
  else if (v == "countdown") vCountdown(now);
  else if (v == "timer") vTimer(now);
  else if (v == "ticker") vTicker(now);
  else if (v == "stats") vStats(now);
  else if (v == "message") vMessage(now);
  else if (v == "pixel") vPixel(now);
  else if (v == "ambient") fxRender(cfg.fx, now);
  else if (v == "snake" || v == "flappy") gameRender(now);
  else vClock(now);
  lastFrame = now;
}
