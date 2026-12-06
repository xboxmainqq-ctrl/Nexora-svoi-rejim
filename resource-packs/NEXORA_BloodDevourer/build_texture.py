from PIL import Image, ImageDraw, ImageFilter
import math, random, os

random.seed(902641)
SIZE = 256
out = "resource-packs/NEXORA_BloodDevourer/textures/entity/blood_devourer.png"
os.makedirs(os.path.dirname(out), exist_ok=True)

# Layered volcanic hide: crimson, wine-purple shadows and hot orange fissures.
im = Image.new("RGBA", (SIZE, SIZE), (18, 3, 12, 255))
p = im.load()
for y in range(SIZE):
    for x in range(SIZE):
        n = random.randint(-15, 15)
        a = math.sin(x * .075 + math.sin(y * .043) * 2.8)
        b = math.sin(y * .11 - x * .027)
        c = math.sin((x + y) * .19)
        ridge = max(0, 1 - abs(a - b * .35) * 2.8)
        r = int(42 + 34 * ridge + 16 * a + n)
        g = int(5 + 9 * max(0, c) + n * .12)
        bl = int(17 + 20 * max(0, -a) + n * .35)
        if random.random() < .045:
            r, g, bl = 12 + n, 2, 10 + n
        if random.random() < .012:
            r, g, bl = 150 + n, 18 + n // 2, 35 + n
        p[x, y] = (max(0,min(255,r)), max(0,min(255,g)),
                   max(0,min(255,bl)), 255)

d = ImageDraw.Draw(im, "RGBA")

# Organic branching lava veins with layered glow.
for _ in range(72):
    x, y = random.randrange(SIZE), random.randrange(SIZE)
    pts = [(x,y)]
    ang = random.random() * math.tau
    for _ in range(random.randint(4, 13)):
        ang += random.uniform(-.8, .8)
        x = max(0,min(255,x + math.cos(ang)*random.randint(2,7)))
        y = max(0,min(255,y + math.sin(ang)*random.randint(2,7)))
        pts.append((int(x),int(y)))
    d.line(pts, fill=(8,0,9,230), width=4)
    d.line(pts, fill=(126,5,34,255), width=3)
    d.line(pts, fill=(244,35,27,255), width=1)
    if len(pts) > 5 and random.random() < .55:
        k = random.randint(2,len(pts)-2)
        q = pts[k]
        d.line([q,(q[0]+random.randint(-8,8),q[1]+random.randint(-9,9))],
               fill=(255,116,39,230), width=1)

# Twelve individually faceted obsidian armor plates, each with metal trim,
# scratches, rivets and small glowing runes.
for tx, ty in [(0,0),(64,0),(128,0),(192,0),(0,64),(64,64),
               (128,64),(192,64),(0,128),(64,128),(128,128),(192,128)]:
    cx, cy = tx+32, ty+32
    poly = [(tx+5,ty+13),(tx+19,ty+4),(tx+49,ty+7),
            (tx+60,ty+23),(tx+54,ty+53),(tx+32,ty+61),
            (tx+8,ty+49),(tx+2,ty+29)]
    d.polygon(poly, fill=(28,5,17,255), outline=(159,26,43,255))
    d.line(poly+[poly[0]], fill=(226,77,39,230), width=2)
    d.line([(tx+10,ty+17),(tx+23,ty+10),(tx+47,ty+13)],
           fill=(255,163,66,210), width=1)
    # layered scales
    for row in range(3):
        for col in range(3):
            sx, sy = tx+13+col*13, ty+23+row*11
            d.polygon([(sx,sy),(sx+6,sy-3),(sx+11,sy+2),
                       (sx+7,sy+8),(sx+1,sy+6)],
                      fill=(65+row*8,8,25,245), outline=(120,20,39,220))
    # etched runic marks and rivets
    d.line([(cx-3,cy-8),(cx+2,cy-2),(cx-2,cy+4),(cx+4,cy+10)],
           fill=(255,106,38,235), width=2)
    for rx, ry in [(tx+10,ty+20),(tx+51,ty+24),(tx+31,ty+53)]:
        d.ellipse((rx-2,ry-2,rx+2,ry+2), fill=(255,178,86,255),
                  outline=(76,13,22,255))
    for _ in range(9):
        sx, sy = tx+random.randint(8,55), ty+random.randint(12,55)
        d.line((sx,sy,sx+random.randint(-7,7),sy+random.randint(2,9)),
               fill=(190,40,47,190), width=1)

# Face panel: layered brow, molten eyes, cheek armor and jagged teeth.
d.rectangle((2,194,61,253), fill=(15,2,11,255))
d.polygon([(5,211),(18,198),(30,207),(27,220),(13,224)],
          fill=(58,7,23,255), outline=(190,39,44,255))
d.polygon([(33,207),(47,198),(60,211),(52,224),(36,220)],
          fill=(58,7,23,255), outline=(190,39,44,255))
for ex in (9,35):
    d.polygon([(ex,217),(ex+8,210),(ex+18,217),(ex+9,225)],
              fill=(255,52,16,255))
    d.line((ex+3,217,ex+15,217), fill=(255,220,117,255), width=2)
d.polygon([(15,231),(48,231),(43,248),(21,248)],
          fill=(4,1,7,255), outline=(220,43,32,255))
for tx in range(18,47,5):
    d.polygon([(tx,232),(tx+3,232),(tx+2,241)], fill=(235,207,166,255))
d.line((18,250,45,250), fill=(255,92,28,255), width=2)

# Horn / claw tile: ivory gradients, dark keratin roots and gold bands.
d.rectangle((66,194,125,253), fill=(22,4,13,255))
for hx in (69,87,105):
    d.polygon([(hx,250),(hx+5,202),(hx+14,250)],
              fill=(57,34,34,255), outline=(181,119,76,255))
    d.polygon([(hx+4,244),(hx+7,211),(hx+11,244)],
              fill=(211,183,143,255))
    d.line((hx+6,239,hx+8,214), fill=(255,230,184,255), width=2)
    d.line((hx+3,231,hx+10,231), fill=(177,91,51,255), width=2)

# Chest-core / sigil tile: bright orange heart surrounded by purple-black ribs.
d.rectangle((130,194,189,253), fill=(18,2,13,255))
d.polygon([(160,201),(179,220),(171,243),(160,250),(149,243),(141,220)],
          fill=(73,5,31,255), outline=(196,27,48,255))
d.polygon([(160,207),(172,222),(166,239),(160,245),(154,239),(148,222)],
          fill=(255,54,18,255), outline=(255,167,51,255))
d.ellipse((154,216,166,232), fill=(255,221,111,255))
for i in range(4):
    d.line((144+i*3,211,151+i*2,220), fill=(239,69,44,230), width=2)
    d.line((176-i*3,211,169-i*2,220), fill=(239,69,44,230), width=2)

# Extra accents: bronze chains, bone fragments and violet shadow markings.
d.rectangle((194,194,253,253), fill=(17,3,14,255))
for x in (202,218,234,248):
    d.line((x,199,x-5,215,x+3,229,x-4,246),
           fill=(190,111,49,255), width=3)
    d.line((x-1,199,x-6,215,x+2,229,x-5,246),
           fill=(255,194,94,180), width=1)
for _ in range(28):
    x,y=random.randint(195,252),random.randint(195,252)
    r=random.randint(1,3)
    d.ellipse((x-r,y-r,x+r,y+r),
              fill=random.choice([(255,74,28,230),(126,25,91,220),
                                  (235,169,86,230),(232,44,52,230)]))

# New elder-sigil tile used by the expanded shoulder armor and tail.
d.rectangle((194,128,253,188), fill=(18,4,22,255), outline=(104,22,66,255), width=2)
d.polygon([(224,133),(246,157),(224,183),(201,157)], fill=(48,7,43,255), outline=(224,74,55,255))
d.polygon([(224,139),(239,157),(224,176),(209,157)], fill=(92,10,51,255), outline=(255,143,53,255), width=2)
d.ellipse((216,149,232,165), fill=(255,75,24,255), outline=(255,205,100,255), width=2)
d.line([(224,135),(224,146),(214,157),(224,168),(234,157),(224,146)],
       fill=(255,192,81,255), width=2)
for sx, sy in [(204,139),(244,139),(204,175),(244,175)]:
    d.ellipse((sx-2,sy-2,sx+2,sy+2), fill=(255,179,80,255))
# Small violet runes and ember flecks around the sigil.
for _ in range(24):
    sx, sy = random.randint(197,250), random.randint(131,185)
    d.point((sx,sy), fill=random.choice([(255,80,35,255),(190,52,136,255),(255,190,92,255)]))

# Fine grain preserves a rugged, hand-painted look without blurring the runes.
im = im.filter(ImageFilter.GaussianBlur(0.10))
im.save(out, optimize=True)
print(out)
