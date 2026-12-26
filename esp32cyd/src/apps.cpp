// Apps: Relógio, Calculadora, Luz RGB, Desenho, Bolhas, Sensor, Sobre.
#include "dayos.h"
#include <math.h>
#include <string>
#include <algorithm>
#include <cctype>

lv_obj_t *buildSettings();   // settings.cpp

static const char *WD[7] = {"domingo", "segunda-feira", "terça-feira", "quarta-feira", "quinta-feira", "sexta-feira", "sábado"};
static const char *MONF[12] = {"janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};

// =================================================================== RELÓGIO + CRONÔMETRO
static lv_obj_t *clkTime, *clkSec, *clkDate, *clkNote, *swTime, *clkHora, *clkCrono, *swStartLbl;
static lv_obj_t *tabChip[2];
static bool swRun = false;
static uint32_t swStart = 0, swAcc = 0;

static void clockTick(lv_timer_t *) {
    int h, m, s, wd, md, mo;
    bool real = clockNow(h, m, s, wd, md, mo);
    char b[48];
    snprintf(b, sizeof b, "%02d:%02d", h, m);
    lv_label_set_text(clkTime, b);
    snprintf(b, sizeof b, ":%02d", s);
    lv_label_set_text(clkSec, b);
    snprintf(b, sizeof b, "%s, %d de %s", WD[wd], md, MONF[mo]);
    lv_label_set_text(clkDate, b);
    lv_label_set_text(clkNote, real ? "Hora da internet (Brasília)" : "Sem Wi-Fi: hora de enfeite. Conecte em Ajustes.");
}

static void swTick(lv_timer_t *) {
    uint32_t ms = swAcc + (swRun ? millis() - swStart : 0);
    char b[16];
    snprintf(b, sizeof b, "%02u:%02u.%02u", (unsigned)(ms / 60000 % 100), (unsigned)(ms / 1000 % 60), (unsigned)(ms / 10 % 100));
    lv_label_set_text(swTime, b);
}

static void clkTab(lv_event_t *e) {
    int t = (int)(intptr_t)lv_event_get_user_data(e);
    if (t == 0) { lv_obj_clear_flag(clkHora, LV_OBJ_FLAG_HIDDEN); lv_obj_add_flag(clkCrono, LV_OBJ_FLAG_HIDDEN); }
    else        { lv_obj_add_flag(clkHora, LV_OBJ_FLAG_HIDDEN); lv_obj_clear_flag(clkCrono, LV_OBJ_FLAG_HIDDEN); }
    chipSet(tabChip[0], t == 0);
    chipSet(tabChip[1], t == 1);
}

static void swGo(lv_event_t *) {
    if (swRun) { swAcc += millis() - swStart; swRun = false; }
    else { swStart = millis(); swRun = true; }
    lv_label_set_text(lv_obj_get_child(swStartLbl, 0), swRun ? "Parar" : "Iniciar");
}
static void swReset(lv_event_t *) { swRun = false; swAcc = 0; lv_label_set_text(lv_obj_get_child(swStartLbl, 0), "Iniciar"); swTick(NULL); }

static lv_obj_t *buildClock() {
    lv_obj_t *scr = appScreen(NULL);
    tabChip[0] = chip(scr, "Hora", 70, 24, 80, 26, clkTab, (void *)0);
    tabChip[1] = chip(scr, "Cronômetro", 160, 24, 96, 26, clkTab, (void *)1);
    chipSet(tabChip[0], true);

    clkHora = box(scr, 0, 56, 320, 150);
    clkTime = label(clkHora, "09:41", &font_big_64, lv_color_white(), 40, 10);
    clkSec = label(clkHora, ":00", &font_pt_28, C(0xE0E4FF), 232, 36);
    clkDate = labelC(clkHora, "", &font_pt_18, lv_color_white(), 160, 90, 300);
    clkNote = labelC(clkHora, "", &font_pt_14, C(0xD8DCF5), 160, 122, 300);

    clkCrono = box(scr, 0, 56, 320, 150);
    lv_obj_add_flag(clkCrono, LV_OBJ_FLAG_HIDDEN);
    swTime = labelC(clkCrono, "00:00.00", &font_big_64, lv_color_white(), 160, 8, 320);
    swStartLbl = chip(clkCrono, "Iniciar", 40, 98, 110, 36, swGo, NULL);
    chip(clkCrono, "Zerar", 170, 98, 110, 36, swReset, NULL);
    clockTick(NULL);
    swTick(NULL);
    uiTimer(scr, clockTick, 1000, NULL);
    uiTimer(scr, swTick, 50, NULL);
    return scr;
}

// =================================================================== CALCULADORA
static lv_obj_t *calcDisp;
static double calcAcc, calcCur;
static char calcBuf[24], calcOp;
static bool calcFresh, calcErr;

static void calcShow() {
    lv_label_set_text(calcDisp, calcErr ? "Erro" : calcBuf);
}
static void calcNum(double v) {
    char t[24];
    snprintf(t, sizeof t, "%.9g", v);
    snprintf(calcBuf, sizeof calcBuf, "%s", t);
}
static double calcApply(double a, char op, double b) {
    switch (op) {
    case '+': return a + b;
    case '-': return a - b;
    case '*': return a * b;
    case '/': if (b == 0) { calcErr = true; return 0; } return a / b;
    }
    return b;
}
static void calcKey(const char *k) {
    if (calcErr && k[0] != 'C') return;
    if ((k[0] >= '0' && k[0] <= '9') || k[0] == '.') {
        if (calcFresh) { calcBuf[0] = 0; calcFresh = false; }
        size_t n = strlen(calcBuf);
        if (k[0] == '.' && strchr(calcBuf, '.')) return;
        if (n >= 11) return;
        if (!strcmp(calcBuf, "0") && k[0] != '.') n = 0;
        if (n == 0 && k[0] == '.') { strcpy(calcBuf, "0"); n = 1; }
        calcBuf[n] = k[0]; calcBuf[n + 1] = 0;
    } else if (k[0] == 'C') {
        calcAcc = 0; calcOp = 0; calcErr = false; strcpy(calcBuf, "0"); calcFresh = false;
    } else if (!strcmp(k, "<")) {
        size_t n = strlen(calcBuf);
        if (!calcFresh && n > 0) calcBuf[n - 1] = 0;
        if (calcBuf[0] == 0 || !strcmp(calcBuf, "-")) strcpy(calcBuf, "0");
    } else if (k[0] == '%') {
        calcNum(atof(calcBuf) / 100.0);
    } else if (k[0] == '=' || k[0] == '+' || k[0] == '-' || (uint8_t)k[0] == 0xC3 /* × ÷ em UTF-8 */) {
        char op = k[0];
        if ((uint8_t)k[0] == 0xC3) op = ((uint8_t)k[1] == 0x97) ? '*' : '/';
        double cur = atof(calcBuf);
        if (calcOp && !calcFresh) { calcAcc = calcApply(calcAcc, calcOp, cur); calcNum(calcAcc); }
        else calcAcc = cur;
        calcOp = (op == '=') ? 0 : op;
        calcFresh = true;
    }
    calcShow();
}
static void calcEvt(lv_event_t *e) {
    lv_obj_t *m = lv_event_get_target(e);
    uint32_t id = lv_btnmatrix_get_selected_btn(m);
    if (id == LV_BTNMATRIX_BTN_NONE) return;
    calcKey(lv_btnmatrix_get_btn_text(m, id));
}
static void calcDraw(lv_event_t *e) {
    lv_obj_draw_part_dsc_t *d = lv_event_get_draw_part_dsc(e);
    if (d->part != LV_PART_ITEMS || !d->rect_dsc) return;
    int col = d->id % 4;
    bool top = d->id < 4;
    d->rect_dsc->bg_opa = LV_OPA_COVER;
    if (col == 3) { d->rect_dsc->bg_color = C(0xFF9F0A); d->label_dsc->color = lv_color_white(); }
    else if (top) { d->rect_dsc->bg_color = C(0xA5A9B8); d->label_dsc->color = C(0x10141F); }
    else { d->rect_dsc->bg_color = C(0x3A4060); d->label_dsc->color = lv_color_white(); }
    d->rect_dsc->radius = 10;
    if (d->part == LV_PART_ITEMS && (lv_btnmatrix_get_selected_btn(lv_event_get_target(e)) == d->id) &&
        lv_obj_has_state(lv_event_get_target(e), LV_STATE_PRESSED)) d->rect_dsc->bg_opa = 170;
}

static lv_obj_t *buildCalc() {
    lv_obj_t *scr = appScreen(NULL);
    lv_obj_t *dp = glassPanel(scr, 10, 22, 300, 40, 12, false);
    calcDisp = label(dp, "0", &font_pt_28, lv_color_white(), 0, 3);
    lv_obj_set_width(calcDisp, 284);
    lv_obj_set_style_text_align(calcDisp, LV_TEXT_ALIGN_RIGHT, 0);
    lv_obj_set_x(calcDisp, 8);
    strcpy(calcBuf, "0"); calcAcc = 0; calcOp = 0; calcFresh = false; calcErr = false;
    lv_obj_t *m = lv_btnmatrix_create(scr);
    lv_obj_remove_style_all(m);
    static const char *map2[] = {"C", "<", "%", "\xC3\xB7", "\n", "7", "8", "9", "\xC3\x97", "\n", "4", "5", "6", "-", "\n",
                                 "1", "2", "3", "+", "\n", "0", ".", "=", ""};
    lv_btnmatrix_set_map(m, map2);
    lv_obj_set_pos(m, 10, 68);
    lv_obj_set_size(m, 300, 140);
    lv_obj_set_style_pad_all(m, 0, 0);
    lv_obj_set_style_pad_gap(m, 4, 0);
    lv_obj_set_style_text_font(m, &font_pt_18, LV_PART_ITEMS);
    lv_obj_set_style_text_color(m, lv_color_white(), LV_PART_ITEMS);
    lv_obj_set_style_bg_opa(m, LV_OPA_TRANSP, LV_PART_MAIN);
    lv_obj_add_event_cb(m, calcEvt, LV_EVENT_VALUE_CHANGED, NULL);
    lv_obj_add_event_cb(m, calcDraw, LV_EVENT_DRAW_PART_BEGIN, NULL);
    lv_obj_add_flag(m, LV_OBJ_FLAG_EVENT_BUBBLE);
    return scr;
}

// =================================================================== LUZ RGB
static lv_obj_t *lightSl[3], *lightPrev, *lampScr;
static int lightPrevBright;

static void lightApply() {
    int r = lv_slider_get_value(lightSl[0]), g = lv_slider_get_value(lightSl[1]), b = lv_slider_get_value(lightSl[2]);
    setRgb(r, g, b);
    lv_obj_set_style_bg_color(lightPrev, lv_color_make(r, g, b), 0);
}
static void lightSliderEvt(lv_event_t *) { lightApply(); }
static void lightPreset(lv_event_t *e) {
    static const uint32_t col[8] = {0xFF2D2D, 0xFF8A00, 0xFFD60A, 0x30D158, 0x00D4FF, 0x4F6BFF, 0xC15BFF, 0xFFFFFF};
    uint32_t c = col[(intptr_t)lv_event_get_user_data(e)];
    lv_slider_set_value(lightSl[0], (c >> 16) & 255, LV_ANIM_OFF);
    lv_slider_set_value(lightSl[1], (c >> 8) & 255, LV_ANIM_OFF);
    lv_slider_set_value(lightSl[2], c & 255, LV_ANIM_OFF);
    lightApply();
}
static void lampClose(lv_event_t *) {
    setBacklight(S.bright);
    lv_obj_del(lampScr);
}
static void lampOpen(lv_event_t *) {
    // lâmpada: pinta um painel por cima de tudo com a cor escolhida e vai pro brilho máximo
    lampScr = box(lv_layer_top(), 0, 0, 320, 240);
    lv_obj_set_style_bg_color(lampScr, lv_color_make(lv_slider_get_value(lightSl[0]), lv_slider_get_value(lightSl[1]), lv_slider_get_value(lightSl[2])), 0);
    lv_obj_set_style_bg_opa(lampScr, LV_OPA_COVER, 0);
    lv_obj_add_flag(lampScr, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_add_event_cb(lampScr, lampClose, LV_EVENT_CLICKED, NULL);
    setBacklight(100);
}
static void lightLeft(lv_event_t *) { setRgb(0, 0, 0); }

static lv_obj_t *buildLight() {
    lv_obj_t *scr = appScreen("Luz RGB");
    lv_obj_add_event_cb(scr, lightLeft, LV_EVENT_DELETE, NULL);
    static const uint32_t sc[3] = {0xFF453A, 0x30D158, 0x0A84FF};
    for (int i = 0; i < 3; i++) {
        lightSl[i] = lv_slider_create(scr);
        styleSlider(lightSl[i], sc[i]);
        lv_obj_set_pos(lightSl[i], 24, 70 + i * 28);
        lv_obj_set_size(lightSl[i], 180, 8);
        lv_slider_set_range(lightSl[i], 0, 255);
        lv_obj_add_event_cb(lightSl[i], lightSliderEvt, LV_EVENT_VALUE_CHANGED, NULL);
    }
    lightPrev = box(scr, 226, 54, 80, 80);
    lv_obj_set_style_radius(lightPrev, 24, 0);
    lv_obj_set_style_bg_opa(lightPrev, LV_OPA_COVER, 0);
    lv_obj_set_style_border_width(lightPrev, 2, 0);
    lv_obj_set_style_border_color(lightPrev, lv_color_white(), 0);
    lv_obj_set_style_border_opa(lightPrev, 150, 0);
    static const uint32_t pc[8] = {0xFF2D2D, 0xFF8A00, 0xFFD60A, 0x30D158, 0x00D4FF, 0x4F6BFF, 0xC15BFF, 0xFFFFFF};
    for (int i = 0; i < 8; i++) {
        lv_obj_t *p = box(scr, 20 + i * 38, 148, 28, 28);
        lv_obj_add_flag(p, LV_OBJ_FLAG_CLICKABLE);
        lv_obj_set_style_radius(p, LV_RADIUS_CIRCLE, 0);
        lv_obj_set_style_bg_color(p, C(pc[i]), 0);
        lv_obj_set_style_bg_opa(p, LV_OPA_COVER, 0);
        lv_obj_set_style_border_width(p, 2, 0);
        lv_obj_set_style_border_color(p, lv_color_white(), 0);
        lv_obj_set_style_border_opa(p, 160, 0);
        lv_obj_add_event_cb(p, lightPreset, LV_EVENT_CLICKED, (void *)(intptr_t)i);
    }
    chip(scr, "Lâmpada na tela (toque p/ sair)", 40, 182, 240, 28, lampOpen, NULL);
    lv_slider_set_value(lightSl[0], 255, LV_ANIM_OFF);
    lv_slider_set_value(lightSl[1], 160, LV_ANIM_OFF);
    lv_slider_set_value(lightSl[2], 80, LV_ANIM_OFF);
    lightApply();
    return scr;
}

// =================================================================== DESENHO (canvas indexado de 4 bits)
#define CW 296
#define CH 118
static lv_obj_t *cv;
static uint8_t *cvBuf;
static int cvColor = 1, cvSize = 2, lastX, lastY;
static bool cvDown;
static lv_obj_t *sizeChip, *eraserChip;
static bool eraser;

static inline void cvPx(int x, int y, int idx) {
    if (x < 0 || y < 0 || x >= CW || y >= CH) return;
    uint8_t *p = cvBuf + 64 + y * ((CW + 1) / 2) + x / 2;
    if (x & 1) *p = (*p & 0xF0) | idx; else *p = (*p & 0x0F) | (idx << 4);
}
static void cvBrush(int x, int y, int idx) {
    int r = cvSize;
    for (int dy = -r; dy <= r; dy++) for (int dx = -r; dx <= r; dx++) if (dx * dx + dy * dy <= r * r + 1) cvPx(x + dx, y + dy, idx);
}
static void cvEvt(lv_event_t *e) {
    lv_event_code_t code = lv_event_get_code(e);
    if (code == LV_EVENT_RELEASED || code == LV_EVENT_PRESS_LOST) { cvDown = false; return; }
    lv_point_t p;
    lv_indev_get_point(lv_indev_get_act(), &p);
    lv_area_t a;
    lv_obj_get_coords(cv, &a);
    int x = p.x - a.x1, y = p.y - a.y1;
    int idx = eraser ? 0 : cvColor;
    int r = eraser ? cvSize * 3 : cvSize;
    int old = cvSize;
    if (eraser) cvSize = r;
    int x0 = cvDown ? lastX : x, y0 = cvDown ? lastY : y;
    int n = max(abs(x - x0), abs(y - y0));
    if (n == 0) n = 1;
    for (int i = 0; i <= n; i++) cvBrush(x0 + (x - x0) * i / n, y0 + (y - y0) * i / n, idx);
    cvSize = old;
    lv_area_t inv = {(lv_coord_t)(a.x1 + min(x, x0) - r - 1), (lv_coord_t)(a.y1 + min(y, y0) - r - 1),
                     (lv_coord_t)(a.x1 + max(x, x0) + r + 1), (lv_coord_t)(a.y1 + max(y, y0) + r + 1)};
    lv_obj_invalidate_area(cv, &inv);
    lastX = x; lastY = y; cvDown = true;
}
static void cvColorEvt(lv_event_t *e) {
    cvColor = (int)(intptr_t)lv_event_get_user_data(e);
    eraser = false;
    chipSet(eraserChip, false);
}
static void cvEraser(lv_event_t *) { eraser = !eraser; chipSet(eraserChip, eraser); }
static void cvSizeEvt(lv_event_t *) {
    cvSize = cvSize == 2 ? 4 : 2;
    lv_label_set_text(lv_obj_get_child(sizeChip, 0), cvSize == 2 ? "Fino" : "Grosso");
}
static void cvClear(lv_event_t *) {
    memset(cvBuf + 64, 0, (size_t)((CW + 1) / 2) * CH);
    lv_obj_invalidate(cv);
}
static void cvFree(lv_event_t *) { free(cvBuf); cvBuf = NULL; }

static lv_obj_t *buildDraw() {
    static const uint32_t pal[16] = {0xFFFFFF, 0x1C1C1E, 0xFF3B30, 0xFF9500, 0xFFCC00, 0x34C759, 0x0A84FF, 0xAF52DE, 0xFF2D92};
    lv_obj_t *scr = appScreen(NULL);
    size_t sz = 64 + (size_t)((CW + 1) / 2) * CH;
    cvBuf = (uint8_t *)malloc(sz);
    if (!cvBuf) { label(scr, "Sem memória para o desenho", &font_pt_18, lv_color_white(), 20, 100); return scr; }
    memset(cvBuf, 0, sz);
    cv = lv_canvas_create(scr);
    lv_canvas_set_buffer(cv, cvBuf, CW, CH, LV_IMG_CF_INDEXED_4BIT);
    for (int i = 0; i < 16; i++) lv_canvas_set_palette(cv, i, C(pal[i < 9 ? i : 0]));
    lv_obj_set_pos(cv, 12, 24);
    lv_obj_add_flag(cv, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_clear_flag(cv, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_style_radius(cv, 10, 0);
    lv_obj_add_event_cb(cv, cvEvt, LV_EVENT_PRESSED, NULL);
    lv_obj_add_event_cb(cv, cvEvt, LV_EVENT_PRESSING, NULL);
    lv_obj_add_event_cb(cv, cvEvt, LV_EVENT_RELEASED, NULL);
    lv_obj_add_event_cb(cv, cvEvt, LV_EVENT_PRESS_LOST, NULL);
    lv_obj_add_event_cb(scr, cvFree, LV_EVENT_DELETE, NULL);
    for (int i = 1; i <= 8; i++) {
        lv_obj_t *p = box(scr, 14 + (i - 1) * 36, 148, 28, 26);
        lv_obj_add_flag(p, LV_OBJ_FLAG_CLICKABLE);
        lv_obj_set_style_radius(p, 13, 0);
        lv_obj_set_style_bg_color(p, C(pal[i]), 0);
        lv_obj_set_style_bg_opa(p, LV_OPA_COVER, 0);
        lv_obj_set_style_border_width(p, 2, 0);
        lv_obj_set_style_border_color(p, lv_color_white(), 0);
        lv_obj_set_style_border_opa(p, 170, 0);
        lv_obj_add_event_cb(p, cvColorEvt, LV_EVENT_CLICKED, (void *)(intptr_t)i);
    }
    cvColor = 1; cvSize = 2; eraser = false; cvDown = false;
    eraserChip = chip(scr, "Borracha", 12, 180, 94, 28, cvEraser, NULL);
    sizeChip = chip(scr, "Fino", 113, 180, 94, 28, cvSizeEvt, NULL);
    chip(scr, "Limpar", 214, 180, 94, 28, cvClear, NULL);
    return scr;
}

// =================================================================== BOLHAS
#define NB 7
struct Bub { lv_obj_t *o; float y, v; bool on; };
static Bub bubs[NB];
static int bScore, bLives, bTick;
static lv_obj_t *bHud, *bOver, *bArena;
static bool bPlaying;

static void ringExec(void *o, int32_t v) {
    lv_obj_t *r = (lv_obj_t *)o;
    uintptr_t c = (uintptr_t)lv_obj_get_user_data(r);
    int cx = c >> 16, cy = c & 0xFFFF;
    lv_obj_set_size(r, v, v);
    lv_obj_set_pos(r, cx - v / 2, cy - v / 2);
    lv_obj_set_style_border_opa(r, 255 - (v - 10) * 255 / 50 > 0 ? 255 - (v - 10) * 255 / 50 : 0, 0);
}
static void ringDone(lv_anim_t *a) { lv_obj_del((lv_obj_t *)a->var); }

static void bubHud() {
    char b[48];
    snprintf(b, sizeof b, "Pontos %d   Vidas %d   Recorde %d", bScore, bLives, S.bubbleBest);
    lv_label_set_text(bHud, b);
}
static void bubPop(lv_event_t *e) {
    Bub *b = (Bub *)lv_event_get_user_data(e);
    if (!b->on || !bPlaying) return;
    lv_area_t a;
    lv_obj_get_coords(b->o, &a);
    int cx = (a.x1 + a.x2) / 2, cy = (a.y1 + a.y2) / 2;
    lv_obj_del(b->o);
    b->on = false;
    lv_obj_t *r = box(lv_layer_top(), cx - 5, cy - 5, 10, 10);
    lv_obj_set_style_radius(r, LV_RADIUS_CIRCLE, 0);
    lv_obj_set_style_border_width(r, 3, 0);
    lv_obj_set_style_border_color(r, lv_color_white(), 0);
    lv_obj_set_user_data(r, (void *)(uintptr_t)((cx << 16) | cy));
    lv_anim_t an;
    lv_anim_init(&an);
    lv_anim_set_var(&an, r);
    lv_anim_set_exec_cb(&an, ringExec);
    lv_anim_set_values(&an, 10, 60);
    lv_anim_set_time(&an, 220);
    lv_anim_set_ready_cb(&an, ringDone);
    lv_anim_start(&an);
    bScore++;
    bubHud();
}
static void bubSpawn(Bub &b) {
    int d = 30 + lv_rand(0, 16);
    b.o = box(bArena, lv_rand(4, 316 - d), 190, d, d);
    lv_obj_add_flag(b.o, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_set_style_radius(b.o, LV_RADIUS_CIRCLE, 0);
    lv_color_t c = lv_color_hsv_to_rgb(lv_rand(0, 359), 45, 100);
    lv_obj_set_style_bg_color(b.o, c, 0);
    lv_obj_set_style_bg_opa(b.o, 110, 0);
    lv_obj_set_style_border_width(b.o, 2, 0);
    lv_obj_set_style_border_color(b.o, lv_color_white(), 0);
    lv_obj_set_style_border_opa(b.o, 200, 0);
    lv_obj_set_ext_click_area(b.o, 6);
    lv_obj_t *h = box(b.o, d / 5, d / 5, d / 5, d / 5);
    lv_obj_set_style_radius(h, LV_RADIUS_CIRCLE, 0);
    lv_obj_set_style_bg_color(h, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(h, 200, 0);
    b.y = 190;
    b.v = 1.2f + lv_rand(0, 10) / 10.0f + bScore * 0.02f;
    b.on = true;
    lv_obj_add_event_cb(b.o, bubPop, LV_EVENT_PRESSED, &b);
}
static void bubEnd() {
    bPlaying = false;
    if (bScore > S.bubbleBest) { S.bubbleBest = bScore; storeSave(); }
    bubHud();
    lv_obj_clear_flag(bOver, LV_OBJ_FLAG_HIDDEN);
}
static void bubTick(lv_timer_t *) {
    if (!bPlaying) return;
    bTick++;
    int want = 2 + bScore / 8;
    if (want > NB) want = NB;
    int live = 0;
    for (auto &b : bubs) if (b.on) live++;
    if (live < want && bTick % 12 == 0) for (auto &b : bubs) if (!b.on) { bubSpawn(b); break; }
    for (auto &b : bubs) {
        if (!b.on) continue;
        b.y -= b.v;
        lv_obj_set_y(b.o, (int)b.y);
        if (b.y < -50) {
            lv_obj_del(b.o); b.on = false;
            if (--bLives <= 0) { bubEnd(); return; }
            bubHud();
        }
    }
}
static void bubStart(lv_event_t *) {
    for (auto &b : bubs) if (b.on) { lv_obj_del(b.o); b.on = false; }
    bScore = 0; bLives = 3; bTick = 0; bPlaying = true;
    lv_obj_add_flag(bOver, LV_OBJ_FLAG_HIDDEN);
    bubHud();
}
static lv_obj_t *buildBubbles() {
    lv_obj_t *scr = appScreen(NULL);
    memset(bubs, 0, sizeof bubs);
    bArena = box(scr, 0, 40, 320, 170);   // as bolhas nascem aqui e sobem
    lv_obj_set_style_clip_corner(bArena, false, 0);
    bHud = label(scr, "", &font_pt_14, lv_color_white(), 14, 22);
    bOver = glassPanel(scr, 50, 70, 220, 90, 20);
    labelC(bOver, "Fim de jogo!", &font_pt_18, lv_color_white(), 110, 10, 200);
    labelC(bOver, "Estoure as bolhas antes que subam", &font_pt_14, lv_color_white(), 110, 36, 210);
    chip(bOver, "Jogar", 60, 56, 100, 28, bubStart, NULL);
    bubStart(NULL);
    lv_obj_add_flag(bOver, LV_OBJ_FLAG_HIDDEN);
    uiTimer(scr, bubTick, 30, NULL);
    return scr;
}

// =================================================================== SENSOR DE LUZ
static lv_obj_t *snChart, *snVal, *snRaw;
static lv_chart_series_t *snSer;
static lv_obj_t *snInvChip;
static void snTick(lv_timer_t *) {
    int p = lightPercent();
    lv_chart_set_next_value(snChart, snSer, p);
    char b[40];
    snprintf(b, sizeof b, "%d%%", p);
    lv_label_set_text(snVal, b);
    snprintf(b, sizeof b, "leitura bruta: %d", readLdr());
    lv_label_set_text(snRaw, b);
}
static void snAuto(lv_event_t *e) {
    S.autoBright = lv_obj_has_state(lv_event_get_target(e), LV_STATE_CHECKED);
    if (!S.autoBright) setBacklight(S.bright);
    storeSave();
}
static void snInv(lv_event_t *) { S.ldrInv = !S.ldrInv; storeSave(); }
static lv_obj_t *buildSensor() {
    lv_obj_t *scr = appScreen("Sensor de luz");
    snVal = label(scr, "0%", &font_pt_28, lv_color_white(), 220, 20);
    lv_obj_t *p = glassPanel(scr, 10, 56, 300, 90, 16, false);
    snChart = lv_chart_create(p);
    lv_obj_remove_style_all(snChart);
    lv_obj_set_pos(snChart, 8, 8);
    lv_obj_set_size(snChart, 284, 74);
    lv_chart_set_type(snChart, LV_CHART_TYPE_LINE);
    lv_chart_set_range(snChart, LV_CHART_AXIS_PRIMARY_Y, 0, 100);
    lv_chart_set_point_count(snChart, 60);
    lv_chart_set_div_line_count(snChart, 3, 0);
    lv_obj_set_style_line_width(snChart, 1, LV_PART_MAIN);
    lv_obj_set_style_line_color(snChart, lv_color_white(), LV_PART_MAIN);
    lv_obj_set_style_line_opa(snChart, 40, LV_PART_MAIN);
    lv_obj_set_style_line_width(snChart, 3, LV_PART_ITEMS);
    lv_obj_set_style_size(snChart, 0, LV_PART_INDICATOR);
    snSer = lv_chart_add_series(snChart, C(0xFFD60A), LV_CHART_AXIS_PRIMARY_Y);
    lv_chart_set_all_value(snChart, snSer, 0);
    snRaw = label(scr, "", &font_pt_14, C(0xE0E4FF), 14, 152);
    label(scr, "Brilho auto", &font_pt_14, lv_color_white(), 14, 180);
    lv_obj_t *sw = lv_switch_create(scr);
    styleSwitch(sw);
    lv_obj_set_pos(sw, 120, 176);
    if (S.autoBright) lv_obj_add_state(sw, LV_STATE_CHECKED);
    lv_obj_add_event_cb(sw, snAuto, LV_EVENT_VALUE_CHANGED, NULL);
    snInvChip = chip(scr, "Inverter", 224, 172, 86, 28, snInv, NULL);
    snTick(NULL);
    uiTimer(scr, snTick, 500, NULL);
    return scr;
}

// =================================================================== SOBRE
static lv_obj_t *infoLbl;
static void infoTick(lv_timer_t *) { lv_label_set_text(infoLbl, sysInfoText().c_str()); }
static lv_obj_t *buildInfo() {
    lv_obj_t *scr = appScreen("Sobre o DayOS");
    lv_obj_t *p = glassPanel(scr, 10, 50, 300, 152, 18);
    infoLbl = label(p, "", &font_pt_14, lv_color_white(), 12, 10);
    lv_obj_set_width(infoLbl, 276);
    label(p, "DayOS " DAYOS_VERSION " - feito com LVGL", &font_pt_14, C(0xD8DCF5), 12, 126);
    infoTick(NULL);
    uiTimer(scr, infoTick, 1000, NULL);
    return scr;
}


// =================================================================== DAYBROWSE
#ifdef __EMSCRIPTEN__
#include <emscripten.h>
#else
#include <WiFi.h>
#include <esp_http_client.h>
#include <esp_crt_bundle.h>
#endif

static lv_obj_t *brUrl, *brBody, *brStatus, *brKeyboard;

static std::string brHtmlText(const std::string &html) {
    std::string out;
    out.reserve(1800);
    bool tag = false, script = false;
    for (size_t i = 0; i < html.size() && out.size() < 1700; ++i) {
        char ch = html[i];
        if (ch == '<') {
            tag = true;
            std::string low = html.substr(i, 8);
            std::transform(low.begin(), low.end(), low.begin(),
                [](unsigned char c) { return (char)std::tolower(c); });
            if (low.rfind("<script", 0) == 0 || low.rfind("<style", 0) == 0) script = true;
            if (low.rfind("</script", 0) == 0 || low.rfind("</style", 0) == 0) script = false;
            continue;
        }
        if (tag) {
            if (ch == '>') {
                tag = false;
                if (!out.empty() && out.back() != ' ') out += ' ';
            }
            continue;
        }
        if (script) continue;
        if (ch == '&') {
            size_t semi = html.find(';', i);
            if (semi != std::string::npos && semi > i && semi - i < 8) {
                std::string ent = html.substr(i, semi - i + 1);
                if (ent == "&amp;") out += '&';
                else if (ent == "&lt;") out += '<';
                else if (ent == "&gt;") out += '>';
                else if (ent == "&quot;") out += '"';
                else if (ent == "&nbsp;") out += ' ';
                i = semi;
                continue;
            }
        }
        if (ch == '\n' || ch == '\r' || ch == '\t') ch = ' ';
        if (ch == ' ' && (out.empty() || out.back() == ' ')) continue;
        out += ch;
    }
    size_t first = out.find_first_not_of(' ');
    size_t last = out.find_last_not_of(' ');
    return first == std::string::npos ? std::string() : out.substr(first, last - first + 1);
}

static void brFocus(lv_event_t *e) {
    lv_keyboard_set_textarea(brKeyboard, lv_event_get_target(e));
    lv_obj_clear_flag(brKeyboard, LV_OBJ_FLAG_HIDDEN);
}
static void brKeyboardEvt(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_READY) lv_obj_add_flag(brKeyboard, LV_OBJ_FLAG_HIDDEN);
}

static void brGo(lv_event_t *) {
    std::string url = lv_textarea_get_text(brUrl);
    size_t first = url.find_first_not_of(" \t\r\n");
    size_t last = url.find_last_not_of(" \t\r\n");
    url = first == std::string::npos ? std::string() : url.substr(first, last - first + 1);
    if (url.empty()) url = "https://example.com";
    if (url.rfind("http://", 0) != 0 && url.rfind("https://", 0) != 0) url = "https://" + url;
    lv_textarea_set_text(brUrl, url.c_str());
    lv_obj_add_flag(brKeyboard, LV_OBJ_FLAG_HIDDEN);
#ifdef __EMSCRIPTEN__
    EM_ASM({ window.location.href = UTF8ToString($0); }, url.c_str());
#else
    if (WiFi.status() != WL_CONNECTED) {
        lv_label_set_text(brStatus, "Conecte o Wi-Fi em Ajustes primeiro.");
        return;
    }
    lv_label_set_text(brStatus, "Carregando página segura...");
    lv_label_set_text(brBody, "Buscando conteúdo...");
    esp_http_client_config_t cfg = {};
    cfg.url = url.c_str();
    cfg.timeout_ms = 9000;
    cfg.buffer_size = 1024;
    cfg.user_agent = "DayBrowse/1.0 (DayOS)";
    cfg.crt_bundle_attach = arduino_esp_crt_bundle_attach;
    esp_http_client_handle_t client = esp_http_client_init(&cfg);
    if (!client) {
        lv_label_set_text(brStatus, "Não foi possível iniciar a conexão.");
        return;
    }
    esp_err_t err = esp_http_client_open(client, 0);
    std::string body;
    body.reserve(5000);
    if (err == ESP_OK) {
        int64_t len = esp_http_client_fetch_headers(client);
        int code = esp_http_client_get_status_code(client);
        uint8_t buf[512];
        while (body.size() < 6000) {
            int n = esp_http_client_read(client, (char *)buf, sizeof(buf));
            if (n <= 0) break;
            size_t take = std::min((size_t)n, (size_t)(6000 - body.size()));
            body.append((const char *)buf, take);
            if (len > 0 && body.size() >= (size_t)len) break;
        }
        char stat[80];
        snprintf(stat, sizeof(stat), "HTTP %d | %u bytes | texto simplificado", code, (unsigned)body.size());
        lv_label_set_text(brStatus, stat);
        std::string plain = brHtmlText(body);
        if (plain.empty()) plain = "A página não retornou texto legível. Sites com JavaScript pesado não são compatíveis.";
        lv_label_set_text(brBody, plain.c_str());
    } else {
        lv_label_set_text(brStatus, "Falha na conexão TLS/rede. Confira a URL e o Wi-Fi.");
        lv_label_set_text(brBody, "O DayBrowse mostra texto HTML simplificado. Não executa JavaScript, vídeos ou páginas complexas.");
    }
    esp_http_client_close(client);
    esp_http_client_cleanup(client);
#endif
}

lv_obj_t *buildBrowser() {
    lv_obj_t *scr = appScreen("DayBrowse");
    brUrl = lv_textarea_create(scr);
    lv_obj_set_pos(brUrl, 10, 48); lv_obj_set_size(brUrl, 218, 32);
    lv_textarea_set_one_line(brUrl, true);
    lv_textarea_set_placeholder_text(brUrl, "https://site.com");
    lv_textarea_set_text(brUrl, "https://example.com");
    lv_obj_set_style_radius(brUrl, 9, 0);
    lv_obj_set_style_bg_color(brUrl, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(brUrl, 45, 0);
    lv_obj_set_style_text_color(brUrl, lv_color_white(), 0);
    lv_obj_set_style_text_font(brUrl, &font_pt_14, 0);
    lv_obj_add_event_cb(brUrl, brFocus, LV_EVENT_FOCUSED, NULL);
    lv_obj_add_event_cb(brUrl, brFocus, LV_EVENT_CLICKED, NULL);
    chip(scr, "Ir", 238, 48, 70, 32, brGo, NULL);
    brStatus = label(scr, "Navegação leve | texto simplificado", &font_pt_14, C(0xD8DCF5), 12, 86);
    lv_obj_t *panel = glassPanel(scr, 10, 108, 300, 94, 12, false);
    lv_obj_set_scroll_dir(panel, LV_DIR_VER);
    lv_obj_set_scrollbar_mode(panel, LV_SCROLLBAR_MODE_AUTO);
    brBody = label(panel, "Digite um endereço e toque em Ir. No ESP32, páginas são exibidas como texto; no simulador, o site abre no navegador do dispositivo.", &font_pt_14, lv_color_white(), 8, 6);
    lv_obj_set_width(brBody, 278);
    lv_label_set_long_mode(brBody, LV_LABEL_LONG_WRAP);
    brKeyboard = lv_keyboard_create(scr);
    lv_obj_set_size(brKeyboard, 320, 128);
    lv_obj_set_pos(brKeyboard, 0, 112);
    lv_obj_add_flag(brKeyboard, LV_OBJ_FLAG_HIDDEN);
    lv_keyboard_set_textarea(brKeyboard, brUrl);
    lv_obj_add_event_cb(brKeyboard, brKeyboardEvt, LV_EVENT_READY, NULL);
    return scr;
}

// =================================================================== DAYLY AEGIS - diagnóstico passivo de redes autorizadas
static lv_obj_t *aegisList, *aegisState, *aegisSummary;
#ifndef __EMSCRIPTEN__
static bool aegisScanning = false;
static void aegisRenderNetworks() {
    if (!aegisList) return;
    lv_obj_clean(aegisList);
    int n = WiFi.scanComplete();
    if (n == WIFI_SCAN_RUNNING || n == WIFI_SCAN_FAILED) {
        lv_label_set_text(aegisState, n == WIFI_SCAN_RUNNING ? "Analisando redes próximas..." : "Falha na leitura. Tente novamente.");
        return;
    }
    if (n <= 0) {
        lv_label_set_text(aegisState, "Nenhuma rede encontrada.");
        return;
    }
    char summary[48]; snprintf(summary, sizeof(summary), "%d redes visíveis", n);
    lv_label_set_text(aegisState, summary);
    for (int i = 0; i < n && i < 5; ++i) {
        String ssid = WiFi.SSID(i); if (!ssid.length()) ssid = "Rede oculta";
        char line[100];
        snprintf(line, sizeof(line), "%s | %d dBm CH %d", ssid.c_str(), WiFi.RSSI(i), WiFi.channel(i));
        lv_obj_t *row = lv_obj_create(aegisList);
        lv_obj_set_width(row, 278); lv_obj_set_height(row, 22);
        lv_obj_set_style_bg_opa(row, LV_OPA_20, 0);
        lv_obj_set_style_bg_color(row, lv_color_white(), 0);
        lv_obj_set_style_border_width(row, 0, 0);
        lv_obj_set_style_radius(row, 8, 0);
        lv_obj_set_style_pad_all(row, 3, 0);
        label(row, line, &font_pt_14, lv_color_white(), 3, 2);
    }
    WiFi.scanDelete(); aegisScanning = false;
}
static void aegisRefresh(lv_event_t *) {
    if (!netConnected()) {
        lv_label_set_text(aegisState, "Conecte o Wi-Fi em Ajustes para testar a rede local.");
        return;
    }
    lv_obj_clean(aegisList);
    lv_label_set_text(aegisState, "Iniciando varredura passiva...");
    WiFi.scanDelete(); WiFi.scanNetworks(true, true); aegisScanning = true;
}
static void aegisTick(lv_timer_t *) {
    if (aegisScanning && WiFi.scanComplete() != WIFI_SCAN_RUNNING) aegisRenderNetworks();
    if (aegisSummary) {
        char b[96];
        if (netConnected()) snprintf(b, sizeof(b), "IP %s | Sinal %d dBm", netIp().c_str(), netRssi());
        else snprintf(b, sizeof(b), "Wi-Fi desconectado");
        lv_label_set_text(aegisSummary, b);
    }
}
#else
static void aegisRenderNetworks() {
    if (!aegisList) return;
    lv_obj_clean(aegisList);
    const char *demo[] = {"DEMO-LAB-2G | -48 dBm | CH 6","REDE-EXEMPLO | -67 dBm | CH 11","GUEST-DEMO | -79 dBm | CH 1"};
    for (int i = 0; i < 3; ++i) {
        lv_obj_t *row = lv_obj_create(aegisList);
        lv_obj_set_width(row, 278); lv_obj_set_height(row, 22);
        lv_obj_set_style_bg_opa(row, LV_OPA_20, 0);
        lv_obj_set_style_bg_color(row, lv_color_white(), 0);
        lv_obj_set_style_border_width(row, 0, 0);
        lv_obj_set_style_radius(row, 8, 0);
        lv_obj_set_style_pad_all(row, 3, 0);
        label(row, demo[i], &font_pt_14, lv_color_white(), 3, 2);
    }
    lv_label_set_text(aegisState, "DEMO: redes fictícias (não são leituras reais)");
}
static void aegisRefresh(lv_event_t *) { aegisRenderNetworks(); }
static void aegisTick(lv_timer_t *) {
    if (aegisSummary) lv_label_set_text(aegisSummary, "SIMULADO | IP 192.168.0.7 | Sinal -55 dBm");
}
#endif
static lv_obj_t *buildAegis() {
    lv_obj_t *scr = appScreen("Dayly Aegis");
    lv_obj_t *head = glassPanel(scr, 10, 48, 300, 42, 14);
    label(head, "NETWORK DEFENSE / LAB", &font_pt_14, lv_color_white(), 10, 5);
    aegisSummary = label(scr, "", &font_pt_14, C(0xD8DCF5), 14, 94);
#ifdef __EMSCRIPTEN__
    aegisState = label(scr, "Modo navegador: scanner Wi-Fi real indisponível", &font_pt_14, lv_color_white(), 14, 114);
#else
    aegisState = label(scr, "Scanner passivo de redes próximas", &font_pt_14, lv_color_white(), 14, 114);
#endif
    aegisList = lv_obj_create(scr);
    lv_obj_set_pos(aegisList, 12, 136); lv_obj_set_size(aegisList, 296, 70);
    lv_obj_set_style_bg_opa(aegisList, LV_OPA_TRANSP, 0);
    lv_obj_set_style_border_width(aegisList, 0, 0);
    lv_obj_set_style_pad_all(aegisList, 0, 0);
    lv_obj_set_style_pad_row(aegisList, 3, 0);
    lv_obj_set_flex_flow(aegisList, LV_FLEX_FLOW_COLUMN);
    chip(scr, "Atualizar", 105, 210, 110, 24, aegisRefresh, NULL);
    aegisTick(NULL); uiTimer(scr, aegisTick, 500, NULL);
    return scr;
}

// =================================================================== despacho
lv_obj_t *buildApp(int app) {
    switch (app) {
    case APP_CLOCK: return buildClock();
    case APP_CALC: return buildCalc();
    case APP_LIGHT: return buildLight();
    case APP_DRAW: return buildDraw();
    case APP_BUBBLES: return buildBubbles();
    case APP_SENSOR: return buildSensor();
    case APP_INFO: return buildInfo();
    case APP_BROWSER: return buildBrowser();
    case APP_AEGIS: return buildAegis();
    default: return buildSettings();
    }
}
