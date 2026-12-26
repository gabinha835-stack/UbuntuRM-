// Ajustes: launcher, vidro, brilho, papel de parede, cores, rotação, toque e Wi-Fi.
#include "dayos.h"

static lv_obj_t *lchip[4], *wchip[4], *wifiLbl, *wallRow;

static void saveEvt(lv_event_t *) { storeSave(); }

static void launcherEvt(lv_event_t *e) {
    S.launcher = (uint8_t)(intptr_t)lv_event_get_user_data(e);
    for (int i = 0; i < 4; i++) chipSet(lchip[i], i == S.launcher);
    storeSave();
    if (S.launcher == 3 && !S.setupDone) { wizActive = true; wizStep = 0; uiShow(buildWizard(0)); return; }
    if (wallRow) { if (uiPink()) lv_obj_add_flag(wallRow, LV_OBJ_FLAG_HIDDEN); else lv_obj_clear_flag(wallRow, LV_OBJ_FLAG_HIDDEN); }
    uiRestyleGlass();
    storeSave();
}
static void glassEvt(lv_event_t *e) {
    S.glass = (uint8_t)lv_slider_get_value(lv_event_get_target(e));
    uiRestyleGlass();
}
static void brightEvt(lv_event_t *e) {
    S.bright = (uint8_t)lv_slider_get_value(lv_event_get_target(e));
    setBacklight(S.bright);
}
static void wallEvt(lv_event_t *e) {
    S.wall = (uint8_t)(intptr_t)lv_event_get_user_data(e);
    for (int i = 0; i < 4; i++) lv_obj_set_style_border_width(wchip[i], i == S.wall ? 3 : 1, 0);
    uiRestyleGlass();
    storeSave();
}
static void invertEvt(lv_event_t *e) {
    S.invert = lv_obj_has_state(lv_event_get_target(e), LV_STATE_CHECKED);
    applyDisplaySettings();
    lv_obj_invalidate(lv_scr_act());
    storeSave();
}
static void flipEvt(lv_event_t *e) {
    S.flip = lv_obj_has_state(lv_event_get_target(e), LV_STATE_CHECKED);
    applyDisplaySettings();
    lv_obj_invalidate(lv_scr_act());
    storeSave();
}
static void calibEvt(lv_event_t *) {
    runTouchCalibration();
    lv_obj_invalidate(lv_scr_act());
}

// ---------------------------------------------------------------- tela de Wi-Fi
static lv_obj_t *taSsid, *taPass, *kb, *wifiStat;

static void taFocus(lv_event_t *e) { lv_keyboard_set_textarea(kb, lv_event_get_target(e)); }
static void wifiBack(lv_event_t *) {
    if (wizActive) uiShow(buildWizard(wizStep)); else uiOpenApp(APP_SETTINGS);
}
static void wifiGo(lv_event_t *) {
    S.ssid = lv_textarea_get_text(taSsid);
    S.pass = lv_textarea_get_text(taPass);
    storeSave();
    netBegin();
    lv_label_set_text(wifiStat, "conectando...");
}
static void wifiTick(lv_timer_t *) { lv_label_set_text(wifiStat, netStatusText().c_str()); }

static void styleTa(lv_obj_t *ta, const char *hint, bool pw) {
    lv_obj_remove_style_all(ta);
    lv_textarea_set_one_line(ta, true);
    lv_textarea_set_placeholder_text(ta, hint);
    lv_textarea_set_password_mode(ta, pw);
    lv_obj_set_size(ta, 300, 32);
    lv_obj_set_style_radius(ta, 10, 0);
    lv_obj_set_style_bg_color(ta, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(ta, 60, 0);
    lv_obj_set_style_text_color(ta, lv_color_white(), 0);
    lv_obj_set_style_text_font(ta, &lv_font_montserrat_14, 0);
    lv_obj_set_style_pad_all(ta, 6, 0);
    lv_obj_set_style_border_width(ta, 1, 0);
    lv_obj_set_style_border_color(ta, lv_color_white(), 0);
    lv_obj_set_style_border_opa(ta, 120, 0);
    lv_obj_set_style_text_color(ta, C(0xC8CCE8), LV_PART_TEXTAREA_PLACEHOLDER);
    lv_obj_set_style_bg_opa(ta, LV_OPA_COVER, LV_PART_CURSOR);
    lv_obj_set_style_bg_color(ta, lv_color_white(), LV_PART_CURSOR);
    lv_obj_set_style_width(ta, 2, LV_PART_CURSOR);
    lv_obj_add_event_cb(ta, taFocus, LV_EVENT_FOCUSED, NULL);
    lv_obj_add_event_cb(ta, taFocus, LV_EVENT_CLICKED, NULL);
}

static lv_obj_t *buildWifi() {
    lv_obj_t *scr = newScreen();
    uiWallpaper(scr);
    statusBar(scr, false);
    taSsid = lv_textarea_create(scr);
    styleTa(taSsid, "Nome da rede (SSID)", false);
    lv_obj_set_pos(taSsid, 10, 22);
    lv_textarea_set_text(taSsid, S.ssid.c_str());
    taPass = lv_textarea_create(scr);
    styleTa(taPass, "Senha", true);
    lv_obj_set_pos(taPass, 10, 58);
    lv_textarea_set_text(taPass, S.pass.c_str());
    wifiStat = label(scr, netStatusText().c_str(), &font_pt_14, lv_color_white(), 10, 94);
    chip(scr, "Conectar", 220, 90, 90, 26, wifiGo, NULL);
    chip(scr, "Voltar", 120, 90, 90, 26, wifiBack, NULL);
    kb = lv_keyboard_create(scr);
    lv_obj_remove_style_all(kb);
    lv_obj_set_size(kb, 320, 118);
    lv_obj_set_pos(kb, 0, 122);
    lv_obj_set_style_bg_color(kb, C(0x10142A), 0);
    lv_obj_set_style_bg_opa(kb, 200, 0);
    lv_obj_set_style_pad_all(kb, 3, 0);
    lv_obj_set_style_pad_gap(kb, 3, 0);
    lv_obj_set_style_text_font(kb, &lv_font_montserrat_14, LV_PART_ITEMS);
    lv_obj_set_style_text_color(kb, lv_color_white(), LV_PART_ITEMS);
    lv_obj_set_style_radius(kb, 6, LV_PART_ITEMS);
    lv_obj_set_style_bg_opa(kb, LV_OPA_COVER, LV_PART_ITEMS);
    lv_obj_set_style_bg_color(kb, C(0x3A4060), LV_PART_ITEMS);
    lv_obj_set_style_bg_color(kb, C(0x6070C8), (lv_style_selector_t)(LV_PART_ITEMS | LV_STATE_PRESSED));
    lv_keyboard_set_textarea(kb, taSsid);
    uiTimer(scr, wifiTick, 1000, NULL);
    return scr;
}
void uiOpenWifi() { uiShow(buildWifi()); }
static void wifiOpen(lv_event_t *) { uiOpenWifi(); }
static void redoSetup(lv_event_t *) { S.setupDone = false; S.launcher = 3; storeSave(); wizActive = true; wizStep = 0; uiShow(buildWizard(0)); }

// ---------------------------------------------------------------- tela principal
static lv_obj_t *row(lv_obj_t *p, int y, int h) { return glassPanel(p, 10, y, 300, h, 16, false); }

lv_obj_t *buildSettings() {
    lv_obj_t *scr = appScreen("Ajustes");
    lv_obj_t *list = lv_obj_create(scr);
    lv_obj_remove_style_all(list);
    lv_obj_set_pos(list, 0, 46);
    lv_obj_set_size(list, 320, 162);
    lv_obj_set_scroll_dir(list, LV_DIR_VER);
    lv_obj_set_scrollbar_mode(list, LV_SCROLLBAR_MODE_OFF);
    int y = 0;

    lv_obj_t *r = row(list, y, 58);
    label(r, "Launcher", &font_pt_14, lv_color_white(), 12, 5);
    static const char *ln[4] = {"Vidro", "Cartões", "Tsundere", "One UI"};
    for (int i = 0; i < 4; i++) {
        lchip[i] = chip(r, ln[i], 6 + i * 73, 26, 70, 26, launcherEvt, (void *)(intptr_t)i);
        chipSet(lchip[i], i == S.launcher);
    }
    y += 64;

    r = row(list, y, 66);
    label(r, "Transparência do vidro", &font_pt_14, lv_color_white(), 12, 5);
    lv_obj_t *sl = lv_slider_create(r);
    styleSlider(sl, 0xFFFFFF);
    lv_obj_set_pos(sl, 16, 34);
    lv_obj_set_size(sl, 268, 8);
    lv_slider_set_range(sl, 0, 100);
    lv_slider_set_value(sl, S.glass, LV_ANIM_OFF);
    lv_obj_add_event_cb(sl, glassEvt, LV_EVENT_VALUE_CHANGED, NULL);
    lv_obj_add_event_cb(sl, saveEvt, LV_EVENT_RELEASED, NULL);
    label(r, "cristalino", &font_pt_14, C(0xD8DCF5), 12, 42);
    lv_obj_t *fl = label(r, "fosco", &font_pt_14, C(0xD8DCF5), 0, 42);
    lv_obj_align(fl, LV_ALIGN_TOP_RIGHT, -12, 42);
    y += 72;

    r = row(list, y, 46);
    label(r, "Brilho", &font_pt_14, lv_color_white(), 12, 12);
    sl = lv_slider_create(r);
    styleSlider(sl, 0xFFD60A);
    lv_obj_set_pos(sl, 80, 19);
    lv_obj_set_size(sl, 204, 8);
    lv_slider_set_range(sl, 5, 100);
    lv_slider_set_value(sl, S.bright, LV_ANIM_OFF);
    lv_obj_add_event_cb(sl, brightEvt, LV_EVENT_VALUE_CHANGED, NULL);
    lv_obj_add_event_cb(sl, saveEvt, LV_EVENT_RELEASED, NULL);
    y += 52;

    wallRow = r = row(list, y, 56);
    label(r, "Papel de parede", &font_pt_14, lv_color_white(), 12, 5);
    for (int i = 0; i < 4; i++) {
        lv_obj_t *c = box(r, 14 + i * 60, 24, 48, 26);
        lv_obj_add_flag(c, LV_OBJ_FLAG_CLICKABLE);
        lv_obj_set_style_radius(c, 13, 0);
        lv_obj_set_style_bg_opa(c, LV_OPA_COVER, 0);
        lv_obj_set_style_bg_color(c, C(WALLS[i].top == 0xFF9EC4 ? 0xFF9EC4 : WALLS[i].b1), 0);
        lv_obj_set_style_bg_grad_color(c, C(WALLS[i].bot == 0xB57BE8 ? 0xB57BE8 : WALLS[i].b2), 0);
        lv_obj_set_style_bg_grad_dir(c, LV_GRAD_DIR_HOR, 0);
        lv_obj_set_style_border_color(c, lv_color_white(), 0);
        lv_obj_set_style_border_width(c, i == S.wall ? 3 : 1, 0);
        lv_obj_add_event_cb(c, wallEvt, LV_EVENT_CLICKED, (void *)(intptr_t)i);
        wchip[i] = c;
    }
    if (uiPink()) lv_obj_add_flag(wallRow, LV_OBJ_FLAG_HIDDEN);
    y += 62;

    struct Sw { const char *t; bool on; lv_event_cb_t cb; };
    Sw sws[2] = {{"Inverter cores da tela", S.invert, invertEvt}, {"Girar tela 180°", S.flip, flipEvt}};
    for (auto &s : sws) {
        r = row(list, y, 38);
        label(r, s.t, &font_pt_14, lv_color_white(), 12, 9);
        lv_obj_t *sw = lv_switch_create(r);
        styleSwitch(sw);
        lv_obj_set_pos(sw, 244, 7);
        if (s.on) lv_obj_add_state(sw, LV_STATE_CHECKED);
        lv_obj_add_event_cb(sw, s.cb, LV_EVENT_VALUE_CHANGED, NULL);
        y += 44;
    }

    r = row(list, y, 38);
    label(r, "Toque da tela", &font_pt_14, lv_color_white(), 12, 9);
    chip(r, "Calibrar", 196, 5, 94, 28, calibEvt, NULL);
    y += 44;

    r = row(list, y, 38);
    label(r, "Configuração inicial", &font_pt_14, lv_color_white(), 12, 9);
    chip(r, "Refazer", 196, 5, 94, 28, redoSetup, NULL);
    y += 44;

    r = row(list, y, 56);
    label(r, "Wi-Fi", &font_pt_14, lv_color_white(), 12, 5);
    wifiLbl = label(r, netStatusText().c_str(), &font_pt_14, C(0xD8DCF5), 12, 31);
    lv_obj_set_width(wifiLbl, 190);
    lv_label_set_long_mode(wifiLbl, LV_LABEL_LONG_DOT);
    chip(r, "Configurar", 204, 14, 86, 28, wifiOpen, NULL);
    y += 62;
    box(list, 0, y, 10, 6);
    return scr;
}
