// Hardware da ESP32-2432S028R: tela, brilho, LED RGB, LDR, toque e calibração.
#include "dayos.h"
#include <SPI.h>
#include <XPT2046_Touchscreen.h>
#include <WiFi.h>
#include <esp_system.h>

TFT_eSPI tft = TFT_eSPI();

#define PIN_BL 21
#define PIN_LDR 34
#define PIN_LED_R 4
#define PIN_LED_G 16
#define PIN_LED_B 17
#define T_CS 33
#define T_IRQ 36

static SPIClass touchSpi(VSPI);
static XPT2046_Touchscreen ts(T_CS, T_IRQ);

void setBacklight(int pct) {
    if (pct < 3) pct = 3;
    if (pct > 100) pct = 100;
    float f = pct / 100.0f;
    int v = (int)(255.0f * f * f) + 4;     // curva quadrática: o olho percebe melhor
    ledcWrite(0, v > 255 ? 255 : v);
}

void setRgb(uint8_t r, uint8_t g, uint8_t b) {   // LED da placa é ativo em nível baixo
    ledcWrite(1, 255 - r);
    ledcWrite(2, 255 - g);
    ledcWrite(3, 255 - b);
}

int readLdr() { return analogRead(PIN_LDR); }

int lightPercent() {
    int raw = 0;
    for (int i = 0; i < 4; i++) raw += analogRead(PIN_LDR);
    raw /= 4;
    int p = raw * 100 / 4095;
    return S.ldrInv ? 100 - p : p;
}

void applyDisplaySettings() {
    tft.invertDisplay(S.invert);
    tft.setRotation(S.flip ? 3 : 1);
}

void hwInit() {
    ledcSetup(0, 5000, 8); ledcAttachPin(PIN_BL, 0);
    ledcSetup(1, 5000, 8); ledcAttachPin(PIN_LED_R, 1);
    ledcSetup(2, 5000, 8); ledcAttachPin(PIN_LED_G, 2);
    ledcSetup(3, 5000, 8); ledcAttachPin(PIN_LED_B, 3);
    setRgb(0, 0, 0);
    analogReadResolution(12);
    pinMode(PIN_LDR, INPUT);
    tft.init();
    applyDisplaySettings();
    tft.fillScreen(TFT_BLACK);
    setBacklight(S.bright);
    touchSpi.begin(25, 39, 32, T_CS);   // CLK, MISO, MOSI, CS
    ts.begin(touchSpi);
    ts.setRotation(1);
}

// ------------------------------------------------------------------ toque
static bool rawTouch(int &rx, int &ry) {
    if (!ts.touched()) return false;
    long sx = 0, sy = 0;
    int n = 0;
    for (int i = 0; i < 3; i++) {
        TS_Point p = ts.getPoint();
        if (p.z < 120) continue;
        sx += p.x; sy += p.y; n++;
    }
    if (n == 0) return false;
    rx = sx / n; ry = sy / n;
    return true;
}

bool touchGet(int &x, int &y) {
    int rx, ry;
    if (!rawTouch(rx, ry)) return false;
    float u = S.swapXY ? ry : rx;
    float v = S.swapXY ? rx : ry;
    float fx, fy;
    if (S.touchCal) {
        fx = S.xa + S.xk * u;
        fy = S.ya + S.yk * v;
    } else {   // valores típicos até calibrar
        fx = (u - 200) * 320.0f / 3500.0f;
        fy = (v - 240) * 240.0f / 3560.0f;
    }
    if (fx < 0) fx = 0; if (fx > 319) fx = 319;
    if (fy < 0) fy = 0; if (fy > 239) fy = 239;
    if (S.flip) { fx = 319 - fx; fy = 239 - fy; }
    x = (int)fx; y = (int)fy;
    return true;
}

static void cross(int x, int y, uint16_t col) {
    tft.drawCircle(x, y, 10, col);
    tft.drawFastHLine(x - 16, y, 33, col);
    tft.drawFastVLine(x, y - 16, 33, col);
}

static void waitRelease() {
    int a, b;
    uint32_t quiet = millis();
    while (millis() - quiet < 120) {
        if (rawTouch(a, b)) quiet = millis();
        delay(5);
    }
}

static bool samplePoint(int px, int py, const char *msg, int &ox, int &oy) {
    tft.fillScreen(TFT_BLACK);
    tft.setTextColor(TFT_WHITE, TFT_BLACK);
    tft.drawString("Calibrar toque", 12, 10, 2);
    tft.drawString(msg, 12, 30, 2);
    cross(px, py, TFT_YELLOW);
    int rx, ry;
    while (!rawTouch(rx, ry)) delay(10);
    long sx = 0, sy = 0; int n = 0;
    uint32_t t0 = millis();
    while (millis() - t0 < 350) {
        if (rawTouch(rx, ry)) { sx += rx; sy += ry; n++; }
        delay(8);
    }
    waitRelease();
    if (n < 3) return false;
    ox = sx / n; oy = sy / n;
    cross(px, py, TFT_GREEN);
    delay(150);
    return true;
}

void runTouchCalibration() {
    bool oldFlip = S.flip;
    S.flip = false;                         // calibra sempre na orientação normal
    tft.setRotation(1);
    for (int attempt = 0; attempt < 4; attempt++) {
        int ax, ay, bx, by, cx, cy;
        if (!samplePoint(30, 30, "Toque no centro da cruz", ax, ay)) continue;
        if (!samplePoint(290, 210, "Agora nesta", bx, by)) continue;
        if (!samplePoint(290, 30, "E nesta", cx, cy)) continue;
        // A(30,30) -> C(290,30): varia só o X da tela; C -> B(290,210): varia só o Y da tela
        int sw = (abs(cx - ax) > abs(cy - ay)) ? 0 : 1;
        float uA = sw ? ay : ax, uC = sw ? cy : cx;
        float vC = sw ? cx : cy, vB = sw ? bx : by;
        if (fabsf(uC - uA) < 400 || fabsf(vB - vC) < 400) {
            tft.fillScreen(TFT_RED);
            tft.setTextColor(TFT_WHITE, TFT_RED);
            tft.drawString("Toque fraco, tente de novo", 20, 110, 2);
            delay(1200);
            continue;
        }
        S.swapXY = sw;
        S.xk = 260.0f / (uC - uA);  S.xa = 30.0f - S.xk * uA;
        S.yk = 180.0f / (vB - vC);  S.ya = 30.0f - S.yk * vC;
        S.touchCal = true;
        break;
    }
    S.flip = oldFlip;
    applyDisplaySettings();
    storeSave();
    tft.fillScreen(TFT_BLACK);
}

// ------------------------------------------------------------------ informações
uint32_t freeBlock() { return ESP.getMaxAllocHeap(); }

String sysInfoText() {
    String s;
    s += String("Chip: ") + ESP.getChipModel() + " rev " + String((int)ESP.getChipRevision()) + ", " + String((int)ESP.getChipCores()) + " núcleos\n";
    s += String("CPU: ") + String((int)ESP.getCpuFreqMHz()) + " MHz, flash " + String((int)(ESP.getFlashChipSize() / 1048576)) + " MB\n";
    s += String("RAM livre: ") + String((int)(ESP.getFreeHeap() / 1024)) + " KB (mín " + String((int)(ESP.getMinFreeHeap() / 1024)) + ")\n";
    s += String("Tela: ") + DAYOS_DRIVER + " 320x240, LVGL " + String(LVGL_VERSION_MAJOR) + "." + String(LVGL_VERSION_MINOR) + "\n";
    s += String("Ligado há: ") + String((int)(millis() / 60000)) + " min\n";
    s += String("Wi-Fi: ") + netStatusText();
    return s;
}
