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


# ----------------------------------------------------------------------- pixel icons (16x16, vanilla look)
NETH = {"o": (20, 16, 24), "d": (46, 38, 52), "m": (82, 72, 88), "l": (128, 118, 138), "L": (170, 160, 182),
        "h": (112, 76, 44), "H": (70, 44, 24)}
GEM = {"dragon": (255, 120, 30), "frost": (110, 220, 255), "shadow": (160, 90, 255), "royal": (255, 200, 60),
       "netherite": (255, 200, 60), "swd_rage": (255, 120, 30), "swd_frost": (110, 220, 255),
       "swd_shadow": (160, 90, 255), "swd_thunder": (255, 226, 70), "swd_netherite": (255, 200, 60)}


def _grid():
    return [[None] * 16 for _ in range(16)]


def _to_image(g, scale=4):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(16):
        for x in range(16):
            v = g[y][x]
            if v is not None:
                px[x, y] = tuple(v) + (255,)
    return im.resize((16 * scale, 16 * scale), Image.NEAREST)


def _outline(g):
    out = [row[:] for row in g]
    for y in range(16):
        for x in range(16):
            if g[y][x] is None:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and g[ny][nx] is not None:
                        out[y][x] = NETH["o"]
                        break
    return out


def sword_icon(sid, size=64, ss=6):
    g = _grid()
    gem = GEM[sid]
    for k in range(10):
        x, y = 5 + k, 10 - k
        g[y][x] = NETH["L"] if k % 3 == 0 else NETH["l"]
        g[y][x + 1] = NETH["m"] if k < 9 else None
        if y + 1 < 16 and k > 0:
            g[y + 1][x + 1] = NETH["d"] if g[y + 1][x + 1] is None else g[y + 1][x + 1]
    g[1][14] = NETH["L"]
    # guard
    for (x, y) in ((2, 9), (3, 10), (4, 11), (5, 12), (6, 13)):
        g[y][x] = NETH["m"]
    for (x, y) in ((3, 9), (4, 10), (5, 11), (6, 12)):
        if g[y][x] is None:
            g[y][x] = NETH["d"]
    g[11][4] = gem
    # grip and pommel
    g[12][3], g[13][2], g[14][1] = NETH["h"], NETH["h"], NETH["H"]
    g[12][4] = g[12][4] if g[12][4] else NETH["H"]
    g[15][0] = NETH["m"]
    return _to_image(_outline(g))


SPANS = {
    "helmet": {2: [(5, 10)], 3: [(4, 11)], 4: [(3, 12)], 5: [(3, 12)], 6: [(3, 12)], 7: [(3, 12)],
               8: [(3, 5), (10, 12)], 9: [(3, 5), (10, 12)], 10: [(3, 5), (10, 12)]},
    "chest": {1: [(2, 5), (10, 13)], 2: [(1, 6), (9, 14)], 3: [(1, 14)], 4: [(1, 14)], 5: [(1, 14)], 6: [(1, 3), (4, 11), (12, 14)],
              7: [(1, 3), (4, 11), (12, 14)], 8: [(4, 11)], 9: [(4, 11)], 10: [(4, 11)], 11: [(4, 11)], 12: [(4, 11)], 13: [(4, 11)]},
    "legs": {2: [(3, 12)], 3: [(3, 12)], 4: [(3, 12)], 5: [(3, 12)], 6: [(3, 12)], 7: [(3, 12)],
             8: [(3, 6), (9, 12)], 9: [(3, 6), (9, 12)], 10: [(3, 6), (9, 12)], 11: [(3, 6), (9, 12)],
             12: [(3, 6), (9, 12)], 13: [(3, 6), (9, 12)]},
    "boots": {8: [(2, 5), (10, 13)], 9: [(2, 5), (10, 13)], 10: [(2, 5), (10, 13)], 11: [(2, 5), (10, 13)],
              12: [(1, 6), (9, 14)], 13: [(1, 6), (9, 14)]},
}


def armor_icon(setid, piece, size=64, ss=6):
    g = _grid()
    filled = set()
    for y, spans in SPANS[piece].items():
        for x0, x1 in spans:
            for x in range(x0, x1 + 1):
                filled.add((x, y))
    for (x, y) in filled:
        left, up = (x - 1, y) not in filled, (x, y - 1) not in filled
        right, down = (x + 1, y) not in filled, (x, y + 1) not in filled
        if left or up:
            col = NETH["l"]
        elif right or down:
            col = NETH["d"]
        else:
            col = NETH["m"] if (x + y) % 3 else NETH["d"] if (x * 7 + y * 3) % 11 == 0 else NETH["m"]
        g[y][x] = col
    gem = GEM[setid]
    marks = {"helmet": [(7, 5), (8, 5)], "chest": [(7, 5), (8, 5), (7, 6), (8, 6)], "legs": [(7, 3), (8, 3)],
             "boots": [(3, 9), (12, 9)]}[piece]
    for (x, y) in marks:
        if (x, y) in filled:
            g[y][x] = gem
    return _to_image(_outline(g))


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
