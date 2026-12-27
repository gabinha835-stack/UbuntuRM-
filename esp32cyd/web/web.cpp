// DayOS no navegador: a MESMA interface (LVGL) compilada para WebAssembly.
// O hardware (tela, toque, LED, sensor de luz, Wi-Fi) é simulado pela página.
#include "dayos.h"
#include <emscripten.h>
#include <time.h>

extern "C" uint32_t millis(void) { return (uint32_t)emscripten_get_now(); }

TFT_eSPI tft;
Settings S;
void storeLoad() {}
void storeSave() {}

// ---- hardware simulado
void setBacklight(int pct) { EM_ASM({ setBl($0); }, pct); }
void setRgb(uint8_t r, uint8_t g, uint8_t b) { EM_ASM({ setLed($0, $1, $2); }, r, g, b); }
int readLdr() { return EM_ASM_INT({ return window.ldrPct | 0; }) * 4095 / 100; }
int lightPercent() { return EM_ASM_INT({ return window.ldrPct | 0; }); }
uint32_t freeBlock() { return 200000; }
String sysInfoText() { return "Chip: navegador (simulação)\nCPU: WebAssembly\nRAM: memória do navegador\nTela: 320x240 simulada, LVGL 8.3\nWi-Fi: simulado"; }
void applyDisplaySettings() {}
void runTouchCalibration() {}
void netBegin() {}
bool netConnected() { return true; }
String netIp() { return "192.168.0.7"; }
String netStatusText() { return "simulado no navegador"; }
int netRssi() { return -55; }
bool clockNow(int &h, int &m, int &s, int &wd, int &md, int &mo) {
    time_t t = time(NULL);
    struct tm *l = localtime(&t);
    h = l->tm_hour; m = l->tm_min; s = l->tm_sec; wd = l->tm_wday; md = l->tm_mday; mo = l->tm_mon;
    return true;
}

// ---- ponte tela/ponteiro
static uint32_t rgba[320 * 240];
static lv_color_t dbuf[320 * 40];
static volatile int ptrX, ptrY, ptrDown;
static bool dirty;

static void flushCb(lv_disp_drv_t *d, const lv_area_t *a, lv_color_t *c) {
    int w = a->x2 - a->x1 + 1;
    for (int y = a->y1; y <= a->y2; y++)
        for (int x = a->x1; x <= a->x2; x++) {
            uint16_t p = c[(y - a->y1) * w + (x - a->x1)].full;
            uint32_t r = (p >> 11) & 31, g = (p >> 5) & 63, b = p & 31;
            r = (r << 3) | (r >> 2); g = (g << 2) | (g >> 4); b = (b << 3) | (b >> 2);
            rgba[y * 320 + x] = 0xFF000000u | (b << 16) | (g << 8) | r;
        }
    dirty = true;
    lv_disp_flush_ready(d);
}

static void ptrCb(lv_indev_drv_t *, lv_indev_data_t *d) {
    d->state = ptrDown ? LV_INDEV_STATE_PR : LV_INDEV_STATE_REL;
    d->point.x = ptrX;
    d->point.y = ptrY;
}

static void loopFn() {
    lv_timer_handler();
    if (dirty) {
        dirty = false;
        EM_ASM({ blit(HEAPU8.subarray($0, $0 + 307200)); }, (int)rgba);
    }
}

extern "C" {
EMSCRIPTEN_KEEPALIVE void web_pointer(int x, int y, int down) { ptrX = x; ptrY = y; ptrDown = down; }
EMSCRIPTEN_KEEPALIVE void web_boot(int launcher, int setupDone, int splash) {
    S.launcher = (uint8_t)launcher;
    S.setupDone = setupDone != 0;
    bootSplash = splash != 0;
    wizActive = false;
    lv_obj_t *old = lv_scr_act();
    uiInit();
    if (old && old != lv_scr_act()) lv_obj_del(old);
    lv_obj_invalidate(lv_scr_act());
}
}

int main() {
    S.glass = 45; S.bright = 85; S.ldrInv = false; S.launcher = 3; S.setupDone = false;
    lv_init();
    static lv_disp_draw_buf_t db;
    lv_disp_draw_buf_init(&db, dbuf, NULL, 320 * 40);
    static lv_disp_drv_t dd;
    lv_disp_drv_init(&dd);
    dd.hor_res = 320; dd.ver_res = 240; dd.flush_cb = flushCb; dd.draw_buf = &db;
    lv_disp_drv_register(&dd);
    static lv_indev_drv_t id;
    lv_indev_drv_init(&id);
    id.type = LV_INDEV_TYPE_POINTER;
    id.read_cb = ptrCb;
    lv_indev_drv_register(&id);
    uiInit();
    EM_ASM({ ready(); });
    emscripten_set_main_loop(loopFn, 0, 1);
    return 0;
}
