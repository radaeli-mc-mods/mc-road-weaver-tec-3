package net.shiroha233.roadweaver.platform;

import net.neoforged.fml.loading.LoadingModList;

/** Mod lookup that is safe while mixins are being applied, before any game class is loaded. */
public final class LoaderModList {
    private LoaderModList() {}

    public static boolean isModLoaded(String modId) {
        return LoadingModList.get().getModFileById(modId) != null;
    }
}
