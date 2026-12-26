package com.radaeli.roadweaver.mixin;

import net.minecraft.world.level.block.state.BlockState;

public interface FluidStatusAccess {
    int roadweaver$getLevel();
    BlockState roadweaver$getType();
}
