package com.radaeli.roadweaver.validation;

import com.radaeli.roadweaver.compat.FluidPickerProfile;
import com.radaeli.roadweaver.compat.SamplingContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.shiroha233.roadweaver.pathfinding.cache.*;
import net.shiroha233.roadweaver.pathfinding.cache.opencl.OpenCLAccurateHeightBackend;
import net.shiroha233.roadweaver.persistence.WorldgenFingerprintService;
import org.slf4j.LoggerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Opt-in dev source set, excluded from normal production artifacts. */
public final class IsolatedTerrainValidation {
    private static volatile boolean validationSucceeded;

    /**
     * Fills a detached chunk with vanilla's own noise pass. This Minecraft version has no chunk status that stops
     * before surface rules and carvers, so the private generator methods are called directly.
     */
    private static ProtoChunk vanillaNoiseFill(ServerLevel level, NoiseBasedChunkGenerator generator, ChunkPos pos,
                                               NoiseSettings noiseSettings) throws ReflectiveOperationException {
        var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, level, level.palettedContainerFactory(), null);
        var create = NoiseBasedChunkGenerator.class.getDeclaredMethod("createNoiseChunk", ChunkAccess.class,
                StructureManager.class, Blender.class, RandomState.class, NoiseSettings.class);
        create.setAccessible(true);
        var fill = NoiseBasedChunkGenerator.class.getDeclaredMethod("doFill", NoiseChunk.class, ChunkAccess.class);
        fill.setAccessible(true);
        try (var noiseChunk = (NoiseChunk) create.invoke(generator, chunk, level.structureManager(), Blender.empty(),
                level.getChunkSource().randomState(), noiseSettings.clampToHeightAccessor(level))) {
            fill.invoke(generator, noiseChunk, chunk);
        }
        return chunk;
    }

    /** Runs every check, writes the report, and stops the server. Called once the server has started. */
    public static void run(MinecraftServer server) {
        exitAfter(server);
        if ("roads".equals(System.getProperty("roadweaver.validationScenario"))) {
            GeneratedRoadValidation.start(server, passed -> {
                validationSucceeded = passed;
                server.halt(false);
            });
            return;
        }
        var level = server.overworld();
        var log = LoggerFactory.getLogger("RoadWeaver/TerrainValidation");
        StringBuilder report = new StringBuilder();
        try {
            String identity = com.radaeli.roadweaver.compat.TectonicIdentity.capture();
            if (identity.contains("{")) Files.writeString(Path.of("tectonic-effective.json"), identity.substring(identity.indexOf('{')));
            Files.writeString(Path.of("roadweaver-default.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create()
                    .toJson(new net.shiroha233.roadweaver.config.ModConfig()));
            net.shiroha233.roadweaver.config.PresetService.getAllPresets();
            var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
            var context = SamplingContext.capture(level, generator, level.getChunkSource().randomState());
            if (net.shiroha233.roadweaver.platform.PlatformServices.get().isModLoaded("tectonic")) {
                require(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DENSITY_FUNCTION)
                        .get(net.minecraft.resources.ResourceLocation.parse("tectonic:base_terrain")) != null,
                        "Tectonic terrain pack is not active");
            }
            report.append("routerFinal=").append(context.settings().noiseRouter().finalDensity().getClass().getName()).append('\n');
            report.append("fingerprint=").append(WorldgenFingerprintService.forLevel(level).namespace()).append('\n');
            report.append("height=").append(context.noiseSettings()).append('\n');
            report.append("fluids=").append(FluidPickerProfile.capture(context.fluidPicker(), context.settings(), context.noiseSettings())).append('\n');
            var cpu = CpuAccurateHeightBackend.create(level);
            var gpu = OpenCLAccurateHeightBackend.tryCreate(level, cpu);
            report.append("gpu=").append(gpu == null ? "unavailable" : gpu.backendName()).append('\n');
            int checked = 0;
            // Far from spawn and previous worlds; includes negative coordinates and boundaries.
            for (long key : List.of(ChunkPos.asLong(-1027, 1021), ChunkPos.asLong(1019, -1031),
                    ChunkPos.asLong(2049, 2051), ChunkPos.asLong(-2053, -2063))) {
                int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
                long start = System.nanoTime();
                var expected = cpu.sampleChunks(List.of(key)).get(key);
                report.append("cpu chunk=").append(cx).append(',').append(cz).append(" nanos=").append(System.nanoTime() - start).append('\n');
                if (gpu != null) {
                    var accelerated = gpu.sampleChunks(List.of(key)).get(key);
                    for (int column = 0; column < 256; column++) {
                        require(expected.worldSurfaceWgAt(column) == accelerated.worldSurfaceWgAt(column), "GPU surface " + column);
                        require(expected.oceanFloorWgAt(column) == accelerated.oceanFloorWgAt(column), "GPU floor " + column);
                        require(expected.motionBlockingNoLeavesAt(column) == accelerated.motionBlockingNoLeavesAt(column), "GPU motion " + column);
                    }
                }
                var referenced = level.getChunk(cx, cz, ChunkStatus.STRUCTURE_REFERENCES);
                if (!referenced.getAllReferences().isEmpty() || !referenced.getAllStarts().isEmpty()) {
                    report.append("skip actual: structure beardification\n");
                    continue;
                }
                var actual = vanillaNoiseFill(level, generator, ChunkPos.unpack(key), context.noiseSettings());
                var pos = new BlockPos.MutableBlockPos();
                for (int column = 0; column < 256; column++) {
                    int x = (cx << 4) + (column & 15), z = (cz << 4) + (column >> 4);
                    int surface = level.getMinBuildHeight(), floor = surface, motion = surface;
                    boolean foundSurface = false, foundFloor = false, foundMotion = false;
                    for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
                        var state = actual.getBlockState(pos.set(x, y, z));
                        if (!foundSurface && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(state)) { surface = y + 1; foundSurface = true; }
                        if (!foundFloor && Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(state)) { floor = y + 1; foundFloor = true; }
                        if (!foundMotion && Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state)) { motion = y + 1; foundMotion = true; }
                        if (foundSurface && foundFloor && foundMotion) break;
                    }
                    require(surface == expected.worldSurfaceWgAt(column), "NOISE surface " + x + "," + z + " actual=" + surface + " expected=" + expected.worldSurfaceWgAt(column));
                    require(floor == expected.oceanFloorWgAt(column), "NOISE floor " + x + "," + z);
                    require(motion == expected.motionBlockingNoLeavesAt(column), "NOISE motion " + x + "," + z);
                }
                checked++;
            }
            require(checked > 0 || Files.exists(Path.of("terrain-validation.txt")), "No pristine NOISE chunks checked");
            var cached = AccurateHeightSampler.create(level).sampleChunks(List.of(ChunkPos.asLong(-2053, -2063)));
            require(cached.size() == 1, "persistent accurate sampling failed");
            var tileKey = net.shiroha233.roadweaver.pathfinding.terrain.region.CoarseTerrainTileKey.forBlock(
                    level.dimension().location(), -2053 * 16, -2063 * 16, 8);
            var coarseTile = net.shiroha233.roadweaver.pathfinding.terrain.region.CoarseTerrainTileSampler.sample(level, tileKey);
            require(coarseTile != null, "coarse terrain sampling failed");
            net.shiroha233.roadweaver.persistence.files.CoarseTerrainTileFileStorage.saveTile(level, coarseTile);
            require(net.shiroha233.roadweaver.persistence.files.CoarseTerrainTileFileStorage.loadTile(level, tileKey) != null,
                    "coarse terrain persistence failed");
            report.append("terrainMapRoot=").append(net.shiroha233.roadweaver.map.tile.storage.ServerMapTilePathResolver.dimensionRoot(level)).append('\n');
            verifyPhysicalRoad(level, cpu, report);
            report.append("checkedChunks=").append(checked).append('\n').append(AccurateSamplingStats.backendSnapshot()).append("\nPASS\n");
            log.info("{}", report);
            Files.writeString(Path.of("terrain-validation.txt"), report);
            validationSucceeded = true;
        } catch (Throwable failure) {
            report.append("FAIL ").append(failure);
            log.error("{}", report, failure);
            try { Files.writeString(Path.of("terrain-validation.txt"), report); } catch (Exception ignored) { }
        } finally {
            server.halt(false);
        }
    }

    /** Worker pools keep a development launcher alive after a normal shutdown, so exit once the world is saved. */
    private static void exitAfter(MinecraftServer server) {
        Thread serverThread = server.getRunningThread();
        Thread exit = new Thread(() -> {
            try {
                serverThread.join();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            Runtime.getRuntime().halt(validationSucceeded ? 0 : 1);
        }, "RoadWeaver validation exit");
        exit.setDaemon(true);
        exit.start();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void verifyPhysicalRoad(net.minecraft.server.level.ServerLevel level,
                                           CpuAccurateHeightBackend cpu, StringBuilder report) {
        var config = net.shiroha233.roadweaver.config.ConfigService.get();
        config.roadAppearance().setRoadsEnabled(true);
        config.roadAppearance().setSlopeLimitEnabled(false);
        config.bridge().setEnabled(false);
        int startX = 4093 * 16, z = 4091 * 16 + 8;
        var positions = new java.util.ArrayList<BlockPos>();
        for (int i = 0; i < 48; i++) positions.add(new BlockPos(startX + i, 0, z));
        var heights = cpu.samplePositions(positions);
        var segments = new java.util.ArrayList<net.shiroha233.roadweaver.core.model.RoadSegmentPlacement>();
        var targets = new java.util.ArrayList<Integer>();
        for (var position : positions) {
            int y = heights.get(AccurateHeightSample.key(position.getX(), z)).worldSurfaceWg();
            var middle = new BlockPos(position.getX(), y, z);
            segments.add(new net.shiroha233.roadweaver.core.model.RoadSegmentPlacement(middle,
                    List.of(middle.north(), middle, middle.south())));
            targets.add(y);
        }
        var road = new net.shiroha233.roadweaver.core.model.RoadData(3, 0,
                List.of(net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState()), List.of(),
                segments, List.of(), targets, 11L, 22L);
        long fingerprint = net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage.computeFingerprint(road);
        boolean reopened = net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage.loadByFingerprint(level, fingerprint) != null;
        if (Boolean.getBoolean("roadweaver.expectReopenedRoad")) require(reopened, "configuration change lost the persisted road");
        if (!reopened) net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage.addRoad(level, road);
        for (int i = 0; i < 3; i++) level.getChunk(4093 + i, 4091);
        int paved = 0;
        for (int i = 12; i < 36; i++) {
            for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++) {
                if (level.getBlockState(new BlockPos(startX + i, y, z)).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK)) {
                    paved++;
                    break;
                }
            }
        }
        require(paved >= 16, "physical road missing: paved=" + paved);
        net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage.flushAll(level);
        require(net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage.loadByFingerprint(level, fingerprint) != null,
                "road persistence roundtrip failed");
        report.append("physicalRoad pavedColumns=").append(paved).append(" reopened=").append(reopened).append('\n');
    }
}
