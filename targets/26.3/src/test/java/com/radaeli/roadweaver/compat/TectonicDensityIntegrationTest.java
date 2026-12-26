package com.radaeli.roadweaver.compat;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.shiroha233.roadweaver.pathfinding.cache.opencl.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Exercises real Tectonic records on targets that add Tectonic to the test classpath. Tectonic for 26.3 has no Invert
 * function any more and uses the vanilla reciprocal instead.
 */
class TectonicDensityIntegrationTest {
    private static HolderLookup.Provider registries;
    private static RandomState randomState;

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        boolean present;
        try { Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise"); present = true; }
        catch (ClassNotFoundException absent) { present = false; }
        assumeTrue(present, "Tectonic is not on the test classpath of this target");
        registries = VanillaRegistries.createWorldLookup();
        NoiseGeneratorSettings settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), 123L, settings);
    }

    @Test void inversionReachesExistingGpuOperation() {
        for (float value : new float[]{4, -4, 0.001F}) {
            DensityFunction function = DensityFunctions.reciprocal(
                    DensityFunctions.yClampedGradient(0, 100, value, value * 2));
            var compiled = DensityGraphCompiler.compile(randomState, function);
            assertTrue(compiled.supported(), compiled.unsupportedReason());
            var root = compiled.program().nodes().get(compiled.program().rootNode());
            assertEquals(DensityGraphNodeType.RECIPROCAL, root.type());
            assertEquals(1.0F / value, randomState.sampleBlockValueUncached(function, -17, 0, 31));
        }
    }

    @Test void realConfigNoisePreservesScaleOrderAndOutputTransform() throws Exception {
        Holder<NormalNoise> holder = registries.lookupOrThrow(Registries.NOISE).getOrThrow(Noises.SHIFT);
        Noise noise = randomState.getOrCreateNoise(Noises.SHIFT);
        var type = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise");
        float scale = 0.13F;
        for (boolean smoother : new boolean[]{false, true}) {
            DensityFunction function = (DensityFunction) type.getConstructor(Holder.class,
                    DensityFunction.class, DensityFunction.class, float.class, float.class, float.class, boolean.class)
                    .newInstance(holder, DensityFunctions.constant(7), DensityFunctions.constant(-9), scale, 2.5F, -0.7F,
                            smoother);
            var compiled = DensityGraphCompiler.compile(randomState, function);
            assertTrue(compiled.supported(), compiled.unsupportedReason());
            var root = compiled.program().nodes().get(compiled.program().rootNode());
            assertEquals(DensityGraphNodeType.TECTONIC_NOISE, root.type());
            assertEquals(scale, (float) root.valueA());
            assertEquals(2.5F, (float) root.valueB());
            assertEquals(-0.7F, (float) root.valueC());
            assertEquals(smoother ? 1 : 0, root.extraB());
            var sampler = randomState.getSampler(function);
            DensityBuffer buffer = DensityBuffer.createUnpooled(1);
            for (int x : new int[]{-1025, -17, 0, 31, 10000}) {
                int z = -x;
                double px = (float) x * scale + 7;
                double pz = (float) z * scale - 9;
                assertEquals(noise.get(px, 0, pz) * 2.5F - 0.7F,
                        sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, x, 80, z));
                sampler.sampleVolume(SamplerContext.EMPTY_UNCACHED, buffer,
                        new DensityVolume(1, 1, 1, x, 80, z, 1, 1, 1));
                // The volume path of the smooth sampler scales the shift too and drops the offset.
                float expected = smoother
                        ? noise.get((x + 7.0) * scale, 0, (z - 9.0) * scale) * 2.5F
                        : noise.get((double) x * scale + 7, 0, (double) z * scale - 9) * 2.5F - 0.7F;
                assertEquals(expected, buffer.get(0));
            }
        }
    }

    @Test void configConstantsAndClampsNormalizeToVanilla() throws Exception {
        var constantType = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigConstant");
        DensityFunction constant = (DensityFunction) constantType.getConstructor(float.class).newInstance(2.5F);
        assertEquals(2.5F, randomState.sampleBlockValueUncached(constant.rewriteChildren(f -> f), 0, 0, 0));
        var clampType = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigClamp");
        DensityFunction clamp = (DensityFunction) clampType
                .getConstructor(DensityFunction.class, DensityFunction.class, DensityFunction.class)
                .newInstance(constant, DensityFunctions.constant(-1), DensityFunctions.constant(1));
        DensityFunction normalized = clamp.rewriteChildren(f -> f);
        assertEquals(1, randomState.sampleBlockValueUncached(normalized, 0, 0, 0));
        var compiled = DensityGraphCompiler.compile(randomState, normalized);
        assertTrue(compiled.supported(), compiled.unsupportedReason());
    }
}
