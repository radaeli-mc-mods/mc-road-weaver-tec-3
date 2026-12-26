package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Reads the seeded state of instantiated Minecraft noises. */
public final class NoiseTableExtractor {
    private final Map<Noise, Integer> stackIndices = new IdentityHashMap<>();
    private final Map<GradientNoise, Integer> noiseIndices = new IdentityHashMap<>();
    private final List<OpenCLNoiseStack> stacks = new ArrayList<>();
    private final List<OpenCLGradientNoise> noises = new ArrayList<>();

    /** Index of a stack of Perlin layers; a single Perlin noise is a stack of one layer. */
    int stackIndex(Noise noise) {
        Integer known = stackIndices.get(noise);
        if (known != null) {
            return known;
        }
        List<OpenCLNoiseStack.Layer> layers = new ArrayList<>();
        if (noise instanceof NoiseStack stack) {
            for (Object layer : (Object[]) field(stack, "layers")) {
                if (!(DensityGraphReflection.readRecord(layer, 0) instanceof PerlinNoise perlin)) {
                    throw new UnsupportedOperationException("noise stack layer is not a Perlin noise");
                }
                layers.add(new OpenCLNoiseStack.Layer(noiseIndex(perlin),
                        ((Number) DensityGraphReflection.readRecord(layer, 1)).doubleValue(),
                        ((Number) DensityGraphReflection.readRecord(layer, 2)).floatValue()));
            }
        } else if (noise instanceof PerlinNoise perlin) {
            layers.add(new OpenCLNoiseStack.Layer(noiseIndex(perlin), 1.0D, 1.0F));
        } else {
            throw new UnsupportedOperationException("unsupported noise: " + noise.getClass().getName());
        }
        int index = stacks.size();
        stacks.add(new OpenCLNoiseStack(layers));
        stackIndices.put(noise, index);
        return index;
    }

    int simplexNoiseIndex(SimplexNoise noise) {
        return noiseIndex(noise);
    }

    OpenCLNoiseTables toTables() {
        return new OpenCLNoiseTables(stacks, noises);
    }

    private int noiseIndex(GradientNoise noise) {
        Integer known = noiseIndices.get(noise);
        if (known != null) {
            return known;
        }
        double fudgeYScale = 0.0D;
        if (noise.getClass() == SmearedPerlinNoise.class) {
            fudgeYScale = (Double) field(noise, "fudgeYScale");
        } else if (noise.getClass() != PerlinNoise.class && noise.getClass() != SimplexNoise.class) {
            throw new UnsupportedOperationException("unsupported noise: " + noise.getClass().getName());
        }
        int index = noises.size();
        noises.add(new OpenCLGradientNoise((Double) field(noise, "offsetX"), (Double) field(noise, "offsetY"),
                (Double) field(noise, "offsetZ"), fudgeYScale, (byte[]) field(noise, "perms")));
        noiseIndices.put(noise, index);
        return index;
    }

    private static Object field(Object owner, String name) {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException missing) {
                // The field belongs to a superclass.
            } catch (ReflectiveOperationException failure) {
                break;
            }
        }
        throw new UnsupportedOperationException("noise field is missing: " + name);
    }
}
