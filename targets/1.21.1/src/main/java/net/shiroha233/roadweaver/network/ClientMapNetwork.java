package net.shiroha233.roadweaver.network;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.shiroha233.roadweaver.client.debug.RawPathDebugOverlay;
import net.shiroha233.roadweaver.client.map.ClientMapAccessGuard;
import net.shiroha233.roadweaver.client.map.MapLoadPhase;
import net.shiroha233.roadweaver.client.map.RoadMapScreen;
import net.shiroha233.roadweaver.client.map.data.MapAutomaticPlanningSamplingCache;
import net.shiroha233.roadweaver.client.map.data.MapSnapshotCache;
import net.shiroha233.roadweaver.platform.PlatformServices;

/** Client side of the road map protocol. Handlers run on the client thread. */
public final class ClientMapNetwork {
    private ClientMapNetwork() {}

    static void handleSnapshot(MapNetworkPayloads.MapSnapshotPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        MapAutomaticPlanningSamplingCache.replace(
                payload.dimension(),
                payload.automaticPlanningSamplingBounds());
        if (minecraft.screen instanceof RoadMapScreen screen) {
            screen.acceptSnapshotPart(payload.requestSeq(), payload.dimension(), payload.phase(), payload.responseIndex(), payload.snapshot());
        }
    }

    static void handlePatch(MapNetworkPayloads.MapPatchPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof RoadMapScreen screen) {
            screen.acceptPatch(payload.dimension(), payload.patch());
        } else {
            MapSnapshotCache.applyPatch(payload.dimension(), payload.patch());
        }
    }

    static void handleAutomaticPlanningSampling(
            MapNetworkPayloads.MapAutomaticPlanningSamplingPayload payload) {
        MapAutomaticPlanningSamplingCache.replace(
                payload.dimension(),
                payload.bounds());
    }

    static void handleTeleportAck(MapNetworkPayloads.MapTeleportAckPayload payload) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (payload.success()) {
            player.displayClientMessage(
                    Component.translatable("gui.roadweaver.map.teleport.success_pos", payload.x(), payload.y(), payload.z()), true);
        } else {
            player.displayClientMessage(Component.translatable("gui.roadweaver.map.teleport.denied"), true);
        }
    }

    static void handleAccessSync(MapNetworkPayloads.MapAccessSyncPayload payload) {
        ClientMapAccessGuard.applyServerState(Minecraft.getInstance(), payload.allowed());
    }

    static void handleSearchResponse(MapNetworkPayloads.MapSearchResponsePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof RoadMapScreen screen) {
            screen.acceptSearchResults(payload.requestSeq(), payload.dimension(), payload.success(), payload.results());
        }
    }

    static void handleRawPathResponse(RawPathDebugPayloads.Response payload) {
        RawPathDebugOverlay.accept(payload);
    }

    public static void requestSnapshot(int requestSeq,
                                       ResourceLocation dimensionId,
                                       MapLoadPhase phase,
                                       int responseIndex,
                                       int minX,
                                       int minZ,
                                       int maxX,
                                       int maxZ) {
        PlatformServices.get().sendToServer(new MapNetworkPayloads.MapRequestRectPayload(
                requestSeq, dimensionId, phase, responseIndex, minX, minZ, maxX, maxZ));
    }

    public static void requestTeleport(int x, int y, int z) {
        PlatformServices.get().sendToServer(new MapNetworkPayloads.MapTeleportPayload(x, y, z));
    }

    public static void requestManualConnect(int ax, int az, int bx, int bz) {
        PlatformServices.get().sendToServer(new MapNetworkPayloads.MapManualConnectPayload(
                new BlockPos(ax, 0, az), new BlockPos(bx, 0, bz)));
    }

    public static void requestSearch(int requestSeq, ResourceLocation dimensionId, String query) {
        PlatformServices.get().sendToServer(new MapNetworkPayloads.MapSearchRequestPayload(requestSeq, dimensionId, query));
    }

    public static void requestRawPathDebug(int requestSeq, ResourceLocation dimensionId) {
        PlatformServices.get().sendToServer(new RawPathDebugPayloads.Request(requestSeq, dimensionId));
    }
}
