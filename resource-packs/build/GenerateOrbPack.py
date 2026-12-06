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
OUT_DIR = os.path.join(ROOT, "resource-packs", "NEXORA_Orbs_3D")
OUT_PACK = os.path.join(ROOT, "resource-packs", "NEXORA_Orbs_3D.mcpack")
DIST_PACK = os.path.join(ROOT, "dist", "resource-packs", "NEXORA_Orbs_3D.mcpack")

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
TIER_COLORS = [(90, 220, 90), (255, 205, 60), (255, 70, 70)]   # I green, II yellow, III red, like the shop names

# Item id -> (type, tier). "o_life" etc. are the single shop spheres, they get the middle tier look.
ORBS = {
    "o_life": ("life", 2), "o_storm": ("storm", 2), "o_fury": ("fury", 2), "o_abyss": ("abyss", 2),
    "o_power_1": ("power", 1), "o_power_2": ("power", 2), "o_power_3": ("power", 3),
    "o_guard_1": ("guard", 1), "o_guard_2": ("guard", 2), "o_guard_3": ("guard", 3),
    "o_vital_1": ("vital", 1), "o_vital_2": ("vital", 2), "o_vital_3": ("vital", 3),
}
# Icon names used by NEXORA_DonShop (CustomItems$Don texture argument) -> type
ICONS = {"nexora_o_life": "life", "nexora_o_storm": "storm", "nexora_o_fury": "fury", "nexora_o_abyss": "abyss"}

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
            "name": "NEXORA Orbs 3D",
            "description": "3D-сферы для NEXORA_DonShop: видны в правой и в левой руке",
            "uuid": "5a1d7c42-9be3-4f60-8c1a-3e7d2b90f6a5", "version": [1, 0, 0], "min_engine_version": [1, 20, 0],
        },
        "modules": [{"type": "resources", "uuid": "c2f8e6b1-47d9-4a35-b0e2-7a19d4c3e8f6", "version": [1, 0, 0]}],
    }
    write_json(os.path.join(OUT_DIR, "manifest.json"), manifest)

    write_json(os.path.join(OUT_DIR, "models", "entity", "nexora_orb.geo.json"),
               {"format_version": "1.16.0", "minecraft:geometry": [geometry(t) for t in (1, 2, 3)]})
    write_json(os.path.join(OUT_DIR, "animations", "nexora_orb.animation.json"), animations())

    for item_id, (kind, tier) in ORBS.items():
        write_json(os.path.join(OUT_DIR, "attachables", f"{item_id}.json"), attachable(item_id, kind, tier))

    for kind, colors in TYPES.items():
        p = os.path.join(OUT_DIR, "textures", "models", "orbs", f"{kind}.png")
        os.makedirs(os.path.dirname(p), exist_ok=True)
        model_texture(colors).save(p)

    data = {}
    for fam in ("power", "guard", "vital"):
        for tier in (1, 2, 3):
            name = f"nexora_o_{fam}_{tier}"
            p = os.path.join(OUT_DIR, "textures", "items", f"{name}.png")
            os.makedirs(os.path.dirname(p), exist_ok=True)
            family_icon(fam, tier).save(p)
            data[name] = {"textures": f"textures/items/{name}"}
    for name, kind in ICONS.items():
        p = os.path.join(OUT_DIR, "textures", "items", f"{name}.png")
        os.makedirs(os.path.dirname(p), exist_ok=True)
        icon(kind, TYPES[kind]).save(p)
        data[name] = {"textures": f"textures/items/{name}"}
    write_json(os.path.join(OUT_DIR, "textures", "item_texture.json"),
               {"resource_pack_name": "nexora_orbs_3d", "texture_name": "atlas.items", "texture_data": data})

    with open(os.path.join(OUT_DIR, "README.txt"), "w", encoding="utf-8") as f:
        f.write(README)

    os.makedirs(os.path.dirname(DIST_PACK), exist_ok=True)
    with zipfile.ZipFile(OUT_PACK, "w", zipfile.ZIP_DEFLATED) as z:
        for d, _, files in os.walk(OUT_DIR):
            for fn in sorted(files):
                full = os.path.join(d, fn)
                z.write(full, os.path.relpath(full, OUT_DIR))
    shutil.copy(OUT_PACK, DIST_PACK)
    print("built", OUT_PACK, os.path.getsize(OUT_PACK), "bytes;", len(ORBS), "attachables")


README = """NEXORA Orbs 3D 1.0.0

3D-модели сфер из NEXORA_DonShop. Один и тот же предмет показывается в правой руке и в левой руке.
Ставь пак ВЫШЕ NEXORA_DonShop_Items в resource_packs.yml. Для отдельных иконок 9 сфер нужен NEXORA_DonShop 1.5.3
(plugins/NEXORA_DonShop/NEXORA_DonShop-1.5.3.jar): в нём каждая сфера ссылается на свою иконку.

Идентификаторы: nexora:o_life, o_storm, o_fury, o_abyss, o_power_1..3, o_guard_1..3, o_vital_1..3.
I ступень: сфера и одно кольцо. II: два кольца. III: два кольца и четыре осколка.

Если сфера сидит в руке не там, поправь блок HAND TUNING в resource-packs/build/GenerateOrbPack.py
и запусти скрипт ещё раз.
"""

if __name__ == "__main__":
    build()
