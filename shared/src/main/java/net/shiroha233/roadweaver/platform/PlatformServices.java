package net.shiroha233.roadweaver.platform;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;

import java.nio.file.Path;
import java.util.Optional;
import java.util.ServiceLoader;

/**
 * Everything the shared code needs from a mod loader. Each target provides one implementation through
 * {@code META-INF/services}.
 */
public interface PlatformServices {
    static PlatformServices get() {
        return Holder.INSTANCE;
    }

    Optional<ModInfo> findMod(String modId);

    default boolean isModLoaded(String modId) {
        return findMod(modId).isPresent();
    }

    Path configDir();

    boolean isClient();

    MapAccessPolicy getMapAccessPolicy(MinecraftServer server);

    void setMapAccessPolicy(MinecraftServer server, MapAccessPolicy policy);

    /** World data written by releases that predate the file storage. */
    default LegacyWorldData legacyWorldData(ServerLevel level) {
        return LegacyWorldData.EMPTY;
    }

    void sendToPlayer(ServerPlayer player, RoadWeaverPayload payload);

    void sendToServer(RoadWeaverPayload payload);

    /** @param logoFile path of the logo inside the mod JAR */
    record ModInfo(String id, String name, String version, Optional<String> logoFile) {}

    final class Holder {
        private static final PlatformServices INSTANCE = ServiceLoader
                .load(PlatformServices.class, PlatformServices.class.getClassLoader())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No RoadWeaver platform implementation found"));

        private Holder() {}
    }
}
