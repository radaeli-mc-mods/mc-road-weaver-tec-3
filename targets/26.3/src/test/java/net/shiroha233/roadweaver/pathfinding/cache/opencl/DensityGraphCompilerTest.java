/* Checks node sharing across roots and that interpolators keep their dependency order. */
package net.shiroha233.roadweaver.pathfinding.cache.opencl;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DensityGraphCompilerTest {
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
    void sharesNodesAcrossRootsAndPreservesInterpolatedMarker() {
        DensityFunction shared = DensityFunctions.yClampedGradient(-64, 320, -1.0F, 1.0F);
        DensityFunction interpolated = DensityFunctions.interpolated(shared, 4, 8);
        DensityFunction finalDensity = DensityFunctions.add(interpolated, shared);
        EnumMap<DensityGraphRoot, DensitySampler> roots = new EnumMap<>(DensityGraphRoot.class);
        roots.put(DensityGraphRoot.FINAL_DENSITY, randomState.getSampler(finalDensity));
        roots.put(DensityGraphRoot.PRELIMINARY_DENSITY, randomState.getSampler(shared));
        roots.put(DensityGraphRoot.EXCLUSION, randomState.getSampler(DensityFunctions.cache(shared)));

        DensityGraphCompileResult result = DensityGraphCompiler.compile(roots);
        assertTrue(result.supported(), result.unsupportedReason());
        DensityGraphProgram program = result.program();
        assertEquals(3, program.nodes().size(), program.nodes().toString());
        assertEquals(program.root(DensityGraphRoot.PRELIMINARY_DENSITY),
                program.root(DensityGraphRoot.EXCLUSION));
        assertEquals(1, program.interpolatedNodes().size());

        int markerIndex = program.interpolatedNodes().getFirst();
        DensityGraphNode marker = program.nodes().get(markerIndex);
        assertEquals(DensityGraphNodeType.INTERPOLATED, marker.type());
        assertTrue(marker.left() < markerIndex);
        OpenCLDensityProgramPayload payload = OpenCLDensityProgramPayload.from(program);
        int stride = OpenCLDensityProgramPayload.NODE_STRIDE;
        int markerUsage = payload.nodeInts()[markerIndex * stride + 5];
        int inputUsage = payload.nodeInts()[marker.left() * stride + 5];
        assertTrue((markerUsage & 1) != 0, "final density must depend on the marker");
        assertTrue((inputUsage & 256) != 0, "lattice generation must evaluate the marker's wrapped graph");
        DensityGraphNode root = program.nodes().get(program.root(DensityGraphRoot.FINAL_DENSITY));
        assertTrue(root.left() < program.root(DensityGraphRoot.FINAL_DENSITY));
        assertTrue(root.right() < program.root(DensityGraphRoot.FINAL_DENSITY));
    }
}
