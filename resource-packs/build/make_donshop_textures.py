import sys, os, math, random
from PIL import Image, ImageDraw, ImageFilter, ImageChops

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
S = 4            # supersample
N = 64           # final size
W = N * S

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))
def shade(c, k): return tuple(max(0, min(255, int(v * k))) for v in c)

def vgrad(size, top, bottom):
    img = Image.new("RGBA", size)
    px = img.load()
    for y in range(size[1]):
        c = lerp(top, bottom, y / max(1, size[1] - 1))
        for x in range(size[0]):
            px[x, y] = c + (255,)
    return img

def glow(canvas, color, center, radius, strength=170):
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i in range(24, 0, -1):
        r = radius * i / 24
        a = int(strength * (1 - i / 24) ** 1.6 / 2.2)
        d.ellipse([center[0] - r, center[1] - r, center[0] + r, center[1] + r], fill=color + (a,))
    layer = layer.filter(ImageFilter.GaussianBlur(S * 1.5))
    canvas.alpha_composite(layer)

def sparkle(d, x, y, r, color):
    d.polygon([(x, y - r), (x + r * .28, y - r * .28), (x + r, y), (x + r * .28, y + r * .28),
               (x, y + r), (x - r * .28, y + r * .28), (x - r, y), (x - r * .28, y - r * .28)], fill=color)

def masked(canvas, mask_draw, fill_img):
    mask = Image.new("L", canvas.size, 0)
    mask_draw(ImageDraw.Draw(mask))
    canvas.paste(fill_img, (0, 0), mask)
    return mask

def finish(canvas, name):
    img = canvas.resize((N, N), Image.LANCZOS)
    img.save(os.path.join(OUT, name + ".png"))

# ----------------------------------------------------------------- totems
def P(pts): return [(x * S * 2, y * S * 2) for x, y in pts]   # 32x32 design grid

def emblem(d, kind, cx, cy, c1, c2):
    s = S * 2
    if kind == "flame":
        d.polygon(P([(cx, cy - 3.6), (cx + 2.2, cy - .6), (cx + 1.8, cy + 2.6), (cx, cy + 3.6), (cx - 1.8, cy + 2.6), (cx - 2.2, cy - .6), (cx - .6, cy - 1.4)]), fill=c1)
        d.polygon(P([(cx, cy - .6), (cx + 1.1, cy + 1), (cx, cy + 2.8), (cx - 1.1, cy + 1)]), fill=c2)
    elif kind == "swirl":
        for k, w in ((0, 3.2), (1, 2.2), (2, 1.2)):
            bb = [(cx - w) * s, (cy - w) * s, (cx + w) * s, (cy + w) * s]
            d.arc(bb, 200 + k * 40, 200 + k * 40 + 250, fill=c1 if k != 1 else c2, width=int(.8 * s))
    elif kind == "mountain":
        d.polygon(P([(cx - 3.6, cy + 2.4), (cx - 1, cy - 2.6), (cx + .6, cy), (cx + 1.6, cy - 1.6), (cx + 3.6, cy + 2.4)]), fill=c1)
        d.polygon(P([(cx - 1, cy - 2.6), (cx - .1, cy - .8), (cx - 1, cy - 1), (cx - 1.9, cy - .8)]), fill=c2)
    elif kind == "drop":
        d.polygon(P([(cx, cy - 3.6), (cx + 2.4, cy + .4), (cx + 2, cy + 2.4), (cx, cy + 3.4), (cx - 2, cy + 2.4), (cx - 2.4, cy + .4)]), fill=c1)
        d.ellipse([(cx - 1.4) * s, (cy + .2) * s, (cx + .2) * s, (cy + 1.8) * s], fill=c2)
    elif kind == "star":
        pts = []
        for i in range(10):
            r = 4.0 if i % 2 == 0 else 1.7
            a = -math.pi / 2 + i * math.pi / 5
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
        d.polygon(P(pts), fill=c1)
        d.ellipse([(cx - 1.1) * s, (cy - 1.1) * s, (cx + 1.1) * s, (cy + 1.1) * s], fill=c2)

TOTEMS = {
    "nexora_t_phoenix":  dict(top=(255, 196, 70), bot=(214, 78, 24), edge=(92, 28, 8),   aura=(255, 120, 40),  gem=(255, 238, 150), gem2=(255, 90, 30),  emblem="flame"),
    "nexora_t_wind":     dict(top=(214, 250, 255), bot=(70, 190, 226), edge=(16, 70, 98), aura=(120, 230, 255), gem=(255, 255, 255), gem2=(90, 210, 255), emblem="swirl"),
    "nexora_t_titan":    dict(top=(230, 120, 96), bot=(120, 24, 28), edge=(48, 6, 10),    aura=(255, 70, 60),   gem=(255, 214, 120), gem2=(255, 120, 40), emblem="mountain"),
    "nexora_t_deep":     dict(top=(120, 240, 214), bot=(18, 108, 150), edge=(4, 40, 66),  aura=(40, 220, 200),  gem=(210, 255, 250), gem2=(30, 170, 220), emblem="drop"),
    "nexora_t_immortal": dict(top=(236, 160, 255), bot=(112, 44, 190), edge=(40, 10, 84), aura=(214, 90, 255),  gem=(255, 245, 255), gem2=(250, 120, 255), emblem="star"),
}

def totem(name, t):
    canvas = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    glow(canvas, t["aura"], (W / 2, W * .52), W * .52)
    body_poly = P([
        (16, 2.0), (19.6, 3.2), (20.6, 7.0), (19.4, 10.0),          # head right
        (27.6, 9.4), (29.4, 12.0), (27.4, 15.6), (22.2, 15.8),      # right arm
        (21.0, 21.0), (23.0, 26.6), (19.0, 29.6), (16, 28.0),       # right leg
        (13.0, 29.6), (9.0, 26.6), (11.0, 21.0),                    # left leg
        (9.8, 15.8), (4.6, 15.6), (2.6, 12.0), (4.4, 9.4),          # left arm
        (12.6, 10.0), (11.4, 7.0), (12.4, 3.2)])                    # head left
    # drop shadow + outline
    sh = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(sh).polygon([(x, y + S * 1.5) for x, y in body_poly], fill=(0, 0, 0, 110))
    canvas.alpha_composite(sh.filter(ImageFilter.GaussianBlur(S)))
    d = ImageDraw.Draw(canvas)
    d.polygon(body_poly, fill=t["edge"] + (255,), outline=t["edge"] + (255,))
    # inset body with gradient
    inset = Image.new("L", (W, W), 0)
    ImageDraw.Draw(inset).polygon(body_poly, fill=255)
    inset = inset.filter(ImageFilter.MinFilter(S * 2 + 1))
    canvas.paste(vgrad((W, W), t["top"], t["bot"]), (0, 0), inset)
    d = ImageDraw.Draw(canvas)
    rim = ImageChops.subtract(inset, inset.filter(ImageFilter.MinFilter(S * 2 + 1)))
    canvas.paste(Image.new("RGBA", (W, W), shade(t["top"], 1.3) + (255,)), (0, 0), rim.point(lambda v: v // 2))
    d = ImageDraw.Draw(canvas)
    # face
    for ex in (14.0, 18.0):
        d.rectangle([(ex - .9) * S * 2, 5.0 * S * 2, (ex + .9) * S * 2, 6.6 * S * 2], fill=t["edge"] + (255,))
        d.rectangle([(ex - .4) * S * 2, 5.2 * S * 2, (ex + .4) * S * 2, 5.8 * S * 2], fill=t["gem"] + (255,))
    d.rectangle([14.6 * S * 2, 8.2 * S * 2, 17.4 * S * 2, 8.8 * S * 2], fill=t["edge"] + (255,))
    # arm decoration lines
    d.line(P([(5.2, 12.6), (11.0, 12.6)]), fill=t["edge"] + (200,), width=S)
    d.line(P([(21.0, 12.6), (26.8, 12.6)]), fill=t["edge"] + (200,), width=S)
    # chest gem with halo
    glow(canvas, t["gem2"], (W / 2, 19.0 * S * 2), W * .20, 255)
    d = ImageDraw.Draw(canvas)
    d.ellipse([12.6 * S * 2, 15.6 * S * 2, 19.4 * S * 2, 22.4 * S * 2], fill=t["edge"] + (255,))
    d.ellipse([13.2 * S * 2, 16.2 * S * 2, 18.8 * S * 2, 21.8 * S * 2], fill=t["gem2"] + (255,))
    emblem(d, t["emblem"], 16, 19.0, t["gem"] + (255,), t["edge"] + (255,))
    # shine
    sparkle(d, 26.6 * S * 2, 4.8 * S * 2, 2.4 * S * 2, (255, 255, 255, 235))
    sparkle(d, 5.6 * S * 2, 24.6 * S * 2, 1.6 * S * 2, t["gem"] + (220,))
    sparkle(d, 27.8 * S * 2, 22.6 * S * 2, 1.1 * S * 2, (255, 255, 255, 200))
    finish(canvas, name)

# ----------------------------------------------------------------- mob heads
def face(rows, pal):
    return [[pal.get(ch) for ch in row] for row in rows]

HEADS = {
    "nexora_o_life": dict(  # pig
        aura=(255, 80, 110), base=(246, 150, 168), dark=(120, 40, 60),
        rows=["........", "..hh.hh.", "........", ".eE..Ee.", "........", "..ssss..", "..snns..", "..ssss.."],
        pal={".": (246, 150, 168), "h": (255, 90, 120), "e": (255, 255, 255), "E": (60, 20, 40), "s": (222, 110, 132), "n": (110, 36, 56)},
        extra="hearts"),
    "nexora_o_storm": dict(  # ghast-like cloud
        aura=(110, 190, 255), base=(236, 242, 250), dark=(70, 90, 130),
        rows=["........", "........", ".BB..BB.", ".BB..BB.", "........", "...mm...", "..mmmm..", "........"],
        pal={".": (236, 242, 250), "B": (90, 150, 240), "m": (120, 150, 200)},
        extra="bolt"),
    "nexora_o_fury": dict(  # blaze
        aura=(255, 150, 20), base=(250, 190, 40), dark=(110, 40, 6),
        rows=["........", ".y....y.", "........", ".kk..kk.", ".kk..kk.", "........", "..kkkk..", "..k..k.."],
        pal={".": (252, 200, 60), "y": (255, 120, 20), "k": (80, 30, 6)},
        extra="flames"),
    "nexora_o_abyss": dict(  # enderman
        aura=(150, 80, 255), base=(34, 28, 48), dark=(10, 6, 20),
        rows=["........", "........", "........", "pP....Pp", "pP....Pp", "........", "..dddd..", "........"],
        pal={".": (36, 30, 52), "p": (200, 120, 255), "P": (255, 230, 255), "d": (20, 14, 34)},
        extra="crystals"),
}

def head(name, h):
    canvas = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    glow(canvas, h["aura"], (W / 2, W * .5), W * .55, 210)
    cell = W * 0.075
    fx, fy = W * .14, W * .30           # front face top-left
    fs = cell * 8
    depth = W * .13
    pal_rows = face(h["rows"], h["pal"])
    base = h["base"]; dark = h["dark"]
    d = ImageDraw.Draw(canvas)
    # top face
    top = [(fx, fy), (fx + depth, fy - depth), (fx + fs + depth, fy - depth), (fx + fs, fy)]
    side = [(fx + fs, fy), (fx + fs + depth, fy - depth), (fx + fs + depth, fy + fs - depth), (fx + fs, fy + fs)]
    # shadow
    sh = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(sh).polygon([(x + S, y + S * 3) for x, y in [(fx, fy + fs), (fx + fs, fy + fs), (fx + fs + depth, fy + fs - depth), (fx + fs + depth, fy - depth), (fx + depth, fy - depth), (fx, fy)]], fill=(0, 0, 0, 120))
    canvas.alpha_composite(sh.filter(ImageFilter.GaussianBlur(S * 1.6)))
    d = ImageDraw.Draw(canvas)
    d.polygon(top, fill=shade(base, 1.18) + (255,), outline=dark + (255,))
    d.polygon(side, fill=shade(base, .62) + (255,), outline=dark + (255,))
    # top texture
    rnd = random.Random(name)
    for i in range(10):
        a = rnd.random(); b = rnd.random() * .5 + .25
        x = fx + a * fs + b * depth; y = fy - b * depth
        d.rectangle([x, y, x + cell * .55, y + cell * .3], fill=shade(base, 1.05 + rnd.random() * .25) + (255,))
    # front face cells
    for r in range(8):
        for c in range(8):
            col = pal_rows[r][c]
            k = 0.94 + rnd.random() * .12
            x0 = fx + c * cell; y0 = fy + r * cell
            d.rectangle([x0, y0, x0 + cell, y0 + cell], fill=shade(col, k) + (255,))
    # glowing eyes get a halo
    # frame / bevel
    d.rectangle([fx, fy, fx + fs, fy + fs], outline=dark + (255,), width=int(S * 1.4))
    d.line([(fx + S * 2, fy + S * 2), (fx + fs - S * 2, fy + S * 2)], fill=(255, 255, 255, 70), width=S)
    d.line([(fx + S * 2, fy + S * 2), (fx + S * 2, fy + fs - S * 2)], fill=(255, 255, 255, 50), width=S)
    # extras
    ex = h["extra"]
    if ex == "hearts":
        for (x, y, r) in ((.78, .20, 1.0), (.18, .16, .7)):
            cx, cy, rr = W * x, W * y, S * 4.2 * r
            d.ellipse([cx - rr * 1.1, cy - rr, cx, cy + rr * .2], fill=(255, 70, 100, 255))
            d.ellipse([cx, cy - rr, cx + rr * 1.1, cy + rr * .2], fill=(255, 70, 100, 255))
            d.polygon([(cx - rr * 1.05, cy - rr * .15), (cx + rr * 1.05, cy - rr * .15), (cx, cy + rr * 1.35)], fill=(255, 70, 100, 255))
    elif ex == "bolt":
        bx, by = W * .60, W * .02
        d.polygon([(bx, by), (bx - S * 6, by + S * 9), (bx - S * 1.4, by + S * 9), (bx - S * 4, by + S * 17), (bx + S * 5.4, by + S * 6.4), (bx + S * .8, by + S * 6.4), (bx + S * 3.4, by)], fill=(255, 230, 90, 255), outline=(150, 100, 10, 255))
    elif ex == "flames":
        for i, (x, hgt) in enumerate(((.20, 12), (.34, 17), (.48, 22), (.62, 16), (.76, 11))):
            cx = W * x; base_y = fy - depth * .2
            d.polygon([(cx - S * 3.6, base_y + S * 2), (cx, base_y - S * hgt), (cx + S * 3.6, base_y + S * 2)], fill=(255, 110 + i * 15, 20, 235))
            d.polygon([(cx - S * 1.8, base_y + S * 2), (cx, base_y - S * hgt * .6), (cx + S * 1.8, base_y + S * 2)], fill=(255, 235, 120, 235))
    elif ex == "crystals":
        for (x, y, hgt) in ((.14, .18, 14), (.27, .10, 20), (.82, .14, 17)):
            cx, cy = W * x, W * y + S * hgt
            d.polygon([(cx - S * 3, cy), (cx, cy - S * hgt), (cx + S * 3, cy), (cx, cy + S * 3)], fill=(176, 110, 255, 255), outline=(60, 20, 120, 255))
            d.polygon([(cx - S * 3, cy), (cx, cy - S * hgt), (cx, cy + S * 3)], fill=(222, 180, 255, 255))
    # halo for eyes / glow items
    if name == "nexora_o_abyss":
        for c, r in ((0, 3), (0, 4), (1, 3), (1, 4)):
            pass
        for cx in (fx + .5 * cell + 0.0, fx + 6.5 * cell):
            glow(canvas, (190, 110, 255), (cx + cell * .5, fy + 3.9 * cell), cell * 3, 230)
        d = ImageDraw.Draw(canvas)
        for c in (0, 1, 6, 7):
            for r in (3, 4):
                x0 = fx + c * cell; y0 = fy + r * cell
                d.rectangle([x0, y0, x0 + cell, y0 + cell], fill=h["pal"]["P" if c in (1, 6) else "p"] + (255,))
    # sparkles
    sparkle(d, W * .90, W * .62, S * 5, (255, 255, 255, 235))
    sparkle(d, W * .08, W * .86, S * 3.4, h["aura"] + (235,))
    finish(canvas, name)


# ----------------------------------------------------------------- elixirs
ELIXIRS = {
    "nexora_p_berserk": dict(liq=((255, 90, 70), (150, 12, 24)), aura=(255, 60, 50), bubble=(255, 210, 190), cork=(120, 70, 40)),
    "nexora_p_cheetah": dict(liq=((255, 240, 110), (230, 150, 20)), aura=(255, 220, 60), bubble=(255, 255, 220), cork=(110, 80, 40)),
    "nexora_p_phoenix": dict(liq=((255, 200, 80), (230, 70, 20)), aura=(255, 140, 40), bubble=(255, 240, 170), cork=(140, 60, 30)),
    "nexora_p_miner":   dict(liq=((190, 170, 140), (110, 82, 52)), aura=(220, 180, 110), bubble=(255, 240, 210), cork=(90, 60, 36)),
    "nexora_p_dragon":  dict(liq=((200, 120, 255), (86, 24, 170)), aura=(180, 80, 255), bubble=(240, 200, 255), cork=(60, 30, 90)),
    "nexora_p_ghost":   dict(liq=((235, 250, 255), (110, 170, 210)), aura=(170, 225, 255), bubble=(255, 255, 255), cork=(150, 160, 175)),
}

def bottle(name, e):
    canvas = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    glow(canvas, e["aura"], (W / 2, W * .58), W * .5, 190)
    cx = W / 2
    # flask outline: neck + round belly
    def flask(d, fill, grow=0):
        d.rectangle([cx - W * .075 - grow, W * .17 - grow, cx + W * .075 + grow, W * .40 + grow], fill=fill)
        d.ellipse([cx - W * .30 - grow, W * .30 - grow, cx + W * .30 + grow, W * .90 + grow], fill=fill)
        d.rectangle([cx - W * .11 - grow, W * .15 - grow, cx + W * .11 + grow, W * .21 + grow], fill=fill)
    sh = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    flask(ImageDraw.Draw(sh), (0, 0, 0, 120))
    canvas.alpha_composite(sh.filter(ImageFilter.GaussianBlur(S * 1.5)), (S, S * 2))
    d = ImageDraw.Draw(canvas)
    flask(d, (30, 24, 40, 255), S * 1.6)
    # glass body
    glass = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    flask(ImageDraw.Draw(glass), (210, 235, 245, 120))
    canvas.alpha_composite(glass)
    # liquid
    liquid_mask = Image.new("L", (W, W), 0)
    flask(ImageDraw.Draw(liquid_mask), 255)
    cut = Image.new("L", (W, W), 0)
    ImageDraw.Draw(cut).rectangle([0, W * .47, W, W], fill=255)
    liquid_mask = ImageChops.multiply(liquid_mask, cut)
    canvas.paste(vgrad((W, W), e["liq"][0], e["liq"][1]), (0, 0), liquid_mask)
    d = ImageDraw.Draw(canvas)
    # liquid surface
    d.ellipse([cx - W * .27, W * .44, cx + W * .27, W * .50], fill=shade(e["liq"][0], 1.15) + (255,))
    # bubbles
    rnd = random.Random(name)
    for i in range(7):
        bx = cx + (rnd.random() - .5) * W * .36
        by = W * (.55 + rnd.random() * .27)
        r = S * (1.4 + rnd.random() * 2.2)
        d.ellipse([bx - r, by - r, bx + r, by + r], outline=e["bubble"] + (230,), width=max(1, S // 2))
    # glass highlights
    d.arc([cx - W * .24, W * .34, cx + W * .1, W * .84], 150, 215, fill=(255, 255, 255, 220), width=int(S * 2))
    d.rectangle([cx - W * .045, W * .2, cx - W * .02, W * .36], fill=(255, 255, 255, 170))
    # cork and ribbon
    d.rectangle([cx - W * .085, W * .08, cx + W * .085, W * .19], fill=e["cork"] + (255,), outline=(30, 24, 40, 255), width=S)
    d.rectangle([cx - W * .115, W * .385, cx + W * .115, W * .43], fill=e["liq"][1] + (255,), outline=(30, 24, 40, 255), width=S)
    sparkle(d, W * .84, W * .22, S * 5.5, (255, 255, 255, 235))
    sparkle(d, W * .14, W * .66, S * 3.4, e["aura"] + (235,))
    finish(canvas, name)

for n, t in TOTEMS.items(): totem(n, t)
for n, h in HEADS.items(): head(n, h)
for n, e in ELIXIRS.items(): bottle(n, e)
print("ok")
