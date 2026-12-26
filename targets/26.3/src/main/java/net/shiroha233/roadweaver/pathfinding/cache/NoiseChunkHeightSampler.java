package net.shiroha233.roadweaver.pathfinding.cache;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

import java.util.Arrays;
import java.util.function.Predicate;

/** Exact heightmaps of whole chunks, sampled with the game's own NoiseChunk. */
final class NoiseChunkHeightSampler {
    /** Columns are requested from the game in squares of this size. */
    private static final int GROUP_WIDTH = 4;
    private static final int GROUPS_PER_SIDE = 16 / GROUP_WIDTH;
    /** Above this many requested squares, one volume for the whole chunk is cheaper than one per square. */
    private static final int MAX_SEPARATE_GROUPS = 6;

    private final RandomState randomState;
    private final NoiseGeneratorSettings generatorSettings;
    private final NoiseSettings noiseSettings;
    private final Aquifer.FluidPicker fluidPicker;
    private final BlockState defaultBlock;

    private NoiseChunkHeightSampler(RandomState randomState,
                                    NoiseGeneratorSettings generatorSettings,
                                    NoiseSettings noiseSettings,
                                    Aquifer.FluidPicker fluidPicker) {
        this.randomState = randomState;
        this.generatorSettings = generatorSettings;
        this.noiseSettings = noiseSettings;
        this.fluidPicker = fluidPicker;
        this.defaultBlock = generatorSettings.defaultBlock();
    }

    static NoiseChunkHeightSampler create(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState randomState) {
        var context = com.radaeli.roadweaver.compat.SamplingContext.capture(level, generator, randomState);
        return new NoiseChunkHeightSampler(context.randomState(), context.settings(),
                context.noiseSettings(), context.fluidPicker());
    }

    static NoiseChunkHeightSampler create(LevelHeightAccessor level,
                                          NoiseGeneratorSettings settings,
                                          RandomState randomState) {
        NoiseSettings noiseSettings = settings.noiseSettings().clampToHeightAccessor(level);
        return new NoiseChunkHeightSampler(randomState, settings, noiseSettings, createFluidPicker(settings));
    }

    /** Nothing is kept between chunks; the method is part of the backend lifecycle. */
    void clear() {
    }

    AccurateHeightChunk sampleChunk(int chunkX, int chunkZ) {
        return sampleChunkColumns(chunkX, chunkZ, null);
    }

    AccurateHeightChunk sampleChunkColumns(int chunkX, int chunkZ, int[] requestedColumns) {
        int minY = noiseSettings.minY();
        int[] worldSurface = new int[256];
        int[] oceanFloor = new int[256];
        int[] motionBlocking = new int[256];
        Arrays.fill(worldSurface, minY);
        Arrays.fill(oceanFloor, minY);
        Arrays.fill(motionBlocking, minY);
        AccurateHeightChunk result =
                new AccurateHeightChunk(chunkX, chunkZ, worldSurface, oceanFloor, motionBlocking);

        boolean[] requested = new boolean[256];
        boolean[] groups = new boolean[GROUPS_PER_SIDE * GROUPS_PER_SIDE];
        int groupCount = initializeRequestedColumns(requestedColumns, requested, groups);
        if (groupCount == 0) {
            return result;
        }

        int minBlockX = chunkX << 4;
        int minBlockZ = chunkZ << 4;
        // The aquifer takes its extent from the chunk volume, whatever the requested columns are.
        DensityVolume chunkVolume =
                new DensityVolume(16, noiseSettings.height(), 16, minBlockX, minY, minBlockZ);
        try (NoiseChunk noiseChunk = new NoiseChunk(randomState, null, generatorSettings, fluidPicker,
                Blender.empty(), chunkVolume)) {
            DensitySampler.Bound finalDensity = noiseChunk.cachingSamplers()
                    .get(generatorSettings.noiseRouter().finalDensity());
            if (groupCount > MAX_SEPARATE_GROUPS) {
                sampleVolume(noiseChunk.aquifer(), finalDensity, chunkVolume, requested,
                        worldSurface, oceanFloor, motionBlocking);
            } else {
                for (int group = 0; group < groups.length; group++) {
                    if (groups[group]) {
                        DensityVolume volume = new DensityVolume(GROUP_WIDTH, noiseSettings.height(), GROUP_WIDTH,
                                minBlockX + group % GROUPS_PER_SIDE * GROUP_WIDTH, minY,
                                minBlockZ + group / GROUPS_PER_SIDE * GROUP_WIDTH);
                        sampleVolume(noiseChunk.aquifer(), finalDensity, volume, requested,
                                worldSurface, oceanFloor, motionBlocking);
                    }
                }
            }
        }
        return result;
    }

    private void sampleVolume(Aquifer aquifer, DensitySampler.Bound finalDensity, DensityVolume volume,
                              boolean[] requested, int[] worldSurface, int[] oceanFloor, int[] motionBlocking) {
        checkInterrupted();
        Predicate<BlockState> worldSurfacePredicate = Heightmap.Types.WORLD_SURFACE_WG.isOpaque();
        Predicate<BlockState> oceanFloorPredicate = Heightmap.Types.OCEAN_FLOOR_WG.isOpaque();
        Predicate<BlockState> motionPredicate = Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque();
        try (ScopedDensityBuffer densities = finalDensity.sampleVolume(volume)) {
            for (int z = 0; z < volume.sizeZ(); z++) {
                checkInterrupted();
                int blockZ = volume.blockZ(z);
                for (int x = 0; x < volume.sizeX(); x++) {
                    int blockX = volume.blockX(x);
                    int index = (blockX & 15) + ((blockZ & 15) << 4);
                    if (!requested[index]) {
                        continue;
                    }
                    int unresolved = 0x07;
                    for (int y = volume.sizeY() - 1; y >= 0 && unresolved != 0; y--) {
                        int blockY = volume.blockY(y);
                        BlockState state = aquifer.computeSubstance(blockX, blockY, blockZ,
                                densities.get(volume.indexUnchecked(x, y, z)));
                        if (state == null) {
                            state = defaultBlock;
                        }
                        if (state.isAir()) {
                            continue;
                        }
                        if ((unresolved & 0x01) != 0 && worldSurfacePredicate.test(state)) {
                            worldSurface[index] = blockY + 1;
                            unresolved &= ~0x01;
                        }
                        if ((unresolved & 0x02) != 0 && oceanFloorPredicate.test(state)) {
                            oceanFloor[index] = blockY + 1;
                            unresolved &= ~0x02;
                        }
                        if ((unresolved & 0x04) != 0 && motionPredicate.test(state)) {
                            motionBlocking[index] = blockY + 1;
                            unresolved &= ~0x04;
                        }
                    }
                }
            }
        }
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("accurate terrain sampling interrupted");
        }
    }

    /** Marks the requested columns and their squares, and returns the number of squares. */
    private static int initializeRequestedColumns(int[] requestedColumns, boolean[] requested, boolean[] groups) {
        if (requestedColumns == null) {
            Arrays.fill(requested, true);
            Arrays.fill(groups, true);
            return groups.length;
        }

        int count = 0;
        for (int column : requestedColumns) {
            if (column < 0 || column >= AccurateHeightChunk.COLUMN_COUNT) {
                throw new IndexOutOfBoundsException("height column index: " + column);
            }
            requested[column] = true;
            int group = (column & 15) / GROUP_WIDTH + (column >> 4) / GROUP_WIDTH * GROUPS_PER_SIDE;
            if (!groups[group]) {
                groups[group] = true;
                count++;
            }
        }
        return count;
    }

    static Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        int seaLevel = settings.seaLevel();
        Aquifer.FluidStatus defaultFluid = new Aquifer.FluidStatus(seaLevel, settings.defaultFluid());
        return (x, y, z) -> y < Math.min(-54, seaLevel) ? lava : defaultFluid;
    }
}
