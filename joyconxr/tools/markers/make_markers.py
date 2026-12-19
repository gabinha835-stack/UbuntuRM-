#!/usr/bin/env python3
"""Gera os marcadores ArUco (DICT_4X4_50) do Dayly: id 0 = Joy-Con esquerdo, id 1 = direito.

Saída (padrão: app/src/main/assets/markers/):
  aruco_0.png, aruco_1.png   marcador com margem branca, para mostrar na tela
  folha_marcadores.png/.pdf  folha A4 (300 dpi) com os dois no tamanho real de 50 mm, para imprimir

Uso: python3 -I make_markers.py [pasta_de_saida]
Dependências: opencv-python (>= 4.7), numpy, pillow.
"""
import sys, os
import cv2, numpy as np
from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "../../app/src/main/assets/markers")
os.makedirs(OUT, exist_ok=True)
D = cv2.aruco.getPredefinedDictionary(cv2.aruco.DICT_4X4_50)
DPI = 300
MM = DPI / 25.4
SIDE_MM, QUIET_MM = 50, 10

def marker(i, px):
    return cv2.aruco.generateImageMarker(D, i, px)

def font(size):
    for f in ("DejaVuSans.ttf", "DejaVuSans-Bold.ttf", "arial.ttf"):
        try:
            return ImageFont.truetype(f, size)
        except Exception:
            pass
    return ImageFont.load_default()

# imagens para a tela do app (com margem branca de 1 módulo de cada lado)
for i in (0, 1):
    m = marker(i, 600)
    img = cv2.copyMakeBorder(m, 100, 100, 100, 100, cv2.BORDER_CONSTANT, value=255)
    cv2.imwrite(os.path.join(OUT, f"aruco_{i}.png"), img)

# folha A4
W, H = int(210 * MM), int(297 * MM)
sheet = Image.new("L", (W, H), 255)
dr = ImageDraw.Draw(sheet)
dr.text((int(15 * MM), int(12 * MM)), "Dayly - marcadores ArUco (DICT_4X4_50)", fill=0, font=font(52))
dr.text((int(15 * MM), int(26 * MM)), "Imprima em 100% (sem 'ajustar à página'). O quadrado preto deve medir 50 mm.", fill=60, font=font(34))
side = round(SIDE_MM * MM)
quiet = round(QUIET_MM * MM)
y = int(48 * MM)
for i, label in ((0, "ESQUERDO  (id 0)"), (1, "DIREITO  (id 1)")):
    x = int(25 * MM)
    cut = (x - quiet, y - quiet, x + side + quiet, y + side + quiet)
    dr.rectangle(cut, outline=170, width=2)           # linha de corte (margem branca fica dentro)
    sheet.paste(Image.fromarray(marker(i, side)), (x, y))
    tx = cut[2] + int(10 * MM)
    dr.text((tx, y), label, fill=0, font=font(56))
    dr.text((tx, y + int(14 * MM)), "Cole na face dos botões do Joy-Con.", fill=60, font=font(34))
    dr.text((tx, y + int(21 * MM)), "O TOPO do marcador aponta para a FRENTE", fill=60, font=font(34))
    dr.text((tx, y + int(28 * MM)), "do controle (a direção da linha de apontar).", fill=60, font=font(34))
    y += side + 2 * quiet + int(14 * MM)
# régua de 50 mm para conferir a escala
ry = y + int(4 * MM)
dr.line((int(25 * MM), ry, int(25 * MM) + side, ry), fill=0, width=6)
dr.line((int(25 * MM), ry - 18, int(25 * MM), ry + 18), fill=0, width=6)
dr.line((int(25 * MM) + side, ry - 18, int(25 * MM) + side, ry + 18), fill=0, width=6)
dr.text((int(25 * MM) + side + 30, ry - 24), "= 50 mm (confira com uma régua)", fill=0, font=font(36))
dr.text((int(15 * MM), ry + int(14 * MM)),
        "Dica: papel fosco (sem brilho) e bem esticado. Marcador torto ou dobrado piora a orientação.", fill=60, font=font(32))
sheet.save(os.path.join(OUT, "folha_marcadores.png"), dpi=(DPI, DPI))
sheet.convert("RGB").save(os.path.join(OUT, "folha_marcadores.pdf"), resolution=DPI)

# verificação: o detector precisa achar os dois na folha
det = cv2.aruco.ArucoDetector(D, cv2.aruco.DetectorParameters())
c, ids, _ = det.detectMarkers(np.array(sheet))
print("detectados na folha:", sorted(int(v) for v in ids.flatten()) if ids is not None else None)
