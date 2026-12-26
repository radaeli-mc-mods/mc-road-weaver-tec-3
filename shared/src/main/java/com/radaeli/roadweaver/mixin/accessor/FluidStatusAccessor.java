package com.radaeli.roadweaver.mixin.accessor;

import com.radaeli.roadweaver.mixin.FluidStatusAccess;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(Aquifer.FluidStatus.class)
public interface FluidStatusAccessor extends FluidStatusAccess {
    @Override @Accessor("fluidLevel") int roadweaver$getLevel();
    @Override @Accessor("fluidType") BlockState roadweaver$getType();
}
