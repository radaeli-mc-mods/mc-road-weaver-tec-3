package net.shiroha233.roadweaver.platform.neoforge;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.shiroha233.roadweaver.client.ConfigScreenFactory;
import net.shiroha233.roadweaver.client.RoadWeaverClient;
import net.shiroha233.roadweaver.client.debug.RawPathDebugOverlay;

final class NeoForgeClient {
    private NeoForgeClient() {}

    static void register(IEventBus modBus) {
        ModLoadingContext.get().registerExtensionPoint(IConfigScreenFactory.class,
                () -> (container, parent) -> ConfigScreenFactory.createConfigScreen(parent));
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(RoadWeaverClient.OPEN_MAP);
            event.register(RoadWeaverClient.DEBUG_RAW_PATHS);
        });

        IEventBus gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener((ClientTickEvent.Post event) -> RoadWeaverClient.onClientTick(Minecraft.getInstance()));
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> RoadWeaverClient.onWorldJoin(Minecraft.getInstance()));
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> RoadWeaverClient.onWorldLeave(Minecraft.getInstance()));
        gameBus.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                RawPathDebugOverlay.render(event.getPoseStack(), event.getCamera());
            }
        });
    }
}
