package net.shiroha233.roadweaver.platform.forge;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.platform.PlatformServices;

import java.nio.file.Path;
import java.util.Optional;

public final class ForgePlatformServices implements PlatformServices {
    @Override
    public Optional<ModInfo> findMod(String modId) {
        return ModList.get().getModContainerById(modId).map(container -> {
            var info = container.getModInfo();
            return new ModInfo(modId, info.getDisplayName(), info.getVersion().toString(), info.getLogoFile());
        });
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isClient() {
        return FMLEnvironment.dist == Dist.CLIENT;
    }

    @Override
    public MapAccessPolicy getMapAccessPolicy(MinecraftServer server) {
        return MapAccessSavedData.get(server).getPolicy();
    }

    @Override
    public void setMapAccessPolicy(MinecraftServer server, MapAccessPolicy policy) {
        MapAccessSavedData.get(server).setPolicy(policy);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, RoadWeaverPayload payload) {
        ForgeNetwork.sendToPlayer(player, payload);
    }

    @Override
    public void sendToServer(RoadWeaverPayload payload) {
        ForgeNetwork.sendToServer(payload);
    }
}
