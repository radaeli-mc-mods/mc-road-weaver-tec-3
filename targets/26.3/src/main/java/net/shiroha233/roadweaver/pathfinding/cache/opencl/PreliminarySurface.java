package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;

/**
 * The parts of the surface level function that the kernels evaluate. Vanilla and Tectonic build it with
 * find_top_surface, which is a loop and therefore not a graph node: the kernels run that loop themselves. A cell height
 * of 0 means the entry is any other function, evaluated once at y = 0 and floored.
 */
record PreliminarySurface(DensitySampler density, DensitySampler upperBound, int lowerBound, int cellHeight) {
    static PreliminarySurface of(DensitySampler sampler) {
        DensitySampler current = sampler;
        // Caches and a slice at y = 0 do not change the value of a column function.
        while (true) {
            String name = current.getClass().getName();
            if (name.endsWith(".CachingDensitySampler")
                    && DensityGraphReflection.readRecord(current, 1) instanceof DensitySampler input) {
                current = input;
            } else if (name.endsWith(".SliceFunction$YSampler")
                    && DensityGraphReflection.readRecordInt(current, 1, Integer.MIN_VALUE) == 0
                    && DensityGraphReflection.readRecord(current, 0) instanceof DensitySampler input) {
                current = input;
            } else {
                break;
            }
        }
        if (current.getClass().getName().endsWith(".FindTopSurfaceFunction$Sampler")
                && DensityGraphReflection.readRecord(current, 0) instanceof DensitySampler density
                && DensityGraphReflection.readRecord(current, 1) instanceof DensitySampler upperBound) {
            int lowerBound = DensityGraphReflection.readRecordInt(current, 2, Integer.MIN_VALUE);
            int cellHeight = DensityGraphReflection.readRecordInt(current, 3, 0);
            if (lowerBound != Integer.MIN_VALUE && cellHeight > 0) {
                return new PreliminarySurface(density, upperBound, lowerBound, cellHeight);
            }
        }
        return new PreliminarySurface(sampler, null, 0, 0);
    }
}
