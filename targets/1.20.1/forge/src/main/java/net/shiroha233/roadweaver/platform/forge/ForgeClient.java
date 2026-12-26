package net.shiroha233.roadweaver.platform.forge;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.shiroha233.roadweaver.client.ConfigScreenFactory;
import net.shiroha233.roadweaver.client.RoadWeaverClient;
import net.shiroha233.roadweaver.client.debug.RawPathDebugOverlay;

final class ForgeClient {
    private ForgeClient() {}

    static void register(IEventBus modBus) {
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (minecraft, parent) -> ConfigScreenFactory.createConfigScreen(parent)));
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(RoadWeaverClient.OPEN_MAP);
            event.register(RoadWeaverClient.DEBUG_RAW_PATHS);
        });

        IEventBus gameBus = MinecraftForge.EVENT_BUS;
        gameBus.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) RoadWeaverClient.onClientTick(Minecraft.getInstance());
        });
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> RoadWeaverClient.onWorldJoin(Minecraft.getInstance()));
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> RoadWeaverClient.onWorldLeave(Minecraft.getInstance()));
        gameBus.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                RawPathDebugOverlay.render(event.getPoseStack(), event.getCamera());
            }
        });
    }
}
