package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.world.level.levelgen.DensityFunction;

import java.lang.reflect.RecordComponent;

/** Tectonic 3.0.17, the version for Minecraft 1.20.1, has no smoother option in its noise function. */
final class TectonicNoiseSmoother {
    private TectonicNoiseSmoother() {}

    /** The smoother component of newer versions, or false for the six components of 3.0.17. */
    static Object read(DensityFunction function) {
        RecordComponent[] components = function.getClass().getRecordComponents();
        if (components != null && components.length == 6 && "offset".equals(components[5].getName())) {
            return Boolean.FALSE;
        }
        return DensityGraphReflection.readRecord(function, 6);
    }
}
