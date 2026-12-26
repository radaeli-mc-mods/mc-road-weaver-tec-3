package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.shiroha233.roadweaver.RoadWeaver;
import net.shiroha233.roadweaver.command.MapAccessCommand;
import net.shiroha233.roadweaver.config.ConfigService;
import net.shiroha233.roadweaver.network.MapNetwork;
import net.shiroha233.roadweaver.network.PayloadRegistration;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.planning.ServerPlanningHooks;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class RoadWeaverFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        WorldDataAttachment.register();
        ConfigService.load();
        registerContent(BuiltInRegistries.STRUCTURE_PIECE);
        registerContent(BuiltInRegistries.STRUCTURE_TYPE);
        registerContent(BuiltInRegistries.FEATURE);
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
                ResourceKey.create(Registries.PLACED_FEATURE, RoadWeaver.id("road_feature_placed")));
        registerPayloads();

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> MapAccessCommand.register(dispatcher));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> MapNetwork.syncMapAccess(handler.player));
        ServerLifecycleEvents.SERVER_STARTED.register(ServerPlanningHooks::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(ServerPlanningHooks::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(ServerPlanningHooks::onServerTick);
        ServerWorldEvents.UNLOAD.register((server, level) -> ServerPlanningHooks.onLevelUnload(level));
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> ServerPlanningHooks.onChunkLoad(level, chunk.getPos()));
    }

    private static void registerContent(Registry<?> registry) {
        RoadWeaver.registerContent(registry.key(), new RoadWeaver.Registrar() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> void register(ResourceLocation id, T value) {
                Registry.register((Registry<T>) registry, id, value);
            }
        });
    }

    private static void registerPayloads() {
        PayloadRegistration.register(new PayloadRegistration.Registrar() {
            @Override
            public <T extends RoadWeaverPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               BiConsumer<ServerPlayer, T> handler) {
                FabricPayloadCodecs.register(type, codec);
                ServerPlayNetworking.registerGlobalReceiver(type.id(), (server, player, listener, buffer, sender) -> {
                    // The buffer is released when this returns, so it is decoded on the network thread.
                    T payload = codec.decode(buffer);
                    server.execute(() -> handler.accept(player, payload));
                });
            }

            @Override
            public <T extends RoadWeaverPayload> void toClient(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               Consumer<T> handler) {
                FabricPayloadCodecs.register(type, codec);
            }
        });
    }
}
