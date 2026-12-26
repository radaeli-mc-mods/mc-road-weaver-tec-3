package net.shiroha233.roadweaver.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Lists every packet with its handler. The loaders only decide how a packet is registered and must call the handlers
 * on the main thread.
 */
public final class PayloadRegistration {
    private PayloadRegistration() {}

    public interface Registrar {
        <T extends RoadWeaverPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                    StreamCodec<FriendlyByteBuf, T> codec,
                                                    BiConsumer<ServerPlayer, T> handler);

        <T extends RoadWeaverPayload> void toClient(CustomPacketPayload.Type<T> type,
                                                    StreamCodec<FriendlyByteBuf, T> codec,
                                                    Consumer<T> handler);
    }

    public static void register(Registrar registrar) {
        registrar.toServer(MapNetworkPayloads.REQ_RECT, MapNetworkPayloads.MapRequestRectPayload.CODEC, MapNetwork::handleRequestRect);
        registrar.toServer(MapNetworkPayloads.TP_REQ, MapNetworkPayloads.MapTeleportPayload.CODEC, MapNetwork::handleTeleportRequest);
        registrar.toServer(MapNetworkPayloads.MAN_REQ, MapNetworkPayloads.MapManualConnectPayload.CODEC, MapNetwork::handleManualConnect);
        registrar.toServer(MapNetworkPayloads.SEARCH_REQ, MapNetworkPayloads.MapSearchRequestPayload.CODEC, MapNetwork::handleSearchRequest);
        registrar.toServer(RawPathDebugPayloads.REQUEST, RawPathDebugPayloads.Request.CODEC, MapNetwork::handleRawPathRequest);

        // Lambdas instead of method references: a dedicated server must not load ClientMapNetwork.
        registrar.toClient(MapNetworkPayloads.SNAP, MapNetworkPayloads.MapSnapshotPayload.CODEC, p -> ClientMapNetwork.handleSnapshot(p));
        registrar.toClient(MapNetworkPayloads.PATCH, MapNetworkPayloads.MapPatchPayload.CODEC, p -> ClientMapNetwork.handlePatch(p));
        registrar.toClient(MapNetworkPayloads.AUTO_PLANNING_SAMPLING, MapNetworkPayloads.MapAutomaticPlanningSamplingPayload.CODEC,
                p -> ClientMapNetwork.handleAutomaticPlanningSampling(p));
        registrar.toClient(MapNetworkPayloads.TP_ACK, MapNetworkPayloads.MapTeleportAckPayload.CODEC, p -> ClientMapNetwork.handleTeleportAck(p));
        registrar.toClient(MapNetworkPayloads.ACCESS_SYNC, MapNetworkPayloads.MapAccessSyncPayload.CODEC, p -> ClientMapNetwork.handleAccessSync(p));
        registrar.toClient(MapNetworkPayloads.SEARCH_RESP, MapNetworkPayloads.MapSearchResponsePayload.CODEC, p -> ClientMapNetwork.handleSearchResponse(p));
        registrar.toClient(RawPathDebugPayloads.RESPONSE, RawPathDebugPayloads.Response.CODEC, p -> ClientMapNetwork.handleRawPathResponse(p));
    }
}
