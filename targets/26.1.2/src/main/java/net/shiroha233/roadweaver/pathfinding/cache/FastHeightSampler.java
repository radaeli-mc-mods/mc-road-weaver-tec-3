package net.shiroha233.roadweaver.pathfinding.cache;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 快速高度采样器
 */
public final class FastHeightSampler {

    private final DensityFunction preliminarySurface;
    private final int minY;
    private ConcurrentHashMap<Long, Integer> heightCache = new ConcurrentHashMap<>();

    private FastHeightSampler(DensityFunction preliminarySurface, int minY) {
        this.preliminarySurface = preliminarySurface;
        this.minY = minY;
    }

    public static FastHeightSampler create(ServerLevel level) {
        var chunkSource = level.getChunkSource();
        // Only noise generators have a surface to evaluate; every other one reports the bottom of the world.
        if (chunkSource.getGenerator() instanceof NoiseBasedChunkGenerator noiseGenerator) {
            RandomState randomState = chunkSource.getGeneratorState().randomState();
            return new FastHeightSampler(randomState.router().preliminarySurfaceLevel(),
                    noiseGenerator.generatorSettings().value().noiseSettings().minY());
        }
        return new FastHeightSampler(null, -64);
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
        if (preliminarySurface == null) return minY;
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("coarse terrain sampling interrupted");
        }
        // Same value as NoiseChunk.preliminarySurfaceLevel.
        return Mth.floor(preliminarySurface.compute(new DensityFunction.SinglePointContext(x, 0, z)));
    }

    private static long packXZ(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /**
     * 释放缓存。用新实例替换而非 clear()，确保内部 table 数组被 GC 回收。
     */
    public void clearCache() {
        heightCache = new ConcurrentHashMap<>();
    }

    public int getCacheSize() {
        return heightCache.size();
    }
}
