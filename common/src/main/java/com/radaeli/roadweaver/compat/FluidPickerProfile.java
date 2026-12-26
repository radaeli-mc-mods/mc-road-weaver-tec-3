package com.radaeli.roadweaver.compat;

import com.radaeli.roadweaver.mixin.FluidStatusAccess;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;

/** Two-status model accepted by the GPU. CPU always uses the original picker. */
public record FluidPickerProfile(int lavaLevel, int lavaThreshold) {
    public static FluidPickerProfile capture(Aquifer.FluidPicker picker, NoiseGeneratorSettings settings,
                                              NoiseSettings noise) {
        var lava = (FluidStatusAccess) (Object) picker.computeFluid(0, -1_000_000, 0);
        if (!lava.roadweaver$getType().is(Blocks.LAVA)) {
            throw new IllegalArgumentException("global fluid picker is not a lava/default-fluid model");
        }
        int level = lava.roadweaver$getLevel();
        int threshold = Math.min(level, settings.seaLevel());
        // Reject selectors outside the supported model before kernel submission. Runtime
        // heightmap validation against CPU additionally guards spatially varying pickers.
        int[] coordinates = {0, -17, 31, 1024};
        for (int x : coordinates) {
            for (int y = noise.minY() - 16; y <= noise.minY() + noise.height() + 16; y++) {
                var actual = (FluidStatusAccess) (Object) picker.computeFluid(x, y, -x);
                int expectedLevel = y < threshold ? level : settings.seaLevel();
                var expectedType = y < threshold ? Blocks.LAVA.defaultBlockState() : settings.defaultFluid();
                if (actual.roadweaver$getLevel() != expectedLevel || actual.roadweaver$getType() != expectedType) {
                    throw new IllegalArgumentException("global fluid picker cannot be represented by OpenCL at " + x + "," + y);
                }
            }
        }
        return new FluidPickerProfile(level, threshold);
    }
}
