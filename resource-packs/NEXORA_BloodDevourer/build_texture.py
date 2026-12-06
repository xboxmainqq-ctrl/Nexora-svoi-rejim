from PIL import Image, ImageDraw
import random, os
random.seed(90210)
out = "resource-packs/NEXORA_BloodDevourer/textures/entity/blood_devourer.png"
os.makedirs(os.path.dirname(out), exist_ok=True)
im = Image.new("RGBA", (128,128), (38,8,14,255))
p = im.load()
# Layered crimson hide with darker marbling and glowing fissures.
for y in range(128):
    for x in range(128):
        n = random.randint(-12,12)
        vein = ((x*7 + y*11 + (x*y)//9) % 37) < 3
        base = (118+n, 13+n//3, 25+n//4, 255)
        if vein: base = (205+n, 28+n//2, 35+n//3, 255)
        if (x//16+y//16)%2: base = (max(0,base[0]-18), max(0,base[1]-3), max(0,base[2]-3),255)
        p[x,y] = base
d=ImageDraw.Draw(im)
# Armor-like dark plates and glowing seams.
for box in [(1,1,29,25),(33,1,61,25),(65,1,93,25),(97,1,126,25),
            (1,33,29,61),(33,33,61,61),(65,33,93,61),(97,33,126,61),
            (1,65,29,93),(33,65,61,93),(65,65,93,93),(97,65,126,93)]:
    d.rectangle(box, fill=(67,8,18,255), outline=(165,24,36,255), width=2)
    x1,y1,x2,y2=box
    d.line((x1+4,y1+5,x1+9,y1+11,x1+14,y1+7,x1+20,y1+17), fill=(224,40,44,255), width=2)
# Eyes / exposed hot core swatches in the atlas.
d.rectangle((2,98,29,125), fill=(25,4,10,255))
d.rectangle((5,104,11,110), fill=(255,45,20,255))
d.rectangle((18,104,24,110), fill=(255,45,20,255))
d.rectangle((34,98,61,125), fill=(139,10,24,255))
d.polygon([(40,105),(47,99),(54,105),(47,116)], fill=(245,45,25,255))
# Bone claws and horns.
d.rectangle((66,98,94,125), fill=(48,7,13,255))
for x in (70,78,86):
    d.polygon([(x,122),(x+3,103),(x+6,122)], fill=(205,174,145,255))
im.save(out)
print(out)
