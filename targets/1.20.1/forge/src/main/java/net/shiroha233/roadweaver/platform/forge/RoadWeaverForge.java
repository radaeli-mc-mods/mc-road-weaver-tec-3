package net.shiroha233.roadweaver.platform.forge;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PermissionsChangedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;
import net.shiroha233.roadweaver.RoadWeaver;
import net.shiroha233.roadweaver.command.MapAccessCommand;
import net.shiroha233.roadweaver.config.ConfigService;
import net.shiroha233.roadweaver.network.MapNetwork;
import net.shiroha233.roadweaver.planning.ServerPlanningHooks;

@Mod(RoadWeaver.MOD_ID)
public final class RoadWeaverForge {
    public RoadWeaverForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ConfigService.load();
        modBus.addListener(RoadWeaverForge::registerContent);
        ForgeNetwork.register();

        IEventBus gameBus = MinecraftForge.EVENT_BUS;
        gameBus.addListener((RegisterCommandsEvent event) -> MapAccessCommand.register(event.getDispatcher()));
        gameBus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) MapNetwork.syncMapAccess(player);
        });
        gameBus.addListener((PermissionsChangedEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                // The event fires before the operator list changes, so the client is told afterwards.
                MinecraftServer server = player.getServer();
                if (server != null) {
                    server.tell(new TickTask(server.getTickCount(), () -> MapNetwork.syncMapAccess(player)));
                }
            }
        });
        gameBus.addListener((ServerStartedEvent event) -> ServerPlanningHooks.onServerStarted(event.getServer()));
        gameBus.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) ServerPlanningHooks.onServerTick(event.getServer());
        });
        gameBus.addListener((ServerStoppingEvent event) -> ServerPlanningHooks.onServerStopping(event.getServer()));
        gameBus.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) ServerPlanningHooks.onLevelUnload(level);
        });
        gameBus.addListener((ChunkEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) ServerPlanningHooks.onChunkLoad(level, event.getChunk().getPos());
        });

        if (FMLEnvironment.dist == Dist.CLIENT) ForgeClient.register(modBus);
    }

    private static void registerContent(RegisterEvent event) {
        RoadWeaver.registerContent(event.getRegistryKey(), new RoadWeaver.Registrar() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> void register(ResourceLocation id, T value) {
                event.register((ResourceKey<? extends Registry<T>>) event.getRegistryKey(), id, () -> value);
            }
        });
    }
}
