package net.shiroha233.roadweaver.pathfinding.cache;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.concurrent.ConcurrentHashMap;

/** Coarse heights from the generator's preliminary surface level. */
public final class FastHeightSampler {

    private final RandomState randomState;
    private final DensityFunction surfaceLevel;
    private final int minY;
    private ConcurrentHashMap<Long, Integer> heightCache = new ConcurrentHashMap<>();

    private FastHeightSampler(RandomState randomState, DensityFunction surfaceLevel, int minY) {
        this.randomState = randomState;
        this.surfaceLevel = surfaceLevel;
        this.minY = minY;
    }

    public static FastHeightSampler create(ServerLevel level) {
        var chunkSource = level.getChunkSource();
        // Only noise generators have a surface to evaluate; every other one reports the bottom of the world.
        if (chunkSource.getGenerator() instanceof NoiseBasedChunkGenerator noiseGenerator) {
            RandomState randomState = chunkSource.getGeneratorState().randomState();
            NoiseGeneratorSettings settings = noiseGenerator.generatorSettings().value();
            return new FastHeightSampler(randomState, surfaceLevel(settings), settings.noiseSettings().minY());
        }
        return new FastHeightSampler(null, null, -64);
    }

    /**
     * The preliminary surface level of the aquifers. Worlds without aquifers only have the router's chunk surface
     * level, which their surface rules use.
     */
    public static DensityFunction surfaceLevel(NoiseGeneratorSettings settings) {
        return settings.aquifers().map(Aquifer.Config::surfaceLevel)
                .orElseGet(() -> settings.noiseRouter().chunkSurfaceLevel());
    }

    public int sampleHeight(int x, int z) {
        int alignedX = (x >> 2) << 2;
        int alignedZ = (z >> 2) << 2;
        long key = packXZ(alignedX, alignedZ);
        Integer cached = heightCache.get(key);
        if (cached != null) return cached;

        int height = computeHeight(alignedX, alignedZ);
        heightCache.put(key, height);
        return height;
    }

    public void prewarmRegion(int minX, int minZ, int maxX, int maxZ, int step) {
        for (int x = minX; x <= maxX; x += step) {
            for (int z = minZ; z <= maxZ; z += step) {
                sampleHeight((x >> 2) << 2, (z >> 2) << 2);
            }
        }
    }

    private int computeHeight(int x, int z) {
        if (surfaceLevel == null) return minY;
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("coarse terrain sampling interrupted");
        }
        return Mth.floor(randomState.sampleBlockValueUncached(surfaceLevel, x, 0, z));
    }

    private static long packXZ(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Drops the cache. A new map lets the old table be collected. */
    public void clearCache() {
        heightCache = new ConcurrentHashMap<>();
    }

    public int getCacheSize() {
        return heightCache.size();
    }
}
