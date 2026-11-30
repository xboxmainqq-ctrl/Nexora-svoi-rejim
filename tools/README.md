# NEXORA multi-language world-generation tools

The live Nukkit plugin remains Java because Nukkit-MOT exposes world, chunk,
block-entity and player APIs on the JVM. Other languages are used at explicit
boundaries rather than duplicating runtime responsibilities.

## Language roles

- Java 21: production plugin, chunk lifecycle, terrain application, structures,
  commands and Nukkit integration.
- Blender + Python: author structures as 3D meshes and export voxel blueprints.
- Python 3: validate structure blueprint JSON before it is reviewed or imported.
- Rust: reserved for measured CPU hotspots. Do not add JNI/native loading until
  profiling proves a specific algorithm is expensive enough to justify
  platform-specific binaries, fallback behavior and extra deployment work.
- Kotlin: optional for future JVM modules only if it clearly improves
  maintainability. It is not needed alongside Java today.
- C++, C#, Go and Lua: not currently needed for this Nukkit plugin.

## Structure pipeline

1. Model a closed, manifold mesh in Blender.
2. Assign each material an integer custom property named nexora_block_id.
3. Apply transforms and set the scene custom property nexora_voxel_size
   (default 1.0).
4. Run the exporter in Blender's Scripting workspace.
5. Validate exported JSON with:
   python3 tools/structures/validate_blueprint.py path/to/structure.json
6. Review and test the model in a disposable world before runtime integration.

Blueprint fields:
- size: [width, height, depth]
- origin: pivot offset
- palette: readable material names mapped to numeric Nukkit block IDs
- blocks: sparse [x, y, z, block_id] entries

The Blender exporter produces offline blueprints. Runtime loading and safe
chunk-boundary placement will be added after sample models are verified against
the exact block-ID set supported by the target server.

## Rust integration policy

Before moving Java terrain code to Rust:
1. Measure chunk generation time and allocation pressure on representative seeds.
2. Profile the exact hot method.
3. Prototype only that deterministic calculation in Rust.
4. Compare outputs for identical seeds and coordinates.
5. Keep Java as fallback and test native libraries on every supported OS/CPU.
6. Use JNI only if measured gains justify native packaging and maintenance.

This prevents shipping a native module that cannot load on the server or
generates different terrain on different machines.
