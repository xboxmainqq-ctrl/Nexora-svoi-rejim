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

materials = {
    # One shared palette: charred crimson hide, oxblood plates, aged bone.
    "body": (73, 9, 29),
    "head": (78, 8, 27),
    "horn": (139, 101, 82),
    "arm": (73, 9, 29),
    "leg": (68, 8, 27),
    "shoulder": (49, 7, 25),
    "spike": (58, 8, 27),
    "jaw": (125, 91, 78),
    "tail": (70, 8, 31),
    "waist": (54, 7, 30),
}
def material_for(bone):
    b = bone.lower()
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
            col = tuple(max(0,min(255,int(c*shade + grain + mottling))) for c in base)
            img.putpixel((x0+xx,y0+yy), (*col,255))
    d = ImageDraw.Draw(img, "RGBA")
    if w >= 8 and h >= 8:
        # Fine pores and restrained material grain, never a tiled checker pattern.
        for _ in range(max(1,(w*h)//180)):
            px=x0+rng.randrange(w); py=y0+rng.randrange(h)
            d.point((px,py),fill=(5,0,10,75))
        if mat in ("body","head","arm","leg","tail","waist"):
            # A small number of continuous-looking fissures, dark at the edges.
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
    # Restrained face-specific features.
    if bone == "head" and face == "north" and w >= 20 and h >= 18:
        d.rectangle((x0,y0,x0+w-1,y0+h-1),fill=(35,4,22,255))
        eye_y=y0+h//3
        for eye_x in (x0+w//4,x0+3*w//4):
            d.ellipse((eye_x-5,eye_y-4,eye_x+5,eye_y+4),
                      fill=(7,0,10,255),outline=(125,8,36,255),width=1)
            d.ellipse((eye_x-3,eye_y-2,eye_x+3,eye_y+2),
                      fill=(255,57,20,255))
            d.line((eye_x,eye_y-3,eye_x,eye_y+3),fill=(255,226,151,255),width=1)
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
