package com.radaeli.roadweaver.compat;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.shiroha233.roadweaver.pathfinding.cache.opencl.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Exercises real Tectonic records from -PtectonicTestJar, without booting a mod loader. */
class TectonicDensityIntegrationTest {
    @BeforeAll static void bootstrap() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        boolean present;
        try { Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.Invert"); present = true; }
        catch (ClassNotFoundException absent) { present = false; }
        assumeTrue(present, "Supply -PtectonicTestJar=<Tectonic 3.0.28 jar> for reference tests");
    }

    @Test void realInvertReachesExistingGpuOperation() throws Exception {
        var type = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.Invert");
        for (double value : new double[]{4, -4, 0.001}) {
            DensityFunction function = (DensityFunction) type.getConstructor(DensityFunction.class, double.class, double.class)
                    .newInstance(DensityFunctions.constant(value), value, value);
            var compiled = DensityGraphCompiler.compile(function);
            assertTrue(compiled.supported(), compiled.unsupportedReason());
            var root = compiled.program().nodes().get(compiled.program().rootNode());
            assertEquals(DensityGraphNodeType.INVERT, root.type());
            assertEquals(1.0 / value, function.compute(new DensityFunction.SinglePointContext(-17, 64, 31)));
        }
    }

    @Test void realConfigNoisePreservesScaleOrderAndOutputTransform() throws Exception {
        NormalNoise noise = NormalNoise.create(RandomSource.create(1234), -3, 1.0);
        var holder = new DensityFunction.NoiseHolder(net.minecraft.core.Holder.direct(new NormalNoise.NoiseParameters(-3, 1.0)), noise);
        var type = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise");
        for (boolean smoother : new boolean[]{false, true}) {
            DensityFunction function = (DensityFunction) type.getConstructor(DensityFunction.NoiseHolder.class,
                    DensityFunction.class, DensityFunction.class, double.class, double.class, double.class, boolean.class)
                    .newInstance(holder, DensityFunctions.constant(7), DensityFunctions.constant(-9), 0.13, 2.5, -0.7, smoother);
            var compiled = DensityGraphCompiler.compile(function);
            assertTrue(compiled.supported(), compiled.unsupportedReason());
            var root = compiled.program().nodes().get(compiled.program().rootNode());
            assertEquals(DensityGraphNodeType.TECTONIC_NOISE, root.type());
            assertEquals(0.13, root.valueA());
            assertEquals(2.5, root.valueB());
            assertEquals(-0.7, root.valueC());
            assertEquals(smoother ? 1 : 0, root.valueD());
            for (int x : new int[]{-1025, -17, 0, 31, 10000}) {
                int z = -x;
                double nx = smoother ? (x + 7) * 0.13 : x * 0.13 + 7;
                double nz = smoother ? (z - 9) * 0.13 : z * 0.13 - 9;
                assertEquals(noise.getValue(nx, 0, nz) * 2.5 - 0.7,
                        function.compute(new DensityFunction.SinglePointContext(x, 80, z)), 1e-12);
            }
        }
    }

    @Test void configConstantsAndClampsNormalizeToVanilla() throws Exception {
        var constantType = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigConstant");
        DensityFunction constant = (DensityFunction) constantType.getConstructor(double.class).newInstance(2.5);
        assertEquals(2.5, constant.mapAll(f -> f).compute(new DensityFunction.SinglePointContext(0, 0, 0)));
        var clampType = Class.forName("dev.worldgen.tectonic.worldgen.densityfunction.ConfigClamp");
        DensityFunction clamp = (DensityFunction) clampType.getConstructor(DensityFunction.class, DensityFunction.class, DensityFunction.class)
                .newInstance(constant, DensityFunctions.constant(-1), DensityFunctions.constant(1));
        DensityFunction normalized = clamp.mapAll(f -> f);
        assertEquals(1, normalized.compute(new DensityFunction.SinglePointContext(0, 0, 0)));
        var compiled = DensityGraphCompiler.compile(normalized);
        assertTrue(compiled.supported(), compiled.unsupportedReason());
    }
}
