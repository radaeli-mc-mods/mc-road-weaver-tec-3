package net.shiroha233.roadweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.shiroha233.roadweaver.persistence.RoadPositionQuery;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps tree-like features of any mod off roads. Features are now invoked directly, so this wraps the calls made by
 * world generation (every placed feature goes through the placer) and by sapling growth.
 */
@Mixin({FeaturePlacer.class, TreeGrower.class})
public class GenericVegetationFeatureMixin {

    @Unique
    private static final ConcurrentHashMap<Class<?>, Boolean> roadweaver$TREE_LIKE = new ConcurrentHashMap<>();

    @WrapOperation(method = {
            "place(Lnet/minecraft/world/level/levelgen/placement/PlacedFeature;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;Z)Z",
            "growTree"
    }, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/feature/Feature;place(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean roadweaver$blockTreesOnRoad(Feature feature, WorldGenLevel level, ChunkGenerator generator,
            RandomSource random, BlockPos pos, Operation<Boolean> original) {
        try {
            if (roadweaver$isTreeLike(feature.getClass()) && RoadPositionQuery.isOnRoad(level, pos)) {
                return false;
            }
        } catch (Throwable ignored) {
            // A failed road lookup must not break world generation.
        }
        return original.call(feature, level, generator, random, pos);
    }

    @Unique
    private static boolean roadweaver$isTreeLike(Class<?> type) {
        Boolean cached = roadweaver$TREE_LIKE.get(type);
        if (cached != null) return cached;
        String name = type.getName().toLowerCase(Locale.ROOT);
        boolean result = !roadweaver$hasOwnMixin(name) && (name.contains("tree") || name.contains("fungus")
                || name.contains("mushroom") || name.contains("bamboo") || name.contains("cactus")
                || name.contains("chorus") || name.contains("nbt") || name.contains("structure")
                || name.contains("template") || name.contains("bush"));
        roadweaver$TREE_LIKE.put(type, result);
        return result;
    }

    /** The vanilla features that already have a dedicated mixin. */
    @Unique
    private static boolean roadweaver$hasOwnMixin(String name) {
        return name.equals("net.minecraft.world.level.levelgen.feature.treefeature")
                || name.equals("net.minecraft.world.level.levelgen.feature.hugebrownmushroomfeature")
                || name.equals("net.minecraft.world.level.levelgen.feature.hugeredmushroomfeature")
                || name.equals("net.minecraft.world.level.levelgen.feature.hugefungusfeature")
                || name.equals("net.minecraft.world.level.levelgen.feature.bamboofeature");
    }
}
