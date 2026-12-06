from PIL import Image, ImageDraw, ImageFilter
import math, random, os

random.seed(731904)
SIZE = 256
out = "resource-packs/NEXORA_BloodDevourer/textures/entity/blood_devourer.png"
os.makedirs(os.path.dirname(out), exist_ok=True)

# Deep layered crimson hide: noisy stone, dark marbling and hot inner glow.
im = Image.new("RGBA", (SIZE, SIZE), (24, 3, 9, 255))
pix = im.load()
for y in range(SIZE):
    for x in range(SIZE):
        n = random.randint(-13, 13)
        wave = (math.sin(x * 0.105 + math.sin(y * 0.07) * 2.4) +
                math.sin(y * 0.14 - x * 0.035)) * 0.5
        ridge = max(0, 1.0 - abs(wave - 0.45) * 5.5)
        r = int(66 + 34 * wave + 23 * ridge + n)
        g = int(5 + 7 * ridge + n * 0.18)
        b = int(13 + 8 * ridge + n * 0.25)
        # Scattered ember pores and cooled black-red scars.
        if random.random() < 0.035:
            r, g, b = 22 + n, 2, 8
        if random.random() < 0.009:
            r, g, b = 178 + n, 22 + n // 2, 27 + n // 3
        pix[x, y] = (max(0,r), max(0,g), max(0,b), 255)

d = ImageDraw.Draw(im, "RGBA")

# Organic branching magma fissures, with a dark rim and a hot red core.
for _ in range(44):
    x = random.randint(0, SIZE - 1)
    y = random.randint(0, SIZE - 1)
    points = [(x, y)]
    angle = random.uniform(0, math.tau)
    for step in range(random.randint(5, 15)):
        angle += random.uniform(-0.75, 0.75)
        x = max(0, min(SIZE - 1, x + math.cos(angle) * random.randint(3, 8)))
        y = max(0, min(SIZE - 1, y + math.sin(angle) * random.randint(3, 8)))
        points.append((int(x), int(y)))
    d.line(points, fill=(20, 1, 7, 230), width=random.randint(3, 5))
    d.line(points, fill=(174, 13, 27, 245), width=2)
    d.line(points, fill=(255, 67, 37, 235), width=1)

# Hard overlapping obsidian plates with bevels, chips and glowing seams.
tiles = [(0,0),(64,0),(128,0),(192,0),(0,64),(64,64),
         (128,64),(192,64),(0,128),(64,128),(128,128),(192,128)]
for tx, ty in tiles:
    inset = random.randint(2, 5)
    poly = [(tx+inset,ty+3),(tx+45,ty+inset),(tx+60,ty+13),
            (tx+57,ty+54),(tx+35,ty+61),(tx+5,ty+52)]
    d.polygon(poly, fill=(35, 4, 12, 245), outline=(119, 12, 27, 255))
    d.line(poly + [poly[0]], fill=(208, 29, 38, 210), width=2)
    # Scratches and tiny hot seams across each plate.
    for _ in range(7):
        sx = tx + random.randint(8, 54)
        sy = ty + random.randint(8, 54)
        d.line((sx, sy, sx + random.randint(-8, 8), sy + random.randint(3, 13)),
               fill=(145, 17, 29, 190), width=1)
    d.polygon([(tx+12,ty+18),(tx+22,ty+11),(tx+18,ty+28)],
              fill=(255, 54, 29, 150))

# Face tile: glowing eyes, angular brow and a furnace-like mouth.
d.rectangle((2, 194, 61, 253), fill=(19, 2, 8, 255))
d.polygon([(7,211),(24,199),(29,215),(18,223)], fill=(68,5,14,255))
d.polygon([(34,215),(42,199),(58,211),(47,223)], fill=(68,5,14,255))
for ex in (10, 36):
    d.polygon([(ex,218),(ex+8,211),(ex+17,218),(ex+8,224)],
              fill=(255, 44, 13, 255))
    d.line((ex+3,218,ex+14,218), fill=(255, 190, 74, 255), width=2)
d.polygon([(17,232),(46,232),(40,246),(23,246)], fill=(5,1,5,255))
for tx in range(20, 45, 6):
    d.polygon([(tx,233),(tx+3,233),(tx+2,239)], fill=(220,184,143,255))

# Horns and claws: aged bone, dark roots and warm ivory tips.
d.rectangle((66, 194, 125, 253), fill=(25, 3, 9, 255))
for hx in (70, 88, 106):
    d.polygon([(hx,249),(hx+5,204),(hx+13,249)], fill=(53,34,32,255))
    d.polygon([(hx+4,242),(hx+6,211),(hx+10,242)], fill=(190,157,126,255))
    d.line((hx+5,238,hx+7,215), fill=(238,211,172,255), width=2)

# Fine grain and edge darkening make the texture read as rugged armor.
im = im.filter(ImageFilter.GaussianBlur(0.18))
im.save(out, optimize=True)
print(out)
