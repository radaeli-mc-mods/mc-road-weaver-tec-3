package com.radaeli.roadweaver.compat;

import com.radaeli.roadweaver.mixin.GeneratorSamplingAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;

/** Immutable generator inputs; mutable NoiseChunk instances remain owned by each task. */
public record SamplingContext(NoiseGeneratorSettings settings, NoiseSettings noiseSettings,
                              RandomState randomState, Aquifer.FluidPicker fluidPicker) {
    public static SamplingContext capture(ServerLevel level, NoiseBasedChunkGenerator generator,
                                           RandomState randomState) {
        var settings = generator.generatorSettings().value();
        return new SamplingContext(settings, settings.noiseSettings().clampToHeightAccessor(level),
                randomState, ((GeneratorSamplingAccess) (Object) generator).roadweaver$getFluidPicker().get());
    }
}
