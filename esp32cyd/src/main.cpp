// DayOS - ponto de entrada: liga a tela/toque ao LVGL e roda o laço principal.
#include "dayos.h"
#include <WiFi.h>

bool touchGet(int &x, int &y);   // hw.cpp

#define BUF_LINES 32
static lv_disp_draw_buf_t drawBuf;
static lv_color_t buf1[320 * BUF_LINES];

static void flushCb(lv_disp_drv_t *d, const lv_area_t *a, lv_color_t *c) {
    uint32_t w = a->x2 - a->x1 + 1, h = a->y2 - a->y1 + 1;
    tft.startWrite();
    tft.setAddrWindow(a->x1, a->y1, w, h);
    tft.pushColors((uint16_t *)&c->full, w * h, true);
    tft.endWrite();
    lv_disp_flush_ready(d);
}

static void touchCb(lv_indev_drv_t *, lv_indev_data_t *data) {
    int x, y;
    if (touchGet(x, y)) {
        data->state = LV_INDEV_STATE_PR;
        data->point.x = x;
        data->point.y = y;
    } else {
        data->state = LV_INDEV_STATE_REL;
    }
}

void setup() {
    Serial.begin(115200);
    storeLoad();
    hwInit();
    if (!S.touchCal) runTouchCalibration();
    lv_init();
    static lv_disp_drv_t dd;
    lv_disp_draw_buf_init(&drawBuf, buf1, NULL, 320 * BUF_LINES);
    lv_disp_drv_init(&dd);
    dd.hor_res = 320;
    dd.ver_res = 240;
    dd.flush_cb = flushCb;
    dd.draw_buf = &drawBuf;
    lv_disp_drv_register(&dd);
    static lv_indev_drv_t id;
    lv_indev_drv_init(&id);
    id.type = LV_INDEV_TYPE_POINTER;
    id.read_cb = touchCb;
    lv_indev_drv_register(&id);
    uiInit();
    netBegin();
}

void loop() {
    lv_timer_handler();
    static uint32_t lastAuto = 0;
    if (S.autoBright && millis() - lastAuto > 400) {   // brilho automático acompanha a luz ambiente
        lastAuto = millis();
        static float cur = 60;
        float target = 12 + lightPercent() * 0.88f;
        if (target > S.bright) target = S.bright;
        cur += (target - cur) * 0.3f;
        setBacklight((int)cur);
    }
    delay(4);
}
