from PIL import Image, ImageDraw
import json, math, os, random

ROOT = "resource-packs/NEXORA_BloodDevourer"
MODEL = os.path.join(ROOT, "models/entity/blood_devourer.geo.json")
OUT = os.path.join(ROOT, "textures/entity/blood_devourer.png")
SIZE = 1024
random.seed(20261206)

with open(MODEL, "r", encoding="utf-8") as f:
    geo = json.load(f)

# Every cube face receives its own non-overlapping atlas rectangle.
# This replaces the old shared per-cube UV offsets, which caused limbs,
# spikes and armor plates to sample the same pixels.
cursor_x = cursor_y = row_h = 2
def alloc(w, h):
    global cursor_x, cursor_y, row_h
    w, h = max(2, int(math.ceil(w))), max(2, int(math.ceil(h)))
    if cursor_x + w + 2 > SIZE:
        cursor_x = 2
        cursor_y += row_h + 3
        row_h = 0
    if cursor_y + h + 2 > SIZE:
        raise RuntimeError("UV atlas overflow: increase SIZE")
    result = [cursor_x, cursor_y, w, h]
    cursor_x += w + 3
    row_h = max(row_h, h)
    return result

# A deliberately broad demon palette: wine-red flesh, violet shadows, teal shell,
# blue-black armor, mossy mutations, ember-orange cracks and warm ivory bone.
materials = {
    "body": (76, 19, 35), "head": (55, 25, 48),
    "horn": (112, 82, 61), "arm": (49, 65, 61),
    "leg": (43, 48, 61), "shoulder": (25, 29, 39),
    "spike": (104, 35, 34), "jaw": (164, 139, 108),
    "tail": (37, 70, 61), "waist": (49, 31, 45),
    "scar": (130, 35, 58), "carapace": (31, 57, 59),
    "bone": (181, 160, 125), "wound": (24, 5, 17),
    "flesh": (91, 48, 43),
}
# Accent colors are mixed into each material so large surfaces have several
# related shades instead of repeating one flat maroon tone.
accents = {
    "body": (143, 43, 57), "head": (103, 55, 76),
    "horn": (174, 137, 96), "arm": (91, 117, 103),
    "leg": (83, 91, 109), "shoulder": (65, 73, 87),
    "spike": (166, 70, 51), "jaw": (218, 191, 151),
    "tail": (75, 116, 94), "waist": (101, 63, 77),
    "scar": (194, 66, 83), "carapace": (62, 108, 104),
    "bone": (222, 201, 164), "wound": (105, 13, 37),
    "flesh": (135, 75, 61),
}
def material_for(bone):
    b = bone.lower()
    if "scar" in b: return "scar"
    if "wound" in b: return "wound"
    if "bone" in b or "spur" in b or "knuckle" in b or "fang" in b or "claw" in b: return "bone"
    if "carapace" in b or "rib_cage" in b: return "carapace"
    if "lesion" in b or "tendon" in b: return "flesh"
    if "hump" in b or "growth" in b or "nodule" in b or "bulge" in b or "ridge" in b: return "flesh"
    if "armor" in b: return "shoulder"
    if "horn" in b or "crown" in b: return "horn"
    if "jaw" in b: return "jaw"
    if "shoulder" in b: return "shoulder"
    if "spike" in b: return "spike"
    if "arm" in b: return "arm"
    if "leg" in b: return "leg"
    if "tail" in b: return "tail"
    if "waist" in b: return "waist"
    if "head" in b: return "head"
    return "body"

img = Image.new("RGBA", (SIZE, SIZE), (12, 3, 14, 255))
draw = ImageDraw.Draw(img, "RGBA")
face_names = ("north", "east", "south", "west", "up", "down")
face_dims = {
    "north": lambda x,y,z: (x,y),
    "south": lambda x,y,z: (x,y),
    "east": lambda x,y,z: (z,y),
    "west": lambda x,y,z: (z,y),
    "up": lambda x,y,z: (x,z),
    "down": lambda x,y,z: (x,z),
}
def paint_tile(rect, bone, face, cube_index):
    x0,y0,w,h = rect
    mat = material_for(bone)
    base = materials[mat]
    # Keep all faces in one restrained palette; light direction is subtle.
    shade = {"north":1.04,"south":0.88,"east":0.96,"west":0.92,"up":1.10,"down":0.82}[face]
    rng = random.Random(20261206 + cube_index * 71 + sum(ord(c) for c in face))
    for yy in range(h):
        for xx in range(w):
            grain = rng.randint(-3,3)
            mottling = math.sin((xx+cube_index*3)*0.12 + math.sin(yy*0.11))*2
            # Soft diagonal color drift plus sparse colored mineral/flesh flecks.
            wave = (math.sin(xx*0.19 + yy*0.11 + cube_index) + 1.0) * 0.5
            accent = accents[mat]
            mix = 0.05 + wave * 0.16
            if (xx * 7 + yy * 11 + cube_index) % 37 == 0:
                mix = 0.42
            col = tuple(max(0,min(255,int((c*(1-mix) + a*mix)*shade + grain + mottling)))
                        for c,a in zip(base,accent))
            img.putpixel((x0+xx,y0+yy), (*col,255))
    d = ImageDraw.Draw(img, "RGBA")
    # Material-specific finishes make flesh, shell, bone and open wounds visibly distinct.
    if mat == "carapace" and w >= 4 and h >= 4:
        d.rectangle((x0+1,y0+1,x0+w-2,y0+h-2),outline=(112,25,48,255),width=max(1,min(2,w//18)))
        d.line((x0+2,y0+2,x0+w//3,y0+1,x0+2*w//3,y0+2),fill=(164,48,61,230),width=1)
        if w >= 9 and h >= 9:
            for k in (1,2):
                xx=x0+k*w//3
                d.line((xx,y0+3,xx-1,y0+h//2,xx+2,y0+h-3),fill=(11,0,13,230),width=1)
            d.polygon([(x0+w//2,y0+h//3),(x0+2*w//3,y0+h//2),(x0+w//2,y0+2*h//3),(x0+w//3,y0+h//2)],outline=(126,24,48,220))
    elif mat == "bone" and w >= 3 and h >= 3:
        d.line((x0+1,y0+1,x0+w//3,y0+h//3,x0+2*w//3,y0+2*h//3,x0+w-2,y0+h-2),fill=(222,188,148,255),width=1)
        if w >= 7:
            for xx in range(x0+3,x0+w-2,5):
                d.line((xx,y0+2,xx-1,y0+h-3),fill=(82,43,43,190),width=1)
        d.point((x0+w//2,y0+h//2),fill=(246,218,177,255))
    elif mat == "wound" and w >= 2 and h >= 2:
        cx=x0+w//2; cy=y0+h//2
        d.line((x0+1,cy,x0+w-2,cy),fill=(5,0,9,255),width=max(1,min(4,h//4)))
        if h >= 4:
            d.line((x0+1,cy-2,x0+w//3,cy-1,cx,cy-3,x0+2*w//3,cy-1,x0+w-2,cy-2),fill=(160,12,39,255),width=1)
            d.point((cx,cy-1),fill=(255,55,34,255))
    elif mat == "flesh" and w >= 5 and h >= 5:
        for _ in range(max(2,(w*h)//90)):
            px=x0+rng.randrange(w); py=y0+rng.randrange(h)
            rr=rng.choice((1,1,2))
            d.ellipse((px-rr,py-rr,px+rr,py+rr),fill=(126,20,47,100))
        if w >= 10 and h >= 10:
            d.arc((x0+2,y0+2,x0+w-3,y0+h-3),20,155,fill=(154,31,53,180),width=1)
    if w >= 8 and h >= 8:
        # Fine pores and restrained material grain, never a tiled checker pattern.
        for _ in range(max(1,(w*h)//180)):
            px=x0+rng.randrange(w); py=y0+rng.randrange(h)
            d.point((px,py),fill=(5,0,10,75))
        if mat in ("body","head","arm","leg","tail","waist") and face in ("north","south"):
            # Keep cracks on visible front and back faces only; side faces stay quiet.
            for scar in range(1 if w < 22 else 2):
                sx=x0+rng.randint(2,max(2,w-3))
                sy=y0+rng.randint(2,max(2,h-3))
                ex=max(x0+1,min(x0+w-2,sx+rng.randint(-3,3)))
                ey=max(y0+1,min(y0+h-2,sy+rng.randint(3,max(4,h//3))))
                pts=[(sx,sy),(sx+rng.randint(-2,2),sy+2),(ex,ey)]
                d.line(pts,fill=(17,0,12,230),width=3)
                d.line(pts,fill=(151,12,42,255),width=1)
                if w >= 18:
                    d.line(pts,fill=(255,75,37,190),width=1)
        elif mat == "scar":
            # Raised scar tissue: swollen, pale edges and a dark split down the middle.
            cx=x0+w//2; cy=y0+h//2
            d.line((x0+1,cy-2,x0+w//3,cy-1,cx,cy+1,x0+2*w//3,cy-1,x0+w-2,cy-3),
                   fill=(158,61,67,255),width=max(2,min(4,h//5)))
            d.line((x0+1,cy,x0+w//3,cy+1,cx,cy+2,x0+2*w//3,cy+1,x0+w-2,cy-2),
                   fill=(18,0,13,255),width=max(1,min(3,h//7)))
            d.line((x0+2,cy+2,x0+w//3,cy+3,cx,cy+4,x0+2*w//3,cy+2,x0+w-3,cy),
                   fill=(207,89,75,220),width=1)
        elif mat in ("shoulder","spike"):
            # Dark iron-red plates with one thin worn edge, no gold filigree.
            d.rectangle((x0+1,y0+1,x0+w-2,y0+h-2),
                        outline=(83,18,39,230),width=1)
            d.line((x0+2,y0+2,x0+w//3,y0+2),fill=(156,48,57,210),width=1)
            if w >= 18 and h >= 18:
                cx=x0+w//2; cy=y0+h//2
                d.polygon([(cx,cy-h//5),(cx+w//7,cy),(cx,cy+h//5),(cx-w//7,cy)],
                          outline=(130,31,49,220))
                d.point((cx,cy),fill=(218,45,43,230))
        elif mat == "horn":
            # Bone fades from warm ivory to soot-dark roots.
            d.line((x0+1,y0+h-2,x0+w//3,y0+h//2,x0+w-2,y0+1),
                   fill=(218,183,145,220),width=1)
            d.line((x0+1,y0+h-3,x0+w//3,y0+h//2+1),
                   fill=(74,25,34,210),width=2)
        elif mat == "jaw":
            for tooth_x in range(x0+2,x0+w-2,max(4,w//5)):
                d.polygon([(tooth_x,y0+1),(tooth_x+2,y0+1),
                           (tooth_x+1,y0+min(h-2,5))],
                          fill=(224,196,157,255))
    # Scar strips are very thin geometry, so give even tiny UV faces a readable wound finish.
    if mat == "scar" and w >= 2 and h >= 2:
        d = ImageDraw.Draw(img, "RGBA")
        cy = y0 + h // 2
        d.line((x0, cy, x0 + w - 1, cy), fill=(15, 0, 12, 255), width=1)
        if h >= 3:
            d.line((x0, y0, x0 + w - 1, y0), fill=(181, 65, 69, 255), width=1)
            d.line((x0, y0 + h - 1, x0 + w - 1, y0 + h - 1), fill=(205, 91, 77, 220), width=1)
    # Separate visual identity for each anatomical group; all marks stay inside their own UV tiles.
    if bone == "head" and face == "north" and w >= 18 and h >= 16:
        cx=x0+w//2
        d.line((cx,y0+2,cx-2,y0+h//4,cx+2,y0+h//3),fill=(178,18,43,255),width=2)
        d.line((cx,y0+3,cx,y0+h//4),fill=(255,111,44,220),width=1)
    if bone == "body" and face == "north" and w >= 22 and h >= 20:
        for side in (-1,1):
            for rib in range(3):
                yy=y0+h//2 + rib*max(2,h//8)
                sx=x0+w//2+side*2; ex=x0+w//2+side*max(4,w//3)
                d.line((sx,yy,ex,yy+2),fill=(19,0,13,220),width=3)
                d.line((sx,yy-1,ex,yy+1),fill=(121,15,39,230),width=1)
    if bone in ("arm_left","arm_right") and face in ("north","south") and h >= 18:
        for band_y in (y0+h//3,y0+2*h//3):
            d.line((x0+2,band_y,x0+w-3,band_y),fill=(22,1,16,255),width=3)
            d.line((x0+3,band_y-1,x0+w-4,band_y-1),fill=(142,19,43,230),width=1)
        edge_x=x0+2 if bone.endswith("left") else x0+w-3
        d.line((edge_x,y0+3,edge_x,y0+h-3),fill=(255,67,35,190),width=1)
    if bone in ("leg_left","leg_right") and face == "north" and w >= 10 and h >= 16:
        cx=x0+w//2
        d.line((cx,y0+2,cx-1,y0+h//2,cx,y0+h-3),fill=(17,0,14,255),width=3)
        d.line((cx-2,y0+4,cx-3,y0+h-5),fill=(126,20,43,230),width=1)
        d.line((x0+2,y0+h-4,x0+w-3,y0+h-4),fill=(155,37,48,210),width=1)
    if bone in ("shoulder_left","shoulder_right") and face == "north" and w >= 12 and h >= 10:
        d.rectangle((x0+2,y0+2,x0+w-3,y0+h-3),outline=(116,27,45,230),width=1)
        cx=x0+w//2; cy=y0+h//2
        d.polygon([(cx,cy-3),(cx+3,cy),(cx,cy+3),(cx-3,cy)],fill=(24,1,15,255),outline=(171,40,49,230))
    if bone == "back_spikes" and face in ("north","south") and w >= 7 and h >= 10:
        cx=x0+w//2
        d.line((cx,y0+h-2,cx,y0+2),fill=(20,0,14,255),width=3)
        d.line((cx,y0+h-3,cx,y0+3),fill=(188,31,49,255),width=1)
    if bone.startswith("tail_") and face in ("north","south") and w >= 8 and h >= 8:
        d.line((x0+2,y0+h//2,x0+w-3,y0+h//2),fill=(20,0,15,230),width=2)
        d.line((x0+2,y0+h//2-1,x0+w-3,y0+h//2-1),fill=(148,19,43,220),width=1)
    # Anatomical accents: restrained and confined to their own part UV tiles.
    if bone == "head" and face == "north" and w >= 20 and h >= 18:
        cx=x0+w//2; ey=y0+h//3
        # Raised brow ridge and narrow molten eye highlights.
        d.line((x0+2,ey-5,cx-3,ey-2),fill=(9,0,12,255),width=4)
        d.line((cx+3,ey-2,x0+w-3,ey-5),fill=(9,0,12,255),width=4)
        for ex in (x0+w//4,x0+3*w//4):
            d.ellipse((ex-5,ey-4,ex+5,ey+4),fill=(7,0,10,255),outline=(178,12,39,255),width=1)
            d.ellipse((ex-3,ey-2,ex+3,ey+2),fill=(255,73,18,255))
            d.line((ex,ey-3,ex,ey+3),fill=(255,241,177,255),width=1)
        # Symmetrical cheek scars lead into the mouth.
        for side in (-1,1):
            sx=cx+side*(w//3); sy=y0+h//2
            d.line((sx,sy,sx-side*3,sy+5,sx-side*5,sy+8),fill=(8,0,12,255),width=3)
            d.line((sx,sy,sx-side*3,sy+5),fill=(255,61,34,220),width=1)
    if bone == "body" and face == "north" and w >= 24 and h >= 20:
        # A single sternum line ties the rib plates together.
        cx=x0+w//2
        d.line((cx,y0+3,cx-1,y0+h//3,cx+1,y0+2*h//3),fill=(15,0,13,255),width=3)
        d.line((cx,y0+4,cx,y0+2*h//3),fill=(160,17,43,235),width=1)
    if bone in ("arm_left","arm_right") and face == "north" and w >= 10 and h >= 18:
        # One clean vambrace seam, instead of scattered ornament.
        d.line((x0+3,y0+h//2,x0+w-4,y0+h//2),fill=(13,0,13,255),width=3)
        d.line((x0+4,y0+h//2-1,x0+w-5,y0+h//2-1),fill=(135,17,42,235),width=1)
    if bone in ("leg_left","leg_right") and face == "north" and w >= 10 and h >= 18:
        # Greave center groove and one muted edge highlight.
        cx=x0+w//2
        d.line((cx,y0+2,cx-1,y0+h-3),fill=(10,0,12,255),width=3)
        d.line((cx-2,y0+3,cx-3,y0+h-4),fill=(112,17,39,220),width=1)
    # Bone-specific finish: dorsal spikes, crown, shoulder plates and waist cloth.
    if bone == "back_spikes" and face in ("north","south") and w >= 8 and h >= 12:
        cx=x0+w//2
        # Obsidian root, narrow crimson ridge and a small molten tip.
        d.polygon([(cx,y0+2),(x0+w-2,y0+h//3),(cx,y0+h-2),(x0+2,y0+h//3)],
                  fill=(24,2,19,255),outline=(111,18,40,255))
        d.line((cx,y0+h-3,cx-1,y0+h//3,cx,y0+3),
               fill=(185,25,48,255),width=2)
        d.line((cx,y0+h-4,cx-1,y0+h//3,cx,y0+4),
               fill=(255,91,42,220),width=1)
    if bone.startswith("crown_spikes") and face in ("north","south") and w >= 7 and h >= 10:
        cx=x0+w//2
        d.line((cx,y0+h-2,cx,y0+2),fill=(34,5,20,255),width=3)
        d.line((cx,y0+h-3,cx,y0+3),fill=(202,47,54,255),width=1)
        d.line((cx-2,y0+h//3,cx,y0+h//3-3,cx+2,y0+h//3),
               fill=(220,176,139,220),width=1)
    if bone in ("shoulder_left","shoulder_right") and face in ("north","south") and w >= 12 and h >= 12:
        # Single recessed plate seam, no extra gold ornament.
        d.line((x0+3,y0+h-4,x0+w//2,y0+3,x0+w-4,y0+h-4),
               fill=(17,1,14,255),width=2)
        d.line((x0+4,y0+h-5,x0+w//2,y0+4,x0+w-5,y0+h-5),
               fill=(125,24,44,220),width=1)
    if bone == "waist_cloth" and face in ("north","south") and w >= 10 and h >= 12:
        # Cloth weave and restrained torn hem; keep it visibly fabric-like.
        for yy in range(y0+4,y0+h-3,5):
            d.line((x0+2,yy,x0+w-3,yy),fill=(14,1,13,170),width=1)
        d.line((x0+2,y0+h-4,x0+w//3,y0+h-2,x0+2*w//3,y0+h-5,x0+w-3,y0+h-3),
               fill=(125,17,40,230),width=1)
    if bone == "jaw" and face == "north" and w >= 12 and h >= 10:
        # Dark gum line separates ivory fangs from the lower face.
        d.line((x0+2,y0+h//3,x0+w-3,y0+h//3),
               fill=(18,0,12,255),width=2)
        for tx in range(x0+3,x0+w-3,5):
            d.polygon([(tx,y0+h//3),(tx+3,y0+h//3),(tx+1,y0+h//3+4)],
                      fill=(233,211,174,255))
    # Restrained face-specific features.
    if bone == "head" and face == "north" and w >= 20 and h >= 18:
        d.rectangle((x0,y0,x0+w-1,y0+h-1),fill=(31,3,20,255))
        eye_y=y0+h//3; cx=x0+w//2
        # Heavy brow ridge, glowing slit eyes and paired cheek scars.
        d.line((x0+2,eye_y-5,cx-3,eye_y-2),fill=(8,0,11,255),width=4)
        d.line((cx+3,eye_y-2,x0+w-3,eye_y-5),fill=(8,0,11,255),width=4)
        for eye_x in (x0+w//4,x0+3*w//4):
            d.ellipse((eye_x-5,eye_y-4,eye_x+5,eye_y+4),fill=(7,0,10,255),outline=(178,12,39,255),width=1)
            d.ellipse((eye_x-3,eye_y-2,eye_x+3,eye_y+2),fill=(255,73,18,255))
            d.line((eye_x,eye_y-3,eye_x,eye_y+3),fill=(255,241,177,255),width=1)
        for side in (-1,1):
            sx=cx+side*(w//3); sy=y0+h//2
            d.line((sx,sy,sx-side*3,sy+5,sx-side*5,sy+8),fill=(8,0,11,255),width=3)
            d.line((sx,sy,sx-side*3,sy+5),fill=(255,61,34,220),width=1)
        mouth_y=y0+2*h//3
        d.polygon([(x0+w//4,mouth_y),(x0+3*w//4,mouth_y),
                   (x0+2*w//3,y0+h-2),(x0+w//3,y0+h-2)],
                  fill=(5,0,8,255),outline=(151,14,39,255))
        for tooth_x in range(x0+w//3,x0+2*w//3,max(3,w//7)):
            d.polygon([(tooth_x,mouth_y),(tooth_x+2,mouth_y),
                       (tooth_x+1,mouth_y+4)],fill=(226,204,169,255))
    if bone == "body" and cube_index == 0 and face == "north" and w >= 20 and h >= 20:
        cx=x0+w//2; cy=y0+h//2; r=max(3,min(w,h)//6)
        d.ellipse((cx-r-2,cy-r-2,cx+r+2,cy+r+2),
                  fill=(22,0,16,255),outline=(145,8,40,255),width=2)
        d.ellipse((cx-r,cy-r,cx+r,cy+r),
                  fill=(205,20,39,255),outline=(255,89,38,255),width=1)
        d.ellipse((cx-2,cy-2,cx+2,cy+2),fill=(255,222,145,255))

cube_count = 0
def visit(bones):
    global cube_count
    for bone in bones:
        name = bone["name"]
        for cube in bone.get("cubes", []):
            size = cube["size"]
            x,y,z = [float(v) for v in size]
            uv = {}
            for face in face_names:
                fw,fh = face_dims[face](x,y,z)
                rect = alloc(fw,fh)
                uv[face] = {"uv":[rect[0],rect[1]],"uv_size":[rect[2],rect[3]]}
                paint_tile(rect,name,face,cube_count)
            cube["uv"] = uv
            cube_count += 1
        visit(bone.get("children", []))

for geometry in geo.get("minecraft:geometry", []):
    geometry["description"]["texture_width"] = SIZE
    geometry["description"]["texture_height"] = SIZE
    visit(geometry.get("bones", []))

with open(MODEL, "w", encoding="utf-8") as f:
    json.dump(geo, f, ensure_ascii=False, indent=2)
    f.write("\n")
os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT, optimize=True)
print(f"Generated {OUT}; {cube_count} cubes; atlas {SIZE}x{SIZE}; used through y={cursor_y+row_h}")
