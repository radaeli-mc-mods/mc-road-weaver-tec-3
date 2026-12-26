package net.shiroha233.roadweaver.platform.neoforge;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.shiroha233.roadweaver.map.permission.MapAccessPolicy;

final class MapAccessSavedData extends SavedData {
    private static final SavedDataType<MapAccessSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("roadweaver", "map_access"),
            MapAccessSavedData::new,
            MapAccessPolicy.CODEC.fieldOf("policy").xmap(MapAccessSavedData::new, MapAccessSavedData::getPolicy).codec(),
            DataFixTypes.LEVEL);

    private MapAccessPolicy policy;

    private MapAccessSavedData() {
        this(MapAccessPolicy.DEFAULT);
    }

    private MapAccessSavedData(MapAccessPolicy policy) {
        this.policy = policy;
    }

    public static MapAccessSavedData get(MinecraftServer server) {
        ServerLevel level = server != null ? server.getLevel(Level.OVERWORLD) : null;
        if (level == null) {
            return new MapAccessSavedData();
        }
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public MapAccessPolicy getPolicy() {
        return policy;
    }

    public void setPolicy(MapAccessPolicy policy) {
        this.policy = policy != null ? policy : MapAccessPolicy.DEFAULT;
        setDirty();
    }
}
