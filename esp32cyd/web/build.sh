#!/bin/bash
# Compila o DayOS para WebAssembly (usado pelo CI; precisa do emsdk e do LVGL em $LVGL).
set -e
cd "$(dirname "$0")/.."
LVGL=${LVGL:-/tmp/lvgl}
mkdir -p web/obj web/out
INC="-Iweb/stub -Iinclude -Isrc -I$LVGL -DLV_CONF_INCLUDE_SIMPLE -DDAYOS_DRIVER=\"WEB\""
CORE=$(find $LVGL/src -name '*.c' | grep -v -E "/(sdl|gpu|extra/libs|others)/"; find $LVGL/src/extra -maxdepth 3 -name '*.c' | grep -E "widgets|themes|layouts")
for f in $CORE src/font_*.c src/assets.c; do emcc -c -O2 $INC $f -o web/obj/$(echo $f | md5sum | cut -c1-12).o & done; wait
for f in src/ui_core.cpp src/launchers.cpp src/apps.cpp src/settings.cpp src/wizard.cpp web/web.cpp; do em++ -c -O2 -std=gnu++17 $INC $f -o web/obj/$(basename $f).o & done; wait
em++ web/obj/*.o -O2 -o web/out/dayos-web.html --shell-file web/shell.html \
  -sSINGLE_FILE=1 -sALLOW_MEMORY_GROWTH=1 -sINITIAL_MEMORY=33554432 -sEXPORTED_FUNCTIONS=_main,_web_pointer,_web_boot
ls -l web/out
