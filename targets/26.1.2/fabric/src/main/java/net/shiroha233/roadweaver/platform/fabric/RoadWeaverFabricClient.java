package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.shiroha233.roadweaver.client.RoadWeaverClient;
import net.shiroha233.roadweaver.client.debug.RawPathDebugOverlay;
import net.shiroha233.roadweaver.network.PayloadRegistration;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class RoadWeaverFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PayloadRegistration.register(new PayloadRegistration.Registrar() {
            @Override
            public <T extends RoadWeaverPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               BiConsumer<ServerPlayer, T> handler) {}

            @Override
            public <T extends RoadWeaverPayload> void toClient(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               Consumer<T> handler) {
                ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) ->
                        context.client().execute(() -> handler.accept(payload)));
            }
        });

        KeyMapping.Category.register(RoadWeaverClient.KEY_CATEGORY.id());
        KeyMappingHelper.registerKeyMapping(RoadWeaverClient.OPEN_MAP);
        KeyMappingHelper.registerKeyMapping(RoadWeaverClient.DEBUG_RAW_PATHS);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> RoadWeaverClient.onWorldJoin(client));
        // Fabric reports the disconnect on the network thread, and releasing map textures needs the render thread.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> RoadWeaverClient.onWorldLeave(client)));
        ClientTickEvents.END_CLIENT_TICK.register(RoadWeaverClient::onClientTick);
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> RawPathDebugOverlay.emitGizmos());
    }
}
