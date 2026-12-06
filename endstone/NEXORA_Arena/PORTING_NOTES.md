# Arena port notes

The original 149×149 round build footprint and arena ring dimensions are preserved. The builder is incremental (one X-row per tick), and requires the explicit `/arena build confirm` command after the operator has been warned to back up the world.

The Endstone implementation uses the supported Dimension.get_block_at and Block.set_type API with neighbour physics disabled. The live world has not been modified or tested.
