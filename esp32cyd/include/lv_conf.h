#if 1 /* habilita este arquivo */
#ifndef LV_CONF_H
#define LV_CONF_H

#include <stdint.h>

#define LV_COLOR_DEPTH 16
#define LV_COLOR_16_SWAP 0

/* heap do LVGL = heap do sistema (malloc): evita reservar RAM estática fixa */
#define LV_MEM_CUSTOM 1
#define LV_MEM_CUSTOM_INCLUDE <stdlib.h>
#define LV_MEM_CUSTOM_ALLOC malloc
#define LV_MEM_CUSTOM_FREE free
#define LV_MEM_CUSTOM_REALLOC realloc

#define LV_TICK_CUSTOM 1
#define LV_TICK_CUSTOM_INCLUDE "Arduino.h"
#define LV_TICK_CUSTOM_SYS_TIME_EXPR (millis())

#define LV_DISP_DEF_REFR_PERIOD 25
#define LV_INDEV_DEF_READ_PERIOD 20

#define LV_DRAW_COMPLEX 1
#define LV_SHADOW_CACHE_SIZE 0
#define LV_USE_USER_DATA 1
#define LV_USE_LOG 0

/* fonte padrão e fontes próprias (Montserrat com acentos latinos, geradas com lv_font_conv) */
#define LV_FONT_MONTSERRAT_14 1
#define LV_FONT_CUSTOM_DECLARE LV_FONT_DECLARE(font_pt_14) LV_FONT_DECLARE(font_pt_18) LV_FONT_DECLARE(font_pt_28) LV_FONT_DECLARE(font_pt_b22) LV_FONT_DECLARE(font_big_64)
#define LV_FONT_DEFAULT (&font_pt_14)

#define LV_USE_PERF_MONITOR 0
#define LV_USE_MEM_MONITOR 0

#endif
#endif
