#!/usr/bin/env python3
"""
Textures for the swords and armor of NEXORA_Artifacts (used by GenerateOrbPack.py):
  * inventory icons of 4 swords and 16 armor pieces,
  * the 64x32 textures that are drawn on the player (two layers per set, like vanilla armor),
  * one attachable per armor piece (puts the texture on the player's body).
"""
import json
import math
import os
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SETS = {
    "dragon": {"base": (168, 26, 38), "dark": (66, 8, 18), "light": (240, 92, 74), "accent": (255, 204, 70)},
    "frost":  {"base": (118, 188, 236), "dark": (44, 96, 160), "light": (238, 251, 255), "accent": (170, 240, 255)},
    "shadow": {"base": (56, 44, 92), "dark": (14, 9, 30), "light": (122, 100, 184), "accent": (96, 240, 255)},
    "netherite": {"base": (78, 70, 84), "dark": (24, 20, 30), "light": (150, 140, 160), "accent": (176, 96, 230)},
    "royal":  {"base": (236, 190, 62), "dark": (134, 90, 14), "light": (255, 242, 176), "accent": (64, 150, 255)},
}
SWORDS = {
    "swd_rage":    {"base": (232, 80, 24), "dark": (96, 14, 6), "light": (255, 214, 120), "accent": (255, 232, 130), "glow": (255, 110, 30), "set": "dragon"},
    "swd_frost":   {"base": (150, 214, 248), "dark": (48, 100, 170), "light": (244, 253, 255), "accent": (190, 245, 255), "glow": (90, 200, 255), "set": "frost"},
    "swd_shadow":  {"base": (84, 62, 140), "dark": (18, 10, 42), "light": (160, 130, 224), "accent": (100, 240, 255), "glow": (130, 80, 230), "set": "shadow"},
    "swd_netherite": {"base": (92, 84, 100), "dark": (26, 22, 32), "light": (170, 160, 182), "accent": (176, 96, 230), "glow": (160, 80, 230), "set": "netherite"},
    "swd_thunder": {"base": (196, 206, 230), "dark": (66, 76, 120), "light": (252, 254, 255), "accent": (255, 232, 70), "glow": (255, 224, 80), "set": "royal"},
}
PIECES = ["helmet", "chest", "legs", "boots"]


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def _blur(img, r):
    return img.filter(ImageFilter.GaussianBlur(r))


def _sparkle(dr, x, y, r, a=235):
    dr.polygon([(x, y - r), (x + r * .25, y - r * .25), (x + r, y), (x + r * .25, y + r * .25),
                (x, y + r), (x - r * .25, y + r * .25), (x - r, y), (x - r * .25, y - r * .25)], fill=(255, 255, 255, a))


def _flame(dr, cx, base_y, w, h, outer, inner, lean=0.0):
    pts = []
    for i in range(15):
        t = i / 14
        pts.append((cx - w * (1 - t) ** 0.8 + lean * h * t * t, base_y - h * t))
    for i in range(14, -1, -1):
        t = i / 14
        pts.append((cx + w * (1 - t) ** 0.8 + lean * h * t * t, base_y - h * t))
    dr.polygon(pts, fill=outer + (255,))
    ip = [(cx + (x - cx) * 0.5, base_y - (base_y - y) * 0.7) for x, y in pts]
    dr.polygon(ip, fill=inner + (255,))


# ------------------------------------------------------------------------------------------------ sword icons
def sword_icon(sid, size=64, ss=6):
    c = SWORDS[sid]
    n = size * ss
    u = n / 64.0
    lay = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(lay)
    base, dark, light, acc = c["base"], c["dark"], c["light"], c["accent"]

    def P(pts):
        return [(x * u, y * u) for x, y in pts]

    # blade: left half light, right half darker, a ridge in the middle
    blade_l = [(32, 2.5), (32, 44), (26.5, 44), (26.5, 10)]
    blade_r = [(32, 2.5), (37.5, 10), (37.5, 44), (32, 44)]
    d.polygon(P([(x + (0.9 if x > 32 else -0.9) if False else x, y) for x, y in blade_l]), fill=lerp(base, light, 0.55) + (255,))
    d.polygon(P(blade_r), fill=lerp(base, dark, 0.35) + (255,))
    d.line(P([(26.5, 10), (32, 2.5), (37.5, 10), (37.5, 44), (26.5, 44), (26.5, 10)]), fill=dark + (255,), width=int(1.3 * u))
    d.line(P([(28.2, 11), (28.2, 42)]), fill=light + (255,), width=int(1.0 * u))
    d.line(P([(32, 6), (32, 42)]), fill=lerp(base, dark, 0.7) + (200,), width=int(0.8 * u))

    if sid == "swd_rage":
        for x0, h in ((24.5, 9), (39.5, 8), (23.5, 17), (40.5, 15)):
            _flame(d, x0 * u, (24 + h * 0.6) * u, 2.1 * u, h * 1.4 * u, (255, 112, 20), (255, 224, 110), lean=0.2 if x0 > 32 else -0.2)
    elif sid == "swd_frost":
        for y0 in (14, 22, 30, 38):
            d.polygon(P([(26.5, y0), (21.5, y0 + 2.2), (26.5, y0 + 4.5)]), fill=lerp(light, (255, 255, 255), 0.4) + (255,))
        for y0 in (18, 26, 34):
            d.polygon(P([(37.5, y0), (42, y0 + 1.8), (37.5, y0 + 4)]), fill=lerp(base, light, 0.6) + (255,))
    elif sid == "swd_shadow":
        for y0 in (20, 30, 40):
            d.polygon(P([(26.5, y0), (23.5, y0 + 3), (26.5, y0 + 6)]), fill=(40, 24, 80, 255))
        d.line(P([(37.5, 10), (37.5, 44)]), fill=acc + (255,), width=int(0.9 * u))
        d.line(P([(26.5, 10), (32, 2.5), (37.5, 10)]), fill=acc + (255,), width=int(0.9 * u))
    else:  # thunder
        bolt = [(34, 8), (28.5, 25), (32, 25), (29, 40), (36, 21), (32.5, 21), (35.5, 8)]
        d.polygon(P(bolt), fill=acc + (255,))
        d.line(P(bolt + [bolt[0]]), fill=(160, 120, 0, 255), width=int(0.6 * u))

    # guard
    gl = lerp(acc, (255, 255, 255), 0.25)
    d.polygon(P([(16, 46), (20, 43.5), (44, 43.5), (48, 46), (44, 49), (20, 49)]), fill=lerp(acc, dark, 0.35) + (255,))
    d.polygon(P([(18, 46), (21, 44.4), (43, 44.4), (46, 46), (43, 47.4), (21, 47.4)]), fill=gl + (255,))
    # grip and pommel
    d.rectangle(P([(29.4, 49), (34.6, 58.5)])[0] + P([(29.4, 49), (34.6, 58.5)])[1], fill=(92, 56, 34, 255))
    for yy in (50.6, 53.0, 55.4):
        d.line(P([(29.4, yy), (34.6, yy + 1.4)]), fill=(52, 30, 18, 255), width=int(0.9 * u))
    d.ellipse(P([(29, 57.5), (35, 63.5)])[0] + P([(29, 57.5), (35, 63.5)])[1], fill=lerp(acc, dark, 0.2) + (255,))
    d.ellipse(P([(30.4, 58.6), (33.6, 61.8)])[0] + P([(30.4, 58.6), (33.6, 61.8)])[1], fill=lerp(c["glow"], (255, 255, 255), 0.5) + (255,))
    # gem in the guard
    d.polygon(P([(32, 43.4), (34.4, 46), (32, 48.6), (29.6, 46)]), fill=lerp(c["glow"], (255, 255, 255), 0.35) + (255,))

    lay = lay.rotate(-45, resample=Image.BICUBIC, center=(n / 2, n / 2))
    # glow behind
    glow = np.zeros((n, n, 4), np.float32)
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    # distance to the sword axis (the diagonal through the centre)
    dist = np.abs((xx - n / 2) + (yy - n / 2)) / math.sqrt(2) / u
    along = np.abs((xx - n / 2) - (yy - n / 2)) / math.sqrt(2) / u
    glow[..., :3] = c["glow"]
    glow[..., 3] = np.clip(np.exp(-(dist / 7.5) ** 2) * (along < 30) * 150, 0, 150)
    canvas = Image.fromarray(glow.astype(np.uint8), "RGBA")
    canvas = _blur(canvas, ss * 1.6)
    canvas.alpha_composite(lay)
    dr = ImageDraw.Draw(canvas)
    _sparkle(dr, 12 * u, 14 * u, 3.2 * u)
    _sparkle(dr, 54 * u, 50 * u, 2.4 * u, 210)
    return canvas.resize((size, size), Image.LANCZOS)


# ------------------------------------------------------------------------------------------------ armor icons
OUTLINES = {
    "helmet": [(12, 42), (12, 26), (17, 15), (25, 9), (32, 7), (39, 9), (47, 15), (52, 26), (52, 42), (44, 42), (41, 33), (23, 33), (20, 42)],
    "chest": [(6, 20), (19, 10), (26, 8), (30, 13), (34, 13), (38, 8), (45, 10), (58, 20), (55, 36), (48, 33), (47, 55), (17, 55), (16, 33), (9, 36)],
    "legs": [(13, 9), (51, 9), (53, 32), (47, 56), (34, 56), (32, 30), (30, 56), (17, 56), (11, 32)],
}
BOOT_L = [(18, 12), (30, 12), (30, 40), (31, 47), (31, 53), (8, 53), (8, 44), (18, 38)]


def _shade(mask, c, ss):
    """Colour a shape: light from the top left, dark at the bottom, outline around it."""
    n = mask.size[0]
    m = np.array(mask) > 0
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32) / n
    t = np.clip(0.88 - 0.62 * yy - 0.22 * xx + 0.10, 0, 1)[..., None]
    base, dark, light = (np.array(c[k], np.float32) for k in ("base", "dark", "light"))
    col = np.where(t > 0.5, base + (light - base) * ((t - 0.5) / 0.5) * 0.9, dark + (base - dark) * (t / 0.5))
    out = np.zeros((n, n, 4), np.uint8)
    out[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
    out[..., 3] = np.where(m, 255, 0)
    img = Image.fromarray(out, "RGBA")
    big = mask.filter(ImageFilter.MaxFilter(int(1.6 * ss) * 2 + 1))
    edge = np.array(big) > 0
    ol = np.zeros((n, n, 4), np.uint8)
    ol[..., :3] = c["dark"]
    ol[..., 3] = np.where(edge, 255, 0)
    res = Image.fromarray(ol, "RGBA")
    res.alpha_composite(img)
    # bevel: a light line at the top left edge inside the shape
    inner = mask.filter(ImageFilter.MinFilter(int(1.2 * ss) * 2 + 1))
    rim = np.array(mask).astype(np.int16) - np.array(inner).astype(np.int16)
    bv = np.zeros((n, n, 4), np.uint8)
    bv[..., :3] = c["light"]
    bv[..., 3] = np.where((rim > 0) & (yy + xx < 0.95), 150, 0)
    res.alpha_composite(Image.fromarray(bv, "RGBA"))
    return res


def _emblem(d, setid, cx, cy, r, c):
    acc, dark = c["accent"], c["dark"]
    if setid == "dragon":
        d.polygon([(cx, cy - r), (cx + r * .7, cy), (cx, cy + r), (cx - r * .7, cy)], fill=dark + (255,))
        d.polygon([(cx, cy - r * .75), (cx + r * .5, cy), (cx, cy + r * .75), (cx - r * .5, cy)], fill=acc + (255,))
    elif setid == "frost":
        for a in (0, 60, 120):
            ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
            d.line((cx - ca * r, cy - sa * r, cx + ca * r, cy + sa * r), fill=dark + (255,), width=int(r * .55))
            d.line((cx - ca * r, cy - sa * r, cx + ca * r, cy + sa * r), fill=acc + (255,), width=int(r * .3))
    elif setid == "shadow":
        d.ellipse((cx - r, cy - r * .55, cx + r, cy + r * .55), fill=dark + (255,))
        d.ellipse((cx - r * .8, cy - r * .42, cx + r * .8, cy + r * .42), fill=acc + (255,))
        d.ellipse((cx - r * .3, cy - r * .3, cx + r * .3, cy + r * .3), fill=dark + (255,))
    else:
        d.polygon([(cx, cy - r), (cx + r * .3, cy - r * .3), (cx + r, cy), (cx + r * .3, cy + r * .3), (cx, cy + r),
                   (cx - r * .3, cy + r * .3), (cx - r, cy), (cx - r * .3, cy - r * .3)], fill=dark + (255,))
        d.polygon([(cx, cy - r * .75), (cx + r * .22, cy - r * .22), (cx + r * .75, cy), (cx + r * .22, cy + r * .22), (cx, cy + r * .75),
                   (cx - r * .22, cy + r * .22), (cx - r * .75, cy), (cx - r * .22, cy - r * .22)], fill=acc + (255,))


def armor_icon(setid, piece, size=64, ss=6):
    c = SETS[setid]
    n = size * ss
    u = n / 64.0
    mask = Image.new("L", (n, n), 0)
    md = ImageDraw.Draw(mask)
    if piece == "boots":
        md.polygon([(x * u, y * u) for x, y in BOOT_L], fill=255)
        md.polygon([((64 - x) * u, y * u) for x, y in BOOT_L], fill=255)
    else:
        md.polygon([(x * u, y * u) for x, y in OUTLINES[piece]], fill=255)
    # the face opening of the helmet
    shape = _shade(mask, c, ss)
    d = ImageDraw.Draw(shape)
    acc, dark = c["accent"], c["dark"]
    if piece == "helmet":
        d.polygon([(x * u, y * u) for x, y in [(23, 27), (41, 27), (41, 32), (23, 32)]], fill=dark + (255,))
        d.polygon([(x * u, y * u) for x, y in [(30, 27), (34, 27), (34, 32), (30, 32)]], fill=lerp(dark, acc, 0.35) + (255,))
        _emblem(d, setid, 32 * u, 17 * u, 4.2 * u, c)
        # crest: a different silhouette for each set
        crest = {"dragon": [(14, 22), (7, 8), (22, 16)], "netherite": [(24, 12), (32, 2), (40, 12)], "frost": [(26, 12), (32, 1), (38, 12)],
                 "shadow": [(26, 10), (32, 1), (36, 10)], "royal": [(22, 12), (25, 4), (29, 10), (32, 2), (35, 10), (39, 4), (42, 12)]}[setid]
        if setid == "dragon":
            d.polygon([(x * u, y * u) for x, y in crest], fill=acc + (255,))
            d.polygon([((64 - x) * u, y * u) for x, y in crest], fill=acc + (255,))
        else:
            d.polygon([(x * u, y * u) for x, y in crest], fill=acc + (255,))
    elif piece == "chest":
        _emblem(d, setid, 32 * u, 31 * u, 6.5 * u, c)
        d.line([(10 * u, 24 * u), (21 * u, 31 * u)], fill=acc + (255,), width=int(1.3 * u))
        d.line([(54 * u, 24 * u), (43 * u, 31 * u)], fill=acc + (255,), width=int(1.3 * u))
        d.line([(19 * u, 50 * u), (45 * u, 50 * u)], fill=acc + (255,), width=int(1.6 * u))
    elif piece == "legs":
        d.rectangle((13.5 * u, 9.5 * u, 50.5 * u, 17 * u), fill=acc + (255,))
        d.rectangle((13.5 * u, 14.5 * u, 50.5 * u, 17 * u), fill=lerp(acc, dark, 0.45) + (255,))
        _emblem(d, setid, 32 * u, 13 * u, 3.0 * u, c)
        d.line([(32 * u, 20 * u), (32 * u, 30 * u)], fill=dark + (255,), width=int(1.1 * u))
    else:
        for x0 in (18, 46):
            d.rectangle(((x0 - 6) * u, 11.5 * u, (x0 + 6) * u, 16 * u), fill=acc + (255,))
        for x0 in (13, 51):
            _emblem(d, setid, x0 * u, 46 * u, 2.4 * u, c)
    # soft aura and sparkle
    aura = np.zeros((n, n, 4), np.float32)
    aura[..., :3] = c["base"]
    aura[..., 3] = np.array(_blur(mask, ss * 2.6)).astype(np.float32) * 0.45
    canvas = Image.fromarray(aura.astype(np.uint8), "RGBA")
    canvas.alpha_composite(shape)
    _sparkle(ImageDraw.Draw(canvas), 54 * u, 12 * u, 3.0 * u)
    return canvas.resize((size, size), Image.LANCZOS)


# --------------------------------------------------------------------------------- textures on the player
# 64x32 layout of vanilla armor: head (0,0), body/arms/legs from y=16
HEAD_RECTS = [(8, 0, 16, 8), (16, 0, 24, 8), (0, 8, 8, 16), (8, 8, 16, 16), (16, 8, 24, 16), (24, 8, 32, 16)]
BODY_RECTS = [(20, 16, 28, 20), (28, 16, 36, 20), (16, 20, 20, 32), (20, 20, 28, 32), (28, 20, 32, 32), (32, 20, 40, 32)]
ARM_RECTS = [(44, 16, 48, 20), (48, 16, 52, 20), (40, 20, 44, 32), (44, 20, 48, 32), (48, 20, 52, 32), (52, 20, 56, 32)]
LEG_RECTS = [(4, 16, 8, 20), (8, 16, 12, 20), (0, 20, 4, 32), (4, 20, 8, 32), (8, 20, 12, 32), (12, 20, 16, 32)]


def _paint(px, rect, c, rng, y_from=None, y_to=None):
    x0, y0, x1, y1 = rect
    ya = y0 if y_from is None else max(y0, y_from)
    yb = y1 if y_to is None else min(y1, y_to)
    for y in range(ya, yb):
        for x in range(x0, x1):
            t = (y - y0) / max(1, y1 - y0 - 1)
            col = lerp(c["light"], c["base"], min(1.0, t * 1.4)) if t < 0.5 else lerp(c["base"], c["dark"], (t - 0.5) * 1.6)
            if x in (x0, x1 - 1) or y in (y0, y1 - 1):          # outline of the face
                col = lerp(col, c["dark"], 0.55)
            elif x == x0 + 1 or y == y0 + 1:
                col = lerp(col, c["light"], 0.25)
            j = rng.randint(-7, 7)
            px[x, y] = tuple(max(0, min(255, v + j)) for v in col) + (255,)


def armor_layers(setid):
    c = SETS[setid]
    rng = random.Random(sum(ord(ch) for ch in setid))
    l1 = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    l2 = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    p1, p2 = l1.load(), l2.load()
    acc, dark = c["accent"], c["dark"]
    for r in HEAD_RECTS:
        _paint(p1, r, c, rng)
    for r in BODY_RECTS + ARM_RECTS:
        _paint(p1, r, c, rng)
    for r in LEG_RECTS:                                   # boots: only the lower rows of the leg
        _paint(p1, r, c, rng, y_from=27)
    for r in LEG_RECTS:                                   # leggings: whole legs
        _paint(p2, r, c, rng)
    for r in BODY_RECTS[2:]:                              # leggings: a belt on the body
        _paint(p2, r, c, rng, y_from=20, y_to=24)
    # decorations
    for x in range(9, 15):                                # helmet: visor line on the front
        p1[x, 11] = dark + (255,)
    for x in range(10, 14):
        p1[x, 12] = lerp(acc, dark, 0.2) + (255,)
    for x in range(8, 16):                                # helmet: accent band on the forehead
        p1[x, 9] = acc + (255,)
    for y in range(21, 28):                               # chestplate: emblem column on the front
        for x in (23, 24):
            p1[x, y] = acc + (255,)
    for x in range(21, 27):
        p1[x, 23] = acc + (255,)
    for y in range(20, 24):                               # shoulders: accent strip on the arms
        for x in (41, 42, 53, 54):
            p1[x, y] = acc + (255,)
    for x in range(4, 8):                                 # boots: accent cuff
        p1[x, 27] = acc + (255,)
    for x in range(20, 28):                               # leggings: belt buckle
        p2[x, 21] = acc + (255,)
    for x in range(4, 8):
        p2[x, 24] = lerp(acc, dark, 0.3) + (255,)
    return l1, l2


def attachable(setid, piece):
    layer = "2" if piece == "legs" else "1"
    geo = {"helmet": "geometry.player.armor.helmet", "chest": "geometry.player.armor.chestplate",
           "legs": "geometry.player.armor.leggings", "boots": "geometry.player.armor.boots"}[piece]
    hide = {"helmet": "variable.helmet_layer_visible = 0.0;", "chest": "variable.chest_layer_visible = 0.0;",
            "legs": "variable.leg_layer_visible = 0.0;", "boots": "variable.boot_layer_visible = 0.0;"}[piece]
    return {
        "format_version": "1.10.0",
        "minecraft:attachable": {"description": {
            "identifier": f"nexora:arm_{setid}_{piece}",
            "materials": {"default": "armor", "enchanted": "armor_enchanted"},
            "textures": {"default": f"textures/models/armor/nexora_{setid}_{layer}", "enchanted": "textures/misc/enchanted_item_glint"},
            "geometry": {"default": geo},
            "scripts": {"parent_setup": hide},
            "render_controllers": ["controller.render.armor"],
        }},
    }


def build_gear(out_dir, texture_data, write_json):
    items = os.path.join(out_dir, "textures", "items")
    os.makedirs(items, exist_ok=True)
    for sid in SWORDS:
        name = f"nexora_{sid}"
        sword_icon(sid).save(os.path.join(items, f"{name}.png"))
        texture_data[name] = {"textures": f"textures/items/{name}"}
    for setid in SETS:
        for piece in PIECES:
            name = f"nexora_arm_{setid}_{piece}"
            armor_icon(setid, piece).save(os.path.join(items, f"{name}.png"))
            texture_data[name] = {"textures": f"textures/items/{name}"}
            write_json(os.path.join(out_dir, "attachables", f"arm_{setid}_{piece}.json"), attachable(setid, piece))
