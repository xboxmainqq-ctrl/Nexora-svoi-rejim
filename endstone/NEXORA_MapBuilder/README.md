# NEXORA_MapBuilder for Endstone

Port of the original Arden city generator and saved-location manager.

## Commands
- `/mapbuilder setspawn` — save the spawn point.
- `/mapbuilder setloc <name>` — save a named point.
- `/mapbuilder locations` — list saved points.
- `/mapbuilder tp <name>` — teleport to a saved point.
- `/mapbuilder build arden` — clear a circular area and build Arden.

Aliases: `/mb`, `/nexoramb`.

The root command was renamed from `/nexora` to `/mapbuilder` to avoid a collision with the NEXORA_Core command.

## Build process
- Clears a radius-60 circle from the selected Y level to Y=127.
- Processes up to 1,200 clear operations and 400 queued placements per tick.
- Builds the central plaza, castle, market, sanctuary, guild, arena, perimeter and tree avenues.
- Saves spawn/castle/market/arena/sanctuary points automatically.
- A completed Arden build is locked against accidental repeat on the same world.

Legacy `locations.yml` points and build markers are imported into JSON without modifying the source file. Run this only on a copied/test world: the selected circle is destructively cleared before construction.
