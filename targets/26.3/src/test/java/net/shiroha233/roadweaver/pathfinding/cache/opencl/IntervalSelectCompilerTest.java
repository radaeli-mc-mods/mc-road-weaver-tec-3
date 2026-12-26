/* Checks the range choice chain that stands in for interval_select on the GPU against the vanilla function. */
package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import it.unimi.dsi.fastutil.floats.FloatList;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntervalSelectCompilerTest {
    private static RandomState randomState;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider registries = VanillaRegistries.createWorldLookup();
        NoiseGeneratorSettings settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), 123L, settings);
    }

    @Test
    void selectsTheSameFunctionAsTheCpuIncludingOnTheThresholds() {
        DensityFunction select = DensityFunctions.intervalSelect(
                DensityFunctions.yClampedGradient(-10, 10, -1.0F, 1.0F),
                FloatList.of(-0.5F, 0.0F, 0.5F),
                List.of(DensityFunctions.constant(10.0F), DensityFunctions.constant(20.0F),
                        DensityFunctions.constant(30.0F), DensityFunctions.constant(40.0F)));

        DensityGraphCompileResult result = DensityGraphCompiler.compile(randomState, select);
        assertTrue(result.supported(), result.unsupportedReason());

        for (int y = -20; y <= 20; y++) {
            assertEquals(randomState.sampleBlockValueUncached(select, 0, y, 0),
                    evaluate(result.program(), y), "y=" + y);
        }
    }

    /** Runs the few node types of this graph in index order, as the kernel does. */
    private static float evaluate(DensityGraphProgram program, int y) {
        float[] values = new float[program.nodes().size()];
        for (int i = 0; i < values.length; i++) {
            DensityGraphNode node = program.nodes().get(i);
            values[i] = switch (node.type()) {
                case CONSTANT -> (float) node.valueA();
                // Only clamped Y gradients occur here: coordinate limits, then from value, factor and from coordinate.
                case GRADIENT -> (float) node.valueA()
                        + (Math.clamp(y, node.left(), node.right()) - (int) node.valueC()) * (float) node.valueB();
                case RANGE_CHOICE -> values[node.left()] >= (float) node.valueA() && values[node.left()] < (float) node.valueB()
                        ? values[node.right()] : values[node.extraA()];
                default -> throw new AssertionError("unexpected node " + node.type());
            };
        }
        return values[program.rootNode()];
    }
}
