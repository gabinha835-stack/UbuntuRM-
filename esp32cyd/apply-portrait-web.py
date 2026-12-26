from pathlib import Path

root = Path("esp32cyd")

def replace(path, old, new, count=1):
    p = root / path
    s = p.read_text()
    if old not in s:
        raise SystemExit(f"Não encontrei o trecho esperado em {p}: {old!r}")
    p.write_text(s.replace(old, new, count))

# Moldura e framebuffer do navegador em proporção vertical 9:16.
replace("web/shell.html",
        "canvas{display:block;width:min(92vw,640px);aspect-ratio:4/3;",
        "canvas{display:block;height:min(72vh,640px);width:auto;aspect-ratio:9/16;")
replace("web/shell.html", 'id="c" width="320" height="240"', 'id="c" width="320" height="569"')
replace("web/shell.html", "createImageData(320,240)", "createImageData(320,569)")
replace("web/shell.html", "Math.min(239,(e.clientY-r.top)*240/r.height)", "Math.min(568,(e.clientY-r.top)*569/r.height)")

# A resolução lógica do LVGL e o buffer WebAssembly acompanham a tela 9:16.
replace("web/web.cpp", "Tela: 320x240 simulada", "Tela: 320x569 (9:16) simulada")
replace("web/web.cpp", "static uint32_t rgba[320 * 240];", "static uint32_t rgba[320 * 569];")
replace("web/web.cpp", "$0 + 307200", "$0 + 728320")
replace("web/web.cpp", "dd.hor_res = 320; dd.ver_res = 240;", "dd.hor_res = 320; dd.ver_res = 569;")

# Telas e camadas de tela cheia usam a nova altura; indicador Home vai para baixo.
replace("src/ui_core.cpp", "lv_obj_set_size(s, 320, 240);", "lv_obj_set_size(s, 320, 569);")
replace("src/ui_core.cpp", "box(scr, 90, 210, 140, 30)", "box(scr, 90, 539, 140, 30)")
replace("src/launchers.cpp", "box(scr, 0, 0, 320, 240)", "box(scr, 0, 0, 320, 569)")
replace("src/launchers.cpp", "box(lv_layer_top(), 0, 0, 320, 240)", "box(lv_layer_top(), 0, 0, 320, 569)")
replace("src/apps.cpp", "box(lv_layer_top(), 0, 0, 320, 240)", "box(lv_layer_top(), 0, 0, 320, 569)")
print("Tela web configurada para 9:16 (320x569).")
