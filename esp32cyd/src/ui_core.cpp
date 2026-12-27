// Núcleo visual do DayOS: papel de parede, "vidro", ícones, barra de status, navegação.
#include "dayos.h"

const char *APP_NAMES[APP_COUNT] = {"Relógio", "Calc", "Luz RGB", "Desenho", "Bolhas", "Sensor", "Sobre", "Ajustes", "DayBrowse", "Dayly Aegis"};
const char *APP_SHORT[APP_COUNT] = {"Hora", "Calc", "Luz", "Arte", "Jogo", "Lux", "Info", "Config", "Web", "Net"};

const Wall WALLS[4] = {
    {0x0B1430, 0x2B1B5E, 0x3B82F6, 0xA855F7, 0x22D3EE, "Aurora"},
    {0x3A1C71, 0xFF8A5C, 0xFFB347, 0xFF5E8A, 0xD76D77, "Pôr do sol"},
    {0x021B3A, 0x0E7490, 0x22D3EE, 0x38BDF8, 0x14B8A6, "Oceano"},
    {0xFF9EC4, 0xB57BE8, 0xFFD1E6, 0xFF6FA8, 0xFFFFFF, "Sakura"},
};

lv_color_t C(uint32_t rgb) { return lv_color_hex(rgb); }
bool uiPink() { return S.launcher == 2; }
int uiWallIndex() { return uiPink() ? 3 : S.wall; }

lv_obj_t *box(lv_obj_t *parent, int x, int y, int w, int h) {
    lv_obj_t *o = lv_obj_create(parent);
    lv_obj_remove_style_all(o);
    lv_obj_clear_flag(o, (lv_obj_flag_t)(LV_OBJ_FLAG_SCROLLABLE | LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_SCROLL_CHAIN));
    lv_obj_set_pos(o, x, y);
    lv_obj_set_size(o, w, h);
    return o;
}

lv_obj_t *newScreen() {
    lv_obj_t *s = lv_obj_create(NULL);
    lv_obj_remove_style_all(s);
    lv_obj_clear_flag(s, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_size(s, 320, 240);
    lv_obj_set_style_bg_opa(s, LV_OPA_COVER, 0);
    lv_obj_set_style_bg_color(s, lv_color_black(), 0);
    return s;
}

// ---------------------------------------------------------------- papel de parede
static lv_obj_t *g_blobs[3];

static void wallColors(lv_obj_t *scr, lv_obj_t **bl) {
    const Wall &w = WALLS[uiWallIndex()];
    lv_obj_set_style_bg_color(scr, C(w.top), 0);
    lv_obj_set_style_bg_grad_color(scr, C(w.bot), 0);
    lv_obj_set_style_bg_grad_dir(scr, LV_GRAD_DIR_VER, 0);
    lv_obj_set_style_bg_color(bl[0], C(w.b1), 0);
    lv_obj_set_style_bg_color(bl[1], C(w.b2), 0);
    lv_obj_set_style_bg_color(bl[2], C(w.b3), 0);
}

void uiWallpaper(lv_obj_t *scr) {
    static const int pos[3][3] = {{-40, -50, 190}, {170, 90, 210}, {40, 140, 150}};
    for (int i = 0; i < 3; i++) {
        lv_obj_t *b = box(scr, pos[i][0], pos[i][1], pos[i][2], pos[i][2]);
        lv_obj_set_style_radius(b, LV_RADIUS_CIRCLE, 0);
        lv_obj_set_style_bg_opa(b, i == 2 ? 55 : 80, 0);
        g_blobs[i] = b;
    }
    wallColors(scr, g_blobs);
}

void uiWallRestyle() {
    if (g_blobs[0] && lv_obj_is_valid(g_blobs[0])) wallColors(lv_obj_get_parent(g_blobs[0]), g_blobs);
}

// ---------------------------------------------------------------- vidro
struct GReg { lv_obj_t *o; bool sheen; };
static GReg greg[64];

static void gDelete(lv_event_t *e) {
    lv_obj_t *o = lv_event_get_target(e);
    for (auto &g : greg) if (g.o == o) g.o = NULL;
}

void glassStyle(lv_obj_t *o, bool sheen) {
    bool found = false;
    for (auto &g : greg) if (g.o == o) { found = true; g.sheen = sheen; }
    if (!found) {
        for (auto &g : greg) if (!g.o) { g.o = o; g.sheen = sheen; found = true; break; }
        if (found) lv_obj_add_event_cb(o, gDelete, LV_EVENT_DELETE, NULL);
    }
    int gl = S.glass;
    lv_color_t tint = lv_color_mix(C(WALLS[uiWallIndex()].top), lv_color_black(), 150);
    lv_color_t base = lv_color_mix(tint, lv_color_white(), (uint8_t)(gl * 255 / 100));
    lv_obj_set_style_bg_opa(o, 40 + gl * 3 / 2, 0);
    if (sheen) {
        lv_obj_set_style_bg_color(o, lv_color_mix(lv_color_white(), base, 90), 0);
        lv_obj_set_style_bg_grad_color(o, base, 0);
        lv_obj_set_style_bg_grad_dir(o, LV_GRAD_DIR_VER, 0);
    } else {
        lv_obj_set_style_bg_color(o, base, 0);
        lv_obj_set_style_bg_grad_dir(o, LV_GRAD_DIR_NONE, 0);
    }
    lv_obj_set_style_border_width(o, 1, 0);
    lv_obj_set_style_border_color(o, lv_color_white(), 0);
    lv_obj_set_style_border_opa(o, 110 - gl * 45 / 100, 0);
}

void uiRestyleGlass() {
    for (auto &g : greg) if (g.o) glassStyle(g.o, g.sheen);
    uiWallRestyle();
}

lv_obj_t *glassPanel(lv_obj_t *parent, int x, int y, int w, int h, int radius, bool sheen) {
    lv_obj_t *o = box(parent, x, y, w, h);
    lv_obj_set_style_radius(o, radius, 0);
    glassStyle(o, sheen);
    return o;
}

// ---------------------------------------------------------------- texto
lv_obj_t *label(lv_obj_t *parent, const char *text, const lv_font_t *font, lv_color_t color, int x, int y) {
    lv_obj_t *l = lv_label_create(parent);
    lv_obj_remove_style_all(l);
    lv_label_set_text(l, text);
    lv_obj_set_style_text_font(l, font, 0);
    lv_obj_set_style_text_color(l, color, 0);
    lv_obj_set_pos(l, x, y);
    return l;
}

lv_obj_t *labelC(lv_obj_t *parent, const char *text, const lv_font_t *font, lv_color_t color, int cx, int y, int w) {
    lv_obj_t *l = label(parent, text, font, color, cx - w / 2, y);
    lv_obj_set_width(l, w);
    lv_obj_set_style_text_align(l, LV_TEXT_ALIGN_CENTER, 0);
    return l;
}

// ---------------------------------------------------------------- timers presos a um objeto
static void timerOwnerDelete(lv_event_t *e) { lv_timer_del((lv_timer_t *)lv_event_get_user_data(e)); }

lv_timer_t *uiTimer(lv_obj_t *owner, lv_timer_cb_t cb, uint32_t period, void *ud) {
    lv_timer_t *t = lv_timer_create(cb, period, ud);
    lv_obj_add_event_cb(owner, timerOwnerDelete, LV_EVENT_DELETE, t);
    return t;
}

// ---------------------------------------------------------------- botões
lv_obj_t *chip(lv_obj_t *parent, const char *text, int x, int y, int w, int h, lv_event_cb_t cb, void *user) {
    lv_obj_t *c = box(parent, x, y, w, h);
    lv_obj_add_flag(c, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_set_style_radius(c, h / 2, 0);
    lv_obj_set_style_bg_color(c, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(c, 50, 0);
    lv_obj_set_style_bg_opa(c, 120, LV_STATE_PRESSED);
    lv_obj_set_style_border_width(c, 1, 0);
    lv_obj_set_style_border_color(c, lv_color_white(), 0);
    lv_obj_set_style_border_opa(c, 100, 0);
    lv_obj_t *l = label(c, text, &font_pt_14, lv_color_white(), 0, 0);
    lv_obj_set_width(l, w);
    lv_obj_set_style_text_align(l, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_align(l, LV_ALIGN_CENTER, 0, 0);
    if (cb) lv_obj_add_event_cb(c, cb, LV_EVENT_CLICKED, user);
    return c;
}

void chipSet(lv_obj_t *c, bool on) {
    lv_obj_set_style_bg_opa(c, on ? 215 : 50, 0);
    lv_obj_t *l = lv_obj_get_child(c, 0);
    if (l) lv_obj_set_style_text_color(l, on ? C(0x1C2540) : lv_color_white(), 0);
}

void styleSlider(lv_obj_t *sl, uint32_t color) {
    lv_obj_remove_style_all(sl);
    lv_obj_set_style_radius(sl, LV_RADIUS_CIRCLE, LV_PART_MAIN);
    lv_obj_set_style_bg_opa(sl, 80, LV_PART_MAIN);
    lv_obj_set_style_bg_color(sl, lv_color_white(), LV_PART_MAIN);
    lv_obj_set_style_radius(sl, LV_RADIUS_CIRCLE, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(sl, LV_OPA_COVER, LV_PART_INDICATOR);
    lv_obj_set_style_bg_color(sl, C(color), LV_PART_INDICATOR);
    lv_obj_set_style_radius(sl, LV_RADIUS_CIRCLE, LV_PART_KNOB);
    lv_obj_set_style_bg_opa(sl, LV_OPA_COVER, LV_PART_KNOB);
    lv_obj_set_style_bg_color(sl, lv_color_white(), LV_PART_KNOB);
    lv_obj_set_style_pad_all(sl, 5, LV_PART_KNOB);
    lv_obj_set_ext_click_area(sl, 10);
}

void styleSwitch(lv_obj_t *sw) {
    lv_obj_remove_style_all(sw);
    lv_obj_set_size(sw, 44, 24);
    lv_obj_set_style_radius(sw, LV_RADIUS_CIRCLE, LV_PART_MAIN);
    lv_obj_set_style_bg_opa(sw, 140, LV_PART_MAIN);
    lv_obj_set_style_bg_color(sw, C(0x8A8FA8), LV_PART_MAIN);
    lv_obj_set_style_radius(sw, LV_RADIUS_CIRCLE, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(sw, LV_OPA_COVER, (lv_style_selector_t)(LV_PART_INDICATOR | LV_STATE_CHECKED));
    lv_obj_set_style_bg_color(sw, C(0x34C759), (lv_style_selector_t)(LV_PART_INDICATOR | LV_STATE_CHECKED));
    lv_obj_set_style_radius(sw, LV_RADIUS_CIRCLE, LV_PART_KNOB);
    lv_obj_set_style_bg_opa(sw, LV_OPA_COVER, LV_PART_KNOB);
    lv_obj_set_style_bg_color(sw, lv_color_white(), LV_PART_KNOB);
    lv_obj_set_style_pad_all(sw, -3, LV_PART_KNOB);
    lv_obj_set_ext_click_area(sw, 8);
}

// ---------------------------------------------------------------- ícones
static lv_obj_t *dot(lv_obj_t *p, float s, float cx, float cy, float d, uint32_t col, float ring = 0, int opa = 255) {
    int D = (int)(d * s + 0.5f);
    if (D < 2) D = 2;
    lv_obj_t *o = box(p, (int)(cx * s - D / 2.0f + 0.5f), (int)(cy * s - D / 2.0f + 0.5f), D, D);
    lv_obj_set_style_radius(o, LV_RADIUS_CIRCLE, 0);
    if (ring > 0) {
        lv_obj_set_style_border_width(o, (int)(ring * s + 0.5f) < 1 ? 1 : (int)(ring * s + 0.5f), 0);
        lv_obj_set_style_border_color(o, C(col), 0);
        lv_obj_set_style_border_opa(o, opa, 0);
    } else {
        lv_obj_set_style_bg_color(o, C(col), 0);
        lv_obj_set_style_bg_opa(o, opa, 0);
    }
    return o;
}

static lv_obj_t *bar(lv_obj_t *p, float s, float x, float y, float w, float h, uint32_t col, int r = 2, int opa = 255) {
    int W = (int)(w * s + 0.5f), H = (int)(h * s + 0.5f);
    if (W < 1) W = 1;
    if (H < 1) H = 1;
    lv_obj_t *o = box(p, (int)(x * s + 0.5f), (int)(y * s + 0.5f), W, H);
    lv_obj_set_style_radius(o, r, 0);
    lv_obj_set_style_bg_color(o, C(col), 0);
    lv_obj_set_style_bg_opa(o, opa, 0);
    return o;
}

static void openAppCb(lv_event_t *e) { uiOpenApp((int)(intptr_t)lv_event_get_user_data(e)); }

lv_obj_t *appIcon(lv_obj_t *parent, int app, int x, int y, int size) {
    static const uint32_t g1[APP_COUNT] = {0x3A3A3C, 0xFFA63A, 0xFFE259, 0xB59CE8, 0x4FC3F7, 0x3DDC97, 0x6CA8FF, 0xA7ADB8, 0x38BDF8, 0x16A34A};
    static const uint32_t g2[APP_COUNT] = {0x0B0B0D, 0xFF7A00, 0xFF9A3C, 0xFF9BC7, 0x2563EB, 0x059669, 0x6366F1, 0x6B7280, 0x1D4ED8, 0x14532D};
    float s = (float)size;
    lv_obj_t *ic = box(parent, x, y, size, size);
    lv_obj_add_flag(ic, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_set_style_radius(ic, size * 3 / 10, 0);
    lv_obj_set_style_bg_opa(ic, LV_OPA_COVER, 0);
    lv_obj_set_style_bg_color(ic, C(g1[app]), 0);
    lv_obj_set_style_bg_grad_color(ic, C(g2[app]), 0);
    lv_obj_set_style_bg_grad_dir(ic, LV_GRAD_DIR_VER, 0);
    lv_obj_set_style_border_width(ic, 1, 0);
    lv_obj_set_style_border_color(ic, lv_color_white(), 0);
    lv_obj_set_style_border_opa(ic, 90, 0);
    lv_obj_set_style_opa(ic, 190, LV_STATE_PRESSED);
    switch (app) {
    case APP_CLOCK:
        dot(ic, s, .5, .5, .66, 0xF5F5F7);
        bar(ic, s, .47, .26, .06, .26, 0x222222, 2);
        bar(ic, s, .47, .47, .2, .06, 0x222222, 2);
        dot(ic, s, .5, .5, .1, 0xFF7A00);
        break;
    case APP_CALC:
        bar(ic, s, .18, .16, .64, .2, 0xFFFFFF, 3, 235);
        bar(ic, s, .18, .44, .28, .16, 0xFFFFFF, 3);
        bar(ic, s, .54, .44, .28, .16, 0xFFFFFF, 3);
        bar(ic, s, .18, .68, .28, .16, 0xFFFFFF, 3);
        bar(ic, s, .54, .68, .28, .16, 0xFFFFFF, 3);
        break;
    case APP_LIGHT:
        dot(ic, s, .5, .4, .48, 0xFFFFFF);
        bar(ic, s, .38, .6, .24, .1, 0xFFF3C4, 2);
        bar(ic, s, .42, .73, .16, .07, 0xFFF3C4, 2);
        break;
    case APP_DRAW:
        dot(ic, s, .5, .5, .66, 0xFFFFFF);
        dot(ic, s, .38, .4, .14, 0xFF3B30);
        dot(ic, s, .62, .4, .14, 0x0A84FF);
        dot(ic, s, .5, .64, .14, 0x34C759);
        break;
    case APP_BUBBLES:
        dot(ic, s, .38, .58, .44, 0xFFFFFF, .05);
        dot(ic, s, .66, .32, .26, 0xFFFFFF, .045);
        dot(ic, s, .7, .68, .2, 0xFFFFFF, .04);
        dot(ic, s, .3, .5, .07, 0xFFFFFF);
        break;
    case APP_SENSOR:
        dot(ic, s, .5, .5, .3, 0xFFFFFF);
        for (int i = 0; i < 8; i++) {
            float a = i * 0.785398f;
            dot(ic, s, .5 + .33f * sinf(a), .5 - .33f * cosf(a), .075, 0xFFFFFF);
        }
        break;
    case APP_INFO:
        dot(ic, s, .5, .5, .62, 0xFFFFFF, .06);
        dot(ic, s, .5, .34, .09, 0xFFFFFF);
        bar(ic, s, .46, .45, .08, .24, 0xFFFFFF, 2);
        break;
    case APP_AEGIS:
        dot(ic, s, .5, .5, .72, 0xFFFFFF, .08);
        bar(ic, s, .27, .22, .46, .12, 0xFFFFFF, 3);
        bar(ic, s, .27, .22, .12, .48, 0xFFFFFF, 3);
        bar(ic, s, .61, .22, .12, .48, 0xFFFFFF, 3);
        bar(ic, s, .34, .62, .32, .12, 0xFFFFFF, 3);
        break;
    case APP_BROWSER:
        dot(ic, s, .5, .5, .68, 0xFFFFFF, .055);
        bar(ic, s, .18, .47, .64, .06, 0xFFFFFF, 2);
        bar(ic, s, .47, .18, .06, .64, 0xFFFFFF, 2);
        dot(ic, s, .5, .5, .18, 0xFFFFFF);
        break;
    case APP_SETTINGS:
        for (int i = 0; i < 8; i++) {
            float a = i * 0.785398f;
            dot(ic, s, .5 + .31f * sinf(a), .5 - .31f * cosf(a), .13, 0xFFFFFF);
        }
        dot(ic, s, .5, .5, .5, 0xFFFFFF);
        dot(ic, s, .5, .5, .2, 0x6B7280);
        break;
    }
    lv_obj_add_event_cb(ic, openAppCb, LV_EVENT_CLICKED, (void *)(intptr_t)app);
    return ic;
}

// ---------------------------------------------------------------- barra de status
static void statusTick(lv_timer_t *t) {
    lv_obj_t *bar = (lv_obj_t *)t->user_data;
    int h, m, s, wd, md, mo;
    clockNow(h, m, s, wd, md, mo);
    char b[8];
    snprintf(b, sizeof b, "%02d:%02d", h, m);
    lv_label_set_text(lv_obj_get_child(bar, 0), b);
    int lv = 0;
    if (netConnected()) {
        int r = netRssi();
        lv = r > -60 ? 3 : (r > -75 ? 2 : 1);
    }
    for (int i = 0; i < 3; i++) lv_obj_set_style_bg_opa(lv_obj_get_child(bar, 1 + i), i < lv ? 255 : 70, 0);
}

lv_obj_t *statusBar(lv_obj_t *scr, bool dark) {
    uint32_t col = dark ? 0x7A2E55 : 0xFFFFFF;
    lv_obj_t *b = box(scr, 0, 0, 320, 20);
    label(b, "09:41", &font_pt_14, C(col), 14, 1);
    for (int i = 0; i < 3; i++) bar(b, 1, 288 + i * 6, 14 - i * 3 - 0, 4, 4 + i * 3, col, 1);
    // alinha as barrinhas pela base
    for (int i = 0; i < 3; i++) lv_obj_set_y(lv_obj_get_child(b, 1 + i), 16 - (4 + i * 3));
    statusTick(uiTimer(b, statusTick, 1000, b));
    return b;
}

static void pillCb(lv_event_t *) { uiGoHome(); }

lv_obj_t *homePill(lv_obj_t *scr, bool dark) {
    lv_obj_t *hit = box(scr, 90, 210, 140, 30);
    lv_obj_add_flag(hit, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_add_event_cb(hit, pillCb, LV_EVENT_CLICKED, NULL);
    lv_obj_t *p = box(hit, 28, 17, 84, 5);
    lv_obj_set_style_radius(p, 3, 0);
    lv_obj_set_style_bg_color(p, dark ? C(0x7A2E55) : lv_color_white(), 0);
    lv_obj_set_style_bg_opa(p, 210, 0);
    return hit;
}

lv_obj_t *appScreen(const char *title) {
    lv_obj_t *scr = newScreen();
    uiWallpaper(scr);
    statusBar(scr, false);
    if (title) label(scr, title, &font_pt_18, lv_color_white(), 14, 22);
    return scr;
}

// ---------------------------------------------------------------- navegação
static void swapTo(lv_obj_t *n) {
    lv_obj_t *old = lv_scr_act();
    if (freeBlock() > 70000) {
        lv_scr_load_anim(n, LV_SCR_LOAD_ANIM_FADE_ON, 150, 0, true);
    } else {
        lv_scr_load(n);
        lv_obj_del(old);
    }
}

void uiShow(lv_obj_t *scr) { swapTo(scr); }

void uiCloseOverlays() {
    lv_obj_t *top = lv_layer_top();
    for (int i = (int)lv_obj_get_child_cnt(top) - 1; i >= 0; i--) lv_obj_del_async(lv_obj_get_child(top, i));
}

void uiInit() {
    if (bootSplash) { lv_scr_load(buildBoot()); return; }       // 1º: verifica informações, 2º: configuração inicial, 3º: launcher
    if (!S.setupDone) { wizActive = true; wizStep = 0; lv_scr_load(buildWizard(0)); }
    else lv_scr_load(buildHome());
}

void uiGoHome() { uiCloseOverlays(); swapTo(buildHome()); }

void uiOpenApp(int app) {
    uiCloseOverlays();
    lv_obj_t *scr = buildApp(app);
    homePill(scr, false);
    swapTo(scr);
}
