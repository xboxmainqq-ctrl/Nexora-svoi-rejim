package ru.nexora.worldgen;

/**
 * Climate and biome layer of the NEXORA world. Pure maths (no Nukkit classes), like {@link NexoraTerrain}.
 *
 * Temperature and humidity are large smooth noise fields, so biomes form wide regions instead of random
 * patches. Temperature drops with altitude, which gives snow on tall mountains even in warm climates.
 * Oceans, rivers, beaches and mountains are chosen from the terrain model so the biome always matches
 * the shape of the land.
 */
final class NexoraBiomes {
    // Biome ids of the Bedrock / Nukkit-MOT biome table.
    static final int OCEAN = 0, PLAINS = 1, DESERT = 2, EXTREME_HILLS = 3, FOREST = 4, TAIGA = 5, SWAMP = 6,
            RIVER = 7, FROZEN_OCEAN = 10, FROZEN_RIVER = 11, ICE_PLAINS = 12, BEACH = 16, JUNGLE = 21,
            DEEP_OCEAN = 24, COLD_BEACH = 26, BIRCH_FOREST = 27, ROOFED_FOREST = 29, COLD_TAIGA = 30,
            MEGA_TAIGA = 32, EXTREME_HILLS_PLUS = 34, SAVANNA = 35, MESA = 37, WARM_OCEAN = 40,
            DEEP_WARM_OCEAN = 41, LUKEWARM_OCEAN = 42, DEEP_LUKEWARM_OCEAN = 43, COLD_OCEAN = 44,
            DEEP_COLD_OCEAN = 45, FROZEN_DEEP_OCEAN = 47, FLOWER_FOREST = 132, JAGGED_PEAKS = 182,
            FROZEN_PEAKS = 183, SNOWY_SLOPES = 184, GROVE = 185, MEADOW = 186;

    /** Water below this temperature freezes on the surface. */
    static final double FREEZE_TEMPERATURE = -0.38;

    private static final int SEA = NexoraTerrain.SEA_LEVEL;
    private static final int DEEP_FLOOR = 24; // sea floor at or below this Y counts as "deep" ocean

    private final long seedTemperature;
    private final long seedHumidity;
    private final long seedVariety;

    NexoraBiomes(long seed) {
        seedTemperature = mix(seed, 101);
        seedHumidity = mix(seed, 102);
        seedVariety = mix(seed, 103);
    }

    /** Base temperature, -1 (arctic) .. +1 (tropical), before the altitude correction. */
    double temperature(int x, int z) {
        return clamp(NexoraTerrain.fbm(x / 3000.0, z / 3000.0, seedTemperature, 3) * 2.3 + 0.24, -1.0, 1.0);
    }

    /** Humidity, -1 (arid) .. +1 (very wet). */
    double humidity(int x, int z) {
        return clamp(NexoraTerrain.fbm(x / 2100.0 + 57.0, z / 2100.0 - 23.0, seedHumidity, 3) * 2.1, -1.0, 1.0);
    }

    /** Temperature after the altitude correction (about -1.0 at Y=300). */
    static double effectiveTemperature(double temperature, double height) {
        return temperature - Math.max(0.0, height - SEA) / 230.0;
    }

    static boolean isFrozenWater(double effectiveTemperature) {
        return effectiveTemperature < FREEZE_TEMPERATURE;
    }

    /**
     * @param height    terrain height of the column
     * @param river     river channel strength 0..1
     * @param lake      lake basin strength 0..1
     * @param continent continentalness, -1 deep ocean .. +1 far inland
     * @param mountain  mountain mask 0..1
     * @param slope     terrain steepness in blocks per block
     */
    int pick(int x, int z, double height, double river, double lake, double continent, double mountain,
             double slope) {
        double temperature = effectiveTemperature(temperature(x, z), height);
        double humidity = humidity(x, z);

        if (height < SEA) {
            if (river > 0.5 && height >= SEA - 9 && continent > -0.12) {
                return isFrozenWater(temperature) ? FROZEN_RIVER : RIVER;
            }
            if (lake > 0.62 && continent > -0.12) {
                return isFrozenWater(temperature) ? FROZEN_RIVER : RIVER;
            }
            return ocean(temperature, height <= DEEP_FLOOR);
        }

        if (height <= SEA + 2 && slope < 1.4 && continent < 0.12 && mountain < 0.2) {
            return temperature < -0.2 ? COLD_BEACH : BEACH;
        }

        if (mountain > 0.35 || height >= 135) {
            return mountainBiome(height, temperature, humidity);
        }

        return landBiome(x, z, height, temperature, humidity);
    }

    private static int ocean(double temperature, boolean deep) {
        if (temperature < FREEZE_TEMPERATURE) {
            return deep ? FROZEN_DEEP_OCEAN : FROZEN_OCEAN;
        }
        if (temperature < -0.12) {
            return deep ? DEEP_COLD_OCEAN : COLD_OCEAN;
        }
        if (temperature > 0.58) {
            return deep ? DEEP_WARM_OCEAN : WARM_OCEAN;
        }
        if (temperature > 0.28) {
            return deep ? DEEP_LUKEWARM_OCEAN : LUKEWARM_OCEAN;
        }
        return deep ? DEEP_OCEAN : OCEAN;
    }

    private static int mountainBiome(double height, double temperature, double humidity) {
        if (height >= 205) {
            return temperature < -0.45 ? FROZEN_PEAKS : JAGGED_PEAKS;
        }
        if (height >= 165) {
            return temperature < -0.2 ? SNOWY_SLOPES : EXTREME_HILLS_PLUS;
        }
        if (height >= 120) {
            if (temperature < -0.1) {
                return humidity > 0.0 ? GROVE : SNOWY_SLOPES;
            }
            return humidity > 0.05 ? GROVE : MEADOW;
        }
        return EXTREME_HILLS;
    }

    private int landBiome(int x, int z, double height, double temperature, double humidity) {
        if (temperature < -0.5) {
            return humidity > 0.0 ? COLD_TAIGA : ICE_PLAINS;
        }
        if (temperature < -0.2) {
            if (humidity > 0.45) {
                return MEGA_TAIGA;
            }
            return humidity > -0.15 ? TAIGA : ICE_PLAINS;
        }
        if (temperature < 0.4) {
            if (humidity > 0.3 && height <= SEA + 4) {
                return SWAMP;
            }
            if (humidity < 0.05) {
                return PLAINS;
            }
            if (humidity < 0.3) {
                double variety = NexoraTerrain.fbm(x / 420.0, z / 420.0, seedVariety, 2);
                if (variety > 0.28) {
                    return FLOWER_FOREST;
                }
                return variety < -0.12 ? BIRCH_FOREST : FOREST;
            }
            return ROOFED_FOREST;
        }
        if (humidity < -0.4 && temperature > 0.62) {
            return MESA;
        }
        if (humidity < -0.12) {
            return DESERT;
        }
        if (humidity < 0.35) {
            return SAVANNA;
        }
        return JUNGLE;
    }

    static boolean isDesertLike(int biome) {
        return biome == DESERT || biome == MESA;
    }

    static boolean isFrozenBiome(int biome) {
        return biome == FROZEN_OCEAN || biome == FROZEN_DEEP_OCEAN || biome == FROZEN_RIVER;
    }

    static boolean isColdLand(int biome) {
        return biome == ICE_PLAINS || biome == COLD_TAIGA || biome == COLD_BEACH || biome == SNOWY_SLOPES
                || biome == FROZEN_PEAKS;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static long mix(long seed, int k) {
        long h = seed + k * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
