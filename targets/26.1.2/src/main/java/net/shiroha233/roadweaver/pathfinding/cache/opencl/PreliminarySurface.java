package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * The parts of the preliminary_surface_level router entry that the kernels evaluate. Vanilla and Tectonic build it with
 * find_top_surface, which is a loop and therefore not a graph node: the kernels run that loop themselves. A cell height
 * of 0 means the entry is any other function, evaluated once at y = 0 and floored.
 */
record PreliminarySurface(DensityFunction density, DensityFunction upperBound, int lowerBound, int cellHeight) {

    static PreliminarySurface of(DensityFunction function) {
        DensityFunction current = function;
        // Holders and caches do not change the value of a column function.
        while (true) {
            if (current instanceof DensityFunctions.HolderHolder holder) {
                current = holder.function().value();
            } else if (current instanceof DensityFunctions.MarkerOrMarked marker) {
                current = marker.wrapped();
            } else {
                break;
            }
        }
        if ("find_top_surface".equals(DensityGraphCompiler.densityTypeId(current))
                && DensityGraphReflection.readRecord(current, 0) instanceof DensityFunction density
                && DensityGraphReflection.readRecord(current, 1) instanceof DensityFunction upperBound) {
            int lowerBound = DensityGraphReflection.readRecordInt(current, 2, Integer.MIN_VALUE);
            int cellHeight = DensityGraphReflection.readRecordInt(current, 3, 0);
            if (lowerBound != Integer.MIN_VALUE && cellHeight > 0) {
                return new PreliminarySurface(density, upperBound, lowerBound, cellHeight);
            }
        }
        return new PreliminarySurface(function, null, 0, 0);
    }
}
