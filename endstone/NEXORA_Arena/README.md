# NEXORA Arena — Endstone

First Endstone translation of the original NEXORA circular arena geometry for Endstone 0.11.16.

## Features
- Incremental round coliseum generator using the original 50.5-block fighting floor, 12 stand rows, 67.5-block wall, 70.5-block apron, 68-block barrier and 50-block ceiling.
- Four gate tunnels, eight watchtowers, center pedestal and decorative lamps.
- `/arena join`, `/arena leave`, `/arena info`, `/arena setspawn`, `/arena on`, `/arena off`.
- Movement and teleport boundary enforcement, upper barrier and block break/place protection.
- Previous-position return when leaving the arena.
- Build confirmation is mandatory because the generator clears a 149×149 area, 62 blocks upward and several layers downward.

## Important
The generator preserves the original arena radii and major structures, but some decorative details and block-state orientations are simplified and still need visual comparison with the Nukkit build. It uses Endstone's supported Block/Dimension API and applies changes without neighbour physics to reduce update cost. Run `/arena build` first to inspect the affected area, make a world backup, then run `/arena build confirm` from the exact centre. No live-world build test has been performed.
