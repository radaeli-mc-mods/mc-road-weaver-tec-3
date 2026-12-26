package com.radaeli.roadweaver.validation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.shiroha233.roadweaver.core.model.RoadData;
import net.shiroha233.roadweaver.core.model.RoadSegmentPlacement;
import net.shiroha233.roadweaver.persistence.WorldDataProvider;
import net.shiroha233.roadweaver.persistence.sharded.RoadShardStorage;
import net.shiroha233.roadweaver.planning.RoadPlanningService;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/** Plans roads between real structures with the default configuration and looks for their blocks in the world. */
final class GeneratedRoadValidation {
    private static final int TIMEOUT_SECONDS = 420;
    private static final int WANTED_ROADS = 3;
    private static final int SAMPLES_PER_ROAD = 24;

    private GeneratedRoadValidation() {}

    static void start(MinecraftServer server, Consumer<Boolean> finished) {
        ServerLevel level = server.overworld();
        RoadPlanningService.initialPlanAsync(level);
        Thread watcher = new Thread(() -> watch(server, level, finished), "RoadWeaver road validation");
        watcher.setDaemon(true);
        watcher.start();
    }

    /** The server must keep ticking while roads are generated, so only short checks run on its thread. */
    private static void watch(MinecraftServer server, ServerLevel level, Consumer<Boolean> finished) {
        StringBuilder report = new StringBuilder();
        boolean passed = false;
        try {
            long started = System.nanoTime();
            List<RoadData> roads = List.of();
            long seconds = 0;
            while (roads.size() < WANTED_ROADS && seconds < TIMEOUT_SECONDS) {
                Thread.sleep(1000);
                roads = server.submit(() -> RoadShardStorage.loadAll(level)).join();
                seconds = (System.nanoTime() - started) / 1_000_000_000L;
            }
            List<RoadData> found = roads;
            report.append("connections=").append(server.submit(() ->
                    WorldDataProvider.getInstance().getStructureConnections(level).size()).join()).append('\n');
            report.append("roads=").append(found.size()).append(" seconds=").append(seconds).append('\n');
            if (found.isEmpty()) throw new AssertionError("no road was generated");
            int visible = 0;
            for (RoadData road : found.subList(0, Math.min(WANTED_ROADS, found.size()))) {
                Set<String> topBlocks = new TreeSet<>();
                int paved = server.submit(() -> countPaved(level, road, topBlocks)).join();
                report.append("road segments=").append(road.roadSegmentList().size()).append(" paved=").append(paved)
                        .append('/').append(SAMPLES_PER_ROAD)
                        .append(" type=").append(road.roadType()).append(" materials=").append(road.materials())
                        .append(" top=").append(topBlocks).append('\n');
                if (paved >= SAMPLES_PER_ROAD / 3) visible++;
            }
            if (visible == 0) throw new AssertionError("no road is visible in the world");
            report.append("PASS\n");
            passed = true;
        } catch (Throwable failure) {
            report.append("FAIL ").append(failure);
            LoggerFactory.getLogger("RoadWeaver/RoadValidation").error("Road validation failed", failure);
        }
        try {
            Files.writeString(Path.of("terrain-validation.txt"), report);
        } catch (Exception failure) {
            passed = false;
        }
        boolean result = passed;
        server.execute(() -> finished.accept(result));
    }

    private static int countPaved(ServerLevel level, RoadData road, Set<String> topBlocks) {
        Set<Block> materials = new HashSet<>();
        road.materials().forEach(state -> materials.add(state.getBlock()));
        road.slabMaterials().forEach(state -> materials.add(state.getBlock()));
        // Natural roads have no material list: the biome decides. Count blocks that terrain does not use here.
        if (materials.isEmpty()) {
            materials.addAll(List.of(Blocks.DIRT_PATH, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.COBBLESTONE,
                    Blocks.OAK_SLAB, Blocks.SPRUCE_SLAB, Blocks.SANDSTONE_SLAB, Blocks.COBBLESTONE_SLAB));
        }
        List<RoadSegmentPlacement> segments = road.roadSegmentList();
        int paved = 0;
        for (int sample = 0; sample < SAMPLES_PER_ROAD; sample++) {
            BlockPos middle = segments.get(segments.size() * sample / SAMPLES_PER_ROAD).middlePos();
            level.getChunk(middle.getX() >> 4, middle.getZ() >> 4);
            // Planned positions carry no height: search down from the surface, below lamps and signs.
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, middle.getX(), middle.getZ());
            for (int y = surface; y >= surface - 10; y--) {
                Block block = level.getBlockState(new BlockPos(middle.getX(), y, middle.getZ())).getBlock();
                if (y == surface - 1) topBlocks.add(block.getDescriptionId());
                if (materials.contains(block)) {
                    paved++;
                    break;
                }
            }
        }
        return paved;
    }
}
