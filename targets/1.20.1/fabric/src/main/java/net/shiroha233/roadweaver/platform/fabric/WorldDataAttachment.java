package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.shiroha233.roadweaver.RoadWeaver;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;

/** World data attachments. Minecraft 1.20.1 worlds have no data of older formats to import. */
final class WorldDataAttachment {
    public static final AttachmentType<MapAccessPolicy> MAP_ACCESS_POLICY = AttachmentRegistry.createPersistent(
            new ResourceLocation(RoadWeaver.MOD_ID, "map_access_policy"),
            MapAccessPolicy.CODEC
    );

    private WorldDataAttachment() {}

    /** Loads this class, which registers the attachments. */
    static void register() {}

    static MapAccessPolicy getMapAccessPolicy(MinecraftServer server) {
        ServerLevel level = server != null ? server.getLevel(Level.OVERWORLD) : null;
        MapAccessPolicy policy = level != null ? level.getAttached(MAP_ACCESS_POLICY) : null;
        return policy != null ? policy : MapAccessPolicy.DEFAULT;
    }

    static void setMapAccessPolicy(MinecraftServer server, MapAccessPolicy policy) {
        ServerLevel level = server != null ? server.getLevel(Level.OVERWORLD) : null;
        if (level != null) level.setAttached(MAP_ACCESS_POLICY, policy != null ? policy : MapAccessPolicy.DEFAULT);
    }
}
