#pragma once
// DayOS para ESP32-2432S028R: tipos e funções compartilhadas entre os arquivos.
#include <Arduino.h>
#include <lvgl.h>
#include <TFT_eSPI.h>

#define DAYOS_VERSION "0.1"

LV_FONT_DECLARE(font_pt_14)
LV_FONT_DECLARE(font_pt_18)
LV_FONT_DECLARE(font_pt_28)
LV_FONT_DECLARE(font_pt_b22)
LV_FONT_DECLARE(font_big_64)

#ifndef DAYOS_DRIVER
#define DAYOS_DRIVER "?"
#endif

// ---------------------------------------------------------------- configurações salvas
struct Settings {
    uint8_t launcher = 3;      // 0 Vidro, 1 Cartões, 2 Tsundere, 3 One UI (padrão)
    uint8_t glass = 45;        // 0 cristalino ... 100 fosco
    uint8_t bright = 85;       // 5..100
    uint8_t wall = 0;          // papel de parede (launchers 0 e 1)
    bool invert = false;       // inverter cores (algumas telas vêm invertidas)
    bool flip = false;         // girar 180 graus
    String ssid, pass;
    int bubbleBest = 0;
    bool setupDone = false;    // assistente de configuração inicial (launcher One UI) já feito
    bool autoBright = false;   // brilho automático pelo sensor de luz
    bool ldrInv = true;        // leitura do LDR: valor alto = escuro
    // calibração do toque
    bool touchCal = false;
    int swapXY = 0;
    float xa = 0, xk = 0, ya = 0, yk = 0;
};
extern Settings S;
void storeLoad();
void storeSave();

// ---------------------------------------------------------------- hardware
void hwInit();
void setBacklight(int pct);
void setRgb(uint8_t r, uint8_t g, uint8_t b);   // LED RGB da placa (0 = apagado)
int readLdr();                                   // 0..4095
int lightPercent();                              // 0..100 (já com ldrInv aplicado)
uint32_t freeBlock();                            // maior bloco contíguo de RAM livre
String sysInfoText();                            // texto da tela Sobre
extern TFT_eSPI tft;
void applyDisplaySettings();                     // inversão + rotação
void runTouchCalibration();                      // bloqueante, desenha direto na tela

// ---------------------------------------------------------------- rede e hora
void netBegin();                                 // tenta conectar com S.ssid/S.pass
bool netConnected();
String netIp();
String netStatusText();                          // "Conectado a X" / "Sem Wi-Fi" ...
int netRssi();
bool clockNow(int &h, int &m, int &s, int &wday, int &mday, int &mon);   // true se a hora é de verdade (NTP)

// ---------------------------------------------------------------- UI
enum AppId { APP_CLOCK = 0, APP_CALC, APP_LIGHT, APP_DRAW, APP_BUBBLES, APP_SENSOR, APP_INFO, APP_SETTINGS, APP_BROWSER, APP_AEGIS, APP_COUNT };
extern const char *APP_NAMES[APP_COUNT];

void uiInit();
void uiOpenApp(int app);
void uiGoHome();
void uiHomeDirty();
void uiRestyleGlass();                           // reaplica o vidro nos painéis vivos

// núcleo visual (ui_core.cpp)
struct Wall { uint32_t top, bot, b1, b2, b3; const char *name; };
extern const Wall WALLS[4];
extern const char *APP_SHORT[APP_COUNT];
bool uiPink();                                   // launcher Tsundere ativo?
int uiWallIndex();                               // papel de parede efetivo
lv_color_t C(uint32_t rgb);
lv_obj_t *box(lv_obj_t *parent, int x, int y, int w, int h);          // objeto "limpo" (sem estilo, sem rolagem)
lv_obj_t *newScreen();
void uiWallpaper(lv_obj_t *scr);
void uiWallRestyle();                            // recolore o papel de parede da tela atual
lv_obj_t *glassPanel(lv_obj_t *parent, int x, int y, int w, int h, int radius, bool sheen = true);
void glassStyle(lv_obj_t *o, bool sheen);
lv_obj_t *appIcon(lv_obj_t *parent, int app, int x, int y, int size);  // clicável: abre o app
lv_obj_t *statusBar(lv_obj_t *scr, bool dark);
lv_obj_t *homePill(lv_obj_t *scr, bool dark);
lv_obj_t *chip(lv_obj_t *parent, const char *text, int x, int y, int w, int h, lv_event_cb_t cb, void *user);
void chipSet(lv_obj_t *chip, bool on);
lv_obj_t *label(lv_obj_t *parent, const char *text, const lv_font_t *font, lv_color_t color, int x, int y);
lv_obj_t *labelC(lv_obj_t *parent, const char *text, const lv_font_t *font, lv_color_t color, int cx, int y, int w);  // centrado
lv_timer_t *uiTimer(lv_obj_t *owner, lv_timer_cb_t cb, uint32_t period, void *ud);  // morre junto com 'owner'
void styleSlider(lv_obj_t *sl, uint32_t color);
void styleSwitch(lv_obj_t *sw);
lv_obj_t *appScreen(const char *title);          // tela de app: papel de parede, barra, pílula e título

// launchers (launchers.cpp)
lv_obj_t *buildHome();
lv_obj_t *buildWizard(int step);                 // wizard.cpp: configuração inicial estilo One UI
lv_obj_t *buildBoot();                           // tela de inicialização (3 s)
extern bool bootSplash;
extern bool wizActive;
extern int wizStep;
void uiShow(lv_obj_t *scr);                      // troca de tela (apaga a anterior)
void uiCloseOverlays();
void uiOpenWifi();                               // settings.cpp

// apps (apps.cpp / settings.cpp)
lv_obj_t *buildApp(int app);
lv_obj_t *buildBrowser();

// imagens-máscara (alpha 8 bits) pintadas com recolor
extern "C" {
extern const lv_img_dsc_t img_heart, img_anger, img_spark, img_drop;
}
