// Os três launchers: Vidro (estilo iOS 27), Cartões e Tsundere (Mei-chan).
#include "dayos.h"

static const char *WD[7] = {"domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado"};
static const char *MON[12] = {"jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez"};

// =================================================================== 1) VIDRO
struct VidroRefs { lv_obj_t *time, *date, *ldrVal, *ldrBar, *dot1, *dot2, *pager; };
static VidroRefs vr;

static void vidroTick(lv_timer_t *) {
    int h, m, s, wd, md, mo;
    bool real = clockNow(h, m, s, wd, md, mo);
    char b[40];
    snprintf(b, sizeof b, "%02d:%02d", h, m);
    lv_label_set_text(vr.time, b);
    snprintf(b, sizeof b, "%s, %d %s%s", WD[wd], md, MON[mo], real ? "" : " *");
    lv_label_set_text(vr.date, b);
    int p = lightPercent();
    snprintf(b, sizeof b, "%d%%", p);
    lv_label_set_text(vr.ldrVal, b);
    lv_bar_set_value(vr.ldrBar, p, LV_ANIM_ON);
}

static void vidroScroll(lv_event_t *) {
    bool second = lv_obj_get_scroll_x(vr.pager) > 120;
    lv_obj_set_style_bg_opa(vr.dot1, second ? 90 : 255, 0);
    lv_obj_set_style_bg_opa(vr.dot2, second ? 255 : 90, 0);
}

static lv_obj_t *buildVidro() {
    lv_obj_t *scr = newScreen();
    uiWallpaper(scr);
    statusBar(scr, false);

    lv_obj_t *pg = lv_obj_create(scr);
    lv_obj_remove_style_all(pg);
    lv_obj_set_pos(pg, 0, 20);
    lv_obj_set_size(pg, 320, 136);
    lv_obj_set_scroll_dir(pg, LV_DIR_HOR);
    lv_obj_set_scroll_snap_x(pg, LV_SCROLL_SNAP_START);
    lv_obj_set_scrollbar_mode(pg, LV_SCROLLBAR_MODE_OFF);
    lv_obj_add_flag(pg, LV_OBJ_FLAG_SCROLL_ONE);
    vr.pager = pg;

    // página 1: widgets
    lv_obj_t *p1 = box(pg, 0, 0, 320, 136);
    lv_obj_add_flag(p1, LV_OBJ_FLAG_SNAPPABLE);
    lv_obj_t *clk = glassPanel(p1, 12, 8, 176, 112, 22);
    vr.date = label(clk, "sábado, 25 dez", &font_pt_14, lv_color_white(), 14, 8);
    vr.time = label(clk, "09:41", &font_big_64, lv_color_white(), 10, 30);
    lv_obj_t *wd = glassPanel(p1, 198, 8, 110, 112, 22);
    label(wd, "Ambiente", &font_pt_14, lv_color_white(), 12, 8);
    vr.ldrVal = label(wd, "0%", &font_pt_28, lv_color_white(), 12, 34);
    vr.ldrBar = lv_bar_create(wd);
    lv_obj_remove_style_all(vr.ldrBar);
    lv_obj_set_pos(vr.ldrBar, 12, 84);
    lv_obj_set_size(vr.ldrBar, 86, 8);
    lv_bar_set_range(vr.ldrBar, 0, 100);
    lv_obj_set_style_radius(vr.ldrBar, LV_RADIUS_CIRCLE, LV_PART_MAIN);
    lv_obj_set_style_bg_opa(vr.ldrBar, 80, LV_PART_MAIN);
    lv_obj_set_style_bg_color(vr.ldrBar, lv_color_white(), LV_PART_MAIN);
    lv_obj_set_style_radius(vr.ldrBar, LV_RADIUS_CIRCLE, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(vr.ldrBar, LV_OPA_COVER, LV_PART_INDICATOR);
    lv_obj_set_style_bg_color(vr.ldrBar, C(0xFFD60A), LV_PART_INDICATOR);

    // página 2: biblioteca de apps
    lv_obj_t *p2 = box(pg, 320, 0, 320, 136);
    lv_obj_add_flag(p2, LV_OBJ_FLAG_SNAPPABLE);
    for (int i = 0; i < APP_COUNT; i++) {
        int cx = 40 + (i % 4) * 80, row = i / 4;
        appIcon(p2, i, cx - 20, 6 + row * 68, 40);
        labelC(p2, APP_NAMES[i], &font_pt_14, lv_color_white(), cx, 48 + row * 68, 80);
    }

    vr.dot1 = box(scr, 150, 158, 6, 6);
    vr.dot2 = box(scr, 164, 158, 6, 6);
    for (lv_obj_t *d : {vr.dot1, vr.dot2}) {
        lv_obj_set_style_radius(d, LV_RADIUS_CIRCLE, 0);
        lv_obj_set_style_bg_color(d, lv_color_white(), 0);
    }
    lv_obj_set_style_bg_opa(vr.dot2, 90, 0);
    lv_obj_set_style_bg_opa(vr.dot1, 255, 0);
    lv_obj_add_event_cb(pg, vidroScroll, LV_EVENT_SCROLL, NULL);

    // dock de vidro
    lv_obj_t *dock = glassPanel(scr, 44, 168, 232, 50, 24);
    static const int dockApps[4] = {APP_CLOCK, APP_LIGHT, APP_DRAW, APP_SETTINGS};
    for (int i = 0; i < 4; i++) appIcon(dock, dockApps[i], 12 + i * 54, 4, 40);

    vidroTick(NULL);
    uiTimer(scr, vidroTick, 1000, NULL);
    homePill(scr, false);
    return scr;
}

// =================================================================== 2) CARTÕES
static int lastCard = 0;
static lv_obj_t *cardCont;

static void cardsScroll(lv_event_t *) {
    lv_obj_t *c = cardCont;
    int sx = lv_obj_get_scroll_x(c);
    uint32_t n = lv_obj_get_child_cnt(c);
    for (uint32_t i = 0; i < n; i++) {
        int center = 85 + (int)i * 170 + 75 - sx;
        int d = abs(center - 160);
        int opa = 255 - d * 85 / 100;
        if (opa < 90) opa = 90;
        lv_obj_set_style_opa(lv_obj_get_child(c, i), opa, 0);
    }
    lastCard = (sx + 85) / 170;
}

static lv_obj_t *buildCartoes() {
    lv_obj_t *scr = newScreen();
    uiWallpaper(scr);
    statusBar(scr, false);
    lv_obj_t *c = lv_obj_create(scr);
    lv_obj_remove_style_all(c);
    lv_obj_set_pos(c, 0, 30);
    lv_obj_set_size(c, 320, 176);
    lv_obj_set_scroll_dir(c, LV_DIR_HOR);
    lv_obj_set_scroll_snap_x(c, LV_SCROLL_SNAP_CENTER);
    lv_obj_set_scrollbar_mode(c, LV_SCROLLBAR_MODE_OFF);
    lv_obj_set_style_pad_left(c, 85, 0);
    lv_obj_set_style_pad_right(c, 85, 0);
    cardCont = c;
    for (int i = 0; i < APP_COUNT; i++) {
        lv_obj_t *card = glassPanel(c, i * 170, 8, 150, 150, 28);
        lv_obj_add_flag(card, LV_OBJ_FLAG_SNAPPABLE);
        lv_obj_add_flag(card, LV_OBJ_FLAG_CLICKABLE);
        lv_obj_add_event_cb(card, [](lv_event_t *e) { uiOpenApp((int)(intptr_t)lv_event_get_user_data(e)); }, LV_EVENT_CLICKED, (void *)(intptr_t)i);
        // ícone grande (o clique do ícone também abre o app)
        appIcon(card, i, 39, 16, 72);
        labelC(card, APP_NAMES[i], &font_pt_b22, lv_color_white(), 75, 104, 140);
    }
    lv_obj_add_event_cb(c, cardsScroll, LV_EVENT_SCROLL, NULL);
    lv_obj_update_layout(c);
    lv_obj_scroll_to_x(c, lastCard * 170, LV_ANIM_OFF);
    cardsScroll(NULL);
    homePill(scr, false);
    return scr;
}

// =================================================================== 3) TSUNDERE - Mei-chan
enum Mood { M_TSUN, M_ANGRY, M_DERE, M_SHY };

struct Mei {
    lv_obj_t *mas;                 // contêiner que treme
    lv_obj_t *eye[2], *iris[2], *hl[2], *happy[2], *brow[2];
    lv_obj_t *mouth, *blush[2], *anger, *drop, *heart[3];
    lv_obj_t *bubbleTxt;
    lv_point_t bp[2][2];
    Mood mood;
    bool blinking;
    int taps;
    uint32_t lastTap;
    char full[96];
    int shown;
};
static Mei M;

static const char *LINES_TSUN[] = {
    "N-não liguei o relógio pra você, tá?! Foi sem querer!",
    "Hmph! Eu só tava aqui por acaso. Por acaso!",
    "Vai abrir algo ou vai ficar me olhando, bobo?",
    "Não fica me encarando assim... baka!",
};
static const char *LINES_ANGRY[] = {
    "Para de cutucar!! Eu não sou brinquedo!",
    "Você é muito sem noção, sabia?!",
};
static const char *LINES_DERE[] = {
    "...Gostei. Só um pouquinho! Não vai se achar!",
    "E-eu até que gosto de você... esquece que eu disse isso!",
};
static const char *LINES_SHY[] = {
    "Ahn?! N-não olha pra mim assim!",
    "Meu rosto tá quente por causa da tela... só isso!",
};

static void speak(const char *t) {
    snprintf(M.full, sizeof M.full, "%s", t);
    M.shown = 0;
}

static void typeTick(lv_timer_t *) {
    int len = (int)strlen(M.full);
    if (M.shown >= len) return;
    do { M.shown++; } while (M.shown < len && ((uint8_t)M.full[M.shown] & 0xC0) == 0x80);
    char b[96];
    memcpy(b, M.full, M.shown);
    b[M.shown] = 0;
    lv_label_set_text(M.bubbleTxt, b);
}

static void setBrow(int i, int ox, int oy, int ix, int iy) {   // ponta de fora e de dentro
    if (i == 0) { M.bp[0][0] = {(lv_coord_t)(50 - ox), (lv_coord_t)oy}; M.bp[0][1] = {(lv_coord_t)(50 + ix), (lv_coord_t)iy}; }
    else        { M.bp[1][0] = {(lv_coord_t)(82 - ix), (lv_coord_t)iy}; M.bp[1][1] = {(lv_coord_t)(82 + ox), (lv_coord_t)oy}; }
    lv_line_set_points(M.brow[i], M.bp[i], 2);
}

static void floatAnim(void *o, int32_t v) { lv_obj_set_y((lv_obj_t *)o, v); }
static void shakeAnim(void *o, int32_t v) { lv_obj_set_x((lv_obj_t *)o, v); }

static void setMood(Mood m) {
    M.mood = m;
    bool happy = m == M_DERE;
    for (int i = 0; i < 2; i++) {
        if (happy) lv_obj_add_flag(M.eye[i], LV_OBJ_FLAG_HIDDEN); else lv_obj_clear_flag(M.eye[i], LV_OBJ_FLAG_HIDDEN);
        if (happy) lv_obj_clear_flag(M.happy[i], LV_OBJ_FLAG_HIDDEN); else lv_obj_add_flag(M.happy[i], LV_OBJ_FLAG_HIDDEN);
        lv_obj_set_height(M.eye[i], m == M_SHY ? 14 : (m == M_ANGRY ? 18 : 24));
        lv_obj_set_y(M.eye[i], 98 - lv_obj_get_height(M.eye[i]) / 2);
        lv_obj_set_x(M.iris[i], m == M_TSUN ? 7 : (m == M_SHY ? 1 : 4));
        lv_obj_set_y(M.hl[i], 2);
        lv_obj_clear_flag(M.eye[i], LV_OBJ_FLAG_CLICKABLE);
    }
    // sobrancelhas
    if (m == M_TSUN)       { setBrow(0, 8, 83, -2, 90); setBrow(1, 8, 83, -2, 90); }
    else if (m == M_ANGRY) { setBrow(0, 9, 79, -3, 91); setBrow(1, 9, 79, -3, 91); }
    else if (m == M_SHY)   { setBrow(0, 8, 92, -2, 86); setBrow(1, 8, 92, -2, 86); }
    else                   { setBrow(0, 8, 84, -2, 83); setBrow(1, 8, 84, -2, 83); }
    for (int i = 0; i < 2; i++) { if (happy) lv_obj_add_flag(M.brow[i], LV_OBJ_FLAG_HIDDEN); else lv_obj_clear_flag(M.brow[i], LV_OBJ_FLAG_HIDDEN); }
    // boca (arco): ∪ sorriso, ∩ bravo, reta = bico
    lv_obj_t *mo = M.mouth;
    if (m == M_DERE)        { lv_obj_set_size(mo, 22, 22); lv_obj_set_pos(mo, 55, 104); lv_arc_set_bg_angles(mo, 20, 160); }
    else if (m == M_ANGRY)  { lv_obj_set_size(mo, 20, 20); lv_obj_set_pos(mo, 56, 116); lv_arc_set_bg_angles(mo, 205, 335); }
    else if (m == M_SHY)    { lv_obj_set_size(mo, 12, 12); lv_obj_set_pos(mo, 60, 110); lv_arc_set_bg_angles(mo, 0, 360); }
    else                    { lv_obj_set_size(mo, 16, 16); lv_obj_set_pos(mo, 58, 111); lv_arc_set_bg_angles(mo, 215, 325); }
    for (int i = 0; i < 2; i++) lv_obj_set_style_bg_opa(M.blush[i], m == M_SHY ? 230 : (m == M_DERE ? 200 : (m == M_ANGRY ? 60 : 120)), 0);
    if (m == M_ANGRY) lv_obj_clear_flag(M.anger, LV_OBJ_FLAG_HIDDEN); else lv_obj_add_flag(M.anger, LV_OBJ_FLAG_HIDDEN);
    if (m == M_SHY) lv_obj_clear_flag(M.drop, LV_OBJ_FLAG_HIDDEN); else lv_obj_add_flag(M.drop, LV_OBJ_FLAG_HIDDEN);
    for (int i = 0; i < 3; i++) {
        lv_anim_del(M.heart[i], floatAnim);
        if (happy) {
            lv_obj_clear_flag(M.heart[i], LV_OBJ_FLAG_HIDDEN);
            lv_anim_t a;
            lv_anim_init(&a);
            lv_anim_set_var(&a, M.heart[i]);
            lv_anim_set_exec_cb(&a, floatAnim);
            lv_anim_set_values(&a, 14 + i * 4, 4 + i * 4);
            lv_anim_set_time(&a, 800 + i * 200);
            lv_anim_set_playback_time(&a, 800 + i * 200);
            lv_anim_set_repeat_count(&a, LV_ANIM_REPEAT_INFINITE);
            lv_anim_start(&a);
        } else lv_obj_add_flag(M.heart[i], LV_OBJ_FLAG_HIDDEN);
    }
    if (m == M_ANGRY) {
        lv_anim_t a;
        lv_anim_init(&a);
        lv_anim_set_var(&a, M.mas);
        lv_anim_set_exec_cb(&a, shakeAnim);
        lv_anim_set_values(&a, 2, 6);
        lv_anim_set_time(&a, 60);
        lv_anim_set_playback_time(&a, 60);
        lv_anim_set_repeat_count(&a, 6);
        lv_anim_start(&a);
    }
    const char **L; int n;
    switch (m) {
    case M_ANGRY: L = LINES_ANGRY; n = 2; break;
    case M_DERE: L = LINES_DERE; n = 2; break;
    case M_SHY: L = LINES_SHY; n = 2; break;
    default: L = LINES_TSUN; n = 4; break;
    }
    speak(L[lv_tick_get() % n]);
}

static void blinkEnd(lv_timer_t *t) {
    lv_timer_del(t);
    M.blinking = false;
    if (M.mood == M_DERE) return;
    for (int i = 0; i < 2; i++) {
        int h = M.mood == M_SHY ? 14 : (M.mood == M_ANGRY ? 18 : 24);
        lv_obj_set_height(M.eye[i], h);
        lv_obj_set_y(M.eye[i], 98 - h / 2);
        lv_obj_clear_flag(M.iris[i], LV_OBJ_FLAG_HIDDEN);
        lv_obj_clear_flag(M.hl[i], LV_OBJ_FLAG_HIDDEN);
    }
}

static void idleTick(lv_timer_t *t) {   // pisca de vez em quando e troca de humor sozinha
    static int n = 0;
    n++;
    if (!M.blinking && M.mood != M_DERE) {
        M.blinking = true;
        for (int i = 0; i < 2; i++) {
            lv_obj_set_height(M.eye[i], 3);
            lv_obj_set_y(M.eye[i], 97);
            lv_obj_add_flag(M.iris[i], LV_OBJ_FLAG_HIDDEN);
            lv_obj_add_flag(M.hl[i], LV_OBJ_FLAG_HIDDEN);
        }
        lv_timer_t *b = lv_timer_create(blinkEnd, 130, NULL);
        lv_timer_set_repeat_count(b, 1);
    }
    lv_timer_set_period(t, 2500 + (lv_tick_get() % 2500));
    if (n % 5 == 0 && M.mood != M_TSUN) setMood(M_TSUN);        // volta a ser marrenta
    else if (n % 7 == 0 && M.mood == M_TSUN) speak(LINES_TSUN[lv_tick_get() % 4]);
}

static void meiTap(lv_event_t *) {
    uint32_t now = lv_tick_get();
    M.taps = (now - M.lastTap < 1800) ? M.taps + 1 : 1;
    M.lastTap = now;
    if (M.taps >= 3) { M.taps = 0; setMood(M_ANGRY); return; }
    Mood next = (Mood)((now / 7) % 3 == 0 ? M_SHY : ((now / 3) % 2 ? M_DERE : M_SHY));
    if (M.mood == M_SHY) next = M_DERE;
    setMood(next);
}

static lv_obj_t *circ(lv_obj_t *p, int cx, int cy, int d, uint32_t col, int opa = 255) {
    lv_obj_t *o = box(p, cx - d / 2, cy - d / 2, d, d);
    lv_obj_set_style_radius(o, LV_RADIUS_CIRCLE, 0);
    lv_obj_set_style_bg_color(o, C(col), 0);
    lv_obj_set_style_bg_opa(o, opa, 0);
    return o;
}

static lv_obj_t *ima(lv_obj_t *p, const lv_img_dsc_t *src, int x, int y, uint32_t col) {
    lv_obj_t *i = lv_img_create(p);
    lv_obj_remove_style_all(i);
    lv_img_set_src(i, src);
    lv_obj_set_pos(i, x, y);
    lv_obj_set_style_img_recolor(i, C(col), 0);
    lv_obj_set_style_img_recolor_opa(i, LV_OPA_COVER, 0);
    lv_obj_clear_flag(i, LV_OBJ_FLAG_CLICKABLE);
    return i;
}

static lv_obj_t *buildTsundere() {
    memset(&M, 0, sizeof M);
    lv_obj_t *scr = newScreen();
    uiWallpaper(scr);                    // sakura: rosa -> lilás
    // véu pastel por cima para o tom ficar clarinho
    lv_obj_t *veil = box(scr, 0, 0, 320, 240);
    lv_obj_set_style_bg_color(veil, C(0xFFEAF2), 0);
    lv_obj_set_style_bg_opa(veil, 205, 0);
    statusBar(scr, true);

    // ---- Mei-chan (coordenadas locais do contêiner 132x184)
    lv_obj_t *mas = box(scr, 2, 26, 132, 184);
    M.mas = mas;
    const uint32_t HAIR = 0x7B4FC9, SKIN = 0xFFE6DA, EYE = 0x3B2A6B, RIB = 0xFF4D6D;
    circ(mas, 66, 80, 100, HAIR);                                // cabelo de trás
    for (int s = 0; s < 2; s++) {                                // maria-chiquinhas
        lv_obj_t *t = box(mas, s ? 102 : 2, 70, 28, 84);
        lv_obj_set_style_radius(t, 14, 0);
        lv_obj_set_style_bg_color(t, C(HAIR), 0);
        lv_obj_set_style_bg_opa(t, LV_OPA_COVER, 0);
        circ(mas, s ? 116 : 16, 72, 12, RIB);
    }
    lv_obj_t *body = box(mas, 38, 122, 56, 60);                  // uniforminho
    lv_obj_set_style_radius(body, 14, 0);
    lv_obj_set_style_bg_color(body, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(body, LV_OPA_COVER, 0);
    lv_obj_t *col = box(mas, 50, 128, 32, 12);
    lv_obj_set_style_radius(col, 5, 0);
    lv_obj_set_style_bg_color(col, C(0xB9A5F0), 0);
    lv_obj_set_style_bg_opa(col, LV_OPA_COVER, 0);
    circ(mas, 66, 142, 12, RIB);
    lv_obj_t *arms = box(mas, 36, 156, 60, 16);                  // braços cruzados
    lv_obj_set_style_radius(arms, 8, 0);
    lv_obj_set_style_bg_color(arms, C(0xEDE7FF), 0);
    lv_obj_set_style_bg_opa(arms, LV_OPA_COVER, 0);
    lv_obj_set_style_border_width(arms, 1, 0);
    lv_obj_set_style_border_color(arms, C(0xC9B8F0), 0);
    circ(mas, 38, 164, 10, SKIN);
    circ(mas, 94, 164, 10, SKIN);
    circ(mas, 66, 86, 84, SKIN);                                 // rosto
    for (int i = 0; i < 3; i++) circ(mas, 46 + i * 20, i == 1 ? 58 : 63, 40, HAIR);   // franja
    circ(mas, 66, 36, 8, HAIR);                                  // ahoge
    for (int s = 0; s < 2; s++) {
        M.blush[s] = box(mas, s ? 84 : 28, 104, 20, 10);
        lv_obj_set_style_radius(M.blush[s], 5, 0);
        lv_obj_set_style_bg_color(M.blush[s], C(0xFF7FA6), 0);
        lv_obj_set_style_bg_opa(M.blush[s], 120, 0);
    }
    for (int s = 0; s < 2; s++) {
        int ex = s ? 82 : 50;
        lv_obj_t *e = box(mas, ex - 8, 86, 16, 24);
        lv_obj_set_style_radius(e, 8, 0);
        lv_obj_set_style_bg_color(e, C(EYE), 0);
        lv_obj_set_style_bg_opa(e, LV_OPA_COVER, 0);
        M.eye[s] = e;
        M.iris[s] = box(e, 4, 8, 8, 12);
        lv_obj_set_style_radius(M.iris[s], 4, 0);
        lv_obj_set_style_bg_color(M.iris[s], C(0x9A86FF), 0);
        lv_obj_set_style_bg_opa(M.iris[s], LV_OPA_COVER, 0);
        M.hl[s] = box(e, 3, 2, 6, 6);
        lv_obj_set_style_radius(M.hl[s], LV_RADIUS_CIRCLE, 0);
        lv_obj_set_style_bg_color(M.hl[s], lv_color_white(), 0);
        lv_obj_set_style_bg_opa(M.hl[s], LV_OPA_COVER, 0);
        // olhinho feliz ^ (arco)
        lv_obj_t *h = lv_arc_create(mas);
        lv_obj_remove_style_all(h);
        lv_obj_clear_flag(h, (lv_obj_flag_t)(LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_SCROLLABLE));
        lv_obj_set_size(h, 20, 20);
        lv_obj_set_pos(h, ex - 10, 94);
        lv_arc_set_bg_angles(h, 200, 340);
        lv_obj_set_style_arc_width(h, 3, LV_PART_MAIN);
        lv_obj_set_style_arc_color(h, C(EYE), LV_PART_MAIN);
        lv_obj_set_style_arc_rounded(h, true, LV_PART_MAIN);
        lv_obj_set_style_arc_opa(h, LV_OPA_TRANSP, LV_PART_INDICATOR);
        lv_obj_set_style_bg_opa(h, LV_OPA_TRANSP, LV_PART_KNOB);
        lv_obj_add_flag(h, LV_OBJ_FLAG_HIDDEN);
        M.happy[s] = h;
        // sobrancelha
        lv_obj_t *br = lv_line_create(mas);
        lv_obj_remove_style_all(br);
        lv_obj_set_style_line_width(br, 3, 0);
        lv_obj_set_style_line_color(br, C(EYE), 0);
        lv_obj_set_style_line_rounded(br, true, 0);
        lv_obj_clear_flag(br, LV_OBJ_FLAG_CLICKABLE);
        M.brow[s] = br;
    }
    lv_obj_t *mo = lv_arc_create(mas);
    lv_obj_remove_style_all(mo);
    lv_obj_clear_flag(mo, (lv_obj_flag_t)(LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_SCROLLABLE));
    lv_obj_set_style_arc_width(mo, 3, LV_PART_MAIN);
    lv_obj_set_style_arc_color(mo, C(0xC2456B), LV_PART_MAIN);
    lv_obj_set_style_arc_rounded(mo, true, LV_PART_MAIN);
    lv_obj_set_style_arc_opa(mo, LV_OPA_TRANSP, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(mo, LV_OPA_TRANSP, LV_PART_KNOB);
    M.mouth = mo;
    M.anger = ima(mas, &img_anger, 100, 38, 0xFF3B30);
    M.drop = ima(mas, &img_drop, 104, 78, 0x5AC8FA);
    static const int hx[3] = {6, 104, 54};
    static const int hy[3] = {20, 14, 6};
    for (int i = 0; i < 3; i++) M.heart[i] = ima(mas, &img_heart, hx[i], hy[i], i == 2 ? 0xFF8FB1 : 0xFF4D8D);
    // área de toque na cabeça
    lv_obj_t *hit = box(mas, 20, 30, 92, 100);
    lv_obj_add_flag(hit, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_add_event_cb(hit, meiTap, LV_EVENT_CLICKED, NULL);

    // ---- balão de fala
    circ(scr, 142, 88, 7, 0xFFFFFF, 230);
    circ(scr, 135, 96, 5, 0xFFFFFF, 230);
    lv_obj_t *bub = box(scr, 150, 22, 164, 62);
    lv_obj_set_style_radius(bub, 16, 0);
    lv_obj_set_style_bg_color(bub, lv_color_white(), 0);
    lv_obj_set_style_bg_opa(bub, 235, 0);
    lv_obj_set_style_border_width(bub, 2, 0);
    lv_obj_set_style_border_color(bub, C(0xFF8FB1), 0);
    M.bubbleTxt = label(bub, "", &font_pt_14, C(0x7A2E55), 10, 6);
    lv_obj_set_width(M.bubbleTxt, 144);
    lv_label_set_long_mode(M.bubbleTxt, LV_LABEL_LONG_WRAP);

    // ---- ícones 4x2
    for (int i = 0; i < APP_COUNT; i++) {
        int cx = 152 + (i % 4) * 44, row = i / 4;
        appIcon(scr, i, cx - 19 + 4, 92 + row * 58, 38);
        labelC(scr, APP_SHORT[i], &font_pt_14, C(0x7A2E55), cx + 4, 131 + row * 58, 52);
    }
    homePill(scr, true);

    setMood(M_TSUN);
    int h, m, s, wd, md, mo2;
    clockNow(h, m, s, wd, md, mo2);
    if (h >= 5 && h < 12) speak("Bom dia... n-não que eu tenha esperado você acordar!");
    else if (h >= 22 || h < 5) speak("Ainda acordado? Vai dormir, bobo!");
    uiTimer(scr, typeTick, 38, NULL);
    uiTimer(scr, idleTick, 3000, NULL);
    return scr;
}

lv_obj_t *buildHome() {
    switch (S.launcher) {
    case 1: return buildCartoes();
    case 2: return buildTsundere();
    default: return buildVidro();
    }
}
