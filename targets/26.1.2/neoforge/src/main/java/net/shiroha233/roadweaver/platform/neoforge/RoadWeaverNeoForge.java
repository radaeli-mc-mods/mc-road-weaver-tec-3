package net.shiroha233.roadweaver.platform.neoforge;

import net.minecraft.core.Registry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.shiroha233.roadweaver.RoadWeaver;
import net.shiroha233.roadweaver.command.MapAccessCommand;
import net.shiroha233.roadweaver.config.ConfigService;
import net.shiroha233.roadweaver.network.MapNetwork;
import net.shiroha233.roadweaver.network.PayloadRegistration;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.planning.ServerPlanningHooks;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

@Mod(RoadWeaver.MOD_ID)
public final class RoadWeaverNeoForge {
    public RoadWeaverNeoForge(IEventBus modBus) {
        ConfigService.load();
        modBus.addListener(RoadWeaverNeoForge::registerContent);
        modBus.addListener(RoadWeaverNeoForge::registerPayloads);

        IEventBus gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener((RegisterCommandsEvent event) -> MapAccessCommand.register(event.getDispatcher()));
        gameBus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            // The event fires before the operator list changes, so the client is told afterwards.
            if (event.getEntity() instanceof ServerPlayer player) {
                MinecraftServer server = player.level().getServer();
                server.schedule(new TickTask(server.getTickCount(), () -> MapNetwork.syncMapAccess(player)));
            }
        });
        gameBus.addListener((PermissionsChangedEvent event) -> {
            // The event fires before the operator list changes, so the client is told afterwards.
            if (event.getEntity() instanceof ServerPlayer player) {
                MinecraftServer server = player.level().getServer();
                server.schedule(new TickTask(server.getTickCount(), () -> MapNetwork.syncMapAccess(player)));
            }
        });
        gameBus.addListener((ServerStartedEvent event) -> ServerPlanningHooks.onServerStarted(event.getServer()));
        gameBus.addListener((ServerTickEvent.Post event) -> ServerPlanningHooks.onServerTick(event.getServer()));
        gameBus.addListener((ServerStoppingEvent event) -> ServerPlanningHooks.onServerStopping(event.getServer()));
        gameBus.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) ServerPlanningHooks.onLevelUnload(level);
        });
        gameBus.addListener((ChunkEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) ServerPlanningHooks.onChunkLoad(level, event.getChunk().getPos());
        });

        if (FMLEnvironment.getDist() == Dist.CLIENT) NeoForgeClient.register(modBus);
    }

    private static void registerContent(RegisterEvent event) {
        RoadWeaver.registerContent(event.getRegistryKey(), new RoadWeaver.Registrar() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> void register(Identifier id, T value) {
                event.register((ResourceKey<? extends Registry<T>>) event.getRegistryKey(), id, () -> value);
            }
        });
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(RoadWeaver.MOD_ID);
        PayloadRegistration.register(new PayloadRegistration.Registrar() {
            @Override
            public <T extends RoadWeaverPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               BiConsumer<ServerPlayer, T> handler) {
                registrar.playToServer(type, codec, (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) handler.accept(player, payload);
                }));
            }

            @Override
            public <T extends RoadWeaverPayload> void toClient(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               Consumer<T> handler) {
                registrar.playToClient(type, codec, (payload, context) -> context.enqueueWork(() -> handler.accept(payload)));
            }
        });
    }
}
