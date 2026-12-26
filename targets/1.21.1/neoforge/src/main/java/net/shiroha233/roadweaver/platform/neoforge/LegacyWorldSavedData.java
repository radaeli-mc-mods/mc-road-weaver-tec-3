package net.shiroha233.roadweaver.platform.neoforge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.shiroha233.roadweaver.core.model.StructureConnection;
import net.shiroha233.roadweaver.core.model.StructureLocationData;
import net.shiroha233.roadweaver.platform.LegacyWorldData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** World data written before the file storage existed. It is read once per world and then imported. */
final class LegacyWorldSavedData extends SavedData implements LegacyWorldData {
    private static final String DATA_NAME = "roadweaver_world_data";
    private static final String KEY_LOCATIONS = "structure_locations";
    private static final String KEY_CONNECTIONS = "connections";
    private static final String KEY_PLANNED_TILES = "planned_tiles";
    private static final String KEY_PLANNED_TILE_CENTERS = "planned_tile_centers";
    private static final Codec<Map<Long, Long>> LONG_KEY_MAP_CODEC = Codec.unboundedMap(Codec.STRING, Codec.LONG)
            .xmap(LegacyWorldSavedData::parseLongKeyMap, LegacyWorldSavedData::stringifyLongKeyMap);

    private StructureLocationData structureLocations = new StructureLocationData(new ArrayList<>(), new ArrayList<>());
    private List<StructureConnection> connections = new ArrayList<>();
    private Set<Long> plannedTileKeys = new HashSet<>();
    private Map<Long, Long> plannedTileCenters = new HashMap<>();

    LegacyWorldSavedData() {
    }

    public static LegacyWorldSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        LegacyWorldSavedData data = new LegacyWorldSavedData();
        DynamicOps<Tag> ops = NbtOps.INSTANCE;

        if (tag.contains(KEY_LOCATIONS)) {
            DataResult<StructureLocationData> result = StructureLocationData.CODEC.parse(
                    new Dynamic<>(ops, tag.get(KEY_LOCATIONS)));
            result.result().ifPresent(value -> data.structureLocations = value);
        }
        if (tag.contains(KEY_CONNECTIONS)) {
            DataResult<List<StructureConnection>> result = Codec.list(StructureConnection.CODEC).parse(
                    new Dynamic<>(ops, tag.get(KEY_CONNECTIONS)));
            result.result().ifPresent(value -> data.connections = value);
        }
        if (tag.contains(KEY_PLANNED_TILES)) {
            DataResult<List<Long>> result = Codec.list(Codec.LONG).parse(
                    new Dynamic<>(ops, tag.get(KEY_PLANNED_TILES)));
            result.result().ifPresent(value -> data.plannedTileKeys = new HashSet<>(value));
        }
        if (tag.contains(KEY_PLANNED_TILE_CENTERS)) {
            DataResult<Map<Long, Long>> result = LONG_KEY_MAP_CODEC.parse(
                    new Dynamic<>(ops, tag.get(KEY_PLANNED_TILE_CENTERS)));
            result.result().ifPresent(value -> data.plannedTileCenters = value);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        StructureLocationData.CODEC.encodeStart(NbtOps.INSTANCE, structureLocations)
                .result()
                .ifPresent(value -> tag.put(KEY_LOCATIONS, value));
        Codec.list(StructureConnection.CODEC).encodeStart(NbtOps.INSTANCE, connections)
                .result()
                .ifPresent(value -> tag.put(KEY_CONNECTIONS, value));
        Codec.list(Codec.LONG).encodeStart(NbtOps.INSTANCE, new ArrayList<>(plannedTileKeys))
                .result()
                .ifPresent(value -> tag.put(KEY_PLANNED_TILES, value));
        LONG_KEY_MAP_CODEC.encodeStart(NbtOps.INSTANCE, plannedTileCenters)
                .result()
                .ifPresent(value -> tag.put(KEY_PLANNED_TILE_CENTERS, value));
        return tag;
    }

    @Override
    public StructureLocationData structureLocations() {
        return structureLocations;
    }

    @Override
    public List<StructureConnection> connections() {
        return new ArrayList<>(connections);
    }

    @Override
    public Set<Long> plannedTileKeys() {
        return new HashSet<>(plannedTileKeys);
    }

    @Override
    public Map<Long, Long> plannedTileCenters() {
        return new HashMap<>(plannedTileCenters);
    }

    private static Map<Long, Long> parseLongKeyMap(Map<String, Long> values) {
        Map<Long, Long> result = new HashMap<>();
        for (Map.Entry<String, Long> entry : values.entrySet()) {
            try {
                result.put(Long.parseLong(entry.getKey()), entry.getValue());
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private static Map<String, Long> stringifyLongKeyMap(Map<Long, Long> values) {
        Map<String, Long> result = new HashMap<>();
        values.forEach((key, value) -> result.put(Long.toString(key), value));
        return result;
    }

    static LegacyWorldSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(LegacyWorldSavedData::new, LegacyWorldSavedData::load, DataFixTypes.LEVEL), DATA_NAME);
    }
}
