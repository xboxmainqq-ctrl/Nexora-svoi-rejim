#!/usr/bin/env python3
"""
Gives each shop sphere of NEXORA_DonShop its own icon name.

Every CustomItems$O<Family><Tier> class passes a texture name to its constructor, e.g. OPower2 passes
"nexora_o_fury". The three families and three tiers share just 3 textures. This script rewrites that one
string constant in each of the 9 classes to "nexora_o_power_2", "nexora_o_guard_1" and so on, so the icons
made by GenerateOrbPack.py are picked up. Nothing else in the jar changes, except the version in plugin.yml.

Usage: python3 patch_donshop_icons.py NEXORA_DonShop.jar NEXORA_DonShop-patched.jar
"""
import struct
import sys
import zipfile

OLD = {"Power": "nexora_o_fury", "Guard": "nexora_o_abyss", "Vital": "nexora_o_life"}


def patch_class(data, old, new):
    """Replaces one CONSTANT_Utf8 entry. The constant pool is the only place the string lives, and no other
    part of a class file stores an absolute offset into it, so only the entry's own length field changes."""
    assert data[:4] == b"\xca\xfe\xba\xbe"
    count = struct.unpack(">H", data[8:10])[0]
    pos, idx, done = 10, 1, 0
    out = bytearray(data[:10])
    while idx < count:
        tag = data[pos]
        if tag == 1:
            ln = struct.unpack(">H", data[pos + 1:pos + 3])[0]
            text = data[pos + 3:pos + 3 + ln]
            if text == old.encode():
                text = new.encode()
                done += 1
            out += b"\x01" + struct.pack(">H", len(text)) + text
            pos += 3 + ln
        else:
            size = {3: 5, 4: 5, 9: 5, 10: 5, 11: 5, 12: 5, 17: 5, 18: 5, 5: 9, 6: 9,
                    7: 3, 8: 3, 16: 3, 19: 3, 20: 3, 15: 4}[tag]
            out += data[pos:pos + size]
            pos += size
            if tag in (5, 6):
                idx += 1
        idx += 1
    out += data[pos:]
    return bytes(out), done


def main(src, dst):
    zin = zipfile.ZipFile(src)
    zout = zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED)
    patched = 0
    for info in zin.infolist():
        data = zin.read(info.filename)
        name = info.filename
        if name.startswith("ru/nexora/donshop/CustomItems$O") and name.endswith(".class"):
            cls = name.split("$")[1][:-6]            # e.g. OPower2
            for family, old in OLD.items():
                if cls.startswith("O" + family) and cls[len("O" + family):].isdigit():
                    tier = cls[len("O" + family):]
                    data, n = patch_class(data, old, f"nexora_o_{family.lower()}_{tier}")
                    assert n == 1, (cls, n)
                    patched += 1
        elif name == "plugin.yml":
            data = data.replace(b'version: "1.5.2"', b'version: "1.5.3"')
        zout.writestr(info, data)
    zout.close()
    assert patched == 9, patched
    print("patched", patched, "classes ->", dst)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
