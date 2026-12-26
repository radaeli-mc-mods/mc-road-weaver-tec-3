package net.shiroha233.roadweaver.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.shiroha233.roadweaver.beardifier.RoadBeardifierAccess;
import net.shiroha233.roadweaver.config.ConfigService;
import net.shiroha233.roadweaver.config.ModConfig;
import net.shiroha233.roadweaver.worldgen.road.RoadChunkPlan;
import net.shiroha233.roadweaver.worldgen.road.RoadWorldgenPlanCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Adds the compiled road density stamp of the chunk to the vanilla Beardifier. */
@Mixin(Beardifier.class)
public class BeardifierMixin implements RoadBeardifierAccess {

    @Unique
    private static final Logger roadweaver$LOGGER = LoggerFactory.getLogger("RoadWeaver/BeardifierMixin");

    @Unique
    private RoadChunkPlan roadweaver$roadChunkPlan;

    @Override
    public void roadweaver$setRoadChunkPlan(RoadChunkPlan plan) {
        this.roadweaver$roadChunkPlan = plan;
    }

    @Override
    public RoadChunkPlan roadweaver$getRoadChunkPlan() {
        return this.roadweaver$roadChunkPlan;
    }

    @Inject(method = "forStructuresInChunk", at = @At("RETURN"), cancellable = true)
    private static void roadweaver$injectRoadData(StructureManager mgr, ChunkPos pos,
                                                   CallbackInfoReturnable<Beardifier> cir) {
        try {
            ModConfig cfg = ConfigService.get();
            if (cfg == null) return;

            LevelAccessor levelAccessor = ((StructureManagerAccessor) mgr).roadweaver$getLevel();
            ServerLevel serverLevel = roadweaver$resolveServerLevel(levelAccessor);
            if (serverLevel == null || !Level.OVERWORLD.equals(serverLevel.dimension())) return;

            RoadChunkPlan plan = RoadWorldgenPlanCache.get(serverLevel, pos, cfg);
            Beardifier beardifier = cir.getReturnValue();
            if (beardifier == Beardifier.EMPTY) {
                // The empty instance is shared by every chunk without structures, so it cannot carry a plan.
                if (plan.densityStamp().isEmpty()) return;
                beardifier = new Beardifier(List.of(), List.of(), null);
                cir.setReturnValue(beardifier);
            }
            ((RoadBeardifierAccess) beardifier).roadweaver$setRoadChunkPlan(plan);
        } catch (Exception e) {
            roadweaver$LOGGER.debug("Failed to inject road data into Beardifier", e);
        }
    }

    @Inject(method = "sampleValue", at = @At("RETURN"), cancellable = true)
    private void roadweaver$addRoadDensity(SamplerContext context, int blockX, int blockY, int blockZ,
            CallbackInfoReturnable<Float> cir) {
        RoadChunkPlan plan = roadweaver$roadChunkPlan;
        if (plan == null || plan.densityStamp().isEmpty()) return;

        double road = plan.densityStamp().density(blockX, blockY, blockZ);
        if (road != 0.0) {
            cir.setReturnValue((float) (cir.getReturnValue() + road));
        }
    }

    @Inject(method = "sampleVolume", at = @At("TAIL"))
    private void roadweaver$addRoadDensityVolume(SamplerContext context, DensityBuffer output, DensityVolume volume,
            CallbackInfo ci) {
        RoadChunkPlan plan = roadweaver$roadChunkPlan;
        if (plan == null || plan.densityStamp().isEmpty()) return;

        for (int z = 0; z < volume.sizeZ(); z++) {
            for (int x = 0; x < volume.sizeX(); x++) {
                for (int y = 0; y < volume.sizeY(); y++) {
                    double road = plan.densityStamp().density(volume.blockX(x), volume.blockY(y), volume.blockZ(z));
                    if (road != 0.0) {
                        output.addTo(volume.indexUnchecked(x, y, z), (float) road);
                    }
                }
            }
        }
    }

    @Unique
    private static ServerLevel roadweaver$resolveServerLevel(LevelAccessor accessor) {
        if (accessor instanceof ServerLevel sl) return sl;
        if (accessor instanceof WorldGenRegion wgr) return wgr.getLevel();
        return null;
    }
}
