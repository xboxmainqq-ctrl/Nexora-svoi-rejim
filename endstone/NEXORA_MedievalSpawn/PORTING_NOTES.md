# MedievalSpawn port notes

The original 129×129 medieval settlement layout is preserved: moat, walls, gates, towers, plaza, 18 house positions, tavern, market, well, smithy, windmill, field and northern castle.

Endstone's Python Level API does not expose the Nukkit global setSpawnLocation method. The port persists the spawn coordinates and redirects join/respawn players to the saved location. Build remains destructive and requires `/spawnbuild confirm` after a backup.
