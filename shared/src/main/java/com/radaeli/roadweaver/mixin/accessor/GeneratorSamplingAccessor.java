package com.radaeli.roadweaver.mixin.accessor;

import com.radaeli.roadweaver.mixin.GeneratorSamplingAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.function.Supplier;
@Mixin(NoiseBasedChunkGenerator.class)
public interface GeneratorSamplingAccessor extends GeneratorSamplingAccess {
    @Override @Accessor("globalFluidPicker") Supplier<Aquifer.FluidPicker> roadweaver$getFluidPicker();
}
