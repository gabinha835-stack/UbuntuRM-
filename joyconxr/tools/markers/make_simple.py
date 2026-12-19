#!/usr/bin/env python3
"""Marcador SIMPLES (quadrado de borda grossa + 1 ou 2 bolinhas) para desenhar à mão ou imprimir.
  1 bolinha = Joy-Con esquerdo, 2 bolinhas = direito. As bolinhas ficam no TOPO (frente do controle).
Saída: marcador_simples_gabarito.png/.pdf (guias cinza para pintar) e marcador_simples_impressao.png (preto sólido).
"""
import sys, os
from PIL import Image, ImageDraw, ImageFont
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "../../app/src/main/assets/markers")
os.makedirs(OUT, exist_ok=True)
DPI = 300; MM = DPI / 25.4
S_MM = 100                      # lado externo do quadrado
T = 0.14                        # espessura da borda (fração do lado)
R = 0.085                       # raio das bolinhas
DOTS = {1: [(0.0, 0.20)], 2: [(-0.16, 0.20), (0.16, 0.20)]}   # (x, y) em frações do lado, y para cima

def font(sz):
    for f in ("DejaVuSans-Bold.ttf", "DejaVuSans.ttf"):
        try: return ImageFont.truetype(f, sz)
        except Exception: pass
    return ImageFont.load_default()

def draw_marker(d, x0, y0, side, n, solid):
    g = 170
    box = (x0, y0, x0 + side, y0 + side)
    t = round(T * side)
    inner = (x0 + t, y0 + t, x0 + side - t, y0 + side - t)
    cx, cy = x0 + side / 2, y0 + side / 2
    if solid:
        d.rectangle(box, fill=0); d.rectangle(inner, fill=255)
        for (dx, dy) in DOTS[n]:
            r = R * side; px, py = cx + dx * side, cy - dy * side
            d.ellipse((px - r, py - r, px + r, py + r), fill=0)
    else:
        d.rectangle(box, outline=g, width=3); d.rectangle(inner, outline=g, width=3)
        d.text((x0 + t + 10, y0 + 8), "PINTE A FAIXA E AS BOLINHAS DE PRETO", fill=g, font=font(26))
        for (dx, dy) in DOTS[n]:
            r = R * side; px, py = cx + dx * side, cy - dy * side
            d.ellipse((px - r, py - r, px + r, py + r), outline=g, width=3)

def sheet(solid):
    W, H = int(210 * MM), int(297 * MM)
    im = Image.new("L", (W, H), 255); d = ImageDraw.Draw(im)
    d.text((int(15 * MM), int(8 * MM)), "Marcador simples" + (" (impressão)" if solid else " (desenhar à mão)"), fill=0, font=font(52))
    d.text((int(15 * MM), int(19 * MM)),
           "Quadrado externo = 100 mm. Bolinhas no TOPO = frente do Joy-Con. O app usa o quadrado BRANCO de dentro: a borda e as bolinhas precisam ser mais escuras que o papel.",
           fill=60, font=font(26))
    side = round(S_MM * MM)
    y = int(32 * MM)
    for n, nome in ((1, "ESQUERDO = 1 bolinha"), (2, "DIREITO = 2 bolinhas")):
        x = int(30 * MM)
        m = int(15 * MM)
        d.rectangle((x - m, y - m, x + side + m, y + side + m), outline=200, width=2)
        draw_marker(d, x, y, side, n, solid)
        d.text((x + side + m + int(6 * MM), y + side // 2 - 20), nome, fill=0, font=font(40))
        y += side + 2 * m + int(4 * MM)
    return im

g = sheet(False); p = sheet(True)
g.save(os.path.join(OUT, "marcador_simples_gabarito.png"), dpi=(DPI, DPI))
g.convert("RGB").save(os.path.join(OUT, "marcador_simples_gabarito.pdf"), resolution=DPI)
p.save(os.path.join(OUT, "marcador_simples_impressao.png"), dpi=(DPI, DPI))
p.convert("RGB").save(os.path.join(OUT, "marcador_simples_impressao.pdf"), resolution=DPI)
print("ok")
