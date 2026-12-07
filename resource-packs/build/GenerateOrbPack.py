#!/usr/bin/env python3
"""
Builds NEXORA_Orbs_3D.mcpack: 3D models for the spheres of NEXORA_DonShop.

What it makes
  * attachables/<id>.json   one per sphere item (nexora:o_life ... nexora:o_vital_3); the model is bound to the
                            hand bone with q.item_slot_to_bone_name(context.item_slot), so ONE model is shown in
                            the right hand (main_hand) and in the left hand (off_hand).
  * models/entity/nexora_orb.geo.json   three geometries (tier 1, 2, 3): a faceted sphere made of octagon
                            slabs, orbiting beads (rings) and floating shards.
  * animations/nexora_orb.animation.json   the spin of rings and shards, plus hold poses for first/third person.
  * textures/models/orbs/<type>.png        32x32 colour strips for the models.
  * textures/items/nexora_o_*.png + item_texture.json   new round inventory icons (replace the mob-head icons).

All numbers that decide WHERE the sphere sits in the hand are collected under "HAND TUNING" below.
Run:  python3 resource-packs/build/GenerateOrbPack.py   (needs Pillow and numpy)
"""
import json
import math
import os
import shutil
import uuid
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
OUT_DIR = os.path.join(ROOT, "resource-packs", "NEXORA_Artifacts_RP")
OUT_PACK = os.path.join(ROOT, "resource-packs", "NEXORA_Artifacts.mcpack")
DIST_PACK = os.path.join(ROOT, "dist", "resource-packs", "NEXORA_Artifacts.mcpack")

# ---------------------------------------------------------------------------------------------------------
# HAND TUNING. Units are 1/16 of a block. If the sphere sits wrong in the hand, change these and run again.
#   The model is bound to the hand bone; Minecraft puts the model's (0, 24, 0) point at the hand, because
#   bound bones carry a 24 unit offset. So the sphere is built around (0, 24, 0) plus the shift below.
# ---------------------------------------------------------------------------------------------------------
HAND_CENTER_Y = 24.0           # do not change unless the whole sphere is too high or too low in every view
HAND_SHIFT = (0.0, 1.0, -2.5)  # (x, y, z) shift of the sphere from the hand point in third person
FIRST_PERSON = {
    "main_hand": {"position": (0.0, 0.0, 0.0), "scale": 1.0},
    "off_hand": {"position": (0.0, 0.0, 0.0), "scale": 1.0},
}
THIRD_PERSON = {"position": (0.0, 0.0, 0.0), "scale": 0.9}

# ---------------------------------------------------------------------------------------------------------
# Sphere types: colours for the model strips and for the inventory icon
# ---------------------------------------------------------------------------------------------------------
TYPES = {
    "life": {   # Vitality: red-pink with hearts
        "dark": (122, 21, 53), "mid": (232, 51, 95), "light": (255, 168, 190), "accent": (255, 224, 232),
        "bead": (255, 120, 150), "shard": (255, 208, 220),
    },
    "storm": {  # Storm: electric blue with a bolt
        "dark": (14, 90, 133), "mid": (53, 200, 255), "light": (233, 251, 255), "accent": (255, 242, 122),
        "bead": (190, 240, 255), "shard": (255, 246, 160),
    },
    "fury": {   # Power / fury: fire orange
        "dark": (138, 29, 0), "mid": (255, 106, 0), "light": (255, 211, 107), "accent": (255, 242, 168),
        "bead": (255, 190, 70), "shard": (255, 236, 150),
    },
    "abyss": {  # Guard / abyss: deep violet crystals
        "dark": (28, 11, 68), "mid": (106, 47, 214), "light": (201, 160, 255), "accent": (231, 184, 255),
        "bead": (190, 130, 255), "shard": (235, 205, 255),
    },
}

# The three families sold in /donshop. Berserk = fire, Guard = blue steel, Vitality = green life.
TYPES["power"] = {
    "dark": (110, 12, 0), "mid": (236, 70, 10), "light": (255, 190, 80), "accent": (255, 240, 160),
    "bead": (255, 150, 40), "shard": (255, 230, 130),
}
TYPES["guard"] = {
    "dark": (10, 40, 100), "mid": (40, 130, 235), "light": (170, 225, 255), "accent": (230, 247, 255),
    "bead": (150, 205, 255), "shard": (225, 244, 255),
}
TYPES["vital"] = {
    "dark": (8, 90, 45), "mid": (40, 200, 100), "light": (170, 255, 190), "accent": (235, 255, 230),
    "bead": (120, 240, 150), "shard": (220, 255, 225),
}
# --- NEXORA_Artifacts: own spheres (item ids nexora:sph_*) -----------------------------------------------
TYPES["vampire"] = {"dark": (60, 0, 16), "mid": (170, 10, 45), "light": (255, 110, 130), "accent": (255, 200, 205),
                    "bead": (230, 40, 70), "shard": (255, 160, 170)}
TYPES["shadow"] = {"dark": (8, 6, 28), "mid": (60, 36, 130), "light": (150, 120, 230), "accent": (110, 235, 255),
                   "bead": (120, 90, 220), "shard": (150, 240, 255)}
TYPES["titan"] = {"dark": (110, 70, 10), "mid": (232, 170, 40), "light": (255, 232, 150), "accent": (255, 250, 215),
                  "bead": (255, 200, 70), "shard": (255, 240, 170)}
TYPES["gale"] = {"dark": (30, 110, 110), "mid": (110, 225, 205), "light": (225, 255, 248), "accent": (255, 255, 255),
                 "bead": (190, 250, 238), "shard": (245, 255, 252)}
TYPES["magma"] = {"dark": (40, 10, 6), "mid": (170, 40, 10), "light": (255, 140, 40), "accent": (255, 230, 90),
                  "bead": (255, 110, 30), "shard": (255, 200, 80)}
TYPES["lunar"] = {"dark": (50, 50, 90), "mid": (170, 175, 225), "light": (240, 242, 255), "accent": (255, 255, 235),
                  "bead": (210, 215, 255), "shard": (250, 250, 225)}
ART_SPHERES = {
    "sph_gale": ("gale", 1), "sph_magma": ("magma", 2), "sph_lunar": ("lunar", 2),
    "sph_shadow": ("shadow", 2), "sph_vampire": ("vampire", 3), "sph_titan": ("titan", 3),
}
# --- NEXORA_Artifacts: talismans (item ids nexora:tal_*), flat 2D icons ------------------------------------
TAL = {
    "tal_hawk":    {"dark": (20, 90, 150), "mid": (70, 175, 245), "light": (190, 232, 255), "accent": (255, 255, 255)},
    "tal_aqua":    {"dark": (5, 80, 100), "mid": (20, 190, 200), "light": (150, 245, 240), "accent": (235, 255, 255)},
    "tal_miner":   {"dark": (70, 45, 25), "mid": (160, 110, 60), "light": (235, 190, 120), "accent": (255, 240, 200)},
    "tal_satiety": {"dark": (120, 40, 5), "mid": (240, 120, 30), "light": (255, 205, 110), "accent": (255, 248, 220)},
    "tal_aegis":   {"dark": (40, 50, 85), "mid": (110, 135, 190), "light": (210, 225, 250), "accent": (255, 255, 255)},
    "tal_warlord": {"dark": (90, 5, 20), "mid": (205, 30, 55), "light": (255, 140, 150), "accent": (255, 232, 232)},
}
POT = {
    "pot_rage":  {"liq": (235, 50, 30), "liq2": (255, 150, 40), "glass": (255, 225, 215)},
    "pot_swift": {"liq": (30, 190, 255), "liq2": (170, 250, 255), "glass": (225, 250, 255)},
    "pot_stone": {"liq": (120, 118, 130), "liq2": (200, 196, 205), "glass": (235, 235, 245)},
    "pot_heal":  {"liq": (255, 60, 130), "liq2": (255, 170, 205), "glass": (255, 228, 240)},
    "pot_dive":  {"liq": (20, 90, 215), "liq2": (60, 215, 230), "glass": (215, 238, 255)},
    "pot_fire":  {"liq": (255, 150, 10), "liq2": (255, 232, 90), "glass": (255, 242, 210)},
}
TIER_COLORS = [(90, 220, 90), (255, 205, 60), (255, 70, 70)]   # I green, II yellow, III red, like the shop names

ORBS = {}
ORBS.update(ART_SPHERES)

TIER_RADIUS = {1: 3.1, 2: 3.5, 3: 3.9}
LAYERS = 8
TEX_W = TEX_H = 32
ROW_SHELL, ROW_BEAD, ROW_SHARD = 0, 16, 20  # first row of each strip group in the model texture


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


# ----------------------------------------------------------------------------------------------------- model
def faces(v):
    return {side: {"uv": [0, v], "uv_size": [16, 1]} for side in ("north", "east", "south", "west", "up", "down")}


def cube(origin, size, row, pivot=None, rotation=None):
    c = {"origin": [round(x, 4) for x in origin], "size": [round(x, 4) for x in size], "uv": faces(row)}
    if rotation:
        c["pivot"] = [round(x, 4) for x in pivot]
        c["rotation"] = list(rotation)
    return c


def shell_cubes(radius, cx, cy, cz):
    """A sphere out of horizontal slabs. Every slab is a regular octagon built from four thin boxes at 0, 45,
    90 and 135 degrees (their union is the octagon). Slabs low and high on the sphere are smaller."""
    out = []
    t = 2.0 * radius / LAYERS
    for i in range(LAYERS):
        y = -radius + (i + 0.5) * t
        r = math.sqrt(max(radius * radius - y * y, 0.0)) + 0.25  # +0.25: the octagon sits just outside the circle
        h = r * math.cos(math.radians(22.5))                       # apothem of the octagon
        e = 2.0 * h * math.tan(math.radians(22.5))                 # width of one box
        row = min(15, int(round(i / (LAYERS - 1) * 15)))           # top slab = lightest row
        row = 15 - row                                             # i = 0 is the bottom slab, so flip
        for ang in (0, 45, 90, 135):
            out.append(cube(
                (cx - h, cy + y - t / 2, cz - e / 2), (2 * h, t, e), row,
                pivot=(cx, cy + y, cz), rotation=(0, ang, 0) if ang else None))
    return out


def beads(count, radius, size, row, cx, cy, cz):
    out = []
    for k in range(count):
        a = 2 * math.pi * k / count
        x, z = cx + radius * math.cos(a), cz + radius * math.sin(a)
        out.append(cube((x - size / 2, cy - size / 2, z - size / 2), (size, size, size), row))
    return out


def shards(count, radius, size, row, cx, cy, cz):
    out = []
    for k in range(count):
        a = 2 * math.pi * k / count + math.pi / 4
        x, z = cx + radius * math.cos(a), cz + radius * math.sin(a)
        y = cy + (1.2 if k % 2 == 0 else -1.2)
        out.append(cube((x - size / 2, y - size, z - size / 2), (size, size * 2, size), row,
                        pivot=(x, y, z), rotation=(45, 45, 0)))
    return out


def geometry(tier):
    cx, cy, cz = HAND_SHIFT[0], HAND_CENTER_Y + HAND_SHIFT[1], HAND_SHIFT[2]
    radius = TIER_RADIUS[tier]
    bones = [{
        "name": "orb", "pivot": [cx, cy, cz],
        "binding": "q.item_slot_to_bone_name(context.item_slot)",
        "cubes": shell_cubes(radius, cx, cy, cz),
    }]
    # Tier 1: one ring of beads. Tier 2: two rings. Tier 3: two rings and four shards.
    bones.append({"name": "ring1", "parent": "orb", "pivot": [cx, cy, cz],
                  "cubes": beads(8, radius + 2.2, 1.1, ROW_BEAD, cx, cy, cz)})
    if tier >= 2:
        bones.append({"name": "ring2_tilt", "parent": "orb", "pivot": [cx, cy, cz], "rotation": [62, 0, 24]})
        bones.append({"name": "ring2", "parent": "ring2_tilt", "pivot": [cx, cy, cz],
                      "cubes": beads(10, radius + 3.0, 1.0, ROW_BEAD, cx, cy, cz)})
    if tier >= 3:
        bones.append({"name": "shards", "parent": "orb", "pivot": [cx, cy, cz],
                      "cubes": shards(4, radius + 4.6, 0.9, ROW_SHARD + 1, cx, cy, cz)})
    return {
        "description": {
            "identifier": f"geometry.nexora_orb_{tier}",
            "texture_width": TEX_W, "texture_height": TEX_H,
            "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 1.5, 0],
        },
        "bones": bones,
    }


def animations():
    def spin(seconds, degrees):
        return {"0.0": {"rotation": [0, 0, 0], "lerp_mode": "linear"},
                f"{seconds}": {"rotation": [0, degrees, 0], "lerp_mode": "linear"}}

    def pose(position, scale):
        return {"loop": True, "bones": {"orb": {"position": list(position), "scale": scale}}}

    spin_anim = {"loop": True, "animation_length": 6.0, "bones": {
        "ring1": {"rotation": spin(6.0, 360)},
        "ring2": {"rotation": spin(4.0, -360)},
        "shards": {"rotation": spin(5.0, 360)},
    }}
    # the second ring and the shards share one length: keyframes beyond 6 would be cut, so use 6 for all
    spin_anim["bones"]["ring2"]["rotation"] = spin(6.0, -720)
    spin_anim["bones"]["shards"]["rotation"] = spin(6.0, 360)
    anims = {
        "animation.nexora_orb.spin": spin_anim,
        "animation.nexora_orb.hold_third_person": pose(THIRD_PERSON["position"], THIRD_PERSON["scale"]),
        "animation.nexora_orb.hold_first_person_main": pose(**FIRST_PERSON["main_hand"]),
        "animation.nexora_orb.hold_first_person_off": pose(**FIRST_PERSON["off_hand"]),
    }
    return {"format_version": "1.8.0", "animations": anims}


def attachable(item_id, kind, tier):
    return {
        "format_version": "1.10.0",
        "minecraft:attachable": {"description": {
            "identifier": f"nexora:{item_id}",
            "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
            "textures": {"default": f"textures/models/orbs/{kind}", "enchanted": "textures/misc/enchanted_item_glint"},
            "geometry": {"default": f"geometry.nexora_orb_{tier}"},
            "animations": {
                "spin": "animation.nexora_orb.spin",
                "hold_third_person": "animation.nexora_orb.hold_third_person",
                "hold_first_person_main": "animation.nexora_orb.hold_first_person_main",
                "hold_first_person_off": "animation.nexora_orb.hold_first_person_off",
            },
            "scripts": {"animate": [
                "spin",
                {"hold_third_person": "context.is_first_person == 0.0"},
                {"hold_first_person_main": "context.is_first_person == 1.0 && context.item_slot == 'main_hand'"},
                {"hold_first_person_off": "context.is_first_person == 1.0 && context.item_slot == 'off_hand'"},
            ]},
            "render_controllers": ["controller.render.item_default"],
        }},
    }


# --------------------------------------------------------------------------------------------------- textures
def model_texture(colors):
    im = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
    px = im.load()
    for r in range(16):  # shell: light at the top (row 0) to dark at the bottom (row 15)
        t = r / 15.0
        c = lerp(colors["light"], colors["mid"], t / 0.45) if t < 0.45 else lerp(colors["mid"], colors["dark"], (t - 0.45) / 0.55)
        for x in range(16):
            px[x, ROW_SHELL + r] = c + (255,)
    for r in range(4):   # beads: bright with a slightly darker bottom row
        c = lerp(colors["bead"], colors["mid"], r / 6.0)
        for x in range(16):
            px[x, ROW_BEAD + r] = c + (255,)
    for r in range(4):   # shards
        c = lerp(colors["shard"], colors["light"], r / 4.0)
        for x in range(16):
            px[x, ROW_SHARD + r] = c + (255,)
    return im


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def icon(kind, colors, size=64, ss=4):
    """Round glossy sphere for the inventory, rendered large and shrunk for clean edges."""
    n = size * ss
    y, x = np.mgrid[0:n, 0:n].astype(np.float32)
    cx = cy = n / 2
    R = n * 0.34
    dx, dy = (x - cx) / R, (y - cy) / R
    d2 = dx * dx + dy * dy
    inside = d2 <= 1.0
    nz = np.sqrt(np.clip(1.0 - d2, 0, 1))
    normal = np.stack([dx, dy, nz], -1)
    light = np.array([-0.45, -0.55, 0.70]); light /= np.linalg.norm(light)
    diff = np.clip(normal @ light, 0, 1)
    half = light + np.array([0, 0, 1.0]); half /= np.linalg.norm(half)
    spec = np.clip(normal @ half, 0, 1) ** 55
    rim = (1.0 - nz) ** 3

    dark, mid, lite, acc = (np.array(colors[k], np.float32) for k in ("dark", "mid", "light", "accent"))
    t = diff[..., None]
    base = np.where(t < 0.55, dark + (mid - dark) * (t / 0.55), mid + (lite - mid) * ((t - 0.55) / 0.45))
    rgb = base + acc * (rim[..., None] * 0.35) + 255 * spec[..., None] * 0.9
    rgb = np.clip(rgb, 0, 255)
    alpha = np.where(inside, 255.0, 0.0)
    orb = np.dstack([rgb, alpha]).astype(np.uint8)
    img = Image.fromarray(orb, "RGBA")

    # soft aura behind the orb
    aura = np.zeros((n, n, 4), np.float32)
    g = np.exp(-np.clip(d2 - 0.8, 0, None) * 2.4) * (d2 > 0.6)
    aura[..., :3] = mid
    aura[..., 3] = np.clip(g * 150, 0, 150)
    glow = Image.fromarray(aura.astype(np.uint8), "RGBA").filter(ImageFilter.GaussianBlur(ss * 2.5))
    canvas = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    canvas.alpha_composite(glow)
    canvas.alpha_composite(img)

    dr = ImageDraw.Draw(canvas)
    u = n / 64.0
    ac = tuple(colors["accent"]) + (255,)
    dk = tuple(colors["dark"]) + (255,)
    if kind == "life":      # two small hearts
        for hx, hy, s in ((50, 14, 4.6), (14, 20, 3.4)):
            heart(dr, hx * u, hy * u, s * u, tuple(colors["mid"]) + (255,), ac)
    elif kind == "storm":   # lightning bolt over the sphere
        bolt = [(36, 9), (24, 33), (31, 33), (26, 55), (43, 26), (35, 26), (41, 9)]
        pts = [(px * u, py * u) for px, py in bolt]
        dr.polygon([(px + 1.5 * u, py + 1.5 * u) for px, py in pts], fill=dk)
        dr.polygon(pts, fill=ac)
    elif kind == "fury":    # flame tongues on top
        for fx, fh, w in ((22, 12, 5), (32, 6, 6), (42, 13, 5), (27, 10, 3), (38, 9, 3)):
            dr.polygon([((fx - w) * u, 21 * u), (fx * u, fh * u), ((fx + w) * u, 21 * u)],
                       fill=tuple(lerp(colors["mid"], colors["light"], 0.35)) + (255,))
            dr.polygon([((fx - w * .5) * u, 21 * u), (fx * u, (fh + 4) * u), ((fx + w * .5) * u, 21 * u)], fill=ac)
    else:                   # abyss: crystal spikes around the sphere
        for ang, ln in ((-60, 12), (-20, 9), (200, 11), (240, 8), (-100, 9)):
            a = math.radians(ang)
            bx, by = 32 + 20 * math.cos(a), 32 + 20 * math.sin(a)
            tx, ty = 32 + (20 + ln) * math.cos(a), 32 + (20 + ln) * math.sin(a)
            nx, ny = -math.sin(a) * 3, math.cos(a) * 3
            dr.polygon([((bx - nx) * u, (by - ny) * u), ((bx + nx) * u, (by + ny) * u), (tx * u, ty * u)],
                       fill=tuple(colors["light"]) + (255,))
    # sparkle cross in the lower right, like the old icons had
    sx, sy = 52 * u, 50 * u
    dr.polygon([(sx, sy - 5 * u), (sx + 1.3 * u, sy - 1.3 * u), (sx + 5 * u, sy), (sx + 1.3 * u, sy + 1.3 * u),
                (sx, sy + 5 * u), (sx - 1.3 * u, sy + 1.3 * u), (sx - 5 * u, sy), (sx - 1.3 * u, sy - 1.3 * u)],
               fill=(255, 255, 255, 235))
    return canvas.resize((size, size), Image.LANCZOS)


def heart(dr, cx, cy, s, fill, hi):
    pts = []
    for k in range(0, 360, 12):
        t = math.radians(k)
        px = 16 * math.sin(t) ** 3
        py = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((cx + px / 16.0 * s, cy + py / 16.0 * s))
    dr.polygon(pts, fill=fill)
    dr.ellipse((cx - s * 0.55, cy - s * 0.6, cx - s * 0.2, cy - s * 0.25), fill=hi)



# ------------------------------------------------------------------------------------- family icons (shop)
def _blur(img, r):
    return img.filter(ImageFilter.GaussianBlur(r))


def _flame(dr, cx, base_y, w, h, outer, inner, lean=0.0):
    """One flame tongue: a teardrop that narrows to a curved tip."""
    pts = []
    steps = 14
    for i in range(steps + 1):                       # left edge, bottom to tip
        t = i / steps
        pts.append((cx - w * (1 - t) ** 0.8 + lean * h * t * t, base_y - h * t))
    for i in range(steps, -1, -1):                   # right edge, tip to bottom
        t = i / steps
        pts.append((cx + w * (1 - t) ** 0.8 + lean * h * t * t, base_y - h * t))
    dr.polygon(pts, fill=outer + (255,))
    ip = [(cx + (x - cx) * 0.52 + lean * 0.2 * h * ((base_y - y) / h) ** 2, base_y - (base_y - y) * 0.72) for x, y in pts]
    dr.polygon(ip, fill=inner + (255,))


def _gem(dr, cx, cy, r, col):
    dr.polygon([(cx, cy - r), (cx + r * 0.9, cy), (cx, cy + r), (cx - r * 0.9, cy)], fill=col + (255,))
    dr.polygon([(cx, cy - r), (cx + r * 0.9, cy), (cx, cy)], fill=lerp(col, (255, 255, 255), 0.55) + (255,))
    dr.polygon([(cx, cy), (cx + r * 0.9, cy), (cx, cy + r)], fill=lerp(col, (0, 0, 0), 0.35) + (255,))
    dr.polygon([(cx, cy - r), (cx - r * 0.9, cy), (cx, cy)], fill=lerp(col, (255, 255, 255), 0.25) + (255,))


def _sparkle(dr, x, y, r, a=235):
    dr.polygon([(x, y - r), (x + r * .25, y - r * .25), (x + r, y), (x + r * .25, y + r * .25),
                (x, y + r), (x - r * .25, y + r * .25), (x - r, y), (x - r * .25, y - r * .25)],
               fill=(255, 255, 255, a))


def family_icon(family, tier, size=64, ss=6):
    n = size * ss
    u = n / 64.0
    c = TYPES[family]
    cx, cy = 32 * u, 29 * u
    R = (15.0 + 1.6 * (tier - 1)) * u
    acc = tuple(c["accent"])
    canvas = Image.new("RGBA", (n, n), (0, 0, 0, 0))

    # aura behind everything
    y, x = np.mgrid[0:n, 0:n].astype(np.float32)
    dd = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / R
    gl = np.clip(np.exp(-np.clip(dd - 0.9, 0, None) * (2.3 - 0.35 * tier)) * (dd > 0.5), 0, 1)
    aura = np.zeros((n, n, 4), np.float32)
    aura[..., :3] = c["mid"]
    aura[..., 3] = gl * (110 + 30 * tier)
    canvas.alpha_composite(_blur(Image.fromarray(aura.astype(np.uint8), "RGBA"), ss * 1.6))

    back = Image.new("RGBA", (n, n), (0, 0, 0, 0)); bd = ImageDraw.Draw(back)
    front = Image.new("RGBA", (n, n), (0, 0, 0, 0)); fd = ImageDraw.Draw(front)

    if family == "power":      # flames burning around the top of the sphere
        count = 3 + 2 * (tier - 1)
        outer, inner = (255, 96, 8), (255, 214, 96)
        for i in range(count):
            t = (i / (count - 1) - 0.5) * 2.0                       # -1 .. 1
            fx = cx + t * R * 0.78
            h = R * (1.05 - 0.38 * abs(t)) * (1.22 + 0.12 * tier) + (3 * u if i % 2 else 0)
            _flame(bd, fx, cy - R * 0.28 + abs(t) * R * 0.38, R * 0.35, h, outer, inner, lean=t * 0.28)
        if tier == 3:          # two horns of dark fire behind
            for sgn in (-1, 1):
                _flame(bd, cx + sgn * R * 1.0, cy - R * 0.1, R * 0.20, R * 1.3, (150, 20, 0), (255, 120, 20), lean=sgn * 0.5)
    elif family == "guard":    # steel ring and plates
        ring_col, ring_dk = (196, 214, 240), (62, 84, 130)
        rx, ry = R * 1.42, R * 0.46
        bbox = (cx - rx, cy + R * 0.12 - ry, cx + rx, cy + R * 0.12 + ry)
        w = int(max(2, (1.6 + 0.5 * tier) * u))
        bd.arc(bbox, 180, 360, fill=ring_dk + (255,), width=w)       # back half behind the sphere
        fd.arc(bbox, 0, 180, fill=ring_col + (255,), width=w)        # front half over the sphere
        fd.arc((bbox[0], bbox[1] + w * 0.4, bbox[2], bbox[3] + w * 0.4), 20, 160, fill=ring_dk + (200,), width=max(1, w // 3))
        if tier >= 2:          # four shield plates
            for ang, rr in ((270, 1.42), (90, 1.42), (0, 1.0), (180, 1.0)):
                px = cx + math.cos(math.radians(ang)) * R * rr * (1.0 if ang in (0, 180) else 0.0)
                py = cy + math.sin(math.radians(ang)) * R * 1.32
                if ang in (0, 180):
                    px, py = cx + math.cos(math.radians(ang)) * R * 1.48, cy + R * 0.12
                sx, sy = 3.0 * u, 4.2 * u
                tgt = fd if ang in (90, 0, 180) else bd
                tgt.polygon([(px, py - sy), (px + sx, py), (px, py + sy), (px - sx, py)], fill=ring_col + (255,))
                tgt.polygon([(px, py - sy * .6), (px + sx * .55, py), (px, py + sy * .6), (px - sx * .55, py)], fill=tuple(c["mid"]) + (255,))
        if tier == 3:          # wing spikes on both sides
            for sgn in (-1, 1):
                for k, (dx, dy, ln) in enumerate(((1.7, -0.4, 9), (1.9, -0.05, 11), (1.7, 0.3, 8))):
                    x0, y0 = cx + sgn * R * 1.25, cy + R * dy * 0.7
                    bd.polygon([(x0, y0 - 1.3 * u), (x0 + sgn * ln * u, y0 + (k - 1) * 3 * u), (x0, y0 + 1.3 * u)],
                               fill=lerp(ring_col, (255, 255, 255), 0.4) + (255,))
    elif family == "vampire":  # bat wings behind, a blood drop in front
        wing, edge, k = (46, 6, 22), (235, 50, 80), 0.84
        for sgn in (-1, 1):
            def P(a, b):
                return (cx + sgn * R * a * k, cy + R * b * k)
            pts = [P(0.85, -0.2), P(1.55, -1.25), P(2.05, -0.85), P(1.95, -0.1), P(1.65, 0.2),
                   P(1.45, 0.75), P(1.2, 0.3), P(0.95, 0.75), P(0.85, 0.4)]
            bd.polygon(pts, fill=wing + (255,))
            bd.line(pts + [pts[0]], fill=edge + (255,), width=int(1.3 * u))
        px, py, rr = cx + R * 0.02, cy + R * 0.12, R * 0.30
        drop = [(px, py - rr * 2.0)] + [(px + rr * math.cos(math.radians(t)), py + rr * 0.15 + rr * math.sin(math.radians(t)))
                                          for t in range(210, -31, -12)]
        fd.polygon(drop, fill=(255, 226, 230, 235))
        fd.polygon([(x * 0.0 + px + (x - px) * 0.62, py + (y - py) * 0.62 + rr * 0.1) for x, y in drop],
                   fill=(150, 8, 36, 235))
    elif family == "shadow":   # dark wisps above, two glowing eyes
        for i, t in enumerate((-0.7, 0.0, 0.7)):
            _flame(bd, cx + t * R * 0.85, cy - R * 0.2 + abs(t) * R * 0.3, R * 0.34,
                   R * (1.5 - 0.35 * abs(t)), (36, 20, 90), (90, 230, 255), lean=t * 0.3)
        for sgn in (-1, 1):
            ex, ey = cx + sgn * R * 0.34, cy + R * 0.02
            fd.polygon([(ex - R * 0.2, ey + R * 0.06), (ex + sgn * R * 0.05, ey - R * 0.12), (ex + R * 0.2, ey + R * 0.06),
                        (ex, ey + R * 0.14)], fill=(150, 245, 255, 255))
    elif family == "titan":    # golden crown spikes behind, a gold band across
        gold, gold_dk = (255, 215, 90), (130, 85, 10)
        for i in range(5):
            sx0 = cx + (i - 2) * R * 0.52
            h = R * (0.85 if i % 2 == 0 else 0.58)
            bd.polygon([(sx0 - R * 0.3, cy - R * 0.55), (sx0, cy - R * 0.55 - h), (sx0 + R * 0.3, cy - R * 0.55)],
                       fill=gold + (255,))
            bd.polygon([(sx0 - R * 0.12, cy - R * 0.55), (sx0, cy - R * 0.55 - h * 0.7), (sx0 + R * 0.12, cy - R * 0.55)],
                       fill=(255, 245, 190, 255))
        rx, ry = R * 1.12, R * 0.34
        bbox = (cx - rx, cy + R * 0.10 - ry, cx + rx, cy + R * 0.10 + ry)
        w = int(max(2, 2.2 * u))
        fd.arc(bbox, 8, 172, fill=gold_dk + (255,), width=w + int(u))
        fd.arc(bbox, 8, 172, fill=gold + (255,), width=w)
        for ang in (35, 90, 145):
            a = math.radians(ang)
            fd.ellipse((cx + math.cos(a) * rx - 1.3 * u, cy + R * 0.10 + math.sin(a) * ry - 1.3 * u,
                        cx + math.cos(a) * rx + 1.3 * u, cy + R * 0.10 + math.sin(a) * ry + 1.3 * u),
                       fill=(255, 250, 200, 255))
    elif family == "gale":     # wind arcs curling around the sphere
        wc = (240, 255, 250)
        for bb, a0, a1, wd in (((-1.55, -1.1, 1.55, 1.1), 200, 330, 1.7), ((-1.38, -0.95, 1.38, 0.95), 15, 135, 1.5),
                               ((-1.75, -0.6, 1.75, 1.4), 150, 215, 1.3)):
            box = (cx + bb[0] * R, cy + bb[1] * R, cx + bb[2] * R, cy + bb[3] * R)
            fd.arc(box, a0, a1, fill=wc + (235,), width=int(wd * u))
            ex = cx + math.cos(math.radians(a1)) * bb[2] * R
            ey = cy + math.sin(math.radians(a1)) * bb[3] * R
            fd.ellipse((ex - 1.4 * u, ey - 1.4 * u, ex + 1.4 * u, ey + 1.4 * u), fill=wc + (235,))
    elif family == "magma":    # dark fire above, glowing cracks on the sphere
        for i, t in enumerate((-0.6, 0.0, 0.6)):
            _flame(bd, cx + t * R * 0.8, cy - R * 0.25 + abs(t) * R * 0.35, R * 0.3,
                   R * (1.25 - 0.4 * abs(t)), (150, 25, 0), (255, 160, 25), lean=t * 0.3)
        for line, wd in ((((-0.55, -0.45), (-0.2, -0.1), (-0.38, 0.2), (0.0, 0.36), (0.12, 0.7)), 1.5),
                         (((-0.2, -0.1), (0.15, -0.16), (0.42, -0.5)), 1.2), (((0.0, 0.36), (0.4, 0.3), (0.62, 0.5)), 1.1)):
            pts = [(cx + a * R, cy + b * R) for a, b in line]
            fd.line(pts, fill=(255, 120, 10, 220), width=int((wd + 1.4) * u))
            fd.line(pts, fill=(255, 235, 110, 255), width=int(wd * u))
    elif family == "lunar":    # crescent moon and stars
        mask = Image.new("L", (n, n), 0)
        md = ImageDraw.Draw(mask)
        mx, my, mr = cx + R * 1.12, cy - R * 0.95, R * 0.62
        md.ellipse((mx - mr, my - mr, mx + mr, my + mr), fill=255)
        md.ellipse((mx - mr * 0.55, my - mr * 1.05, mx + mr * 1.35, my + mr * 0.85), fill=0)
        moon = Image.new("RGBA", (n, n), (255, 252, 225, 255))
        moon.putalpha(mask)
        front.alpha_composite(moon)
        _sparkle(fd, cx - R * 1.15, cy - R * 0.9, 2.8 * u)
        _sparkle(fd, cx + R * 0.1, cy - R * 1.45, 2.0 * u, 210)
        _sparkle(fd, cx - R * 1.3, cy + R * 0.5, 2.0 * u, 200)
    else:                      # vital: hearts and leaves
        heart_col, heart_hi = (255, 70, 112), (255, 205, 220)
        spots = [(51, 13, 4.8), (12, 17, 3.8), (55, 36, 3.4)][:tier]
        for hx, hy, hs in spots:
            heart(fd, hx * u, hy * u, hs * u, heart_col + (255,), heart_hi + (255,))
        # a soft white plus sign on the sphere, the sign of healing
        pw, pl = R * 0.23, R * 0.74
        pcx, pcy = cx + R * 0.10, cy + R * 0.14
        for off, a in ((1.2 * u, 70), (0, 190)):
            fd.rectangle((pcx - pw + off, pcy - pl * 0.5 + off, pcx + pw + off, pcy + pl * 0.5 + off),
                         fill=(255, 255, 255, a) if off == 0 else (8, 90, 45, a))
            fd.rectangle((pcx - pl * 0.5 + off, pcy - pw + off, pcx + pl * 0.5 + off, pcy + pw + off),
                         fill=(255, 255, 255, a) if off == 0 else (8, 90, 45, a))

    canvas.alpha_composite(back)

    # the sphere: glassy shading, glowing core, soft swirl, rim light
    dx, dy = (x - cx) / R, (y - cy) / R
    d2 = dx * dx + dy * dy
    inside = d2 <= 1.0
    nz = np.sqrt(np.clip(1 - d2, 0, 1))
    nrm = np.stack([dx, dy, nz], -1)
    L = np.array([-0.45, -0.58, 0.68]); L /= np.linalg.norm(L)
    diff = np.clip(nrm @ L, 0, 1)
    ang = np.arctan2(dy, dx)
    swirl = 0.5 + 0.5 * np.sin(5 * ang + 9 * np.sqrt(d2) - 1.2)
    t = np.clip(diff * 0.85 + 0.18 + (swirl - 0.5) * (0.10 + 0.05 * tier) * nz, 0, 1)[..., None]
    dark, mid, lite, ac = (np.array(c[k], np.float32) for k in ("dark", "mid", "light", "accent"))
    col = np.where(t < 0.55, dark + (mid - dark) * (t / 0.55), mid + (lite - mid) * ((t - 0.55) / 0.45))
    core = np.exp(-d2 * 3.2)[..., None]
    col = col + ac * core * (0.28 + 0.06 * tier)
    rim = np.clip(((1 - nz) ** 2.2) * np.clip(nrm @ np.array([0.55, 0.62, 0.3]), 0, 1) * 1.7, 0, 1)[..., None]
    col = col + ac * rim * 0.9
    edge = np.clip((np.sqrt(d2) - 0.90) / 0.10, 0, 1)[..., None]
    col = col * (1 - edge * 0.6) + dark * 0.4 * edge
    spec = (np.clip(nrm @ ((L + np.array([0, 0, 1.0])) / np.linalg.norm(L + np.array([0, 0, 1.0]))), 0, 1)) ** 60
    col = col + 255 * spec[..., None] * 0.95
    rgb = np.clip(col, 0, 255)
    sph = np.dstack([rgb, np.where(inside, 255.0, 0.0)]).astype(np.uint8)
    canvas.alpha_composite(Image.fromarray(sph, "RGBA"))
    # big soft highlight, top left
    hl = Image.new("RGBA", (n, n), (0, 0, 0, 0)); hd = ImageDraw.Draw(hl)
    hd.ellipse((cx - R * 0.66, cy - R * 0.74, cx - R * 0.10, cy - R * 0.30), fill=(255, 255, 255, 120))
    canvas.alpha_composite(_blur(hl, ss * 0.8))

    canvas.alpha_composite(front)
    dr = ImageDraw.Draw(canvas)
    # tier pips under the sphere
    gap = 7.5 * u
    for i in range(tier):
        px = 32 * u + (i - (tier - 1) / 2) * gap
        _gem(dr, px, 57.5 * u, 3.1 * u, TIER_COLORS[tier - 1])
    # sparkles
    _sparkle(dr, 50 * u, 45 * u, (3.6 + 0.6 * tier) * u)
    if tier >= 2:
        _sparkle(dr, 13 * u, 40 * u, 2.6 * u, 215)
    if tier == 3:
        _sparkle(dr, 20 * u, 8 * u, 2.2 * u, 200)
    return canvas.resize((size, size), Image.LANCZOS)


# ------------------------------------------------------------------------------------- talisman icons
def _rot(pts, deg, cx, cy, R):
    a = math.radians(deg)
    ca, sa = math.cos(a), math.sin(a)
    return [(cx + (x * ca - y * sa) * R, cy + (x * sa + y * ca) * R) for x, y in pts]


def _leaf(x0, y0, deg, ln, w):
    a = math.radians(deg)
    dx, dy = math.cos(a), math.sin(a)
    nx, ny = -dy, dx
    out = []
    for i in range(9):
        t = i / 8
        out.append((x0 + dx * ln * t + nx * w * math.sin(math.pi * t) ** 0.8, y0 + dy * ln * t + ny * w * math.sin(math.pi * t) ** 0.8))
    for i in range(8, -1, -1):
        t = i / 8
        out.append((x0 + dx * ln * t - nx * w * math.sin(math.pi * t) ** 0.8, y0 + dy * ln * t - ny * w * math.sin(math.pi * t) ** 0.8))
    return out


def talisman_icon(kind, size=64, ss=6):
    """A gold medallion on a chain. The picture in the middle tells the effect."""
    n = size * ss
    u = n / 64.0
    c = TAL[kind]
    cx, cy, R = 32 * u, 37 * u, 20.5 * u
    gold, gold_dk, gold_lt = (240, 190, 70), (120, 78, 12), (255, 238, 160)
    canvas = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    y, x = np.mgrid[0:n, 0:n].astype(np.float32)
    dist = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / R

    aura = np.zeros((n, n, 4), np.float32)
    aura[..., :3] = c["mid"]
    aura[..., 3] = np.clip(np.exp(-np.clip(dist - 0.95, 0, None) * 2.6) * (dist > 0.6), 0, 1) * 120
    canvas.alpha_composite(_blur(Image.fromarray(aura.astype(np.uint8), "RGBA"), ss * 1.6))

    d = ImageDraw.Draw(canvas)
    # chain: two links going up to a bail ring
    chain_dk, chain = (110, 110, 125, 255), (215, 218, 232, 255)
    for k in range(4):
        ly = (13 - 3.2 * k) * u
        d.ellipse((cx - 2.0 * u, ly - 2.0 * u, cx + 2.0 * u, ly + 2.0 * u), outline=chain_dk, width=int(1.5 * u))
        d.ellipse((cx - 2.0 * u + 0.4 * u, ly - 2.0 * u, cx + 2.0 * u + 0.4 * u, ly + 2.0 * u), outline=chain, width=int(0.9 * u))
    d.ellipse((cx - 4.2 * u, 14.5 * u, cx + 4.2 * u, 20.5 * u), outline=gold_dk + (255,), width=int(2.1 * u))
    d.ellipse((cx - 4.2 * u, 14.5 * u, cx + 4.2 * u, 20.5 * u), outline=gold + (255,), width=int(1.2 * u))

    # gold rim, shaded from top left (light) to bottom right (dark)
    ang = np.arctan2(y - cy, x - cx)
    shade = 0.5 + 0.5 * np.cos(ang - math.radians(-135))
    rim = np.zeros((n, n, 4), np.float32)
    g0, g1, g2 = (np.array(v, np.float32) for v in (gold_dk, gold, gold_lt))
    t = shade[..., None]
    rim[..., :3] = np.where(t < 0.5, g0 + (g1 - g0) * (t / 0.5), g1 + (g2 - g1) * ((t - 0.5) / 0.5))
    rim[..., 3] = np.where(dist <= 1.0, 255, 0)
    canvas.alpha_composite(Image.fromarray(np.clip(rim, 0, 255).astype(np.uint8), "RGBA"))
    d.ellipse((cx - R * 0.80, cy - R * 0.80, cx + R * 0.80, cy + R * 0.80), fill=gold_dk + (255,))

    # inner coloured disc
    r_in = 0.74
    disc = np.zeros((n, n, 4), np.float32)
    dx, dy = (x - cx) / R, (y - cy) / R
    tt = np.clip(0.30 + 0.62 * (1.0 - dist / r_in) - 0.22 * (dx + dy), 0, 1)[..., None]
    dk, md, lt = (np.array(c[k], np.float32) for k in ("dark", "mid", "light"))
    disc[..., :3] = np.where(tt < 0.5, dk + (md - dk) * (tt / 0.5), md + (lt - md) * ((tt - 0.5) / 0.5))
    disc[..., 3] = np.where(dist <= r_in, 255, 0)
    canvas.alpha_composite(Image.fromarray(np.clip(disc, 0, 255).astype(np.uint8), "RGBA"))

    # picture in the middle
    pic = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pic)
    acc = tuple(c["accent"]) + (255,)
    sh = tuple(c["dark"]) + (200,)
    sx = 0.9 * u

    def draw_poly(pts, fill=acc):
        pd.polygon([(px + sx, py + sx) for px, py in pts], fill=sh)
        pd.polygon(pts, fill=fill)

    def draw_line(pts, w, fill=acc):
        pd.line([(px + sx, py + sx) for px, py in pts], fill=sh, width=int(w))
        pd.line(pts, fill=fill, width=int(w))

    if kind == "tal_hawk":                         # three feathers of a wing
        for deg, ln, wd in ((-100, 0.95, 0.15), (-78, 1.12, 0.16), (-56, 1.18, 0.16), (-34, 1.08, 0.15), (-12, 0.9, 0.14)):
            draw_poly(_leaf(cx - 0.55 * R + (deg + 100) * 0.0, cy + 0.5 * R, deg, ln * R, wd * R))
    elif kind == "tal_aqua":                       # water drop and a wave
        px, py, rr = cx, cy + 0.12 * R, 0.34 * R
        drop = [(px, py - 0.78 * R)] + [(px + rr * math.cos(math.radians(t)), py + 0.08 * R + rr * math.sin(math.radians(t)))
                                        for t in range(212, -33, -10)]
        draw_poly(drop)
        pd.ellipse((px - rr * 0.55, py - 0.12 * R, px - rr * 0.15, py + 0.2 * R), fill=tuple(c["light"]) + (255,))
        for off in (0.5,):
            wave = [(cx + (i - 6) / 6 * 0.5 * R, cy + off * R + math.sin(i / 6 * math.pi * 2) * 0.05 * R) for i in range(13)]
            draw_line(wave, 1.5 * u)
    elif kind == "tal_miner":                      # pickaxe
        handle = _rot([(-0.07, -0.55), (0.07, -0.55), (0.07, 0.72), (-0.07, 0.72)], 38, cx, cy, R)
        head = _rot([(-0.78, -0.30), (-0.48, -0.60), (0.0, -0.72), (0.48, -0.60), (0.78, -0.30), (0.5, -0.36),
                     (0.16, -0.44), (-0.16, -0.44), (-0.5, -0.36)], 38, cx, cy, R)
        draw_poly(handle, fill=(255, 226, 170, 255))
        draw_poly(head, fill=(235, 238, 248, 255))
    elif kind == "tal_satiety":                    # apple with a leaf
        for ox in (-0.17, 0.17):
            rr = 0.37 * R
            pts = [(cx + ox * R + rr * math.cos(math.radians(t)), cy + 0.16 * R + rr * math.sin(math.radians(t))) for t in range(0, 360, 15)]
            draw_poly(pts)
        draw_line([(cx, cy - 0.18 * R), (cx + 0.05 * R, cy - 0.5 * R)], 1.6 * u)
        draw_poly(_leaf(cx + 0.06 * R, cy - 0.42 * R, -25, 0.5 * R, 0.14 * R))
    elif kind == "tal_aegis":                      # shield with a cross
        outer = [(cx - 0.5 * R, cy - 0.55 * R), (cx + 0.5 * R, cy - 0.55 * R), (cx + 0.5 * R, cy + 0.02 * R),
                 (cx, cy + 0.72 * R), (cx - 0.5 * R, cy + 0.02 * R)]
        draw_poly(outer)
        inner = [(cx - 0.36 * R, cy - 0.42 * R), (cx + 0.36 * R, cy - 0.42 * R), (cx + 0.36 * R, cy - 0.02 * R),
                 (cx, cy + 0.52 * R), (cx - 0.36 * R, cy - 0.02 * R)]
        pd.polygon(inner, fill=tuple(c["mid"]) + (255,))
        pd.rectangle((cx - 0.05 * R, cy - 0.4 * R, cx + 0.05 * R, cy + 0.42 * R), fill=acc)
        pd.rectangle((cx - 0.30 * R, cy - 0.16 * R, cx + 0.30 * R, cy - 0.06 * R), fill=acc)
    else:                                          # warlord: two crossed swords
        for sgn in (-1, 1):
            blade = _rot([(-0.07, -0.72), (0.0, -0.86), (0.07, -0.72), (0.07, 0.45), (-0.07, 0.45)], sgn * 42, cx, cy, R)
            guard = _rot([(-0.26, 0.45), (0.26, 0.45), (0.26, 0.54), (-0.26, 0.54)], sgn * 42, cx, cy, R)
            grip = _rot([(-0.05, 0.54), (0.05, 0.54), (0.05, 0.80), (-0.05, 0.80)], sgn * 42, cx, cy, R)
            draw_poly(blade, fill=(240, 244, 255, 255))
            draw_poly(guard, fill=(255, 214, 90, 255))
            draw_poly(grip, fill=(150, 90, 40, 255))
    canvas.alpha_composite(pic)

    # glass shine and a small gem at the bottom
    hl = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    ImageDraw.Draw(hl).ellipse((cx - R * 0.62, cy - R * 0.66, cx - R * 0.12, cy - R * 0.30), fill=(255, 255, 255, 105))
    canvas.alpha_composite(_blur(hl, ss * 0.8))
    d = ImageDraw.Draw(canvas)
    _gem(d, cx, cy + R * 1.0, 3.0 * u, tuple(c["light"]))
    _sparkle(d, 52 * u, 17 * u, 3.4 * u)
    _sparkle(d, 12 * u, 52 * u, 2.2 * u, 205)
    return canvas.resize((size, size), Image.LANCZOS)


# --------------------------------------------------------------------------------------------- potion icons
def potion_icon(kind, size=64, ss=6):
    n = size * ss
    u = n / 64.0
    c = POT[kind]
    canvas = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    cx, cy, R = 32 * u, 41 * u, 17 * u
    y, x = np.mgrid[0:n, 0:n].astype(np.float32)
    dist = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / R
    aura = np.zeros((n, n, 4), np.float32)
    aura[..., :3] = c["liq"]
    aura[..., 3] = np.clip(np.exp(-np.clip(dist - 1.0, 0, None) * 2.4) * (dist > 0.7), 0, 1) * 105
    canvas.alpha_composite(_blur(Image.fromarray(aura.astype(np.uint8), "RGBA"), ss * 1.8))

    # glass silhouette: round flask body plus neck
    body = Image.new("L", (n, n), 0)
    bd = ImageDraw.Draw(body)
    bd.ellipse((cx - R, cy - R, cx + R, cy + R), fill=255)
    bd.rectangle((cx - 5.2 * u, 12 * u, cx + 5.2 * u, 30 * u), fill=255)
    bd.rectangle((cx - 7 * u, 11 * u, cx + 7 * u, 14.5 * u), fill=255)
    glass = Image.new("RGBA", (n, n), tuple(c["glass"]) + (70,))
    glass.putalpha(body.point(lambda v: int(v * 70 / 255)))
    canvas.alpha_composite(glass)

    # liquid
    level = 33 * u
    liq = np.zeros((n, n, 4), np.float32)
    t = np.clip((y - level) / (cy + R - level), 0, 1)[..., None]
    l1, l2 = np.array(c["liq2"], np.float32), np.array(c["liq"], np.float32)
    shade = np.clip(0.75 - 0.4 * ((x - cx) / R + 1) / 2, 0, 1)[..., None]
    liq[..., :3] = (l1 + (l2 - l1) * np.clip(t * 1.4, 0, 1)) * (0.72 + 0.28 * shade)
    wave = level + np.sin((x / u) * 0.55) * 0.9 * u
    liq_mask = (np.array(body) > 0) & (y > wave)
    liq[..., 3] = np.where(liq_mask, 245, 0)
    canvas.alpha_composite(Image.fromarray(np.clip(liq, 0, 255).astype(np.uint8), "RGBA"))

    d = ImageDraw.Draw(canvas)
    # glass outline
    edge = np.array(body.filter(ImageFilter.MaxFilter(int(1.6 * u) | 1))) - np.array(body)
    outl = np.zeros((n, n, 4), np.uint8)
    outl[..., :3] = c["glass"]
    outl[..., 3] = np.where(edge > 0, 215, 0)
    canvas.alpha_composite(Image.fromarray(outl, "RGBA"))
    # cork
    d.rounded_rectangle((cx - 5.2 * u, 5 * u, cx + 5.2 * u, 12.5 * u), radius=int(1.6 * u), fill=(176, 120, 64, 255), outline=(98, 60, 28, 255), width=int(1.0 * u))
    d.line((cx - 3.4 * u, 7.5 * u, cx + 3.4 * u, 7.5 * u), fill=(214, 160, 100, 255), width=int(0.9 * u))
    # emblem on the flask
    ac = (255, 255, 255, 235)
    ex, ey = cx, cy + 3 * u
    if kind == "pot_rage":
        _flame(d, ex, ey + 7 * u, 4.8 * u, 13 * u, (255, 240, 200), (255, 120, 30), lean=0.15)
    elif kind == "pot_swift":
        bolt = [(36, 31), (27, 43), (32, 43), (28, 54), (39, 40), (34, 40), (38, 31)]
        d.polygon([(px * u, py * u) for px, py in bolt], fill=ac)
    elif kind == "pot_stone":
        d.polygon([(ex - 7 * u, ey + 6 * u), (ex - 5 * u, ey - 4 * u), (ex + 1 * u, ey - 8 * u), (ex + 7 * u, ey - 3 * u), (ex + 8 * u, ey + 6 * u)], fill=(245, 245, 250, 235))
        d.line((ex - 1 * u, ey - 7 * u, ex - 2 * u, ey + 6 * u), fill=(120, 118, 130, 255), width=int(1.1 * u))
    elif kind == "pot_heal":
        heart(d, ex, ey + 1 * u, 8.4 * u, ac, (255, 120, 170, 255))
    elif kind == "pot_dive":
        px_, py_, rr = ex, ey + 3 * u, 4.6 * u
        drop = [(px_, py_ - 10 * u)] + [(px_ + rr * math.cos(math.radians(t)), py_ + 0.4 * u + rr * math.sin(math.radians(t))) for t in range(212, -33, -12)]
        d.polygon(drop, fill=ac)
    else:
        _sparkle(d, ex, ey + 1 * u, 8.5 * u, 245)
    # bubbles and shine
    for bx, by, br in ((cx - 7 * u, 47 * u, 1.5 * u), (cx + 8 * u, 43 * u, 1.1 * u), (cx - 3 * u, 54 * u, 1.0 * u)):
        d.ellipse((bx - br, by - br, bx + br, by + br), outline=(255, 255, 255, 190), width=max(1, int(0.5 * u)))
    hl = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    ImageDraw.Draw(hl).ellipse((cx - 13 * u, cy - 11 * u, cx - 7.5 * u, cy + 1 * u), fill=(255, 255, 255, 120))
    ImageDraw.Draw(hl).rectangle((cx - 3.6 * u, 15 * u, cx - 2.2 * u, 28 * u), fill=(255, 255, 255, 110))
    canvas.alpha_composite(_blur(hl, ss * 0.6))
    d = ImageDraw.Draw(canvas)
    _sparkle(d, 52 * u, 22 * u, 3.4 * u)
    _sparkle(d, 11 * u, 30 * u, 2.2 * u, 200)
    return canvas.resize((size, size), Image.LANCZOS)


# ------------------------------------------------------------------------------------------------------ build
def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


def build():
    if os.path.isdir(OUT_DIR):
        shutil.rmtree(OUT_DIR)
    os.makedirs(OUT_DIR)

    manifest = {
        "format_version": 2,
        "header": {
            "name": "NEXORA Artifacts", "description": "Сферы, талисманы, зелья, мечи и броня NEXORA",
            "uuid": "e4b7a1d9-3c52-4f08-9d6a-1b8e5f20c7a3", "version": [1, 1, 0], "min_engine_version": [1, 20, 0],
        },
        "modules": [{"type": "resources", "uuid": "07d3f9c8-5a1e-4b64-8e2f-c9a4b6d13e75", "version": [1, 1, 0]}],
    }
    write_json(os.path.join(OUT_DIR, "manifest.json"), manifest)

    write_json(os.path.join(OUT_DIR, "models", "entity", "nexora_orb.geo.json"),
               {"format_version": "1.16.0", "minecraft:geometry": [geometry(t) for t in (1, 2, 3)]})
    write_json(os.path.join(OUT_DIR, "animations", "nexora_orb.animation.json"), animations())

    for item_id, (kind, tier) in ORBS.items():
        write_json(os.path.join(OUT_DIR, "attachables", f"{item_id}.json"), attachable(item_id, kind, tier))

    for kind in sorted({k for k, _ in ORBS.values()}):
        p = os.path.join(OUT_DIR, "textures", "models", "orbs", f"{kind}.png")
        os.makedirs(os.path.dirname(p), exist_ok=True)
        model_texture(TYPES[kind]).save(p)

    data = {}
    for item_id, (kind, tier) in ART_SPHERES.items():
        name = f"nexora_{item_id}"
        p = os.path.join(OUT_DIR, "textures", "items", f"{name}.png")
        os.makedirs(os.path.dirname(p), exist_ok=True)
        family_icon(kind, tier).save(p)
        data[name] = {"textures": f"textures/items/{name}"}
    for item_id in TAL:
        name = f"nexora_{item_id}"
        p = os.path.join(OUT_DIR, "textures", "items", f"{name}.png")
        talisman_icon(item_id).save(p)
        data[name] = {"textures": f"textures/items/{name}"}
    for item_id in POT:
        name = f"nexora_{item_id}"
        potion_icon(item_id).save(os.path.join(OUT_DIR, "textures", "items", f"{name}.png"))
        data[name] = {"textures": f"textures/items/{name}"}
    import GearArt
    GearArt.build_gear(OUT_DIR, data, write_json)
    write_json(os.path.join(OUT_DIR, "textures", "item_texture.json"),
               {"resource_pack_name": "nexora_artifacts", "texture_name": "atlas.items", "texture_data": data})

    with open(os.path.join(OUT_DIR, "README.txt"), "w", encoding="utf-8") as f:
        f.write(README)

    os.makedirs(os.path.dirname(DIST_PACK), exist_ok=True)
    with zipfile.ZipFile(OUT_PACK, "w", zipfile.ZIP_DEFLATED) as z:
        for d, _, files in os.walk(OUT_DIR):
            for fn in sorted(files):
                full = os.path.join(d, fn)
                z.write(full, os.path.relpath(full, OUT_DIR))
    shutil.copy(OUT_PACK, DIST_PACK)
    print("built", OUT_PACK, os.path.getsize(OUT_PACK), "bytes;", len(ORBS), "attachables;", len(TAL), "talismans;", len(POT), "potions")


README = """NEXORA Artifacts 1.1.0 (ресурс-пак к плагину NEXORA_Artifacts)

Сферы (3D-модель в правой и в левой руке): sph_gale, sph_magma, sph_lunar, sph_shadow, sph_vampire, sph_titan.
Талисманы (плоская иконка-медальон): tal_hawk, tal_aqua, tal_miner, tal_satiety, tal_aegis, tal_warlord.
Зелья (иконка-колба): pot_rage, pot_swift, pot_stone, pot_heal, pot_dive, pot_fire.
Мечи: swd_rage, swd_frost, swd_shadow, swd_thunder, swd_netherite.
Броня (5 комплектов: dragon, frost, shadow, royal, netherite; шлем, нагрудник, поножи, ботинки): arm_<комплект>_<часть>.

Положи NEXORA_Artifacts.mcpack в resource_packs и добавь в resource_packs.yml. Старые паки NEXORA_DonShop_Items и
NEXORA_Orbs_3D убери вместе со старым DonShop.

Если сфера сидит в руке не там, поправь блок HAND TUNING в resource-packs/build/GenerateOrbPack.py
и запусти скрипт ещё раз.
"""

if __name__ == "__main__":
    build()
