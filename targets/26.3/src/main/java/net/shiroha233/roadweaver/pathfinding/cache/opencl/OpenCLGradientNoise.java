package net.shiroha233.roadweaver.pathfinding.cache.opencl;

/** Seeded state of one gradient noise. A fudge scale of 0 means the noise is not smeared. */
public record OpenCLGradientNoise(double offsetX, double offsetY, double offsetZ, double fudgeYScale,
                                  byte[] permutation) {
    public OpenCLGradientNoise {
        permutation = permutation.clone();
    }

    @Override
    public byte[] permutation() {
        return permutation.clone();
    }
}
