"""Genera static_grain.png y robot_hud_atlas.png (256x256 RGBA, pixel-art limpio, sin antialiasing)."""
import math
import random
from PIL import Image, ImageDraw

SIZE = 256
BLUE = (50, 165, 255)
MAIN = BLUE + (210,)   # lineas principales (~82% opaco)
SOFT = BLUE + (120,)   # lineas secundarias / ticks (~47%)
FILL = BLUE + (150,)   # relleno de barra

# ---------------------------------------------------------------- static_grain
def make_grain(path, seed=1234):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    px = img.load()
    for y in range(SIZE):
        for x in range(SIZE):
            # Ruido por pixel independiente => tileable por construccion en los 4 bordes.
            a = rnd.randint(25, 80)
            v = rnd.choice((170, 200, 225, 255))  # tonos azul claro/blanco
            px[x, y] = (int(v * 0.55), int(v * 0.8), v, a)
    img.save(path)

# ------------------------------------------------------------------- atlas
PIECES = {}  # nombre -> (u, v, w, h)

def region(name, u, v, w, h):
    PIECES[name] = (u, v, w, h)
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))

def corner_tl():
    im = region("corner_top_left", 0, 0, 32, 32)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 31, 1], fill=MAIN)      # linea horizontal (2px)
    d.rectangle([0, 0, 1, 31], fill=MAIN)      # linea vertical (2px)
    d.line([(6, 6), (15, 6)], fill=SOFT)       # bracket interior
    d.line([(6, 6), (6, 15)], fill=SOFT)
    d.rectangle([2, 22, 4, 22], fill=MAIN)     # pequenas muescas
    d.rectangle([22, 2, 22, 4], fill=MAIN)
    return im

def reticle():
    w = h = 64
    im = region("reticle", 0, 36, w, h)
    d = ImageDraw.Draw(im)
    cx = cy = 31.5
    px = im.load()
    for y in range(h):
        for x in range(w):
            dx, dy = x - cx, y - cy
            dist = math.hypot(dx, dy)
            ang = (math.degrees(math.atan2(dy, dx)) + 360) % 360
            # anillo exterior segmentado: 2px de grosor, trazos de 14 grados cada 24
            if 28.5 <= dist < 30.5 and (ang % 24) < 14:
                px[x, y] = MAIN
            # anillo interior de trazos finos: 1px de grosor
            elif 19.0 <= dist < 20.0 and (ang % 15) < 8:
                px[x, y] = SOFT
    # pentagono central
    r = 9
    pts = []
    for i in range(5):
        ang = math.radians(-90 + i * 72)
        pts.append((round(cx + r * math.cos(ang)), round(cy + r * math.sin(ang))))
    d.line(pts + [pts[0]], fill=MAIN, width=1)
    return im

def bar_frame():
    im = region("status_bar_frame", 68, 36, 72, 12)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 71, 11], outline=MAIN)
    return im

def bar_fill():
    # Se estira/recorta por codigo segun el porcentaje (68x8 = interior util del marco con 2px de margen)
    im = region("status_bar_fill", 68, 50, 68, 8)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 67, 7], fill=FILL)
    return im

def servo_bars():
    im = region("deco_servo_bars", 68, 64, 56, 20)
    d = ImageDraw.Draw(im)
    heights = [6, 10, 14, 8, 17, 12, 5, 15, 9, 13, 7, 16, 11, 6]
    for i, hgt in enumerate(heights):
        x = 2 + i * 4
        d.rectangle([x, 18 - hgt, x + 1, 18], fill=MAIN if i % 2 == 0 else SOFT)
    d.line([(0, 19), (55, 19)], fill=MAIN)
    return im

def side_ruler():
    im = region("deco_side_ruler", 148, 36, 16, 64)
    d = ImageDraw.Draw(im)
    d.line([(0, 0), (0, 63)], fill=MAIN, width=2)
    for i, y in enumerate(range(2, 64, 4)):
        long = (i % 4 == 0)
        d.line([(2, y), (11 if long else 6, y)], fill=MAIN if long else SOFT)
    return im

def make_atlas(path):
    atlas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    tl = corner_tl()
    pieces = {
        "corner_top_left": tl,
        "corner_top_right": tl.transpose(Image.FLIP_LEFT_RIGHT),
        "corner_bottom_left": tl.transpose(Image.FLIP_TOP_BOTTOM),
        "corner_bottom_right": tl.transpose(Image.ROTATE_180),
    }
    xs = {"corner_top_left": 0, "corner_top_right": 34, "corner_bottom_left": 68, "corner_bottom_right": 102}
    for name, im in pieces.items():
        PIECES[name] = (xs[name], 0, 32, 32)
        atlas.paste(im, (xs[name], 0))
    for fn, key in ((reticle, "reticle"), (bar_frame, "status_bar_frame"), (bar_fill, "status_bar_fill"),
                    (servo_bars, "deco_servo_bars"), (side_ruler, "deco_side_ruler")):
        im = fn()
        u, v, w, h = PIECES[key]
        atlas.paste(im, (u, v))
    atlas.save(path)

    # comprobacion de solapamiento
    names = list(PIECES)
    for i in range(len(names)):
        for j in range(i + 1, len(names)):
            a, b = PIECES[names[i]], PIECES[names[j]]
            ov = a[0] < b[0] + b[2] and b[0] < a[0] + a[2] and a[1] < b[1] + b[3] and b[1] < a[1] + a[3]
            assert not ov, (names[i], names[j])
    for n, (u, v, w, h) in PIECES.items():
        print(f"{n:22s} u={u:3d} v={v:3d} w={w:3d} h={h:3d}")

if __name__ == "__main__":
    make_grain("static_grain.png")
    make_atlas("robot_hud_atlas.png")
