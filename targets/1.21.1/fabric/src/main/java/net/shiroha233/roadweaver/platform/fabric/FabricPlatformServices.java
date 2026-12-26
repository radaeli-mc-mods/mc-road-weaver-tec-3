package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.platform.LegacyWorldData;
import net.shiroha233.roadweaver.platform.PlatformServices;

import java.nio.file.Path;
import java.util.Optional;

public final class FabricPlatformServices implements PlatformServices {
    @Override
    public Optional<ModInfo> findMod(String modId) {
        return FabricLoader.getInstance().getModContainer(modId).map(container -> {
            var metadata = container.getMetadata();
            return new ModInfo(modId, metadata.getName(), metadata.getVersion().getFriendlyString(), metadata.getIconPath(32));
        });
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isClient() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    @Override
    public MapAccessPolicy getMapAccessPolicy(MinecraftServer server) {
        return WorldDataAttachment.getMapAccessPolicy(server);
    }

    @Override
    public void setMapAccessPolicy(MinecraftServer server, MapAccessPolicy policy) {
        WorldDataAttachment.setMapAccessPolicy(server, policy);
    }

    @Override
    public LegacyWorldData legacyWorldData(ServerLevel level) {
        return new WorldDataAttachment.Legacy(level);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, RoadWeaverPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public void sendToServer(RoadWeaverPayload payload) {
        ClientPlayNetworking.send(payload);
    }
}
