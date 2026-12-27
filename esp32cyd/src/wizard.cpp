// Configuração inicial estilo One UI: Olá > Wi-Fi > Conta > Digital > Pronto.
// Conta e digital são só VISUAIS: nada é pedido, enviado ou guardado, e a placa não tem leitor de digital.
#include "dayos.h"

bool wizActive = false;
int wizStep = 0;

#define W_BG 0xF2F4F9
#define W_TXT 0x14171F
#define W_SUB 0x6B7280
#define W_ACC 0x3E91FF
#define W_STEPS 5

static lv_obj_t *wbtn(lv_obj_t *p, const char *t, int x, int y, int w, int h, lv_event_cb_t cb, bool filled) {
    lv_obj_t *b = box(p, x, y, w, h);
    lv_obj_add_flag(b, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_set_style_radius(b, h / 2, 0);
    if (filled) {
        lv_obj_set_style_bg_color(b, C(W_ACC), 0);
        lv_obj_set_style_bg_opa(b, LV_OPA_COVER, 0);
        lv_obj_set_style_bg_opa(b, 200, LV_STATE_PRESSED);
    } else {
        lv_obj_set_style_border_width(b, 1, 0);
        lv_obj_set_style_border_color(b, C(W_ACC), 0);
        lv_obj_set_style_bg_color(b, C(W_ACC), LV_STATE_PRESSED);
        lv_obj_set_style_bg_opa(b, 40, LV_STATE_PRESSED);
    }
    lv_obj_t *l = labelC(b, t, &font_pt_14, filled ? lv_color_white() : C(W_ACC), w / 2, (h - 17) / 2, w);
    (void)l;
    lv_obj_add_event_cb(b, cb, LV_EVENT_CLICKED, NULL);
    return b;
}

bool bootSplash = true;
lv_obj_t *buildBoot();
static lv_obj_t *buildCheck(const char *what, int ms, int next);
static void goStep(int s) { wizStep = s; uiShow(buildWizard(s)); }
static void nextEvt(lv_event_t *) {
    static const char *what[W_STEPS] = {"Preparando", "Verificando a conexão", "Verificando a conta", "Verificando a digital", "Finalizando a configuração"};
    if (wizStep == 0) { goStep(1); return; }
    uiShow(buildCheck(what[wizStep], wizStep >= W_STEPS - 1 ? 3000 : 2000, wizStep + 1));
}
static void prevEvt(lv_event_t *) { if (wizStep > 0) goStep(wizStep - 1); }
static void wifiBtn(lv_event_t *) { uiOpenWifi(); }

// ------------------------------------------------------------ passo 2: conta (de mentirinha)
static lv_obj_t *accBar, *accAvatar, *accName, *accBtn, *accNote;
static void barAnim(void *o, int32_t v) { lv_bar_set_value((lv_obj_t *)o, v, LV_ANIM_OFF); }
static void accDone(lv_anim_t *) {
    lv_obj_set_style_bg_color(accAvatar, C(0x6C5CE7), 0);
    lv_label_set_text(accName, "Visitante\nconvidado@dayos");
    lv_obj_add_flag(accBar, LV_OBJ_FLAG_HIDDEN);
    lv_label_set_text(accNote, "Conta de demonstração adicionada (só visual)");
}
static void accAdd(lv_event_t *) {
    lv_obj_add_flag(accBtn, LV_OBJ_FLAG_HIDDEN);
    lv_obj_clear_flag(accBar, LV_OBJ_FLAG_HIDDEN);
    lv_label_set_text(accName, "Entrando...");
    lv_anim_t a;
    lv_anim_init(&a);
    lv_anim_set_var(&a, accBar);
    lv_anim_set_exec_cb(&a, barAnim);
    lv_anim_set_values(&a, 0, 100);
    lv_anim_set_time(&a, 1500);
    lv_anim_set_ready_cb(&a, accDone);
    lv_anim_start(&a);
}

// ------------------------------------------------------------ passo 3: digital (cosmético)
#define NRING 6
static lv_obj_t *ring[NRING], *fpHint, *fpHit;
static int fpProg;
static bool fpDone;

static void fpPaint() {
    int lit = fpDone ? NRING : fpProg * NRING / 100;
    for (int i = 0; i < NRING; i++) {
        lv_obj_set_style_arc_color(ring[i], i < lit ? C(W_ACC) : C(0xB8BECC), LV_PART_MAIN);
    }
}
static void fpTick(lv_timer_t *) {
    if (fpDone) return;
    if (lv_obj_has_state(fpHit, LV_STATE_PRESSED)) {
        fpProg += 4;
        if (fpProg >= 100) {
            fpProg = 100; fpDone = true;
            lv_label_set_text(fpHint, "Digital adicionada (só visual)");
            lv_obj_set_style_text_color(fpHint, C(0x1FA463), 0);
        } else lv_label_set_text(fpHint, "Continue segurando...");
    } else if (fpProg > 0) {
        fpProg -= 6;
        if (fpProg < 0) fpProg = 0;
        if (fpProg == 0) lv_label_set_text(fpHint, "Toque e segure o sensor");
    }
    fpPaint();
}

static lv_obj_t *arcRing(lv_obj_t *p, int cx, int cy, int d, int a0, int a1) {
    lv_obj_t *a = lv_arc_create(p);
    lv_obj_remove_style_all(a);
    lv_obj_clear_flag(a, (lv_obj_flag_t)(LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_SCROLLABLE));
    lv_obj_set_size(a, d, d);
    lv_obj_set_pos(a, cx - d / 2, cy - d / 2);
    lv_arc_set_bg_angles(a, a0, a1);
    lv_obj_set_style_arc_width(a, 3, LV_PART_MAIN);
    lv_obj_set_style_arc_color(a, C(0xB8BECC), LV_PART_MAIN);
    lv_obj_set_style_arc_rounded(a, true, LV_PART_MAIN);
    lv_obj_set_style_arc_opa(a, LV_OPA_TRANSP, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(a, LV_OPA_TRANSP, LV_PART_KNOB);
    return a;
}

static lv_obj_t *dotc(lv_obj_t *p, int cx, int cy, int d, uint32_t col, int opa = 255) {
    lv_obj_t *o = box(p, cx - d / 2, cy - d / 2, d, d);
    lv_obj_set_style_radius(o, LV_RADIUS_CIRCLE, 0);
    lv_obj_set_style_bg_color(o, C(col), 0);
    lv_obj_set_style_bg_opa(o, opa, 0);
    return o;
}

static const lv_point_t chk[3] = {{16, 36}, {30, 50}, {56, 22}};

lv_obj_t *buildWizard(int step) {
    wizStep = step;
    lv_obj_t *scr = newScreen();
    lv_obj_set_style_bg_color(scr, C(W_BG), 0);
    // indicador de passos
    for (int i = 0; i < W_STEPS; i++) {
        lv_obj_t *d = box(scr, 160 - (W_STEPS * 14) / 2 + i * 14, 12, i == step ? 14 : 6, 6);
        lv_obj_set_style_radius(d, 3, 0);
        lv_obj_set_style_bg_color(d, i == step ? C(W_ACC) : C(0xC5CAD6), 0);
        lv_obj_set_style_bg_opa(d, LV_OPA_COVER, 0);
        if (i > step) lv_obj_set_x(d, lv_obj_get_x(d) + 8);
    }
    static const char *titles[W_STEPS] = {"Olá!", "Wi-Fi", "Conta Google", "Impressão digital", "Tudo pronto"};
    static const char *subs[W_STEPS] = {"Vamos configurar o seu DayOS em poucos passos.",
                                        "Conecte-se à internet para a hora certa de Brasília.",
                                        "Demonstração visual. Nada é pedido, enviado ou salvo.",
                                        "Demonstração visual. A placa não tem leitor de digital.",
                                        "O launcher estilo One UI 9 está pronto."};
    label(scr, titles[step], &font_pt_b22, C(W_TXT), 18, 28);
    lv_obj_t *sub = label(scr, subs[step], &font_pt_14, C(W_SUB), 18, 58);
    lv_obj_set_width(sub, 284);

    if (step > 0) wbtn(scr, "Anterior", 14, 196, 96, 34, prevEvt, false);
    wbtn(scr, step == W_STEPS - 1 ? "Começar" : "Próximo", 210, 196, 96, 34, nextEvt, true);

    switch (step) {
    case 0:
        dotc(scr, 132, 156, 64, 0x3E91FF, 190);
        dotc(scr, 166, 156, 64, 0xA855F7, 170);
        dotc(scr, 149, 130, 64, 0xFF6FA8, 160);
        break;
    case 1: {
        // símbolo de Wi-Fi com três arcos
        for (int i = 0; i < 3; i++) {
            lv_obj_t *a = arcRing(scr, 70, 150, 36 + i * 28, 225, 315);
            lv_obj_set_style_arc_color(a, C(W_ACC), LV_PART_MAIN);
            lv_obj_set_style_arc_width(a, 5, LV_PART_MAIN);
        }
        dotc(scr, 70, 150, 10, W_ACC);
        lv_obj_t *st = label(scr, netStatusText().c_str(), &font_pt_14, C(W_TXT), 130, 112);
        lv_obj_set_width(st, 175);
        wbtn(scr, "Configurar Wi-Fi", 130, 148, 150, 32, wifiBtn, false);
        break;
    }
    case 2: {
        accAvatar = dotc(scr, 62, 140, 64, 0xB8BECC);
        dotc(accAvatar, 32, 24, 20, 0xFFFFFF);
        lv_obj_t *sh = box(accAvatar, 14, 38, 36, 30);
        lv_obj_set_style_radius(sh, 16, 0);
        lv_obj_set_style_bg_color(sh, lv_color_white(), 0);
        lv_obj_set_style_bg_opa(sh, LV_OPA_COVER, 0);
        accName = label(scr, "Nenhuma conta", &font_pt_18, C(W_TXT), 110, 118);
        accNote = label(scr, "", &font_pt_14, C(W_SUB), 18, 176);
        accBar = lv_bar_create(scr);
        lv_obj_remove_style_all(accBar);
        lv_obj_set_pos(accBar, 110, 154);
        lv_obj_set_size(accBar, 190, 6);
        lv_bar_set_range(accBar, 0, 100);
        lv_obj_set_style_radius(accBar, 3, LV_PART_MAIN);
        lv_obj_set_style_bg_opa(accBar, LV_OPA_COVER, LV_PART_MAIN);
        lv_obj_set_style_bg_color(accBar, C(0xD7DBE5), LV_PART_MAIN);
        lv_obj_set_style_radius(accBar, 3, LV_PART_INDICATOR);
        lv_obj_set_style_bg_opa(accBar, LV_OPA_COVER, LV_PART_INDICATOR);
        lv_obj_set_style_bg_color(accBar, C(W_ACC), LV_PART_INDICATOR);
        lv_obj_add_flag(accBar, LV_OBJ_FLAG_HIDDEN);
        accBtn = wbtn(scr, "Adicionar conta", 110, 148, 150, 32, accAdd, false);
        break;
    }
    case 3: {
        fpProg = 0; fpDone = false;
        // impressão digital desenhada com arcos concêntricos
        static const int ang[NRING][2] = {{200, 340}, {170, 20}, {215, 330}, {150, 40}, {190, 350}, {120, 70}};
        for (int i = 0; i < NRING; i++) ring[i] = arcRing(scr, 160, 136, 14 + i * 12, ang[i][0], ang[i][1]);
        fpHint = labelC(scr, "Toque e segure o sensor", &font_pt_14, C(W_SUB), 160, 174, 240);
        fpHit = box(scr, 110, 96, 100, 80);
        lv_obj_add_flag(fpHit, LV_OBJ_FLAG_CLICKABLE);
        uiTimer(scr, fpTick, 40, NULL);
        fpPaint();
        break;
    }
    default: {
        lv_obj_t *c = dotc(scr, 160, 128, 76, 0x1FA463);
        lv_obj_t *ln = lv_line_create(c);
        lv_obj_remove_style_all(ln);
        lv_line_set_points(ln, chk, 3);
        lv_obj_set_pos(ln, 0, -2);
        lv_obj_set_style_line_width(ln, 6, 0);
        lv_obj_set_style_line_color(ln, lv_color_white(), 0);
        lv_obj_set_style_line_rounded(ln, true, 0);
        break;
    }
    }
    return scr;
}

// ------------------------------------------------------------ esperas "verificando informações"
static void spin(void *o, int32_t v) { lv_arc_set_rotation((lv_obj_t *)o, v); }
static lv_obj_t *spinner(lv_obj_t *scr, int cx, int cy, uint32_t col) {
    lv_obj_t *a = arcRing(scr, cx, cy, 44, 0, 100);
    lv_obj_set_style_arc_color(a, C(col), LV_PART_MAIN);
    lv_obj_set_style_arc_width(a, 5, LV_PART_MAIN);
    lv_anim_t an;
    lv_anim_init(&an);
    lv_anim_set_var(&an, a);
    lv_anim_set_exec_cb(&an, spin);
    lv_anim_set_values(&an, 0, 360);
    lv_anim_set_time(&an, 900);
    lv_anim_set_repeat_count(&an, LV_ANIM_REPEAT_INFINITE);
    lv_anim_start(&an);
    return a;
}

static void checkDone(lv_timer_t *t) {
    lv_timer_pause(t);
    int next = (int)(intptr_t)t->user_data;
    if (next >= W_STEPS) {                 // terminou a configuração
        S.setupDone = true;
        storeSave();
        wizActive = false;
        uiGoHome();
    } else goStep(next);
}

static lv_obj_t *buildCheck(const char *what, int ms, int next) {
    lv_obj_t *scr = newScreen();
    lv_obj_set_style_bg_color(scr, C(W_BG), 0);
    spinner(scr, 160, 96, W_ACC);
    char b[48];
    snprintf(b, sizeof b, "%s...", what);
    labelC(scr, b, &font_pt_18, C(W_TXT), 160, 138, 300);
    labelC(scr, "Só um instante", &font_pt_14, C(W_SUB), 160, 164, 300);
    uiTimer(scr, checkDone, ms, (void *)(intptr_t)next);
    return scr;
}

// ------------------------------------------------------------ inicialização: verifica informações do sistema
static lv_obj_t *bootLines[4];
static int bootShown;

static void bootTick(lv_timer_t *t) {
    if (bootShown < 4) {
        lv_obj_clear_flag(bootLines[bootShown], LV_OBJ_FLAG_HIDDEN);
        bootShown++;
        if (bootShown == 4) lv_timer_set_period(t, 700);
        return;
    }
    lv_timer_pause(t);
    if (!S.setupDone) { wizActive = true; wizStep = 0; uiShow(buildWizard(0)); }   // configuração vem antes de tudo
    else uiGoHome();
}

lv_obj_t *buildBoot() {
    lv_obj_t *scr = newScreen();
    lv_obj_set_style_bg_color(scr, C(0x0B0E1A), 0);
    spinner(scr, 160, 40, 0x3E91FF);
    labelC(scr, "Verificando informações...", &font_pt_18, lv_color_white(), 160, 74, 300);
    char b[64];
    int h, m, s, wd, md, mo;
    clockNow(h, m, s, wd, md, mo);
    String l[4];
    snprintf(b, sizeof b, "Memória: %u KB livres", (unsigned)(freeBlock() / 1024));
    l[0] = b;
    l[1] = String("Tela: ") + DAYOS_DRIVER + " 320x240";
    l[2] = String("Wi-Fi: ") + netStatusText();
    snprintf(b, sizeof b, "Hora: %02d:%02d", h, m);
    l[3] = b;
    for (int i = 0; i < 4; i++) {
        lv_obj_t *row = box(scr, 40, 110 + i * 24, 260, 20);
        dotc(row, 6, 10, 8, 0x1FA463);
        lv_obj_t *t = label(row, l[i].c_str(), &font_pt_14, C(0xC9CEE6), 20, 1);
        lv_obj_set_width(t, 240);
        lv_label_set_long_mode(t, LV_LABEL_LONG_DOT);
        lv_obj_add_flag(row, LV_OBJ_FLAG_HIDDEN);
        bootLines[i] = row;
    }
    bootShown = 0;
    uiTimer(scr, bootTick, 560, NULL);
    return scr;
}
