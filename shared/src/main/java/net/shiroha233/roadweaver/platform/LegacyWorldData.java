package net.shiroha233.roadweaver.platform;

import net.shiroha233.roadweaver.core.model.StructureConnection;
import net.shiroha233.roadweaver.core.model.StructureLocationData;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read-only view of the per-loader world data that was replaced by the file storage. */
public interface LegacyWorldData {
    LegacyWorldData EMPTY = new LegacyWorldData() {};

    default StructureLocationData structureLocations() {
        return null;
    }

    default List<StructureConnection> connections() {
        return List.of();
    }

    default Set<Long> plannedTileKeys() {
        return Set.of();
    }

    default Map<Long, Long> plannedTileCenters() {
        return Map.of();
    }
}
