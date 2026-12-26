package net.shiroha233.roadweaver.persistence;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.shiroha233.roadweaver.core.model.StructureConnection;
import net.shiroha233.roadweaver.core.model.StructureInfo;
import net.shiroha233.roadweaver.core.model.StructureLocationData;
import net.shiroha233.roadweaver.persistence.files.StructureFileStorage;
import net.shiroha233.roadweaver.platform.PlatformServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** File-backed world data. Data saved by older releases is imported the first time it is read. */
public final class WorldDataProvider {
    private static final WorldDataProvider INSTANCE = new WorldDataProvider();

    private WorldDataProvider() {}

    public static WorldDataProvider getInstance() {
        return INSTANCE;
    }

    public StructureLocationData getStructureLocations(ServerLevel level) {
        StructureLocationData current = StructureFileStorage.getStructureLocations(level);
        if (hasStructureLocations(current)) return current;
        StructureLocationData legacy = PlatformServices.get().legacyWorldData(level).structureLocations();
        if (!hasStructureLocations(legacy)) return current;
        StructureFileStorage.setStructureLocations(level, legacy);
        return StructureFileStorage.getStructureLocations(level);
    }

    public void setStructureLocations(ServerLevel level, StructureLocationData data) {
        StructureFileStorage.setStructureLocations(level, data);
    }

    public List<StructureConnection> getStructureConnections(ServerLevel level) {
        List<StructureConnection> current = StructureFileStorage.getStructureConnections(level);
        if (!current.isEmpty()) return current;
        List<StructureConnection> legacy = PlatformServices.get().legacyWorldData(level).connections();
        if (legacy.isEmpty()) return current;
        StructureFileStorage.setStructureConnections(level, legacy);
        return StructureFileStorage.getStructureConnections(level);
    }

    public void setStructureConnections(ServerLevel level, List<StructureConnection> connections) {
        StructureFileStorage.setStructureConnections(level, connections);
    }

    public Set<Long> getPlannedTileKeys(ServerLevel level) {
        Set<Long> current = StructureFileStorage.getPlannedTileKeys(level);
        if (!current.isEmpty()) return current;
        Set<Long> legacy = PlatformServices.get().legacyWorldData(level).plannedTileKeys();
        if (legacy.isEmpty()) return current;
        StructureFileStorage.setPlannedTileKeys(level, legacy);
        return StructureFileStorage.getPlannedTileKeys(level);
    }

    public void setPlannedTileKeys(ServerLevel level, Set<Long> keys) {
        StructureFileStorage.setPlannedTileKeys(level, keys);
    }

    public Map<Long, Long> getPlannedTileCenters(ServerLevel level) {
        Map<Long, Long> current = StructureFileStorage.getPlannedTileCenters(level);
        if (!current.isEmpty()) return current;
        Map<Long, Long> legacy = PlatformServices.get().legacyWorldData(level).plannedTileCenters();
        if (legacy.isEmpty()) return current;
        StructureFileStorage.setPlannedTileCenters(level, legacy);
        return StructureFileStorage.getPlannedTileCenters(level);
    }

    public void setPlannedTileCenters(ServerLevel level, Map<Long, Long> centers) {
        StructureFileStorage.setPlannedTileCenters(level, centers);
    }

    public boolean isPlannedTile(ServerLevel level, long tileKey) {
        return StructureFileStorage.isPlannedTile(level, tileKey);
    }

    public void markPlannedTile(ServerLevel level, long tileKey, int centerChunkX, int centerChunkZ) {
        StructureFileStorage.markPlannedTile(level, tileKey, centerChunkX, centerChunkZ);
    }

    public void prunePlannedTilesIfTooLarge(ServerLevel level, int maxKeys) {
        StructureFileStorage.prunePlannedTilesIfTooLarge(level, maxKeys);
    }

    /** Adds one structure location; adding it twice has no effect. */
    public void addStructureLocation(ServerLevel level, BlockPos pos) {
        StructureLocationData data = getStructureLocations(level);
        List<BlockPos> locations = new ArrayList<>(data != null ? data.structureLocations() : List.of());
        List<StructureInfo> infos = new ArrayList<>(data != null ? data.structureInfos() : List.of());
        if (!locations.contains(pos)) {
            locations.add(pos);
            setStructureLocations(level, new StructureLocationData(locations, infos));
        }
    }

    private static boolean hasStructureLocations(StructureLocationData data) {
        return data != null && (!data.structureLocations().isEmpty() || !data.structureInfos().isEmpty());
    }
}
