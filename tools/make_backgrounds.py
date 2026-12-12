"""Genera los fondos de los temas (res/drawable-nodpi/bg_*.jpg). Arte propio, sin material de terceros.

Uso: python tools/make_backgrounds.py
Requiere Pillow y numpy.
"""
import math
import os
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1600, 900
S = 2  # se dibuja al doble y se reduce para suavizar bordes
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "res", "drawable-nodpi")


def hexa(c):
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4))


def vgrad(stops):
    """Degradado vertical a partir de [(posicion 0..1, 'rrggbb'), ...]."""
    ys = np.linspace(0, 1, H * S)
    pos = [p for p, _ in stops]
    cols = np.array([hexa(c) for _, c in stops], dtype=float)
    row = np.stack([np.interp(ys, pos, cols[:, k]) for k in range(3)], axis=1)
    return Image.fromarray(np.repeat(row[:, None, :], W * S, axis=1).astype(np.uint8), "RGB").convert("RGBA")


def layer():
    return Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))


def pt(x, y):
    return (x * W * S, y * H * S)


def glow(img, x, y, rx, ry, color, strength):
    """Mancha de luz suave (elipse) sumada sobre la imagen."""
    yy, xx = np.mgrid[0:H * S:4, 0:W * S:4]
    d = ((xx - x * W * S) / (rx * W * S)) ** 2 + ((yy - y * H * S) / (ry * H * S)) ** 2
    a = (np.exp(-d * 2.2) * strength * 255).astype(np.uint8)
    mask = Image.fromarray(a, "L").resize((W * S, H * S), Image.BILINEAR)
    over = Image.new("RGBA", img.size, hexa(color) + (0,))
    over.putalpha(mask)
    img.alpha_composite(over)


def neon(img, points, color, width, alpha=255, blur=9):
    halo = layer()
    ImageDraw.Draw(halo).line(points, fill=hexa(color) + (int(alpha * 0.7),), width=width * S * 4, joint="curve")
    img.alpha_composite(halo.filter(ImageFilter.GaussianBlur(blur * S)))
    core = layer()
    ImageDraw.Draw(core).line(points, fill=hexa(color) + (alpha,), width=width * S, joint="curve")
    img.alpha_composite(core)


def poly(img, points, color, alpha=255):
    l = layer()
    ImageDraw.Draw(l).polygon(points, fill=hexa(color) + (alpha,))
    img.alpha_composite(l)


def ridge(seed, base, amp, rough=0.55, levels=8):
    """Cresta de montana por desplazamiento de punto medio; devuelve poligono cerrado hasta abajo."""
    rnd = random.Random(seed)
    ys = [base, base]
    scale = amp
    for _ in range(levels):
        nxt = []
        for a, b in zip(ys, ys[1:]):
            nxt += [a, (a + b) / 2 + rnd.uniform(-scale, scale)]
        nxt.append(ys[-1])
        ys = nxt
        scale *= rough
    n = len(ys) - 1
    return [pt(i / n, y) for i, y in enumerate(ys)] + [pt(1, 1.05), pt(0, 1.05)]


def stars(img, seed, count, ymax):
    rnd = random.Random(seed)
    l = layer()
    d = ImageDraw.Draw(l)
    for _ in range(count):
        x, y = pt(rnd.random(), rnd.random() ** 1.4 * ymax)
        r = rnd.choice([1, 1, 1, 2, 2, 3])
        d.ellipse((x - r, y - r, x + r, y + r), fill=(255, 255, 255, rnd.randint(60, 220)))
    img.alpha_composite(l)


def skyline(img, seed, base, hmin, hmax, color, lit, lit_alpha):
    rnd = random.Random(seed)
    l = layer()
    d = ImageDraw.Draw(l)
    x = -0.01
    while x < 1.0:
        w = rnd.uniform(0.022, 0.055)
        h = rnd.uniform(hmin, hmax)
        d.rectangle((*pt(x, base - h), *pt(x + w, base)), fill=hexa(color) + (255,))
        if rnd.random() < 0.3:
            d.line((*pt(x + w / 2, base - h), *pt(x + w / 2, base - h - 0.03)), fill=hexa(color) + (255,), width=3 * S)
        wy = base - h + 0.014
        while wy < base - 0.014:
            wx = x + 0.005
            while wx < x + w - 0.008:
                if rnd.random() < 0.18:
                    c = rnd.choice(lit)
                    d.rectangle((*pt(wx, wy), *pt(wx + 0.004, wy + 0.008)), fill=hexa(c) + (lit_alpha,))
                wx += 0.009
            wy += 0.02
        x += w + 0.003
    img.alpha_composite(l)


def finish(img, name, grain=3.0, vignette=0.28):
    a = np.asarray(img.convert("RGB").resize((W, H), Image.LANCZOS), dtype=float)
    yy, xx = np.mgrid[0:H, 0:W]
    d = ((xx / W - 0.5) ** 2 + (yy / H - 0.5) ** 2) * 2.0
    a *= (1 - vignette * np.clip(d, 0, 1))[:, :, None]
    # grano fino contra las bandas en degradados oscuros
    a += np.random.RandomState(7).normal(0, grain, (H, W))[:, :, None]
    Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)).save(os.path.join(OUT, name), quality=88)
    print(name, os.path.getsize(os.path.join(OUT, name)) // 1024, "KB")


# ---------- Luxury: nacar claro con cintas de seda ----------
def luxury():
    img = vgrad([(0, "f7f9fb"), (0.55, "e9eef4"), (1, "d5dee8")])
    glow(img, 0.82, 0.08, 0.45, 0.5, "ffffff", 0.9)
    glow(img, 0.12, 0.92, 0.5, 0.45, "b9cadc", 0.55)
    for k in range(9):
        top, bottom = [], []
        for i in range(121):
            x = i / 120
            y = 0.66 + 0.16 * math.sin(x * 4.1 + k * 0.23) - 0.22 * x + k * 0.022
            top.append(pt(x, y))
            bottom.append(pt(x, y + 0.05 + 0.04 * math.sin(x * 6 + k)))
        poly(img, top + bottom[::-1], "ffffff" if k % 2 else "a9bdd3", 52)
        l = layer()
        ImageDraw.Draw(l).line(top, fill=(176, 148, 96, 80) if k % 3 == 0 else (120, 145, 175, 70), width=2 * S)
        img.alpha_composite(l)
    finish(img, "bg_luxury.jpg", grain=1.2, vignette=0.08)


# ---------- Split-Drive: relieve topografico y red de calles ----------
def split():
    img = vgrad([(0, "0a1220"), (1, "0d1a2e")])
    glow(img, 0.8, 0.15, 0.5, 0.55, "1d4ed8", 0.35)
    glow(img, 0.1, 0.9, 0.5, 0.5, "0891b2", 0.3)
    yy, xx = np.mgrid[0:H * S, 0:W * S].astype(np.float32)
    xx /= W * S
    yy /= H * S
    field = (np.sin(xx * 7.0 + np.sin(yy * 5.0) * 1.7) + np.sin(yy * 9.0 - xx * 3.0)
             + np.sin((xx + yy) * 11.0 + np.sin(xx * 6.0)) * 0.6)
    line = (np.abs(((field * 3.4) % 1.0) - 0.5) < 0.035).astype(np.uint8) * 62
    topo = Image.new("RGBA", img.size, hexa("38bdf8") + (0,))
    topo.putalpha(Image.fromarray(line, "L"))
    img.alpha_composite(topo)
    for pts in ([(0, .72), (.2, .66), (.38, .74), (.55, .52), (.78, .46), (1, .24)],
                [(.08, 1), (.24, .78), (.3, .45), (.46, .3), (.5, 0)]):
        neon(img, [pt(*p) for p in pts], "38bdf8", 3, 120, 8)
    finish(img, "bg_split.jpg")


# ---------- Retro: atardecer synthwave ----------
def retro():
    horizon = 0.6
    img = vgrad([(0, "07021a"), (0.34, "230a4a"), (horizon, "a3246f"), (horizon + 0.001, "120428"), (1, "05010f")])
    stars(img, 3, 260, 0.35)
    glow(img, 0.5, horizon, 0.42, 0.3, "ff4fa0", 0.6)
    cx, cy, r = 0.5 * W * S, 0.43 * H * S, 0.24 * H * S
    sun = vgrad([(0, "000000"), (0.19, "ffe45c"), (0.43, "ff7a59"), (0.67, "ff2d95"), (1, "000000")])
    mask = Image.new("L", img.size, 0)
    md = ImageDraw.Draw(mask)
    md.ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)
    for k in range(7):  # franjas del sol, mas gruesas hacia abajo
        y = cy + r * (0.02 + k * 0.145)
        md.rectangle((cx - r, y, cx + r, y + r * (0.018 + k * 0.012)), fill=0)
    img.paste(sun, (0, 0), mask)
    poly(img, ridge(11, horizon - 0.015, 0.075)[:-2] + [pt(1, horizon), pt(0, horizon)], "2a0d52")
    poly(img, ridge(29, horizon + 0.005, 0.045)[:-2] + [pt(1, horizon), pt(0, horizon)], "150630")
    l = layer()
    ImageDraw.Draw(l).rectangle((*pt(0, horizon), *pt(1, 1)), fill=hexa("0a0220") + (255,))
    img.alpha_composite(l)
    for i in range(-14, 15):
        neon(img, [pt(0.5 + i * 0.012, horizon), pt(0.5 + i * 0.16, 1.02)], "d946ef", 2, 170, 4)
    for k in range(11):
        y = horizon + (1 - horizon) * (k / 10.0) ** 2.1
        neon(img, [pt(0, y), pt(1, y)], "22d3ee", 2, 70 + k * 16, 4)
    neon(img, [pt(0, horizon), pt(1, horizon)], "ff6ec7", 3, 255, 10)
    finish(img, "bg_retro.jpg")


# ---------- Cyber: panal, circuitos y estelas rojo/cian ----------
def cyber():
    img = vgrad([(0, "04060c"), (0.55, "0a1220"), (1, "05070d")])
    glow(img, 0.0, 0.2, 0.42, 0.6, "ff2e4c", 0.38)
    glow(img, 1.0, 0.75, 0.45, 0.6, "0ea5e9", 0.42)
    l = layer()
    d = ImageDraw.Draw(l)
    r = 34 * S
    dx, dy = r * 1.5, r * math.sqrt(3)
    rnd = random.Random(5)
    for col in range(int(W * S / dx) + 2):
        for row in range(int(H * S / dy) + 2):
            cx, cy = col * dx, row * dy + (col % 2) * dy / 2
            side = abs(cx / (W * S) - 0.5) * 2
            if rnd.random() > side * 0.9 + 0.08:
                continue
            hexpts = [(cx + r * 0.9 * math.cos(math.pi / 3 * i), cy + r * 0.9 * math.sin(math.pi / 3 * i)) for i in range(6)]
            color = (255, 46, 76) if cx < W * S / 2 else (56, 189, 248)
            d.polygon(hexpts, outline=color + (int(30 + 60 * side),))
            if rnd.random() < 0.05:
                d.polygon(hexpts, fill=color + (30,))
    img.alpha_composite(l)
    for k in range(4):
        neon(img, [pt(-0.02, 0.96 - k * 0.05), pt(0.18 + k * 0.012, 0.78 - k * 0.035), pt(0.34, 0.74 - k * 0.03)],
             "ff2e4c", 3, 190 - k * 35, 9)
        neon(img, [pt(1.02, 0.1 + k * 0.05), pt(0.82 - k * 0.012, 0.24 + k * 0.035), pt(0.66, 0.28 + k * 0.03)],
             "38bdf8", 3, 190 - k * 35, 9)
    finish(img, "bg_cyber.jpg")


# ---------- Bento AMOLED: negro puro con auroras ----------
def bento():
    img = vgrad([(0, "000000"), (1, "000000")])
    for k, (color, base, amp) in enumerate((("10b981", 0.2, 0.1), ("0ea5e9", 0.78, 0.13), ("8b5cf6", 0.92, 0.08))):
        band = layer()
        d = ImageDraw.Draw(band)
        for i in range(0, 161):
            x = i / 160
            y = base + amp * math.sin(x * 5.3 + k * 1.9) + 0.03 * math.sin(x * 17 + k)
            length = 0.1 + 0.07 * math.sin(x * 23 + k * 2)
            d.line((*pt(x, y - length), *pt(x, y)), fill=hexa(color) + (int(90 + 55 * math.sin(x * 31 + k)),), width=12 * S)
        img.alpha_composite(band.filter(ImageFilter.GaussianBlur(22 * S)))
    finish(img, "bg_bento.jpg", grain=1.5, vignette=0.1)


# ---------- Overland: cordillera al atardecer con curvas de nivel ----------
def overland():
    img = vgrad([(0, "10161a"), (0.38, "4a3a30"), (0.56, "c2672c"), (0.7, "3a2a1f"), (1, "0c0f0d")])
    stars(img, 9, 90, 0.2)
    glow(img, 0.68, 0.55, 0.34, 0.3, "ffb454", 0.75)
    cx, cy = pt(0.68, 0.5)
    l = layer()
    ImageDraw.Draw(l).ellipse((cx - 62 * S, cy - 62 * S, cx + 62 * S, cy + 62 * S), fill=(255, 205, 130, 255))
    img.alpha_composite(l)
    peak = [pt(0.1, 0.72), pt(0.27, 0.3), pt(0.31, 0.34), pt(0.34, 0.31), pt(0.52, 0.72)]
    poly(img, peak, "4b3f3c")
    poly(img, [pt(0.222, 0.416), pt(0.27, 0.3), pt(0.31, 0.34), pt(0.34, 0.31), pt(0.392, 0.428),
               pt(0.355, 0.4), pt(0.325, 0.45), pt(0.295, 0.39), pt(0.265, 0.43)], "e8ded2")
    poly(img, ridge(4, 0.66, 0.09), "33302a")
    poly(img, ridge(17, 0.75, 0.075), "232721")
    poly(img, ridge(23, 0.86, 0.06), "121612")
    for k in range(14):
        line = [pt(i / 100, 0.9 + k * 0.012 + 0.02 * math.sin(i / 100 * 9 + k * 0.5)) for i in range(101)]
        t = layer()
        ImageDraw.Draw(t).line(line, fill=(249, 115, 22, 42), width=S)
        img.alpha_composite(t)
    finish(img, "bg_overland.jpg")


# ---------- JDM: autopista nocturna, Fuji, luna roja y estelas ----------
def jdm():
    horizon = 0.56
    img = vgrad([(0, "05040d"), (0.3, "12102a"), (horizon, "4a1d3f"), (horizon + 0.001, "0b0d15"), (1, "040508")])
    stars(img, 21, 220, 0.3)
    glow(img, 0.5, horizon, 0.55, 0.22, "ef4444", 0.4)
    cx, cy = pt(0.5, 0.25)
    glow(img, 0.5, 0.25, 0.17, 0.27, "ef4444", 0.65)
    l = layer()
    ImageDraw.Draw(l).ellipse((cx - 105 * S, cy - 105 * S, cx + 105 * S, cy + 105 * S), fill=(214, 40, 62, 255))
    img.alpha_composite(l)
    poly(img, [pt(0.2, horizon), pt(0.38, 0.38), pt(0.455, 0.3), pt(0.545, 0.3), pt(0.62, 0.38), pt(0.8, horizon)], "1a1a36")
    poly(img, [pt(0.405, 0.353), pt(0.455, 0.3), pt(0.545, 0.3), pt(0.595, 0.353), pt(0.565, 0.34),
               pt(0.54, 0.38), pt(0.515, 0.345), pt(0.49, 0.385), pt(0.465, 0.34), pt(0.435, 0.372)], "cfd3ea")
    skyline(img, 8, horizon, 0.03, 0.13, "10111f", ["fbbf24", "f472b6", "22d3ee"], 170)
    skyline(img, 14, horizon + 0.004, 0.01, 0.065, "080a13", ["fbbf24", "e2e8f0"], 220)
    poly(img, [pt(0.47, horizon), pt(0.53, horizon), pt(1.05, 1.02), pt(-0.05, 1.02)], "0b0e17")
    for k in range(7):
        t0, t1 = (k + 0.15) / 7.0, (k + 0.6) / 7.0
        y0 = horizon + (1 - horizon) * t0 * t0
        y1 = horizon + (1 - horizon) * t1 * t1
        w0, w1 = 0.0004 + 0.006 * t0 * t0, 0.0004 + 0.006 * t1 * t1
        poly(img, [pt(0.5 - w0, y0), pt(0.5 + w0, y0), pt(0.5 + w1, y1), pt(0.5 - w1, y1)], "e5e7eb", 170)
    for off, color, a in ((0.0, "ef4444", 230), (0.07, "fb923c", 150)):
        neon(img, [pt(0.478, horizon), pt(0.3 - off, 0.76), pt(-0.02 - off * 2, 0.95)], color, 3, a, 10)
    for off, color, a in ((0.0, "22d3ee", 230), (0.07, "818cf8", 150)):
        neon(img, [pt(0.522, horizon), pt(0.7 + off, 0.76), pt(1.02 + off * 2, 0.95)], color, 3, a, 10)
    finish(img, "bg_jdm.jpg")


def bluetooth():
    """Pantalla de musica Bluetooth: ondas de sonido de neon sobre un cielo morado."""
    rnd = random.Random(31)
    img = vgrad([(0, "12062e"), (0.45, "2a0b4f"), (0.75, "150a3a"), (1, "050314")])
    glow(img, 0.16, 0.30, 0.42, 0.55, "db2777", 0.75)
    glow(img, 0.86, 0.20, 0.38, 0.45, "0ea5e9", 0.70)
    glow(img, 0.60, 1.02, 0.55, 0.40, "7c3aed", 0.80)
    # anillos de sonido
    for k in range(9):
        r = 0.09 + k * 0.085
        pts = [pt(0.17 + r * 0.5625 * math.cos(a), 0.5 + r * math.sin(a))
               for a in np.linspace(0, 2 * math.pi, 160)]
        neon(img, pts, "f472b6" if k % 2 == 0 else "818cf8", 2, max(25, 120 - k * 13), 5)
    # ondas
    colors = ["22d3ee", "38bdf8", "818cf8", "c084fc", "f472b6", "fb7185"]
    for i, color in enumerate(colors):
        phase = i * 0.55
        pts = []
        for x in np.linspace(-0.02, 1.02, 260):
            env = math.sin(max(0.0, min(1.0, x)) * math.pi) * 0.75 + 0.25
            y = 0.79 + env * (0.085 * math.sin(x * 11 + phase) + 0.035 * math.sin(x * 27 - phase * 2))
            pts.append(pt(x, y + i * 0.008))
        neon(img, pts, color, 2, 210, 8)
    # particulas
    dots = layer()
    d = ImageDraw.Draw(dots)
    for _ in range(240):
        x, y, r = rnd.random(), rnd.random(), rnd.choice([1, 1, 2, 2, 3, 6]) * S
        cx, cy = pt(x, y)
        d.ellipse([cx - r, cy - r, cx + r, cy + r],
                  fill=hexa(rnd.choice(["ffffff", "f9a8d4", "7dd3fc"])) + (rnd.randint(50, 180),))
    img.alpha_composite(dots.filter(ImageFilter.GaussianBlur(0.8 * S)))
    finish(img, "bg_bt.jpg")


def radio():
    """Pantalla de radio: antena transmitiendo sobre las montanas, con aurora y luces de ciudad."""
    rnd = random.Random(47)
    img = vgrad([(0, "030718"), (0.4, "0a1c3f"), (0.68, "3b1f63"), (0.82, "b4436c"), (0.9, "f08a4b"), (1, "170a12")])
    for x, y, rx, ry, color, a in ((0.2, 0.16, 0.36, 0.14, "10b981", 0.55), (0.5, 0.08, 0.40, 0.12, "22d3ee", 0.45),
                                   (0.8, 0.22, 0.30, 0.16, "a855f7", 0.50)):
        glow(img, x, y, rx, ry, color, a)
    stars = layer()
    d = ImageDraw.Draw(stars)
    for _ in range(420):
        cx, cy = pt(rnd.random(), rnd.random() * 0.62)
        r = rnd.choice([1, 1, 1, 2, 3]) * S * 0.8
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255, rnd.randint(70, 220)))
    img.alpha_composite(stars)
    top = (0.30, 0.30)
    glow(img, top[0], top[1], 0.13, 0.22, "f472b6", 0.85)
    for k in range(1, 8):
        r = k * 0.062
        for a0, a1 in ((-0.75, 0.75), (math.pi - 0.75, math.pi + 0.75)):
            pts = [pt(top[0] + r * 0.5625 * math.cos(a), top[1] + r * math.sin(a)) for a in np.linspace(a0, a1, 60)]
            neon(img, pts, "f9a8d4" if k % 2 else "67e8f9", 2, max(40, 235 - k * 30), 6)
    poly(img, ridge(5, 0.80, 0.09), "251238")
    poly(img, ridge(9, 0.87, 0.06), "140a22")
    # torre
    base = 0.90
    left, right = pt(top[0] - 0.035, base), pt(top[0] + 0.035, base)
    neon(img, [left, pt(*top), right], "e2e8f0", 3, 235, 3)
    for i in range(1, 9):
        t = i / 9.0
        half = 0.035 * t
        y = top[1] + (base - top[1]) * t
        prev_y = top[1] + (base - top[1]) * (i - 1) / 9.0
        prev_half = 0.035 * (i - 1) / 9.0
        neon(img, [pt(top[0] - half, y), pt(top[0] + half, y)], "cbd5e1", 1, 200, 2)
        neon(img, [pt(top[0] - prev_half, prev_y), pt(top[0] + half, y)], "94a3b8", 1, 170, 2)
    glow(img, top[0], top[1], 0.012, 0.022, "ffffff", 1.0)
    poly(img, ridge(21, 0.935, 0.025), "07040d")
    lights = layer()
    d = ImageDraw.Draw(lights)
    for _ in range(520):
        x = rnd.random()
        y = rnd.uniform(0.92, 0.995)
        cx, cy = pt(x, y)
        r = rnd.choice([1, 2, 2, 3]) * S
        d.ellipse([cx - r, cy - r, cx + r, cy + r],
                  fill=hexa(rnd.choice(["fbbf24", "fde68a", "fb923c", "e2e8f0"])) + (rnd.randint(110, 240),))
    img.alpha_composite(lights.filter(ImageFilter.GaussianBlur(S)))
    img.alpha_composite(lights)
    finish(img, "bg_radio.jpg")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for make in (luxury, split, retro, cyber, bento, overland, jdm, bluetooth, radio):
        make()
