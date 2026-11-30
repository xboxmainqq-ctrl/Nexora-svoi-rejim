"""Build a chunk-sized NEXORA village as a Blender scene and runtime JSON blueprint.

Run with:
  blender --background --python tools/blender/create_village.py
The generated village_blueprint.json can be copied into the plugin's structures folder.
Block IDs target the legacy Nukkit/Bedrock palette used by this project.
"""
import bpy
import json
from collections import defaultdict
from pathlib import Path

SIZE = (16, 7, 16)
BLOCKS = {}
# Legacy Nukkit block IDs
AIR, STONE, PLANKS, LOG, GLASS = 0, 1, 5, 17, 20
COBBLE, MOSS, GLOW, FENCE, STAIRS, SLAB = 4, 48, 89, 85, 53, 44
CHEST, CRAFTING, FURNACE, BOOKSHELF = 54, 58, 61, 47
FLOWER_RED, FLOWER_YELLOW, LEAVES = 38, 37, 18
PALETTE = {
    "air": AIR, "stone": STONE, "still_water": 9, "cobblestone": COBBLE, "planks": PLANKS,
    "log": LOG, "glass": GLASS, "mossy_cobblestone": MOSS, "glowstone": GLOW,
    "fence": FENCE, "stairs": STAIRS, "slab": SLAB, "chest": CHEST,
    "crafting_table": CRAFTING, "furnace": FURNACE, "bookshelf": BOOKSHELF,
    "red_flower": FLOWER_RED, "yellow_flower": FLOWER_YELLOW, "leaves": LEAVES,
}

def put(x, y, z, block):
    if 0 <= x < SIZE[0] and 0 <= y < SIZE[1] and 0 <= z < SIZE[2]:
        if block == AIR:
            BLOCKS.pop((x, y, z), None)
        else:
            BLOCKS[(x, y, z)] = block

def house(x0, z0, facing):
    # 5x5 furnished cottage, wall height 3, pitched stepped roof
    for x in range(x0, x0 + 5):
        for z in range(z0, z0 + 5):
            put(x, 0, z, PLANKS)
            edge = x in (x0, x0 + 4) or z in (z0, z0 + 4)
            for y in range(1, 4):
                if edge:
                    door = (facing == "south" and z == z0 + 4 and x == x0 + 2) or (facing == "north" and z == z0 and x == x0 + 2)
                    if door:
                        continue
                    corner = x in (x0, x0 + 4) and z in (z0, z0 + 4)
                    put(x, y, z, LOG if corner else (GLASS if y == 2 else PLANKS))
    # Roof eaves and ridge
    for x in range(x0 - 1, x0 + 6):
        put(x, 4, z0 - 1, STAIRS)
        put(x, 4, z0 + 5, STAIRS)
    for z in range(z0, z0 + 5):
        put(x0, 4, z, STAIRS)
        put(x0 + 4, 4, z, STAIRS)
    for x in range(x0 + 1, x0 + 4):
        for z in range(z0 + 1, z0 + 4):
            put(x, 4, z, PLANKS)
    for x in range(x0 + 1, x0 + 4):
        put(x, 5, z0 + 2, PLANKS)
    # Interior furniture and warm lighting
    put(x0 + 1, 1, z0 + 1, CHEST)
    put(x0 + 3, 1, z0 + 1, CRAFTING)
    put(x0 + 1, 1, z0 + 3, FURNACE)
    put(x0 + 3, 1, z0 + 3, BOOKSHELF)
    put(x0 + 2, 3, z0 + 2, GLOW)

def stall(x0, z0):
    for x in range(x0, x0 + 3):
        for z in range(z0, z0 + 3):
            put(x, 0, z, PLANKS)
    for x, z in ((x0,z0),(x0+2,z0),(x0,z0+2),(x0+2,z0+2)):
        for y in (1,2):
            put(x,y,z,FENCE)
    for x in range(x0 - 1, x0 + 4):
        for z in range(z0 - 1, z0 + 4):
            put(x,3,z,PLANKS if (x+z)%2 else SLAB)
    put(x0+1,1,z0+1,CHEST)
    put(x0+1,1,z0,GLOW)

def build():
    # Cobble base and broad cross roads
    for z in range(1,15):
        for x in range(1,15):
            put(x,0,z,COBBLE if x in (6,7,8,9) or z in (6,7,8,9) else MOSS)
    # Four houses at chunk corners
    house(1,1,"south")
    house(10,1,"south")
    house(1,10,"north")
    house(10,10,"north")
    # Market booths on four sides of the central square
    stall(6,1)
    stall(6,12)
    stall(1,6)
    stall(12,6)
    # Open central paved plaza and fountain
    for x in range(6,10):
        for z in range(6,10):
            put(x,0,z,COBBLE if (x+z)%2 else MOSS)
    for x in (7,8):
        for z in (7,8):
            put(x,0,z,COBBLE)
            put(x,1,z,9)  # still water
    for x,z in ((6,7),(9,7),(6,8),(9,8),(7,6),(8,6),(7,9),(8,9)):
        put(x,1,z,MOSS)
    put(7,2,7,STONE)
    put(8,2,8,STONE)
    put(8,3,8,GLOW)
    # Six lantern posts, greenery and flower beds
    for x,z in ((5,5),(10,5),(5,10),(10,10),(7,2),(8,13)):
        put(x,1,z,FENCE)
        put(x,2,z,FENCE)
        put(x,3,z,GLOW)
    for x,z in ((5,3),(10,3),(5,12),(10,12),(3,5),(12,10)):
        put(x,0,z,MOSS)
        put(x,1,z,FLOWER_RED if (x+z)%2 else FLOWER_YELLOW)
    # Decorative tree-like planters
    for x,z in ((2,2),(13,2),(2,13),(13,13)):
        put(x,1,z,LOG)
        put(x,2,z,LEAVES)
        put(x+1,2,z,LEAVES)
        put(x,2,z+1,LEAVES)
        put(x-1,2,z,LEAVES)
        put(x,2,z-1,LEAVES)

def create_blender_mesh():
    # Rebuild scene cleanly; one joined mesh object per block material ID.
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    grouped = defaultdict(list)
    for (x,y,z), block_id in BLOCKS.items():
        grouped[block_id].append((x,y,z))
    for block_id, cells in grouped.items():
        verts, faces = [], []
        for x,y,z in cells:
            base = len(verts)
            verts.extend([
                (x,y,z),(x+1,y,z),(x+1,y+1,z),(x,y+1,z),
                (x,y,z+1),(x+1,y,z+1),(x+1,y+1,z+1),(x,y+1,z+1)
            ])
            faces.extend([
                (base+0,base+1,base+2,base+3),(base+4,base+7,base+6,base+5),
                (base+0,base+4,base+5,base+1),(base+1,base+5,base+6,base+2),
                (base+2,base+6,base+7,base+3),(base+4,base+0,base+3,base+7)
            ])
        mesh = bpy.data.meshes.new(f"NEXORA_Block_{block_id}")
        mesh.from_pydata(verts, [], faces)
        mesh.update()
        obj = bpy.data.objects.new(f"NEXORA_Block_{block_id}", mesh)
        bpy.context.collection.objects.link(obj)
        obj["nexora_block_id"] = block_id

def main():
    build()
    create_blender_mesh()
    data = {
        "format": "nexora-voxel-structure", "version": 1,
        "name": "grand_underground_village", "size": list(SIZE),
        "origin": [8, 0, 8],
        "palette": PALETTE,
        "blocks": [[x,y,z,b] for (x,y,z),b in sorted(BLOCKS.items())]
    }
    out = Path(bpy.path.abspath("//")) if bpy.data.filepath else Path.cwd()
    target = out / "village_blueprint.json"
    target.write_text(json.dumps(data, indent=2), encoding="utf-8")
    print(f"NEXORA village: {len(BLOCKS)} blocks -> {target}")

if __name__ == "__main__":
    main()
