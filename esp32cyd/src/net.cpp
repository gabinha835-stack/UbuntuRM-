// Wi-Fi e hora (NTP). A hora só é "de verdade" depois de conectar.
#include "dayos.h"
#include <WiFi.h>
#include <time.h>

static bool ntpStarted = false;

void netBegin() {
    if (S.ssid.length() == 0) return;
    WiFi.disconnect();
    WiFi.mode(WIFI_STA);
    WiFi.begin(S.ssid.c_str(), S.pass.c_str());
    if (!ntpStarted) {
        configTime(-3 * 3600, 0, "pool.ntp.org", "time.google.com");   // horário de Brasília
        ntpStarted = true;
    }
}

bool netConnected() { return WiFi.status() == WL_CONNECTED; }
String netIp() { return netConnected() ? WiFi.localIP().toString() : String("-"); }
int netRssi() { return netConnected() ? WiFi.RSSI() : -100; }

String netStatusText() {
    if (S.ssid.length() == 0) return "não configurado";
    if (netConnected()) return String("conectado a ") + WiFi.SSID() + " (" + netIp() + ")";
    wl_status_t st = WiFi.status();
    if (st == WL_NO_SSID_AVAIL) return "rede não encontrada";
    if (st == WL_CONNECT_FAILED) return "senha incorreta?";
    return "conectando...";
}

bool clockNow(int &h, int &m, int &s, int &wday, int &mday, int &mon) {
    struct tm t;
    if (netConnected() && getLocalTime(&t, 0) && t.tm_year >= 120) {
        h = t.tm_hour; m = t.tm_min; s = t.tm_sec; wday = t.tm_wday; mday = t.tm_mday; mon = t.tm_mon;
        return true;
    }
    uint32_t sec = millis() / 1000 + 9 * 3600 + 41 * 60;   // sem internet: relógio de enfeite que começa 09:41
    h = (sec / 3600) % 24; m = (sec / 60) % 60; s = sec % 60;
    wday = 6; mday = 25; mon = 11;
    return false;
}
