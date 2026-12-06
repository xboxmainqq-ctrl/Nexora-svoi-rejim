# NEXORA MedievalSpawn — Endstone

First Endstone translation of the old NEXORA MedievalSpawn layout for Endstone 0.11.16.

## Included layout
- 129×129 site, water moat, square stone fortifications, three gatehouses and corner watchtowers.
- Central plaza, radial streets, the original 18 house locations, tavern, four market stalls, well, smithy, windmill, crop field, northern castle and surrounding trees.
- Incremental generation (two steps per tick) with progress messages.
- `/spawnbuild` preview and mandatory `/spawnbuild confirm` before destructive world edits.
- Spawn location saved by world/dimension and used for first-time joins and respawns; returning players keep their previous location.

## Endstone differences
Endstone 0.11.16 exposes block placement through Dimension.get_block_at and Block.set_type, but its Python Level API does not expose Nukkit's Level.setSpawnLocation(). This port stores the generated spawn point and redirects join/respawn players to it instead of changing the world's global spawn setting. The original site dimensions and major feature positions are retained, but house, castle, gate and decorative geometry is simplified rather than a pixel-for-pixel recreation. It needs a visual comparison against the Nukkit build on a copied world.

No live-world build test has been performed.
