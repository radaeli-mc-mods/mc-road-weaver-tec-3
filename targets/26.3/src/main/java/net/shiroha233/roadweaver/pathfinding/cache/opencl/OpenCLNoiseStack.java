package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import java.util.List;

/** Layers of one Minecraft noise, summed in this order. */
public record OpenCLNoiseStack(List<Layer> layers) {
    public OpenCLNoiseStack {
        layers = List.copyOf(layers);
    }

    public record Layer(int noise, double frequency, float amplitude) {}
}
