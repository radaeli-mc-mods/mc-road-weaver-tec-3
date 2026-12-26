package net.shiroha233.roadweaver.planning;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.shiroha233.roadweaver.config.structure.StructureDiscoveryService;
import net.shiroha233.roadweaver.features.path.decoration.text.SignTextService;
import net.shiroha233.roadweaver.generation.IdleRoadGenerationService;
import net.shiroha233.roadweaver.generation.InitialGenManager;
import net.shiroha233.roadweaver.generation.RoadGenerationService;
import net.shiroha233.roadweaver.runtime.CacheManager;
import net.shiroha233.roadweaver.runtime.ThreadPoolManager;

/** Server lifecycle of the planner. Each loader forwards its events here. */
public final class ServerPlanningHooks {
    private static int tick;

    private ServerPlanningHooks() {}

    /**
     * Marks every chunk that becomes a full chunk, so queued sign text is written even when no player stands in it,
     * including chunks whose queue entries were saved to disk before a restart.
     */
    public static void onChunkLoad(ServerLevel level, ChunkPos pos) {
        SignTextService.onChunkReady(level, pos);
    }

    public static void onServerStarted(MinecraftServer server) {
        tick = 0;
        CacheManager.onServerStarted();
        ThreadPoolManager.onServerStarted(server);
        // Pending sign text is kept on start: the spawn chunks are generated before this event, and clearing here
        // would delete the text of every sign near spawn. Stopping the server still clears it.
        IdleRoadGenerationService.onServerStarted();

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) return;

        StructureDiscoveryService.discoverFromLevel(overworld);
        RoadGenerationService.onServerStarted();

        if (Boolean.getBoolean("roadweaver.validateTerrain")) {
            runTerrainValidation(server);
            return;
        }

        if (!InitialGenManager.shouldRunInitialGeneration(overworld)) return;
        if (server.isDedicatedServer()) {
            RoadPlanningService.initialPlanAsync(overworld);
        } else {
            InitialGenManager.begin(overworld);
            InitialGenManager.blockUntilDone(overworld);
        }
    }

    public static void onServerTick(MinecraftServer server) {
        if ((tick++ % 20) == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!Level.OVERWORLD.equals(player.serverLevel().dimension())) continue;
                SignTextService.onChunkReady(player.serverLevel(), player.chunkPosition());
                RoadPlanningService.planAroundPlayer(player);
                IdleRoadGenerationService.tickPlayer(player);
            }
        }

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld != null) {
            IdleRoadGenerationService.tick(overworld);
            RoadGenerationService.tick(overworld);
            SignTextService.tick(overworld);
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        // Expire the epoch of running tasks before clearing state and persisted caches.
        ThreadPoolManager.onServerStopping();
        RoadGenerationService.onServerStopping();
        RoadPlanningService.resetAll();
        CacheManager.onServerStopping(server.getAllLevels());
        SignTextService.clearPending();
        tick = 0;
    }

    public static void onLevelUnload(ServerLevel level) {
        CacheManager.onDimensionUnload(level);
    }

    /** The validation classes exist only in development runs started with {@code -PterrainValidation=true}. */
    private static void runTerrainValidation(MinecraftServer server) {
        try {
            Class.forName("com.radaeli.roadweaver.validation.IsolatedTerrainValidation")
                    .getMethod("run", MinecraftServer.class).invoke(null, server);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Terrain validation is not available in this build", failure);
        }
    }
}
