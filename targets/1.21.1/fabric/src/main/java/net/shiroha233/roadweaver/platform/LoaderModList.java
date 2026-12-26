package net.shiroha233.roadweaver.platform;

import net.fabricmc.loader.api.FabricLoader;

/** Mod lookup that is safe while mixins are being applied, before any game class is loaded. */
public final class LoaderModList {
    private LoaderModList() {}

    public static boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }
}
