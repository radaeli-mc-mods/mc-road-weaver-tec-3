package net.shiroha233.roadweaver.structures.precompute;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** Jigsaw pieces of 1.20.1 have no liquid settings: they always waterlog, which is the default of newer versions. */
final class PoolPieces {
    private PoolPieces() {}

    static PoolElementStructurePiece create(StructureTemplateManager templateManager, StructurePoolElement element,
                                            BlockPos position, int groundLevelDelta, Rotation rotation,
                                            BoundingBox box, Object liquidSettings) {
        return new net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece(templateManager, element, position, groundLevelDelta, rotation, box);
    }
}
