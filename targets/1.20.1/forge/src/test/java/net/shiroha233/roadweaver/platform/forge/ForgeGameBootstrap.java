package net.shiroha233.roadweaver.platform.forge;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * Starts the game registries once for the Forge tests. Forge 47 has no JUnit support, so this does the parts of a
 * launch that the tests need.
 */
public final class ForgeGameBootstrap implements LauncherSessionListener {
    @Override
    public void launcherSessionOpened(LauncherSession session) {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError expected) {
            // The last step, the Forge network setup, needs classes rewritten by FML. The registries are ready.
        }
        // Forge fills the block state caches when a game bakes its registries, not while bootstrapping.
        for (Block block : BuiltInRegistries.BLOCK) {
            block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        }
    }
}
