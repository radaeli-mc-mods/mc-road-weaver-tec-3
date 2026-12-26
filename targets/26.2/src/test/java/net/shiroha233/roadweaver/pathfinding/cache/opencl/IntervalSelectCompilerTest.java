/* Checks the range choice chain that stands in for interval_select on the GPU against the vanilla function. */
package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntervalSelectCompilerTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void selectsTheSameFunctionAsTheCpuIncludingOnTheThresholds() {
        DensityFunction select = DensityFunctions.intervalSelect(
                DensityFunctions.yClampedGradient(-10, 10, -1.0, 1.0),
                DoubleList.of(-0.5, 0.0, 0.5),
                List.of(DensityFunctions.constant(10.0), DensityFunctions.constant(20.0),
                        DensityFunctions.constant(30.0), DensityFunctions.constant(40.0)));

        DensityGraphCompileResult result = DensityGraphCompiler.compile(select);
        assertTrue(result.supported(), result.unsupportedReason());

        for (int y = -20; y <= 20; y++) {
            assertEquals(select.compute(new DensityFunction.SinglePointContext(0, y, 0)),
                    evaluate(result.program(), y), "y=" + y);
        }
    }

    /** Runs the few node types of this graph in index order, as the kernel does. */
    private static double evaluate(DensityGraphProgram program, int y) {
        double[] values = new double[program.nodes().size()];
        for (int i = 0; i < values.length; i++) {
            DensityGraphNode node = program.nodes().get(i);
            values[i] = switch (node.type()) {
                case CONSTANT -> node.valueA();
                case Y_CLAMPED_GRADIENT -> Mth.clampedMap(y, node.extraA(), node.extraB(), node.valueA(), node.valueB());
                case RANGE_CHOICE -> values[node.left()] >= node.valueA() && values[node.left()] < node.valueB()
                        ? values[node.right()] : values[node.extraA()];
                default -> throw new AssertionError("unexpected node " + node.type());
            };
        }
        return values[program.rootNode()];
    }
}
