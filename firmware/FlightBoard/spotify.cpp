// Spotify: pulizia dei testi per il pannello e stato della riproduzione
#include "app.h"

// U+00C0..U+00FF e U+0100..U+017F ridotti all'ASCII più vicino
static const char* const LATIN1[64] = {
  "A","A","A","A","A","A","AE","C","E","E","E","E","I","I","I","I", "D","N","O","O","O","O","O","x","O","U","U","U","U","Y","TH","ss",
  "a","a","a","a","a","a","ae","c","e","e","e","e","i","i","i","i", "d","n","o","o","o","o","o","/","o","u","u","u","u","y","th","y"};
static const char LATIN_A[] =  // una lettera per codice; IJ, ij, OE, oe gestiti a parte
  "AaAaAaCcCcCcCcDdDdEeEeEeEeEeGgGgGgGgHhHhIiIiIiIiIiIiJjKkkLlLlLlLlLlNnNnNnnNnOoOoOoOoRrRrRrSsSsSsSsTtTtTtUuUuUuUuUuUuWwYyYZzZzZzs";
static_assert(sizeof(LATIN_A) == 129, "tabella Latin Extended-A incompleta");

// lettere accentate che il font 5x7 (cp437) sa disegnare
static char cp437Of(uint32_t cp) {
  switch (cp) {
    case 0xE5: return 0x86; case 0xC5: return 0x8F; case 0xE4: return 0x84; case 0xC4: return 0x8E;  // å Å ä Ä
    case 0xF6: return 0x94; case 0xD6: return 0x99; case 0xFC: return 0x81; case 0xDC: return 0x9A;  // ö Ö ü Ü
    case 0xE9: return 0x82; case 0xC9: return 0x90; case 0xE8: return 0x8A; case 0xEA: return 0x88;  // é É è ê
    case 0xEB: return 0x89; case 0xE0: return 0x85; case 0xE1: return 0xA0; case 0xE2: return 0x83;  // ë à á â
    case 0xEC: return 0x8D; case 0xED: return 0xA1; case 0xEE: return 0x8C; case 0xEF: return 0x8B;  // ì í î ï
    case 0xF2: return 0x95; case 0xF3: return 0xA2; case 0xF4: return 0x93;                          // ò ó ô
    case 0xF9: return 0x97; case 0xFA: return 0xA3; case 0xFB: return 0x96;                          // ù ú û
    case 0xE7: return 0x87; case 0xC7: return 0x80; case 0xF1: return 0xA4; case 0xD1: return 0xA5;  // ç Ç ñ Ñ
    case 0xE6: return 0x91; case 0xC6: return 0x92; case 0xDF: return 0xE1;                          // æ Æ ß
    case 0xBF: return 0xA8; case 0xA1: return 0xAD;                                                  // ¿ ¡
  }
  return 0;
}

// UTF-8 -> caratteri del font. cp437 = true per il 5x7, false per TomThumb (solo ASCII).
// Scrive al massimo n-1 caratteri in out; se non resta nulla di leggibile usa fallback.
void sanitizeText(const char* in, char* out, size_t n, bool cp437, const char* fallback) {
  if (!out || !n) return;
  size_t w = 0;
  bool space = false, useful = false, dropped = false;
  const uint8_t* p = (const uint8_t*)(in ? in : "");
  while (*p) {
    uint32_t cp = *p++;
    if (cp >= 0x80) {
      int extra = (cp & 0xE0) == 0xC0 ? 1 : (cp & 0xF0) == 0xE0 ? 2 : (cp & 0xF8) == 0xF0 ? 3 : -1;
      if (extra < 0) { dropped = true; continue; }
      cp &= 0x3F >> extra;
      while (extra > 0 && (*p & 0xC0) == 0x80) { cp = (cp << 6) | (*p++ & 0x3F); extra--; }
      if (extra) { dropped = true; continue; }  // sequenza troncata
    }
    char one[2] = {0, 0};
    const char* m = "";
    if (cp < 0x20 || cp == 0x7F || cp == 0xA0 || (cp >= 0x2000 && cp <= 0x200A) || cp == 0x3000) m = " ";
    else if (cp < 0x7F) { one[0] = (char)cp; m = one; }
    else if (cp437 && (one[0] = cp437Of(cp))) m = one;
    else if (cp >= 0xC0 && cp <= 0xFF) m = LATIN1[cp - 0xC0];
    else if (cp == 0x132) m = "IJ"; else if (cp == 0x133) m = "ij";
    else if (cp == 0x152) m = "OE"; else if (cp == 0x153) m = "oe";
    else if (cp >= 0x100 && cp <= 0x17F) { one[0] = LATIN_A[cp - 0x100]; m = one; }
    else switch (cp) {
      case 0x218: m = "S"; break; case 0x219: m = "s"; break;  // Ș ș
      case 0x21A: m = "T"; break; case 0x21B: m = "t"; break;  // Ț ț
      case 0x1E9E: m = "SS"; break;
      case 0xA1: m = "!"; break; case 0xBF: m = "?"; break;
      case 0xB4: case 0x2018: case 0x2019: case 0x201B: case 0x2032: m = "'"; break;
      case 0xAB: case 0xBB: case 0x201C: case 0x201D: case 0x201E: case 0x2033: m = "\""; break;
      case 0x2010: case 0x2011: case 0x2012: case 0x2013: case 0x2014: case 0x2015: case 0x2212: m = "-"; break;
      case 0xB7: case 0x2022: m = "-"; break;
      case 0x2026: m = "..."; break;
      case 0xD7: m = "x"; break;
      default: if (cp < 0x300 || cp > 0x36F) dropped = true;  // gli accenti combinanti spariscono e basta
    }
    if (*m == ' ') { space = w > 0; continue; }
    if (!*m) continue;
    size_t need = strlen(m) + (space ? 1 : 0);
    if (w + need > n - 1) break;
    if (space) { out[w++] = ' '; space = false; }
    for (; *m; m++) {
      if (isalnum((uint8_t)*m) || (uint8_t)*m >= 0x80) useful = true;
      out[w++] = *m;
    }
  }
  out[w] = 0;
  if (!w || (dropped && !useful)) strlcpy(out, fallback, n);
}

// copia UTF-8 senza tagliare a metà un carattere
void utf8Copy(char* out, const char* in, size_t n) {
  strlcpy(out, in ? in : "", n);
  size_t l = strlen(out);
  if (l < n - 1) return;
  size_t k = l;
  while (k && ((uint8_t)out[k - 1] & 0xC0) == 0x80) k--;
  if (!k) return;
  uint8_t c = out[k - 1];
  size_t len = c < 0x80 ? 1 : (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : 4;
  if (k - 1 + len > l) out[k - 1] = 0;
}

// ------------------------------------------------------------------ stato
static SpotifySubstate spState = SPOTIFY_IDLE;
static SpotifyErr spErr = SPERR_NONE;
static uint32_t graceAt = 0;
static uint32_t resumes = 0;
static const int32_t STALE_MS = 90000;  // brano "in corso" senza più risposte: non resta congelato

void spotifyTick(uint32_t now, bool isNightMode) {
  bool active, playing;
  {
    Lock l;
    SpotifyNow& s = D.sp;
    if (s.configured && s.active && s.err == SPERR_NONE && (int32_t)(now - s.at) > STALE_MS) s.err = SPERR_NETWORK;
    active = s.configured && s.active;
    playing = s.playing;
    spErr = s.configured ? s.err : SPERR_NONE;
  }
  SpotifySubstate next = spState;
  if (spErr != SPERR_NONE) next = SPOTIFY_ERROR_SILENT;
  else if (!active) next = SPOTIFY_IDLE;
  else if (playing) next = SPOTIFY_PLAYING;
  else if (isNightMode || cfg.spotifyPauseGraceSec <= 0) next = SPOTIFY_IDLE;
  else if (spState == SPOTIFY_PLAYING) { next = SPOTIFY_PAUSED_GRACE; graceAt = now; }
  else if (spState != SPOTIFY_PAUSED_GRACE || now - graceAt >= (uint32_t)cfg.spotifyPauseGraceSec * 1000UL)
    next = SPOTIFY_IDLE;  // attesa finita, oppure brano trovato già fermo all'avvio o dopo un errore
  if (next == spState) return;
  spState = next;
  Lock l;
  D.sp.state = next;
}

SpotifySubstate getSpotifySubstate() { return spState; }
bool isSpotifyActive() { return spState == SPOTIFY_PLAYING || spState == SPOTIFY_PAUSED_GRACE; }
bool shouldSpotifyPreempt() { return spState == SPOTIFY_PLAYING; }

// L'attesa in pausa e l'avanzamento continuano anche sotto l'interruzione: qui non si ferma nulla
void onSpotifyInterrupted() {}
void onSpotifyResumed() { resumes++; }  // il titolo riparte dall'inizio
uint32_t spotifyResumeCount() { return resumes; }

const char* spotifyStateName() {
  switch (spState) {
    case SPOTIFY_PLAYING: return "playing";
    case SPOTIFY_PAUSED_GRACE: return "paused";
    case SPOTIFY_ERROR_SILENT:
      return spErr == SPERR_AUTH ? "error_auth" : spErr == SPERR_RATE ? "error_rate" : spErr == SPERR_SERVER ? "error_server" : "error_network";
    default: return "idle";
  }
}
