package net.shiroha233.roadweaver.pathfinding.cache.opencl;

/**
 * Density outputs shared by one OpenCL compilation. Each root owns the usage bit 1 &lt;&lt; ordinal in the kernel, and the
 * next bit marks the interpolation lattice.
 */
public enum DensityGraphRoot {
    FINAL_DENSITY,
    PRELIMINARY_DENSITY,
    BARRIER,
    FLUID_FLOODEDNESS,
    FLUID_SPREAD,
    LAVA,
    EROSION,
    DEPTH,
    PRELIMINARY_UPPER
}
