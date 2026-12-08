#include "app.h"

// Aeroporti più comuni nei cieli di Stoccolma (gli altri si cercano su hexdb e si mettono in cache)
static const Airport AIRPORTS[] = {
  {"ESSA", "ARN", 59.6519f, 17.9186f}, {"ESSB", "BMA", 59.3544f, 17.9417f}, {"ESGG", "GOT", 57.6628f, 12.2798f},
  {"ESMS", "MMX", 55.5363f, 13.3762f}, {"ESNU", "UME", 63.7918f, 20.2828f}, {"ESNQ", "KRN", 67.8220f, 20.3368f},
  {"ESPA", "LLA", 65.5438f, 22.1220f}, {"ESNS", "SFT", 64.6248f, 21.0769f}, {"ESNZ", "OSD", 63.1944f, 14.5003f},
  {"ESSV", "VBY", 57.6628f, 18.3462f}, {"ESNN", "SDL", 62.5281f, 17.4439f}, {"ESOW", "VST", 59.5894f, 16.6336f},
  {"ESKN", "NYO", 58.7886f, 16.9122f}, {"ESGJ", "JKG", 57.7576f, 14.0687f}, {"ESSL", "LPI", 58.4062f, 15.6805f},
  {"EKCH", "CPH", 55.6179f, 12.6560f}, {"ENGM", "OSL", 60.1939f, 11.1004f}, {"EFHK", "HEL", 60.3172f, 24.9633f},
  {"ENBR", "BGO", 60.2934f, 5.2181f}, {"ENVA", "TRD", 63.4578f, 10.9240f}, {"ENZV", "SVG", 58.8767f, 5.6378f},
  {"ENTC", "TOS", 69.6833f, 18.9189f}, {"EFOU", "OUL", 64.9301f, 25.3546f}, {"EFRO", "RVN", 66.5648f, 25.8304f},
  {"EFTU", "TKU", 60.5141f, 22.2628f}, {"EETN", "TLL", 59.4133f, 24.8328f}, {"EVRA", "RIX", 56.9236f, 23.9711f},
  {"EYVI", "VNO", 54.6341f, 25.2858f}, {"BIKF", "KEF", 63.9850f, -22.6056f}, {"EKBI", "BLL", 55.7403f, 9.1518f},
  {"EKAH", "AAR", 56.3000f, 10.6190f}, {"EPWA", "WAW", 52.1657f, 20.9671f}, {"EPGD", "GDN", 54.3776f, 18.4662f},
  {"EPKK", "KRK", 50.0777f, 19.7848f}, {"EDDB", "BER", 52.3667f, 13.5033f}, {"EDDH", "HAM", 53.6304f, 9.9882f},
  {"EDDF", "FRA", 50.0379f, 8.5622f}, {"EDDM", "MUC", 48.3538f, 11.7861f}, {"EDDL", "DUS", 51.2895f, 6.7668f},
  {"EDDK", "CGN", 50.8659f, 7.1427f}, {"EDDS", "STR", 48.6899f, 9.2220f}, {"EHAM", "AMS", 52.3105f, 4.7683f},
  {"EBBR", "BRU", 50.9014f, 4.4844f}, {"LFPG", "CDG", 49.0097f, 2.5479f}, {"LFPO", "ORY", 48.7262f, 2.3652f},
  {"LFMN", "NCE", 43.6584f, 7.2159f}, {"EGLL", "LHR", 51.4700f, -0.4543f}, {"EGKK", "LGW", 51.1537f, -0.1821f},
  {"EGSS", "STN", 51.8860f, 0.2389f}, {"EGCC", "MAN", 53.3537f, -2.2750f}, {"EGPH", "EDI", 55.9500f, -3.3725f},
  {"EIDW", "DUB", 53.4213f, -6.2701f}, {"LSZH", "ZRH", 47.4647f, 8.5492f}, {"LSGG", "GVA", 46.2381f, 6.1090f},
  {"LOWW", "VIE", 48.1103f, 16.5697f}, {"LKPR", "PRG", 50.1008f, 14.2600f}, {"LHBP", "BUD", 47.4298f, 19.2611f},
  {"LIMC", "MXP", 45.6306f, 8.7281f}, {"LIME", "BGY", 45.6739f, 9.7042f}, {"LIRF", "FCO", 41.8003f, 12.2389f},
  {"LIPZ", "VCE", 45.5053f, 12.3519f}, {"LIRN", "NAP", 40.8860f, 14.2908f}, {"LICC", "CTA", 37.4668f, 15.0664f},
  {"LIPE", "BLQ", 44.5354f, 11.2887f}, {"LIRP", "PSA", 43.6839f, 10.3927f}, {"LEMD", "MAD", 40.4983f, -3.5676f},
  {"LEBL", "BCN", 41.2971f, 2.0785f}, {"LEPA", "PMI", 39.5517f, 2.7388f}, {"LEMG", "AGP", 36.6749f, -4.4991f},
  {"LEAL", "ALC", 38.2822f, -0.5582f}, {"GCLP", "LPA", 27.9319f, -15.3866f}, {"GCTS", "TFS", 28.0445f, -16.5725f},
  {"LPPT", "LIS", 38.7742f, -9.1342f}, {"LGAV", "ATH", 37.9364f, 23.9445f}, {"LGIR", "HER", 35.3397f, 25.1803f},
  {"LGRP", "RHO", 36.4054f, 28.0862f}, {"LTFM", "IST", 41.2753f, 28.7519f}, {"LTAI", "AYT", 36.8987f, 30.8005f},
  {"LCLK", "LCA", 34.8751f, 33.6249f}, {"OMDB", "DXB", 25.2532f, 55.3657f}, {"OTHH", "DOH", 25.2731f, 51.6081f},
  {"KJFK", "JFK", 40.6413f, -73.7781f}, {"KEWR", "EWR", 40.6895f, -74.1745f}, {"KORD", "ORD", 41.9742f, -87.9073f},
  {"KLAX", "LAX", 33.9416f, -118.4085f}, {"KMIA", "MIA", 25.7959f, -80.2870f}, {"CYYZ", "YYZ", 43.6777f, -79.6248f},
  {"VTBS", "BKK", 13.6900f, 100.7501f}, {"RJTT", "HND", 35.5494f, 139.7798f}, {"RJAA", "NRT", 35.7720f, 140.3929f},
  {"ZBAA", "PEK", 40.0799f, 116.6031f}, {"ZSPD", "PVG", 31.1443f, 121.8083f}, {"VHHH", "HKG", 22.3080f, 113.9185f},
  {"WSSS", "SIN", 1.3644f, 103.9915f}, {"VIDP", "DEL", 28.5562f, 77.1000f}, {"OERK", "RUH", 24.9576f, 46.6988f},
};

const Airport* airportByIcao(const char* icao) {
  for (auto& a : AIRPORTS) if (!strcmp(a.icao, icao)) return &a;
  return nullptr;
}
const Airport* airportByIata(const char* iata) {
  for (auto& a : AIRPORTS) if (!strcmp(a.iata, iata)) return &a;
  return nullptr;
}

struct Airline { const char* icao; const char* iata; uint32_t c1, c2; };
static const Airline AIRLINES[] = {
  {"SAS", "SK", 0x1E3C8C, 0xFFFFFF}, {"NOZ", "DY", 0xD81939, 0xFFFFFF}, {"NSZ", "D8", 0xD81939, 0xFFFFFF},
  {"NAX", "DY", 0xD81939, 0xFFFFFF}, {"IBK", "D8", 0xD81939, 0xFFFFFF}, {"RYR", "FR", 0x073590, 0xF1C933},
  {"RUK", "FR", 0x073590, 0xF1C933}, {"DLH", "LH", 0xF9B000, 0x05164D}, {"FIN", "AY", 0xFFFFFF, 0x0B1560},
  {"KLM", "KL", 0x00A1DE, 0xFFFFFF}, {"AFR", "AF", 0x002157, 0xE1001A}, {"BAW", "BA", 0x075AAA, 0xEB2226},
  {"EZY", "U2", 0xFF6600, 0xFFFFFF}, {"EJU", "EC", 0xFF6600, 0xFFFFFF}, {"WZZ", "W6", 0xC6007E, 0x24135F},
  {"UAE", "EK", 0xD71921, 0xFFFFFF}, {"QTR", "QR", 0x5C0632, 0xBFBFBF}, {"THY", "TK", 0xC70A0C, 0xFFFFFF},
  {"SWR", "LX", 0xE30613, 0xFFFFFF}, {"AUA", "OS", 0xE30613, 0xFFFFFF}, {"LOT", "LO", 0x11397E, 0xFFFFFF},
  {"ICE", "FI", 0x002D72, 0xF2A900}, {"BRA", "TF", 0x0055A5, 0x00B4E6}, {"BTI", "BT", 0x9E1B32, 0xFFFFFF},
  {"AEE", "A3", 0x0A2D73, 0x7FB2E5}, {"ITY", "AZ", 0x0D2F6E, 0x00A0E3}, {"IBE", "IB", 0xD7192D, 0xFFCC00},
  {"VLG", "VY", 0xFFCC00, 0x5E5E5E}, {"TAP", "TP", 0x00A859, 0xE30613}, {"EIN", "EI", 0x00785F, 0xFFFFFF},
  {"UAL", "UA", 0x002244, 0x0F5FA8}, {"DAL", "DL", 0x003A70, 0xC8102E}, {"AAL", "AA", 0xC30019, 0x0078D2},
  {"ETD", "EY", 0xBD8B13, 0x3A3A3A}, {"SIA", "SQ", 0xF2A900, 0x1D3C78}, {"CPA", "CX", 0x006564, 0xFFFFFF},
  {"THA", "TG", 0x5A1E7A, 0xD4A017}, {"EWG", "EW", 0x8B1D82, 0xFFFFFF}, {"CFG", "DE", 0xFFCC00, 0x1D1D1B},
  {"TRA", "HV", 0x00D66C, 0xFFFFFF}, {"TVF", "TO", 0x00D66C, 0xFFFFFF}, {"SXS", "XQ", 0xF39200, 0xFFFFFF},
  {"PGT", "PC", 0xFFCC00, 0xC0002D}, {"BCS", "QY", 0xFFCC00, 0x3C3C3C}, {"DHK", "D0", 0xFFCC00, 0xD40511},
  {"FDX", "FX", 0x4D148C, 0xFF6600}, {"UPS", "5X", 0x5C3B1A, 0xFFB500}, {"SVA", "SV", 0x00563F, 0xFFFFFF},
  {"CCA", "CA", 0xD6001C, 0xFFFFFF}, {"KAL", "KE", 0x00A0E2, 0xFFFFFF}, {"JAL", "JL", 0xCC0000, 0xFFFFFF},
  {"ANA", "NH", 0x13448F, 0xFFFFFF}, {"ACA", "AC", 0xD52B1E, 0x000000}, {"WIF", "WF", 0xD1001F, 0xFFFFFF},
  {"FPO", "XR", 0xEC1C24, 0xFFFFFF}, {"KLJ", "KL", 0x00A1DE, 0xFFFFFF}, {"ESK", "ES", 0x5B5B5B, 0xFFFFFF},
};

const char* airlineIata(const char* p) {
  for (auto& a : AIRLINES) if (!strcmp(a.icao, p)) return a.iata;
  return nullptr;
}
uint32_t airlineColor(const char* p, bool second) {
  for (auto& a : AIRLINES) if (!strcmp(a.icao, p)) return second ? a.c2 : a.c1;
  // colore stabile ricavato dal prefisso
  uint32_t h = 2166136261u;
  for (const char* s = p; *s; s++) h = (h ^ (uint8_t)*s) * 16777619u;
  return second ? 0xFFFFFF : (0x404040 | (h & 0xBFBFBF));
}
