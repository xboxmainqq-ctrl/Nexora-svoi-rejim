#!/usr/bin/env python3
"""Validate NEXORA voxel structure JSON files using only the Python standard library."""
import json
import sys
from pathlib import Path

MAX_DIMENSION = 16
MAX_BLOCKS = 250_000


def validate(path):
    errors = []
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        return [f"cannot read JSON: {exc}"]

    if data.get("format") != "nexora-voxel-structure":
        errors.append("format must be nexora-voxel-structure")
    if data.get("version") != 1:
        errors.append("version must be 1")

    size = data.get("size")
    if not isinstance(size, list) or len(size) != 3 or any(type(v) is not int for v in size):
        errors.append("size must be three integers [x, y, z]")
        size = [0, 0, 0]
    elif any(v < 1 or v > MAX_DIMENSION for v in size):
        errors.append(f"each size dimension must be between 1 and {MAX_DIMENSION}")

    origin = data.get("origin")
    if not isinstance(origin, list) or len(origin) != 3 or any(type(v) is not int for v in origin):
        errors.append("origin must be three integers [x, y, z]")
    elif isinstance(size, list) and len(size) == 3 and all(type(v) is int for v in size):
        if any(origin[i] < 0 or origin[i] >= size[i] for i in range(3)):
            errors.append("origin must be inside the blueprint bounds")

    palette = data.get("palette")
    if not isinstance(palette, dict) or not palette:
        errors.append("palette must be a non-empty object")
        palette = {}
    else:
        for name, block_id in palette.items():
            if not isinstance(name, str) or not name:
                errors.append("palette names must be non-empty strings")
            if type(block_id) is not int or not 0 <= block_id <= 255:
                errors.append(f"palette entry {name!r} must map to a block ID from 0 to 255")

    blocks = data.get("blocks")
    if not isinstance(blocks, list):
        errors.append("blocks must be an array")
        blocks = []
    if len(blocks) > MAX_BLOCKS:
        errors.append(f"too many blocks: maximum is {MAX_BLOCKS}")

    seen = set()
    palette_ids = set(palette.values())
    for index, entry in enumerate(blocks):
        if not isinstance(entry, list) or len(entry) != 4 or any(type(v) is not int for v in entry):
            errors.append(f"blocks[{index}] must be [x, y, z, block_id]")
            continue
        x, y, z, block_id = entry
        if not (0 <= x < size[0] and 0 <= y < size[1] and 0 <= z < size[2]):
            errors.append(f"blocks[{index}] coordinate ({x}, {y}, {z}) is outside size {size}")
        if block_id not in palette_ids:
            errors.append(f"blocks[{index}] uses block ID {block_id} absent from palette")
        pos = (x, y, z)
        if pos in seen:
            errors.append(f"duplicate block coordinate {pos}")
        seen.add(pos)
    return errors


def main():
    paths = [Path(arg) for arg in sys.argv[1:]]
    if not paths:
        paths = sorted(Path(__file__).parent.glob("*.json"))
    if not paths:
        print("No structure JSON files found.")
        return 0
    failed = False
    for path in paths:
        errors = validate(path)
        if errors:
            failed = True
            print(f"FAIL {path}")
            for error in errors:
                print(f"  - {error}")
        else:
            print(f"OK   {path}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
