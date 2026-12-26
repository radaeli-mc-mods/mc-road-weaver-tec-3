package com.radaeli.roadweaver.validation;

import com.radaeli.roadweaver.compat.SamplingContext;
import com.radaeli.roadweaver.mixin.FluidStatusAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

/** Loads only the original sampler/compiler classes, sharing the exact live MC inputs. */
final class ReferenceJarComparison {
    static void run(ServerLevel level, SamplingContext context, StringBuilder report) throws Exception {
        String reference = System.getProperty("roadweaver.baselineJar");
        if (reference == null) return;
        try (var loader = new ReferenceLoader(Path.of(reference).toUri().toURL())) {
            String prefix = "net.shiroha233.roadweaver.pathfinding.cache.";
            Class<?> compiler = loader.loadClass(prefix + "opencl.DensityGraphCompiler");
            Object result = compiler.getMethod("compile", DensityFunction.class)
                    .invoke(null, context.randomState().router().finalDensity());
            report.append("baseline gpuGraphSupported=")
                    .append(result.getClass().getMethod("supported").invoke(result))
                    .append(" reason=").append(result.getClass().getMethod("unsupportedReason").invoke(result)).append('\n');
            Class<?> samplerType = loader.loadClass(prefix + "NoiseChunkHeightSampler");
            var create = samplerType.getDeclaredMethod("create", ServerLevel.class, NoiseBasedChunkGenerator.class, RandomState.class);
            create.setAccessible(true);
            Object sampler = create.invoke(null, level, level.getChunkSource().getGenerator(), context.randomState());
            var pickerField = samplerType.getDeclaredField("fluidPicker");
            pickerField.setAccessible(true);
            var picker = (Aquifer.FluidPicker) pickerField.get(sampler);
            int originalLava = ((FluidStatusAccess) (Object) picker.computeFluid(0, -1_000_000, 0)).roadweaver$getLevel();
            int effectiveLava = ((FluidStatusAccess) (Object) context.fluidPicker().computeFluid(0, -1_000_000, 0)).roadweaver$getLevel();
            report.append("baseline lavaLevel=").append(originalLava).append(" effectiveLavaLevel=").append(effectiveLava).append('\n');
            var sample = samplerType.getDeclaredMethod("sampleChunk", int.class, int.class);
            sample.setAccessible(true);
            long start = System.nanoTime();
            Object heights = sample.invoke(sampler, -2053, -2063);
            report.append("baseline cpuChunkNanos=").append(System.nanoTime() - start)
                    .append(" surfaceColumn0=").append(heights.getClass().getMethod("worldSurfaceWgAt", int.class).invoke(heights, 0)).append('\n');
        }
    }

    private static final class ReferenceLoader extends URLClassLoader {
        ReferenceLoader(URL jar) { super(new URL[]{jar}, ReferenceJarComparison.class.getClassLoader()); }

        @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("net.shiroha233.roadweaver.pathfinding.cache.")) return super.loadClass(name, resolve);
            Class<?> found = findLoadedClass(name);
            if (found == null) found = findClass(name);
            if (resolve) resolveClass(found);
            return found;
        }
    }
}
