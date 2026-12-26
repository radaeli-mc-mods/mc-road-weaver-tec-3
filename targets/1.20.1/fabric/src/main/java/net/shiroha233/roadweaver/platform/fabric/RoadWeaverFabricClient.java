package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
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
                ClientPlayNetworking.registerGlobalReceiver(type.id(), (client, listener, buffer, sender) -> {
                    T payload = codec.decode(buffer);
                    client.execute(() -> handler.accept(payload));
                });
            }
        });

        KeyBindingHelper.registerKeyBinding(RoadWeaverClient.OPEN_MAP);
        KeyBindingHelper.registerKeyBinding(RoadWeaverClient.DEBUG_RAW_PATHS);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> RoadWeaverClient.onWorldJoin(client));
        // Fabric may call this on the network thread, and map textures must be released on the client thread.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> RoadWeaverClient.onWorldLeave(client)));
        ClientTickEvents.END_CLIENT_TICK.register(RoadWeaverClient::onClientTick);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context ->
                RawPathDebugOverlay.render(context.matrixStack(), context.camera()));
    }
}
