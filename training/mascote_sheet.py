#!/usr/bin/env python3
"""Folha de identidade do Bibo v17 (urso, só cabeça) — espelha MascotView.java.

Gera ~/workspace/your_files/apk-exemplo/mascote-bolso.png (2080x1560):
8 expressões no tema claro (metade de cima) e no escuro (metade de baixo).
"""
import math
from PIL import Image, ImageDraw, ImageFont

SS = 3  # supersampling
W, H = 2080, 1560
FONTS = "/home/hatch/workspace/tools/meu-bolso-app/assets/fonts"
OUT = "/home/hatch/workspace/your_files/apk-exemplo/mascote-bolso.png"

ACCENT = (183, 240, 74)
INK = (18, 32, 28)
CREAM = (242, 233, 212)
LIGHT = dict(bg=(250, 247, 242), fur=(11, 61, 58), fur_light=(16, 84, 76),
             text=(20, 20, 20), muted=(122, 114, 102))
DARK = dict(bg=(10, 16, 14), fur=(56, 138, 118), fur_light=(34, 104, 92),
            text=(238, 244, 240), muted=(158, 170, 162))

EXPRS = [("neutro", "NEUTRAL"), ("feliz", "HAPPY"),
         ("comemorando", "CELEBRATE"), ("surpreso", "SURPRISED"),
         ("sonolento", "SLEEPY"), ("preocupado", "WORRIED"),
         ("pensando", "THINKING"), ("óculos de sol", "SUNGLASSES")]


def blend(a, b, f):
    return tuple(round(a[i] + (b[i] - a[i]) * f) for i in range(3))


def paw(d, x, y, r, tilt, fur, pad):
    # patinha flutuante desenhada num tile e rotacionada
    t = int(r * 4)
    tile = Image.new("RGBA", (t, t), (0, 0, 0, 0))
    td = ImageDraw.Draw(tile)
    cx = cy = t / 2
    for dx, dy, rr in [(-0.62, -0.55, 0.34), (0, -0.78, 0.36), (0.62, -0.55, 0.34)]:
        td.ellipse([cx + (dx - rr) * r, cy + (dy - rr) * r,
                    cx + (dx + rr) * r, cy + (dy + rr) * r], fill=fur + (255,))
    td.ellipse([cx - 0.85 * r, cy - 0.55 * r, cx + 0.85 * r, cy + 0.85 * r],
               fill=fur + (255,))
    td.ellipse([cx - 0.42 * r, cy - 0.08 * r, cx + 0.42 * r, cy + 0.52 * r],
               fill=pad + (255,))
    tile = tile.rotate(-tilt, resample=Image.BICUBIC, center=(cx, cy))
    return tile, (int(x - cx), int(y - cy))


def sparkle(d, x, y, r, color):
    pts = []
    for i in range(41):
        a = i / 40 * 2 * math.pi
        # estrela de 4 pontas via raio modulado
        rr = r * (0.28 + 0.72 * abs(math.cos(2 * a)) ** 3)
        pts.append((x + rr * math.sin(a), y - rr * math.cos(a)))
    d.polygon(pts, fill=color)


def arc(d, cx, cy, rx, ry, a0, a1, fill, width):
    d.arc([cx - rx, cy - ry, cx + rx, cy + ry], a0, a1, fill=fill, width=width)


def draw_bear(img, cx, cy, s, expr, pal):
    d = ImageDraw.Draw(img, "RGBA")
    fur, fur_light = pal["fur"], pal["fur_light"]
    fur_dark = blend(fur, (0, 0, 0), 0.22)
    cream_soft = blend(CREAM, fur, 0.18)
    head_cy = cy + 0.03 * s
    ear_dx, ear_y, ear_r = 0.265 * s, cy - 0.26 * s, 0.155 * s

    for side in (-1, 1):
        ex = cx + side * ear_dx
        d.ellipse([ex - ear_r, ear_y - ear_r, ex + ear_r, ear_y + ear_r], fill=fur_dark)
        r = ear_r * 0.55
        d.ellipse([ex - r, ear_y + 0.012 * s - r, ex + r, ear_y + 0.012 * s + r],
                  fill=cream_soft)

    # cabeça com gradiente diagonal simples (faixas horizontais)
    head = [cx - 0.375 * s, head_cy - 0.355 * s, cx + 0.375 * s, head_cy + 0.355 * s]
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).ellipse(head, fill=255)
    grad = Image.new("RGB", img.size, fur)
    gd = ImageDraw.Draw(grad)
    steps = 60
    for i in range(steps):
        f = i / steps
        y0 = head[1] + (head[3] - head[1]) * f
        y1 = head[1] + (head[3] - head[1]) * (f + 1 / steps) + 1
        gd.rectangle([head[0], y0, head[2], y1], fill=blend(fur_light, fur, f))
    img.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(img, "RGBA")

    # moedinha lima na orelha direita
    coin_x, coin_y, coin_r = cx + 0.375 * s, cy - 0.345 * s, 0.085 * s
    d.ellipse([coin_x - coin_r, coin_y - coin_r, coin_x + coin_r, coin_y + coin_r],
              fill=ACCENT)
    r = coin_r * 0.76
    d.ellipse([coin_x - r, coin_y - r, coin_x + r, coin_y + r],
              outline=blend(ACCENT, (0, 0, 0), 0.28), width=max(2, int(0.016 * s)))
    bcol = blend(fur, (0, 0, 0), 0.15)
    d.rounded_rectangle([coin_x - 0.030 * s, coin_y - 0.050 * s,
                         coin_x - 0.012 * s, coin_y + 0.050 * s],
                        radius=0.009 * s, fill=bcol)
    r = 0.028 * s
    d.ellipse([coin_x + 0.015 * s - r, coin_y + 0.019 * s - r,
               coin_x + 0.015 * s + r, coin_y + 0.019 * s + r],
              outline=bcol, width=max(2, int(0.018 * s)))

    # bochechas
    for side in (-1, 1):
        bx = cx + side * 0.26 * s
        d.ellipse([bx - 0.055 * s, cy + 0.075 * s, bx + 0.055 * s, cy + 0.15 * s],
                  fill=(244, 150, 130, 105))

    # focinho + nariz
    muz_cy = cy + 0.175 * s
    d.ellipse([cx - 0.195 * s, muz_cy - 0.135 * s,
               cx + 0.195 * s, muz_cy + 0.135 * s], fill=CREAM)
    nose_y = cy + 0.105 * s
    nose_pts = []
    for i in range(25):
        a = i / 24 * 2 * math.pi
        # oval achatado em cima, pontinha suave embaixo
        rx = 0.058 * s * math.sin(a)
        ry = -0.042 * s * math.cos(a) if math.cos(a) > 0 else -0.048 * s * math.cos(a)
        nose_pts.append((cx + rx, nose_y + ry))
    d.polygon(nose_pts, fill=INK)
    d.ellipse([cx - 0.032 * s, nose_y - 0.028 * s,
               cx - 0.008 * s, nose_y - 0.008 * s], fill=(255, 255, 255, 160))

    eye_y, eye_dx = cy - 0.055 * s, 0.155 * s
    lw = max(3, int(0.038 * s))
    if expr == "SUNGLASSES":
        for side in (-1, 1):
            x0 = cx + (0.030 if side > 0 else -0.285) * s
            x1 = cx + (0.285 if side > 0 else -0.030) * s
            d.rounded_rectangle([x0, eye_y - 0.080 * s, x1, eye_y + 0.080 * s],
                                radius=0.065 * s, fill=INK)
            rx = cx + side * 0.13 * s
            d.rounded_rectangle([rx - 0.048 * s, eye_y - 0.048 * s,
                                 rx + 0.048 * s, eye_y - 0.020 * s],
                                radius=0.014 * s, fill=ACCENT)
        d.line([cx - 0.030 * s, eye_y - 0.02 * s, cx + 0.030 * s, eye_y - 0.02 * s],
               fill=INK, width=lw)
    elif expr in ("HAPPY", "CELEBRATE", "SLEEPY"):
        for side in (-1, 1):
            ex = cx + side * eye_dx
            if expr == "SLEEPY":
                arc(d, ex, eye_y - 0.035 * s, 0.058 * s, 0.055 * s, 15, 165, INK, lw)
            else:
                arc(d, ex, eye_y + 0.045 * s, 0.058 * s, 0.075 * s, 195, 345, INK, lw)
    else:
        eye_r = (0.052 if expr == "SURPRISED" else 0.046) * s
        px = py = 0.0
        if expr == "THINKING":
            px, py = 0.028 * s, -0.026 * s
        if expr == "WORRIED":
            py = 0.016 * s
        for side in (-1, 1):
            ex, ey = cx + side * eye_dx + px, eye_y + py
            d.ellipse([ex - eye_r, ey - eye_r * 1.12, ex + eye_r, ey + eye_r * 1.12],
                      fill=INK)
            hr = eye_r * 0.30
            hx, hy = ex + eye_r * 0.34, ey - eye_r * 0.38
            d.ellipse([hx - hr, hy - hr, hx + hr, hy + hr], fill=(255, 255, 255))
            hr2 = eye_r * 0.16
            hx2, hy2 = ex - eye_r * 0.30, ey + eye_r * 0.42
            d.ellipse([hx2 - hr2, hy2 - hr2, hx2 + hr2, hy2 + hr2],
                      fill=(255, 255, 255))

    # sobrancelhas
    if expr != "SUNGLASSES":
        brow_col = blend(fur, (0, 0, 0), 0.45)
        base = eye_y - 0.105 * s
        half = 0.062 * s
        bw = max(3, int(0.034 * s))
        for side in (-1, 1):
            bx = cx + side * eye_dx
            inner_y = outer_y = base
            lift = 0.0
            if expr == "HAPPY":
                lift, inner_y, outer_y = -0.018 * s, base + 0.012 * s, base + 0.012 * s
            elif expr == "CELEBRATE":
                lift, inner_y, outer_y = -0.034 * s, base + 0.014 * s, base + 0.014 * s
            elif expr == "SURPRISED":
                lift, inner_y, outer_y = -0.045 * s, base + 0.010 * s, base + 0.016 * s
            elif expr == "WORRIED":
                inner_y, outer_y = base - 0.042 * s, base + 0.020 * s
            elif expr == "THINKING":
                if side > 0:
                    lift, inner_y = -0.040 * s, base + 0.008 * s
                else:
                    inner_y, outer_y = base + 0.016 * s, base + 0.010 * s
            elif expr == "SLEEPY":
                lift, inner_y, outer_y = 0.022 * s, base - 0.006 * s, base + 0.014 * s
            else:
                inner_y = outer_y = base + 0.010 * s
            inner_x, outer_x = bx - side * half, bx + side * half
            pts = []
            for i in range(21):
                t = i / 20
                x = (1 - t) ** 2 * inner_x + 2 * (1 - t) * t * bx + t ** 2 * outer_x
                y = ((1 - t) ** 2 * (inner_y + lift)
                     + 2 * (1 - t) * t * (base - 0.026 * s + lift)
                     + t ** 2 * (outer_y + lift))
                pts.append((x, y))
            d.line(pts, fill=brow_col, width=bw, joint="curve")
            for p in (pts[0], pts[-1]):
                d.ellipse([p[0] - bw / 2, p[1] - bw / 2, p[0] + bw / 2, p[1] + bw / 2],
                          fill=brow_col)

    # boca
    mouth_top = nose_y + 0.045 * s
    mw_lw = max(3, int(0.028 * s))
    if expr in ("CELEBRATE", "HAPPY"):
        mw = (0.085 if expr == "CELEBRATE" else 0.068) * s
        mh = (0.088 if expr == "CELEBRATE" else 0.064) * s
        my = mouth_top + 0.018 * s
        d.pieslice([cx - mw, my - mh * 0.45, cx + mw, my + mh * 1.05], 0, 180, fill=INK)
        d.ellipse([cx - mw * 0.45, my + mh * 0.38, cx + mw * 0.45, my + mh * 0.88],
                  fill=(232, 122, 120))
    elif expr == "SURPRISED":
        d.ellipse([cx - 0.034 * s, mouth_top + 0.008 * s,
                   cx + 0.034 * s, mouth_top + 0.088 * s], fill=INK)
    elif expr == "WORRIED":
        my = mouth_top + 0.038 * s
        pts = [(cx + (t - 0.5) * 0.124 * s,
                my + math.sin(t * 2 * math.pi) * -0.030 * s) for t in
               [i / 30 for i in range(31)]]
        d.line(pts, fill=INK, width=mw_lw, joint="curve")
    elif expr == "SLEEPY":
        d.ellipse([cx - 0.027 * s, mouth_top + 0.016 * s,
                   cx + 0.027 * s, mouth_top + 0.068 * s], outline=INK, width=mw_lw)
    elif expr == "THINKING":
        my = mouth_top + 0.042 * s
        d.line([cx - 0.012 * s, my + 0.008 * s, cx + 0.068 * s, my - 0.008 * s],
               fill=INK, width=mw_lw)
    else:
        d.line([cx, mouth_top, cx, mouth_top + 0.030 * s], fill=INK, width=mw_lw)
        my = mouth_top + 0.030 * s
        for side in (-1, 1):
            arc(d, cx + side * 0.040 * s, my - 0.032 * s,
                0.040 * s, 0.045 * s, 0, 180, INK, mw_lw)

    # patinhas flutuantes + detalhes
    tiles = []
    if expr == "CELEBRATE":
        tiles.append(paw(d, cx - 0.435 * s, cy - 0.10 * s, 0.085 * s, -18,
                         fur_dark, cream_soft))
        tiles.append(paw(d, cx + 0.435 * s, cy - 0.10 * s, 0.085 * s, 18,
                         fur_dark, cream_soft))
        sparkle(d, cx - 0.45 * s, cy - 0.36 * s, 0.05 * s, ACCENT)
        sparkle(d, cx + 0.46 * s, cy + 0.10 * s, 0.04 * s, (255, 255, 255))
    elif expr == "THINKING":
        tiles.append(paw(d, cx + 0.40 * s, cy + 0.24 * s, 0.075 * s, 24,
                         fur_dark, cream_soft))
        d.ellipse([cx - 0.428 * s, cy - 0.308 * s, cx - 0.372 * s, cy - 0.252 * s],
                  fill=(255, 255, 255, 200))
        d.ellipse([cx - 0.502 * s, cy - 0.422 * s, cx - 0.418 * s, cy - 0.338 * s],
                  fill=(255, 255, 255, 200))
    elif expr == "WORRIED":
        tiles.append(paw(d, cx - 0.42 * s, cy + 0.16 * s, 0.072 * s, -14,
                         fur_dark, cream_soft))
        tiles.append(paw(d, cx + 0.42 * s, cy + 0.16 * s, 0.072 * s, 14,
                         fur_dark, cream_soft))
        dx, dy = cx - 0.42 * s, cy - 0.20 * s
        d.polygon([(dx, dy - 0.05 * s), (dx + 0.045 * s, dy + 0.03 * s),
                   (dx, dy + 0.05 * s), (dx - 0.045 * s, dy + 0.03 * s)],
                  fill=(140, 210, 225))
    elif expr == "SLEEPY":
        font = ImageFont.truetype(f"{FONTS}/sora_bold.ttf", int(0.11 * s))
        for i in range(3):
            f = ImageFont.truetype(f"{FONTS}/sora_bold.ttf",
                                   int((0.09 + i * 0.035) * s))
            d.text((cx + (0.32 + i * 0.09) * s, cy - (0.38 + i * 0.10) * s),
                   "Z", font=f, fill=pal["muted"] + (220 - i * 50,))
    for tile, pos in tiles:
        img.paste(tile, pos, tile)


def main():
    img = Image.new("RGB", (W * SS, H * SS), LIGHT["bg"])
    d = ImageDraw.Draw(img)
    d.rectangle([0, H * SS // 2, W * SS, H * SS], fill=DARK["bg"])

    title = ImageFont.truetype(f"{FONTS}/sora_extrabold.ttf", 64 * SS)
    sub = ImageFont.truetype(f"{FONTS}/sora_medium.ttf", 30 * SS)
    label = ImageFont.truetype(f"{FONTS}/sora_semibold.ttf", 30 * SS)
    tag = ImageFont.truetype(f"{FONTS}/sora_semibold.ttf", 26 * SS)

    d.text((80 * SS, 40 * SS), "Bibo", font=title, fill=LIGHT["text"])
    d.text((80 * SS, 122 * SS),
           "o urso do bolso. — só cabeça, expressão nos olhos, boca e sobrancelhas",
           font=sub, fill=LIGHT["muted"])
    for half, pal, name in ((0, LIGHT, "tema claro"), (1, DARK, "tema escuro")):
        tw = d.textlength(name, font=tag)
        d.text(((W - 80) * SS - tw, (half * (H // 2) + 52) * SS),
               name, font=tag, fill=pal["muted"])

    for half, pal in enumerate((LIGHT, DARK)):
        top = half * (H // 2)
        for i, (name, expr) in enumerate(EXPRS):
            col, row = i % 4, i // 4
            cx = (260 + col * 520) * SS
            cy = (top + 315 + row * 290) * SS
            draw_bear(img, cx, cy, 255 * SS, expr, pal)
            d = ImageDraw.Draw(img)
            tw = d.textlength(name, font=label)
            d.text((cx - tw / 2, cy + 122 * SS), name, font=label, fill=pal["text"])

    img = img.resize((W, H), Image.LANCZOS)
    img.save(OUT)
    print("OK", OUT, img.size)


if __name__ == "__main__":
    main()
