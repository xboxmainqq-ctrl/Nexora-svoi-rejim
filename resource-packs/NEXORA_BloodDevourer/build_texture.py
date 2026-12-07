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
    "body": (91, 13, 37),
    "head": (72, 8, 29),
    "horn": (177, 139, 99),
    "arm": (83, 10, 31),
    "leg": (62, 8, 27),
    "shoulder": (31, 12, 34),
    "spike": (58, 12, 36),
    "jaw": (129, 83, 70),
    "tail": (70, 9, 36),
    "waist": (47, 10, 42),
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
    # Slightly different shade on each face so the silhouette reads in 3D.
    shade = {"north":1.16,"south":0.72,"east":0.91,"west":0.82,"up":1.28,"down":0.58}[face]
    for yy in range(h):
        for xx in range(w):
            grain = random.randint(-7,7)
            ridge = math.sin((xx+cube_index*7)*0.23 + math.sin(yy*0.17))*5
            col = tuple(max(0,min(255,int(c*shade + ridge + grain))) for c in base)
            img.putpixel((x0+xx,y0+yy), (*col,255))
    d = ImageDraw.Draw(img, "RGBA")
    if w >= 8 and h >= 8:
        # Distinct material language per body part.
        if mat in ("shoulder","spike","arm","leg"):
            d.rectangle((x0,y0,x0+w-1,y0+h-1), outline=(161,35,57,255), width=1)
            for k in range(1, max(2,min(6,w//7))):
                yy = y0 + int(k*h/max(2,min(6,w//7)))
                d.line((x0+1,yy,x0+w-2,yy-1), fill=(105,25,53,210), width=1)
            if w > 15 and h > 15:
                d.line((x0+2,y0+2,x0+w-3,y0+h-3), fill=(225,77,49,220), width=1)
                d.ellipse((x0+w//2-2,y0+h//2-2,x0+w//2+2,y0+h//2+2),
                          fill=(255,139,62,255), outline=(40,5,20,255))
        elif mat == "horn":
            d.line((x0+1,y0+h-2,x0+w//3,y0+h//2,x0+w-2,y0+1),
                   fill=(245,218,173,255), width=1)
            d.line((x0+2,y0+h-1,x0+w//2,y0+h//2+1),
                   fill=(83,39,39,255), width=1)
        elif mat == "jaw":
            for k in range(max(1,w//7)):
                tx=x0+2+k*7
                d.polygon([(tx,y0+1),(tx+3,y0+1),(tx+2,y0+min(h-1,7))],
                          fill=(235,211,172,255))
        else:
            # Cracked, veined hide with ember-red seams.
            for k in range(max(1,w//12)):
                sx=x0+random.randint(2,max(2,w-3))
                sy=y0+random.randint(2,max(2,h-3))
                ex=max(x0+1,min(x0+w-2,sx+random.randint(-4,4)))
                ey=max(y0+1,min(y0+h-2,sy+random.randint(2,7)))
                d.line((sx,sy,ex,ey),fill=(9,1,13,220),width=2)
                d.line((sx,sy,ex,ey),fill=(220,39,43,230),width=1)

    # Ornamental pass: etched filigree, runes and layered material details.
    if w >= 12 and h >= 12:
        cx, cy = x0 + w//2, y0 + h//2
        if mat in ("shoulder", "arm", "leg"):
            gold=(204,133,66,235); hot=(255,103,43,235)
            d.line((x0+2,y0+3,x0+w//4,y0+2,cx,y0+h//5), fill=gold,width=1)
            d.line((x0+w-3,y0+3,x0+3*w//4,y0+2,cx,y0+h//5), fill=gold,width=1)
            d.line((x0+2,y0+h-3,x0+w//4,y0+h-2,cx,y0+4*h//5), fill=gold,width=1)
            d.line((x0+w-3,y0+h-3,x0+3*w//4,y0+h-2,cx,y0+4*h//5), fill=gold,width=1)
            if w > 20 and h > 20:
                d.polygon([(cx,cy-h//5),(cx+w//8,cy),(cx,cy+h//5),(cx-w//8,cy)],
                          fill=(43,5,28,255),outline=gold)
                d.line((cx,cy-h//7,cx,cy+h//7),fill=hot,width=2)
                d.line((cx-w//12,cy,cx+w//12,cy),fill=gold,width=1)
            for k in (0,1):
                rx=x0+4+k*max(1,w-9)
                d.ellipse((rx-1,y0+4,rx+2,y0+7),fill=(255,203,123,255))
        elif mat in ("body","head","tail","waist"):
            vein=(184,24,55,230); ember=(255,91,36,220)
            if w > 16:
                for branch in range(2):
                    sx=x0+3+branch*(w-7)
                    sy=y0+h//3
                    mx=sx + (3 if branch == 0 else -3)
                    ey=min(y0+h-3,sy+max(3,h//3))
                    d.line((sx,sy,mx,sy+2,mx-2,ey),fill=(18,1,13,255),width=2)
                    d.line((sx,sy,mx,sy+2,mx-2,ey),fill=vein,width=1)
                    d.point((mx-2,ey),fill=ember)
            if w > 24 and h > 24:
                d.polygon([(cx,cy-5),(cx+4,cy),(cx,cy+5),(cx-4,cy)],
                          outline=(218,71,74,210))
                d.point((cx,cy),fill=(255,117,49,255))
        elif mat == "horn":
            for yy in range(y0+4,y0+h-2,max(5,h//4)):
                d.line((x0+2,yy,x0+w-3,yy-2),fill=(101,51,48,230),width=1)
                d.line((x0+3,yy-1,x0+w-4,yy-3),fill=(239,207,158,190),width=1)
        elif mat == "spike":
            d.line((x0+2,y0+h//2,cx,y0+2,x0+w-3,y0+h//2),
                   fill=(255,107,43,210),width=1)

    # Part-specific heraldry: each major body section gets its own visual identity.
    if w >= 14 and h >= 14:
        bone_key = bone.lower()
        bronze = (224, 153, 77, 245)
        pale = (255, 202, 132, 235)
        blood = (146, 12, 42, 245)
        if "shoulder" in bone_key:
            # Heavy shoulder plates: layered rim + a prominent blood crest.
            d.rounded_rectangle((x0+2,y0+2,x0+w-3,y0+h-3),
                                radius=max(2,min(w,h)//7), outline=bronze, width=2)
            d.polygon([(cx, y0+h//5),(cx+w//5,cy),(cx, y0+4*h//5),
                       (cx-w//5,cy)], fill=(56,5,25,220), outline=pale)
            d.line((cx, y0+h//4, cx, y0+3*h//4), fill=(255,79,43,255), width=2)
            d.ellipse((cx-2,cy-2,cx+2,cy+2), fill=(255,220,135,255))
        elif "head" in bone_key:
            # Fine brow engraving and cheek scars frame the face.
            d.line((x0+3,y0+h//4,cx, y0+2), fill=bronze, width=2)
            d.line((cx,y0+2,x0+w-4,y0+h//4), fill=bronze, width=2)
            d.line((x0+3,y0+h//2,x0+w//5,y0+3*h//4,x0+w//3,y0+h-3),
                   fill=blood,width=2)
            d.line((x0+w-4,y0+h//2,x0+4*w//5,y0+3*h//4,x0+2*w//3,y0+h-3),
                   fill=blood,width=2)
        elif "arm" in bone_key:
            # Bracer-like bands and claw-side studs.
            for band_y in (y0+h//4, y0+h//2, y0+3*h//4):
                d.line((x0+2,band_y,x0+w-3,band_y-1),fill=(34,3,20,255),width=3)
                d.line((x0+2,band_y-1,x0+w-3,band_y-2),fill=bronze,width=1)
            for stud_y in (y0+h//5,y0+4*h//5):
                d.polygon([(cx,stud_y-3),(cx+3,stud_y),(cx,stud_y+3),(cx-3,stud_y)],
                          fill=pale)
        elif "leg" in bone_key:
            # Greaves with a central raised ridge.
            d.line((cx,y0+3,cx,y0+h-4),fill=(27,2,17,255),width=4)
            d.line((cx-1,y0+3,cx-1,y0+h-4),fill=bronze,width=1)
            for band_y in (y0+h//3,y0+2*h//3):
                d.line((x0+3,band_y,x0+w-4,band_y),fill=blood,width=2)
                d.line((x0+4,band_y-2,x0+w-5,band_y-2),fill=bronze,width=1)
        elif "tail" in bone_key:
            # Alternating segmented rings lead to a brighter stinger.
            for band_x in (x0+w//4,x0+w//2,x0+3*w//4):
                d.line((band_x,y0+2,band_x+1,y0+h-3),fill=(27,2,16,255),width=3)
                d.line((band_x-1,y0+3,band_x,y0+h-4),fill=bronze,width=1)
            d.polygon([(cx,y0+2),(cx+3,cy),(cx,y0+h-3),(cx-3,cy)],
                      outline=(255,92,42,255))
        elif "waist" in bone_key:
            # Tattered royal sash, hem stitching and a central clasp.
            d.line((x0+2,y0+h-5,x0+w-3,y0+h-5),fill=bronze,width=2)
            for stitch_x in range(x0+4,x0+w-3,5):
                d.line((stitch_x,y0+h-8,stitch_x+2,y0+h-5),fill=pale,width=1)
            d.polygon([(cx,cy-5),(cx+5,cy),(cx,cy+5),(cx-5,cy)],
                      fill=(65,4,25,255),outline=bronze)
        elif "horn" in bone_key or "crown" in bone_key:
            # Crown etching: thin gold runes along the bone.
            for rune_x in (x0+w//3,x0+2*w//3):
                d.line((rune_x,y0+3,rune_x-2,cy,rune_x+2,y0+h-4),
                       fill=bronze,width=1)
                d.point((rune_x,cy),fill=pale)

    # Infernal living scars: dark split edges, crimson halo and a hot orange-white core.
    # The irregular branching pattern varies by cube/face so it does not tile visibly.
    if mat in ("body", "head", "arm", "leg", "tail", "waist") and w >= 10 and h >= 12:
        scar_rng = random.Random(20261206 + cube_index * 37 + sum(ord(c) for c in face))
        scar_count = 1 + (1 if w >= 22 and h >= 18 else 0)
        for scar_i in range(scar_count):
            sx = x0 + scar_rng.randint(3, max(3, w-4))
            sy = y0 + scar_rng.randint(3, max(3, h-4))
            span = max(3, min(w,h) // scar_rng.randint(3,5))
            points = [(sx,sy)]
            px,py=sx,sy
            for step in range(3):
                px=max(x0+2,min(x0+w-3,px+scar_rng.randint(-span,span)))
                py=max(y0+2,min(y0+h-3,py+scar_rng.randint(1,span)))
                points.append((px,py))
            # branches look like torn, lightning-shaped flesh rather than straight stripes
            d.line(points, fill=(8,0,12,255), width=5)
            d.line(points, fill=(104,3,35,255), width=4)
            d.line(points, fill=(255,25,38,255), width=2)
            d.line(points, fill=(255,111,43,255), width=1)
            bx,by=points[1]
            for direction in (-1,1):
                ex=max(x0+2,min(x0+w-3,bx+direction*span))
                ey=max(y0+2,min(y0+h-3,by+span))
                branch_pts=[(bx,by),(ex,by+direction*2),(ex,ey)]
                d.line(branch_pts,fill=(8,0,12,255),width=3)
                d.line(branch_pts,fill=(213,13,49,255),width=2)
                d.line(branch_pts,fill=(255,83,42,255),width=1)
            d.ellipse((sx-2,sy-2,sx+2,sy+2),fill=(255,187,86,255),
                      outline=(255,39,42,255))
    # Signature demon detailing: back plates, crown runes, molten horn fissures,
    # claw cuts and a segmented infernal tail. Each bone gets a distinct motif.
    bone_key = bone.lower()
    if w >= 10 and h >= 10:
        if "back_spikes" in bone_key:
            mid = x0 + w//2
            d.line((mid,y0+2,mid-2,cy,mid+1,y0+h-3), fill=(12,0,15,255),width=4)
            d.line((mid,y0+2,mid-2,cy,mid+1,y0+h-3), fill=(255,37,48,255),width=2)
            d.line((mid,y0+3,mid-2,cy,mid+1,y0+h-4), fill=(255,170,75,255),width=1)
            for notch_y in (y0+h//4,y0+h//2,y0+3*h//4):
                d.line((x0+2,notch_y,x0+w-3,notch_y-2), fill=(194,150,117,210),width=1)
        elif "horn" in bone_key or "crown" in bone_key:
            for crack in range(2):
                start_x=x0+2+crack*max(2,w//2)
                d.line((start_x,y0+h-2,start_x+2,cy,start_x-1,y0+2), fill=(35,4,21,255),width=3)
                d.line((start_x,y0+h-2,start_x+2,cy,start_x-1,y0+2), fill=(255,72,37,255),width=1)
            d.arc((x0+2,y0+2,x0+w-3,y0+h-3),190,345, fill=(255,190,122,230),width=1)
        elif "tail" in bone_key:
            for band in (y0+h//3,y0+2*h//3):
                d.line((x0+2,band,x0+w-3,band),fill=(8,0,12,255),width=4)
                d.line((x0+2,band-1,x0+w-3,band-1),fill=(255,38,45,255),width=2)
                d.line((x0+3,band-2,x0+w-4,band-2),fill=(255,154,64,255),width=1)
        elif "jaw" in bone_key:
            d.line((x0+2,cy,x0+w-3,cy),fill=(8,0,8,255),width=3)
            for fang_x in range(x0+3,x0+w-3,4):
                d.polygon([(fang_x,cy-1),(fang_x+2,cy-1),(fang_x+1,cy+4)],fill=(246,218,174,255))
        elif "body" in bone_key and face in ("north","south"):
            for rib in range(3):
                yy=y0+h//3 + rib*max(2,h//7)
                d.arc((x0+2,yy-3,x0+w//3,yy+5),185,350,fill=(16,0,17,255),width=2)
                d.arc((x0+2,yy-3,x0+w//3,yy+5),185,350,fill=(193,24,57,230),width=1)
                d.arc((x0+2*w//3,yy-3,x0+w-2,yy+5),190,355,fill=(16,0,17,255),width=2)
                d.arc((x0+2*w//3,yy-3,x0+w-2,yy+5),190,355,fill=(193,24,57,230),width=1)

    # Main head's front face: eyes and a jagged furnace mouth, only once.
    if bone == "head" and face == "north" and w >= 20 and h >= 18:
        d.rectangle((x0,y0,x0+w-1,y0+h-1), fill=(29,3,20,255))
        eye_y = y0 + h//3
        for eye_x in (x0+w//4, x0+3*w//4):
            # Deep sockets, blood-red glow rim, molten iris and a razor pupil.
            d.ellipse((eye_x-6,eye_y-5,eye_x+6,eye_y+5),
                      fill=(7,0,12,255),outline=(117,5,36,255),width=2)
            d.ellipse((eye_x-4,eye_y-3,eye_x+4,eye_y+3),
                      fill=(255,34,13,255),outline=(255,119,38,255),width=1)
            d.ellipse((eye_x-5,eye_y-4,eye_x+5,eye_y+4),fill=(255,38,12,105))
            d.ellipse((eye_x-3,eye_y-2,eye_x+3,eye_y+2),fill=(255,224,142,255))
            d.line((eye_x,eye_y-4,eye_x,eye_y+4),fill=(25,0,9,255),width=2)
            d.line((eye_x-8,eye_y,eye_x-5,eye_y-1),fill=(255,57,32,255),width=1)
            d.line((eye_x+5,eye_y-1,eye_x+8,eye_y),fill=(255,57,32,255),width=1)
        mouth_y = y0 + 2*h//3
        d.polygon([(x0+w//4,mouth_y),(x0+3*w//4,mouth_y),
                   (x0+2*w//3,y0+h-2),(x0+w//2,y0+h-1),
                   (x0+w//3,y0+h-2)], fill=(4,1,8,255),
                  outline=(219,49,42,255))
        for tooth in range(x0+w//3,x0+2*w//3,max(2,w//8)):
            d.polygon([(tooth,mouth_y),(tooth+2,mouth_y),(tooth+1,mouth_y+4)],
                      fill=(240,220,181,255))
        d.line((x0+w//4,mouth_y+5,cx,mouth_y+8,x0+3*w//4,mouth_y+5),
               fill=(255,66,34,255),width=2)
        d.line((x0+2,y0+h//2,x0+w//5,y0+3*h//5,x0+w//4,mouth_y),
               fill=(255,34,61,255),width=2)
        d.line((x0+w-3,y0+h//2,x0+4*w//5,y0+3*h//5,x0+3*w//4,mouth_y),
               fill=(255,34,61,255),width=2)
    # Arena-distance detail pass: signature forehead brand and cheek bone plates.
    if bone == "head" and face == "north" and w >= 14 and h >= 14:
        cx, cy = x0+w//2, y0+h//2
        if h >= 22:
            brand_y = y0 + max(5,h//7)
            d.polygon([(cx,brand_y-4),(cx+4,brand_y+1),(cx,brand_y+7),(cx-4,brand_y+1)], fill=(12,0,13,255), outline=(255,104,39,255))
            d.line((cx,brand_y-2,cx,brand_y+5),fill=(255,224,132,255),width=1)
        for side in (-1,1):
            cheek_x = cx + side*max(4,w//3)
            cheek_y = y0 + 3*h//5
            d.line((cheek_x-side*3,cheek_y-4,cheek_x,cheek_y,cheek_x-side*2,cheek_y+5),fill=(22,1,13,255),width=4)
            d.line((cheek_x-side*3,cheek_y-4,cheek_x,cheek_y,cheek_x-side*2,cheek_y+5),fill=(236,178,124,255),width=2)
            d.line((cheek_x-side*2,cheek_y+6,cheek_x+side*2,cheek_y+10),fill=(255,49,35,255),width=1)

    # Bone plates get chipped ivory edges and dark sockets.
    if mat in ("horn","jaw","spike") and w >= 10 and h >= 10:
        d.line((x0+1,y0+h-3,x0+w//3,y0+2),fill=(55,20,28,255),width=3)
        d.line((x0+2,y0+h-4,x0+w//3,y0+3),fill=(255,213,160,245),width=1)
        for chip in range(2):
            chip_x=x0+max(2,(chip+1)*w//3)
            chip_y=y0+h//3+chip*max(1,h//5)
            d.line((chip_x-2,chip_y,chip_x,chip_y+2,chip_x+2,chip_y-1),fill=(30,5,20,255),width=2)

    # Small infernal runes on cloth and shoulder plates.
    if ("waist" in bone.lower() or "shoulder" in bone.lower()) and w >= 16 and h >= 16:
        sx,sy=x0+w//2,y0+h//2
        d.polygon([(sx,sy-5),(sx+4,sy),(sx,sy+5),(sx-4,sy)],fill=(28,2,18,255),outline=(255,139,56,255))
        d.line((sx,sy-3,sx,sy+3),fill=(255,225,147,255),width=1)
        d.point((sx,sy),fill=(255,42,29,255))
    # Chest's front face gets a unique glowing core.
    if bone == "body" and cube_index == 0 and face == "north" and w >= 20 and h >= 20:
        cx,cy=x0+w//2,y0+h//2
        r=max(3,min(w,h)//5)
        d.ellipse((cx-r-3,cy-r-3,cx+r+3,cy+r+3),fill=(34,0,23,255),
                  outline=(255,25,54,255),width=2)
        d.ellipse((cx-r,cy-r,cx+r,cy+r),fill=(183,5,37,255),
                  outline=(255,91,36,255),width=2)
        d.polygon([(cx,cy-r+1),(cx+r//2,cy),(cx,cy+r-1),(cx-r//2,cy)],
                  fill=(255,75,22,255),outline=(255,220,116,255))
        d.ellipse((cx-2,cy-2,cx+2,cy+2),fill=(255,248,196,255))


    # Final readability pass: battle-worn plate edges, claw grooves and torn cloth.
    if w >= 12 and h >= 12:
        lower_bone = bone.lower()
        if "shoulder" in lower_bone or "arm" in lower_bone:
            # Three diagonal gouges cut through the dark armor; their cores glow.
            for gouge in range(3):
                gx = x0 + max(3, (gouge+1)*w//4)
                gy = y0 + h//4 + gouge*max(1,h//8)
                pts=[(gx-3,gy),(gx,gy+3),(gx+4,gy-4)]
                d.line(pts,fill=(5,0,10,255),width=4)
                d.line(pts,fill=(139,7,37,255),width=2)
                d.line(pts,fill=(255,104,40,255),width=1)
            # Rivet pairs catch the light on the outside edge.
            for rivet_y in (y0+h//4,y0+3*h//4):
                d.ellipse((x0+2,rivet_y-2,x0+5,rivet_y+1),
                          fill=(255,195,112,255),outline=(40,9,24,255))
        if "waist" in lower_bone:
            # Torn cloth tips and blood-dark folds, with ember stitching.
            hem=y0+h-4
            for tear_x in range(x0+4,x0+w-4,max(5,w//5)):
                d.line((tear_x,hem-4,tear_x+2,hem+1),
                       fill=(8,0,13,255),width=2)
                d.line((tear_x+1,hem-3,tear_x+2,hem),
                       fill=(255,54,39,255),width=1)
            for fold_x in (x0+w//4,x0+w//2,x0+3*w//4):
                d.line((fold_x,y0+3,fold_x-2,y0+h-6),
                       fill=(18,0,15,230),width=2)
                d.line((fold_x+1,y0+4,fold_x-1,y0+h-7),
                       fill=(128,12,43,220),width=1)
        if "jaw" in lower_bone and face in ("north","south"):
            # Alternate long fangs with shorter broken teeth.
            for tooth_x in range(x0+3,x0+w-3,5):
                tip_y=y0+h//2 + (tooth_x//5 % 2)*2
                d.polygon([(tooth_x,tip_y),(tooth_x+3,tip_y),
                           (tooth_x+1,tip_y+5)],
                          fill=(246,224,184,255),outline=(67,29,34,255))
        if "tail_tip" in lower_bone:
            # Stinger tip: black blade silhouette with a molten central vein.
            d.polygon([(x0+w//2,y0+1),(x0+w-2,y0+h//3),
                       (x0+w//2,y0+h-2),(x0+2,y0+h//3)],
                      fill=(28,1,20,255),outline=(210,40,48,255))
            d.line((x0+w//2,y0+3,x0+w//2,y0+h-4),
                   fill=(255,80,35,255),width=2)
            d.line((x0+w//2,y0+5,x0+w//2,y0+h-6),
                   fill=(255,211,113,255),width=1)


    # Distinct dorsal carapace: layered obsidian plates with molten seams.
    if "back_spikes" in bone.lower() and w >= 8 and h >= 10:
        mid=x0+w//2
        d.polygon([(mid,y0+1),(x0+w-2,y0+h//3),(mid+2,y0+h-2),
                   (x0+2,y0+h//3)],fill=(23,2,20,255),
                  outline=(176,31,54,255))
        d.line((mid,y0+3,mid-2,y0+h//2,mid+1,y0+h-3),
               fill=(255,42,38,255),width=3)
        d.line((mid,y0+4,mid-2,y0+h//2,mid+1,y0+h-4),
               fill=(255,190,87,255),width=1)
        for side in (-1,1):
            d.line((mid+side*2,y0+h//3,mid+side*max(3,w//3),y0+h//2),
                   fill=(225,170,119,255),width=2)
        # Tiny glowing nodes at the base of each spine.
        d.ellipse((mid-2,y0+h-7,mid+2,y0+h-3),fill=(255,86,35,255),
                  outline=(255,211,124,255))
    # Claw/gauntlet texture: dark keratin tips with ember channels.
    if "arm" in bone.lower() and w >= 8 and h >= 8:
        for claw in range(3):
            cx=x0+2+(claw+1)*w//4
            d.polygon([(cx-2,y0+h//2),(cx+2,y0+h//2),
                       (cx+1,y0+h-2),(cx-2,y0+h-4)],
                      fill=(10,1,16,255),outline=(150,27,51,255))
            d.line((cx,y0+h//2+2,cx-1,y0+h-3),
                   fill=(255,72,37,255),width=1)
    # Back and chest flesh gets ribbed relief with a brighter central fissure.
    if "body" in bone.lower() and face in ("north","south") and w >= 20 and h >= 18:
        for rib in range(4):
            yy=y0+h//5 + rib*max(2,h//6)
            d.arc((x0+2,yy-3,x0+w//3,yy+7),190,350,
                  fill=(9,0,13,255),width=3)
            d.arc((x0+2,yy-3,x0+w//3,yy+7),190,350,
                  fill=(180,28,58,255),width=1)
            d.arc((x0+2*w//3,yy-3,x0+w-2,yy+7),190,350,
                  fill=(9,0,13,255),width=3)
            d.arc((x0+2*w//3,yy-3,x0+w-2,yy+7),190,350,
                  fill=(180,28,58,255),width=1)
        d.line((x0+w//2,y0+3,x0+w//2-2,y0+h//3,
                x0+w//2+2,y0+2*h//3,x0+w//2,y0+h-3),
               fill=(255,48,37,255),width=2)
    # Armor gets an individually framed central plate and chipped edge highlights.
    if "shoulder" in bone.lower() and w >= 14 and h >= 14:
        d.rounded_rectangle((x0+3,y0+3,x0+w-4,y0+h-4),
                            radius=max(2,min(w,h)//5),
                            outline=(255,190,111,255),width=2)
        d.line((x0+5,y0+h//2,cx,y0+h//2-3,x0+w-5,y0+h//2),
               fill=(255,77,43,255),width=2)
        for chip_x,chip_y in ((x0+4,y0+5),(x0+w-5,y0+h-6)):
            d.line((chip_x-2,chip_y,chip_x,chip_y+3,chip_x+3,chip_y+1),
                   fill=(12,0,12,255),width=2)
            d.line((chip_x,chip_y+1,chip_x+2,chip_y+1),
                   fill=(255,213,147,255),width=1)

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
