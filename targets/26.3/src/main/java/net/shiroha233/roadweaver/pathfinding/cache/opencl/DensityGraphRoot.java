package net.shiroha233.roadweaver.pathfinding.cache.opencl;

/**
 * Density outputs shared by one OpenCL compilation. Each root owns the usage bit 1 &lt;&lt; ordinal in the kernel, and the
 * bits above the last ordinal mark the inputs of the interpolation lattices, one bit per cell size.
 */
public enum DensityGraphRoot {
    FINAL_DENSITY,
    PRELIMINARY_DENSITY,
    BARRIER,
    FLUID_FLOODEDNESS,
    FLUID_SPREAD,
    LAVA,
    EXCLUSION,
    PRELIMINARY_UPPER
}
