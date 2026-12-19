#!/usr/bin/env python3
"""Gabarito para DESENHAR OS MARCADORES ARUCO À MÃO (uma folha A4 por marcador).

Cada folha tem: uma grade 6x6 em branco (120 mm) com coordenadas A-F / 1-6 para você pintar,
a imagem de referência e a lista das células que devem ficar PRETAS.
Uso: python3 -I make_handdraw.py [pasta_de_saida]
"""
import sys, os
import cv2, numpy as np
from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "../../app/src/main/assets/markers")
os.makedirs(OUT, exist_ok=True)
D = cv2.aruco.getPredefinedDictionary(cv2.aruco.DICT_4X4_50)
DPI = 300
MM = DPI / 25.4
GRID_MM = 120
CELL = round(GRID_MM / 6 * MM)

def font(sz):
    for f in ("DejaVuSans-Bold.ttf", "DejaVuSans.ttf"):
        try: return ImageFont.truetype(f, sz)
        except Exception: pass
    return ImageFont.load_default()

def cells(i):
    img = cv2.aruco.generateImageMarker(D, i, 6 * 20)   # 6x6 módulos, borda inclusa
    return [[1 if img[r * 20 + 10, c * 20 + 10] < 128 else 0 for c in range(6)] for r in range(6)]   # 1 = preto

pages = []
for i, nome in ((0, "ESQUERDO"), (1, "DIREITO")):
    g = cells(i)
    W, H = int(210 * MM), int(297 * MM)
    pg = Image.new("L", (W, H), 255)
    d = ImageDraw.Draw(pg)
    d.text((int(15 * MM), int(10 * MM)), f"Marcador {nome} (id {i}) - desenhar à mão", fill=0, font=font(54))
    d.text((int(15 * MM), int(22 * MM)),
           "Pinte de PRETO (caneta hidrográfica grossa, bem fechado) as células da lista. As outras ficam BRANCAS.",
           fill=60, font=font(30))
    x0, y0 = int(45 * MM), int(48 * MM)          # canto da grade
    # linha de recorte com 15 mm de margem branca
    m = int(15 * MM)
    d.rectangle((x0 - m, y0 - m, x0 + 6 * CELL + m, y0 + 6 * CELL + m), outline=150, width=3)
    for r in range(6):
        for c in range(6):
            box = (x0 + c * CELL, y0 + r * CELL, x0 + (c + 1) * CELL, y0 + (r + 1) * CELL)
            d.rectangle(box, outline=170, width=2)
            d.text((box[0] + 8, box[1] + 4), "ABCDEF"[c] + str(r + 1), fill=150, font=font(26))
    for c in range(6):
        d.text((x0 + c * CELL + CELL // 2 - 12, y0 - int(9 * MM)), "ABCDEF"[c], fill=0, font=font(44))
    for r in range(6):
        d.text((x0 - int(9 * MM), y0 + r * CELL + CELL // 2 - 24), str(r + 1), fill=0, font=font(44))
    # referência pequena
    ref = Image.fromarray(cv2.aruco.generateImageMarker(D, i, int(55 * MM))).convert("L")
    ry = y0 + 6 * CELL + m + int(8 * MM)
    pg.paste(ref, (int(20 * MM), ry))
    pretas = [f"{'ABCDEF'[c]}{r + 1}" for r in range(6) for c in range(6) if g[r][c]]
    brancas = [f"{'ABCDEF'[c]}{r + 1}" for r in range(6) for c in range(6) if not g[r][c]]
    tx = int(85 * MM)
    d.text((tx, ry), "BRANCAS (deixe em branco):", fill=0, font=font(34))
    d.text((tx, ry + int(8 * MM)), "  ".join(brancas), fill=0, font=font(34))
    d.text((tx, ry + int(24 * MM)), "Todo o resto é PRETO, inclusive a borda.", fill=0, font=font(34))
    d.text((tx, ry + int(32 * MM)), "Topo (linha 1) aponta para a FRENTE do Joy-Con.", fill=60, font=font(30))
    d.text((tx, ry + int(39 * MM)), "No app: Config > Rastreio > MARCADOR = 120 mm.", fill=60, font=font(30))
    pages.append(pg)
    pg.save(os.path.join(OUT, f"desenhar_aruco_{i}.png"), dpi=(DPI, DPI))
    print(i, "brancas:", brancas)

pages[0].convert("RGB").save(os.path.join(OUT, "desenhar_a_mao.pdf"), save_all=True,
                              append_images=[p.convert("RGB") for p in pages[1:]], resolution=DPI)
