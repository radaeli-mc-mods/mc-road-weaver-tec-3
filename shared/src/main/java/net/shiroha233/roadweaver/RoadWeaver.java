package net.shiroha233.roadweaver;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.shiroha233.roadweaver.features.path.PathFeature;
import net.shiroha233.roadweaver.features.path.config.PathFeatureConfig;
import net.shiroha233.roadweaver.structures.pieces.ModStructurePieceTypes;
import net.shiroha233.roadweaver.structures.pieces.SimpleTemplatePiece;
import net.shiroha233.roadweaver.structures.registry.ModStructureTypes;
import net.shiroha233.roadweaver.structures.types.BridgeTemplateStructure;
import net.shiroha233.roadweaver.structures.types.RoadsideStructure;
import net.shiroha233.roadweaver.structures.types.RoadsideVillageStructure;
import net.shiroha233.roadweaver.structures.types.SpawnCabinStructure;

/** Mod identity and the registry entries shared by every loader. */
public final class RoadWeaver {
    public static final String MOD_ID = "roadweaver";

    private RoadWeaver() {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @FunctionalInterface
    public interface Registrar {
        <T> void register(ResourceLocation id, T value);
    }

    /** Registers the entries that belong to {@code registry}; does nothing for any other registry. */
    public static void registerContent(ResourceKey<? extends Registry<?>> registry, Registrar registrar) {
        if (registry.equals(Registries.FEATURE)) {
            registrar.register(id("road_feature"), new PathFeature(PathFeatureConfig.CODEC));
        } else if (registry.equals(Registries.STRUCTURE_PIECE)) {
            StructurePieceType simpleTemplate = (StructurePieceType.StructureTemplateType) SimpleTemplatePiece::new;
            registrar.register(id("simple_template"), simpleTemplate);
            ModStructurePieceTypes.setSimpleTemplate(simpleTemplate);
        } else if (registry.equals(Registries.STRUCTURE_TYPE)) {
            ModStructureTypes.setRoadside(structure(registrar, "roadside", () -> RoadsideStructure.CODEC));
            ModStructureTypes.setRoadsideVillage(structure(registrar, "roadside_village", () -> RoadsideVillageStructure.CODEC));
            ModStructureTypes.setSpawnCabin(structure(registrar, "spawn_cabin", () -> SpawnCabinStructure.CODEC));
            ModStructureTypes.setBridge(structure(registrar, "bridge", () -> BridgeTemplateStructure.CODEC));
        }
    }

    private static <S extends Structure> StructureType<S> structure(Registrar registrar, String path, StructureType<S> type) {
        registrar.register(id(path), type);
        return type;
    }
}
