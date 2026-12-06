from PIL import Image, ImageDraw, ImageFilter
import math, random, os

random.seed(903103)
S = 256
OUT = "resource-packs/NEXORA_BloodDevourer/textures/entity/blood_devourer.png"
os.makedirs(os.path.dirname(OUT), exist_ok=True)
im = Image.new("RGBA", (S, S), (22, 4, 17, 255))
px = im.load()

# A consistent hand-painted base: dark burgundy hide, purple shadows,
# subtle raised ridges and sparse ember pores.
for y in range(S):
    for x in range(S):
        n = random.randint(-8, 8)
        ridge = max(0, math.sin(x*.13 + math.sin(y*.07)*2) * .5 + .5)
        vein = max(0, math.sin(x*.055-y*.083+math.sin(y*.03))*0.5+0.5)
        px[x,y] = (max(0,min(255,int(35+32*ridge+18*vein+n))),
                   max(0,min(255,int(5+5*ridge+n*.12))),
                   max(0,min(255,int(20+23*(1-ridge)+n*.3))),255)
d = ImageDraw.Draw(im, "RGBA")

# Organic cracks are concentrated in the hide UV zones, not scattered
# over the whole atlas where they would clash with armor and face UVs.
for _ in range(95):
    x, y = random.choice([(random.randint(2,98),random.randint(2,90)),
                         (random.randint(2,98),random.randint(162,248))])
    pts=[(x,y)]; ang=random.random()*math.tau
    for _ in range(random.randint(3,8)):
        ang += random.uniform(-.75,.75)
        x=max(1,min(254,x+math.cos(ang)*random.randint(2,5)))
        y=max(1,min(254,y+math.sin(ang)*random.randint(2,5)))
        pts.append((int(x),int(y)))
    d.line(pts, fill=(8,0,12,230), width=3)
    d.line(pts, fill=(132,12,48,255), width=2)
    d.line(pts, fill=(245,55,34,255), width=1)

def armor_tile(x0,y0,w=64,h=64,accent=(244,86,42,255)):
    # Layered, beveled black-iron scales with a restrained hot edge.
    d.rounded_rectangle((x0+3,y0+4,x0+w-4,y0+h-4), radius=7,
                        fill=(24,7,23,255), outline=(111,22,54,255), width=2)
    d.polygon([(x0+8,y0+17),(x0+22,y0+7),(x0+w-10,y0+11),
               (x0+w-5,y0+29),(x0+w-17,y0+h-8),(x0+13,y0+h-12)],
              fill=(52,13,39,255), outline=(174,39,54,255))
    for row in range(3):
        for col in range(3):
            sx=x0+10+col*14; sy=y0+15+row*13
            d.polygon([(sx,sy+4),(sx+7,sy),(sx+13,sy+5),
                       (sx+9,sy+12),(sx+2,sy+11)],
                      fill=(76+row*5,13,37,255),
                      outline=(151,34,53,255))
            d.line((sx+2,sy+4,sx+7,sy+1,sx+11,sy+5),
                   fill=(accent[0],accent[1],accent[2],190),width=1)
    # rivets and fine scratches
    for rx,ry in [(x0+8,y0+10),(x0+w-9,y0+12),(x0+10,y0+h-10),(x0+w-11,y0+h-10)]:
        d.ellipse((rx-2,ry-2,rx+2,ry+2),fill=(255,183,100,255),
                  outline=(55,8,24,255))
    for _ in range(12):
        sx=x0+random.randint(8,w-9); sy=y0+random.randint(9,h-9)
        d.line((sx,sy,sx+random.randint(-4,4),sy+random.randint(2,6)),
               fill=(193,47,63,180),width=1)

# Explicit UV matching:
# body torso [0,0], second torso panel [0,56], chest plates [104,0],
# arms [160,0], head [0,96], horns [144,0], legs [0,160].
armor_tile(104,0,64,56,(255,113,49,255))
armor_tile(160,0,64,64,(238,67,48,255))
armor_tile(0,160,64,64,(210,74,55,255))
armor_tile(64,64,64,64,(180,54,92,255))

# Shoulder / tail rune tile used by the added geometry UV [194,128].
d.rectangle((194,128,253,188),fill=(19,4,25,255),outline=(118,29,79,255),width=2)
d.polygon([(224,133),(247,157),(224,183),(201,157)],
          fill=(55,8,46,255),outline=(240,80,48,255))
d.polygon([(224,140),(239,157),(224,175),(209,157)],
          fill=(112,12,52,255),outline=(255,171,67,255),width=2)
d.ellipse((216,149,232,165),fill=(255,65,21,255),outline=(255,222,128,255),width=2)
for sx,sy in [(204,139),(244,139),(204,175),(244,175)]:
    d.ellipse((sx-2,sy-2,sx+2,sy+2),fill=(255,189,98,255))

# Face is painted in the actual head UV region [0,96], not in an unused
# bottom corner: bone brow, two ember eyes, cheek plates and split jaw.
d.rectangle((0,96,63,159),fill=(20,3,17,255))
d.polygon([(3,111),(14,99),(29,105),(28,119),(9,124)],
          fill=(67,10,31,255),outline=(178,40,55,255))
d.polygon([(34,105),(49,99),(61,112),(55,124),(36,119)],
          fill=(67,10,31,255),outline=(178,40,55,255))
for ex in (8,35):
    d.polygon([(ex,119),(ex+8,111),(ex+18,118),(ex+10,127)],
              fill=(255,62,18,255),outline=(255,174,70,255))
    d.line((ex+4,119,ex+15,119),fill=(255,241,172,255),width=2)
d.polygon([(13,130),(51,130),(46,151),(32,157),(18,150)],
          fill=(5,1,8,255),outline=(219,46,43,255))
for tx in range(17,49,5):
    d.polygon([(tx,132),(tx+3,132),(tx+2,143)],fill=(239,219,178,255))
d.line((18,153,45,153),fill=(255,96,35,255),width=2)
# Secondary jaw / fang UV region.
d.rectangle((66,194,125,253),fill=(18,3,14,255))
d.polygon([(70,204),(120,204),(113,246),(95,252),(77,245)],
          fill=(51,7,27,255),outline=(189,40,49,255))
for tx in range(76,115,7):
    d.polygon([(tx,207),(tx+4,207),(tx+2,221)],fill=(230,207,168,255))

# Horns and claws: ivory bone with dark roots and warm growth rings.
d.rectangle((144,0,191,47),fill=(28,7,19,255))
for hx in (147,163,179):
    d.polygon([(hx,44),(hx+4,5),(hx+13,44)],
              fill=(75,43,40,255),outline=(193,139,92,255))
    d.polygon([(hx+4,39),(hx+7,12),(hx+10,39)],
              fill=(224,199,158,255))
    d.line((hx+4,31,hx+7,13),fill=(255,238,196,255),width=2)
    d.line((hx+2,34,hx+11,34),fill=(169,83,56,255),width=2)

# Heart core occupies the chest cube's explicit UV [130,194].
d.rectangle((130,194,189,253),fill=(18,2,13,255))
d.polygon([(160,198),(180,219),(173,242),(160,251),(147,242),(140,219)],
          fill=(71,5,32,255),outline=(203,35,48,255))
d.polygon([(160,205),(173,221),(167,240),(160,245),(153,240),(147,221)],
          fill=(255,62,16,255),outline=(255,183,64,255),width=2)
d.ellipse((154,216,166,232),fill=(255,230,135,255))
for i in range(4):
    d.line((144+i*3,211,151+i*2,220),fill=(244,72,48,255),width=2)
    d.line((176-i*3,211,169-i*2,220),fill=(244,72,48,255),width=2)

# Metallic chain / rune accent tile used by belt and secondary armor.
d.rectangle((194,194,253,253),fill=(20,5,20,255))
for x in (202,218,234,248):
    d.line((x,199,x-5,215,x+3,229,x-4,246),fill=(174,101,55,255),width=3)
    d.line((x-1,199,x-6,215,x+2,229,x-5,246),fill=(255,196,105,210),width=1)

# Keep sharp edges: no global blur that would smear face details across UV seams.
im.save(OUT,optimize=True)
print(OUT)
