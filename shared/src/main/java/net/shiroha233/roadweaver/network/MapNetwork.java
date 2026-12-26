package net.shiroha233.roadweaver.network;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.shiroha233.roadweaver.api.RoadNetworkApi;
import net.shiroha233.roadweaver.client.map.MapLoadPhase;
import net.shiroha233.roadweaver.client.map.data.MapDataCollector;
import net.shiroha233.roadweaver.client.map.data.MapSnapshot;
import net.shiroha233.roadweaver.client.map.data.MapSnapshotPatch;
import net.shiroha233.roadweaver.map.permission.MapAccessService;
import net.shiroha233.roadweaver.map.search.MapStructureSearchService;
import net.shiroha233.roadweaver.planning.path.RawPathDebugService;
import net.shiroha233.roadweaver.planning.terrain.AutomaticPlanningSamplingActivities;
import net.shiroha233.roadweaver.planning.terrain.AutomaticPlanningSamplingBounds;
import net.shiroha233.roadweaver.platform.PlatformServices;
import net.shiroha233.roadweaver.runtime.ThreadPoolManager;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Server side of the road map protocol. Handlers run on the server thread. */
public final class MapNetwork {
    private MapNetwork() {}

    static void handleRequestRect(ServerPlayer player, MapNetworkPayloads.MapRequestRectPayload payload) {
        if (!MapAccessService.canOpenMap(player)) {
            syncMapAccess(player);
            return;
        }

        CompletableFuture
                .supplyAsync(() -> {
                    ServerLevel level = player.serverLevel();
                    MapSnapshot snapshot = buildSnapshot(level, payload.phase(), payload.minX(), payload.minZ(), payload.maxX(), payload.maxZ());
                    return new MapNetworkPayloads.MapSnapshotPayload(
                            payload.requestSeq(),
                            level.dimension().location(),
                            payload.phase(),
                            payload.responseIndex(),
                            snapshot,
                            AutomaticPlanningSamplingActivities.snapshot(level)
                    );
                }, ThreadPoolManager.roleExecutor(ThreadPoolManager.TaskRole.MAP))
                .thenAccept(reply -> player.serverLevel().getServer().execute(() -> {
                    if (!player.isRemoved()) PlatformServices.get().sendToPlayer(player, reply);
                }));
    }

    static void handleTeleportRequest(ServerPlayer player, MapNetworkPayloads.MapTeleportPayload payload) {
        if (!player.isCreative() && !player.hasPermissions(2)) {
            PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapTeleportAckPayload(false, 0, 0, 0));
            return;
        }

        ServerLevel level = player.serverLevel();
        int x = payload.x();
        int z = payload.z();
        level.getChunkSource().getChunkFuture(x >> 4, z >> 4, ChunkStatus.FULL, true)
                .thenAccept(ignored -> level.getServer().execute(() -> {
                    if (player.isRemoved() || player.hasDisconnected()) return;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    y = y <= level.getMinBuildHeight() ? level.getSeaLevel() + 1 : y + 1;
                    player.teleportTo(level, x + 0.5, y, z + 0.5, player.getYRot(), player.getXRot());
                    PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapTeleportAckPayload(true, x, y, z));
                }));
    }

    static void handleManualConnect(ServerPlayer player, MapNetworkPayloads.MapManualConnectPayload payload) {
        if (!player.hasPermissions(2)) {
            player.displayClientMessage(Component.translatable("gui.roadweaver.map.manual_connect.denied"), true);
            return;
        }
        if (!Level.OVERWORLD.equals(player.serverLevel().dimension())) return;
        RoadNetworkApi.ensureConnection(player.serverLevel(), payload.from(), payload.to());
    }

    static void handleSearchRequest(ServerPlayer player, MapNetworkPayloads.MapSearchRequestPayload payload) {
        if (!MapAccessService.canOpenMap(player)) {
            PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapSearchResponsePayload(
                    payload.requestSeq(), payload.dimension(), false, List.of()));
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().location().equals(payload.dimension())
                || !MapStructureSearchService.tryBeginRequest(player.getUUID())) {
            PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapSearchResponsePayload(
                    payload.requestSeq(), payload.dimension(), false, List.of()));
            return;
        }
        try {
            CompletableFuture
                    .supplyAsync(() -> MapStructureSearchService.search(level, payload.query()),
                            ThreadPoolManager.roleExecutor(ThreadPoolManager.TaskRole.MAP))
                    .handle((results, failure) -> {
                        MapStructureSearchService.finishRequest(player.getUUID());
                        return new MapNetworkPayloads.MapSearchResponsePayload(
                                payload.requestSeq(), payload.dimension(), failure == null,
                                failure == null ? results : List.of());
                    })
                    .thenAccept(reply -> level.getServer().execute(() -> {
                        if (!player.isRemoved()) PlatformServices.get().sendToPlayer(player, reply);
                    }));
        } catch (RuntimeException submissionFailure) {
            MapStructureSearchService.finishRequest(player.getUUID());
            PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapSearchResponsePayload(
                    payload.requestSeq(), payload.dimension(), false, List.of()));
        }
    }

    static void handleRawPathRequest(ServerPlayer player, RawPathDebugPayloads.Request payload) {
        ServerLevel level = player.serverLevel();
        if (!player.hasPermissions(2)) {
            player.displayClientMessage(Component.translatable("debug.roadweaver.raw_paths.denied"), true);
            return;
        }
        if (!level.dimension().location().equals(payload.dimension())) return;
        int x = player.getBlockX(), z = player.getBlockZ();
        CompletableFuture.supplyAsync(() -> new RawPathDebugPayloads.Response(
                        payload.sequence(), level.dimension().location(), RawPathDebugService.enabled(),
                        RawPathDebugService.nearby(level, x, z)),
                ThreadPoolManager.roleExecutor(ThreadPoolManager.TaskRole.MAP))
                .thenAccept(reply -> level.getServer().execute(() -> {
                    if (!player.isRemoved() && player.serverLevel() == level) PlatformServices.get().sendToPlayer(player, reply);
                }));
    }

    private static MapSnapshot buildSnapshot(ServerLevel level,
                                             MapLoadPhase phase,
                                             int minX,
                                             int minZ,
                                             int maxX,
                                             int maxZ) {
        return switch (phase) {
            case STRUCTURES -> MapDataCollector.buildStructuresSnapshot(level, minX, minZ, maxX, maxZ);
            case ROADS -> MapDataCollector.buildRoadsSnapshot(level, minX, minZ, maxX, maxZ);
            case CONNECTIONS -> MapDataCollector.buildConnectionsSnapshot(level, minX, minZ, maxX, maxZ);
        };
    }

    private static void broadcastPatch(ServerPlayer player, ResourceLocation dimensionId, MapSnapshotPatch patch) {
        if (player == null || dimensionId == null || patch == null || patch.isEmpty()) return;
        PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapPatchPayload(dimensionId, patch));
    }

    private static void broadcastAutomaticPlanningSampling(ServerPlayer player,
                                                          ResourceLocation dimensionId,
                                                          List<AutomaticPlanningSamplingBounds> bounds) {
        if (player == null || dimensionId == null) return;
        PlatformServices.get().sendToPlayer(player,
                new MapNetworkPayloads.MapAutomaticPlanningSamplingPayload(dimensionId, bounds));
    }

    public static void syncMapAccess(ServerPlayer player) {
        if (player != null) {
            PlatformServices.get().sendToPlayer(player, new MapNetworkPayloads.MapAccessSyncPayload(MapAccessService.canOpenMap(player)));
        }
    }

    public static void syncMapAccessToAll(MinecraftServer server) {
        if (server == null) return;
        server.getPlayerList().getPlayers().forEach(MapNetwork::syncMapAccess);
    }

    /** Sends a map patch to every player in the level. */
    public static void broadcast(ServerLevel level, ResourceLocation dimensionId, MapSnapshotPatch patch) {
        if (level == null || dimensionId == null || patch == null || patch.isEmpty()) return;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.serverLevel() == level) broadcastPatch(player, dimensionId, patch);
        }
    }

    /** Sends the areas being sampled by the automatic planner to every player in the level. */
    public static void broadcastPlanningActivity(ServerLevel level) {
        if (level == null) return;
        level.getServer().execute(() -> {
            List<AutomaticPlanningSamplingBounds> snapshot = AutomaticPlanningSamplingActivities.snapshot(level);
            for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
                if (player.serverLevel() == level) {
                    broadcastAutomaticPlanningSampling(player, level.dimension().location(), snapshot);
                }
            }
        });
    }
}
