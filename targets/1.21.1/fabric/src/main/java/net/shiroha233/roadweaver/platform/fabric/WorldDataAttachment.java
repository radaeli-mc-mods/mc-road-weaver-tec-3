package net.shiroha233.roadweaver.platform.fabric;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.shiroha233.roadweaver.RoadWeaver;
import net.shiroha233.roadweaver.platform.LegacyWorldData;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;
import net.shiroha233.roadweaver.core.model.StructureConnection;
import net.shiroha233.roadweaver.core.model.StructureLocationData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * World data attachments. Only the map access policy is still written; the others are read to import old worlds.
 */
final class WorldDataAttachment {
    public static final AttachmentType<List<StructureConnection>> CONNECTED_STRUCTURES = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(RoadWeaver.MOD_ID, "connected_villages"),
            Codec.list(StructureConnection.CODEC)
    );

    public static final AttachmentType<StructureLocationData> STRUCTURE_LOCATIONS = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(RoadWeaver.MOD_ID, "village_locations"),
            StructureLocationData.CODEC
    );

    public static final AttachmentType<Set<Long>> PLANNED_TILE_KEYS = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(RoadWeaver.MOD_ID, "planned_tiles"),
            Codec.list(Codec.LONG).xmap(HashSet::new, ArrayList::new)
    );

    public static final AttachmentType<Map<Long, Long>> PLANNED_TILE_CENTERS = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(RoadWeaver.MOD_ID, "planned_tile_centers"),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).xmap(
                    m -> {
                        java.util.HashMap<Long, Long> out = new java.util.HashMap<>();
                        for (java.util.Map.Entry<String, Long> e : m.entrySet()) {
                            try {
                                out.put(Long.parseLong(e.getKey()), e.getValue());
                            } catch (NumberFormatException ignored) {}
                        }
                        return out;
                    },
                    m -> {
                        java.util.HashMap<String, Long> out = new java.util.HashMap<>();
                        for (java.util.Map.Entry<Long, Long> e : m.entrySet()) {
                            out.put(Long.toString(e.getKey()), e.getValue());
                        }
                        return out;
                    }
            )
    );

    public static final AttachmentType<MapAccessPolicy> MAP_ACCESS_POLICY = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(RoadWeaver.MOD_ID, "map_access_policy"),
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

    record Legacy(ServerLevel level) implements LegacyWorldData {
        @Override
        public StructureLocationData structureLocations() {
            return level.getAttached(STRUCTURE_LOCATIONS);
        }

        @Override
        public List<StructureConnection> connections() {
            return level.getAttachedOrElse(CONNECTED_STRUCTURES, List.of());
        }

        @Override
        public Set<Long> plannedTileKeys() {
            return level.getAttachedOrElse(PLANNED_TILE_KEYS, Set.of());
        }

        @Override
        public Map<Long, Long> plannedTileCenters() {
            return level.getAttachedOrElse(PLANNED_TILE_CENTERS, Map.of());
        }
    }
}
