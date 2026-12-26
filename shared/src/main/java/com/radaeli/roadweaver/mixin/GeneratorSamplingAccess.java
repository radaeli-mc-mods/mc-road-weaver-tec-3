package com.radaeli.roadweaver.mixin;

import net.minecraft.world.level.levelgen.Aquifer;
import java.util.function.Supplier;

/** Uses the generator's picker after all installed worldgen mods have configured it. */
public interface GeneratorSamplingAccess {
    Supplier<Aquifer.FluidPicker> roadweaver$getFluidPicker();
}
