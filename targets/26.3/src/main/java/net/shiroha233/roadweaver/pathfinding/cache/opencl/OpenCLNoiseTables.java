package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import java.util.List;

/** Noise data uploaded with a density graph. */
public record OpenCLNoiseTables(List<OpenCLNoiseStack> stacks, List<OpenCLGradientNoise> noises) {
    public OpenCLNoiseTables {
        stacks = List.copyOf(stacks == null ? List.of() : stacks);
        noises = List.copyOf(noises == null ? List.of() : noises);
    }

    public boolean isEmpty() {
        return stacks.isEmpty() && noises.isEmpty();
    }
}
