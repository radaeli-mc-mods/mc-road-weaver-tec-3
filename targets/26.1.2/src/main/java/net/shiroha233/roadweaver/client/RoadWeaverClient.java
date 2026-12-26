package net.shiroha233.roadweaver.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.shiroha233.roadweaver.client.debug.RawPathDebugOverlay;
import net.shiroha233.roadweaver.client.map.ClientMapAccessGuard;
import net.shiroha233.roadweaver.client.map.RoadMapScreen;
import net.shiroha233.roadweaver.client.map.data.ClientMapNotes;
import net.shiroha233.roadweaver.client.map.data.MapDataStorage;
import net.shiroha233.roadweaver.client.map.data.MapSnapshotCache;
import net.shiroha233.roadweaver.client.map.tile.ClientMapTileTextureCache;
import org.lwjgl.glfw.GLFW;

/** Client lifecycle and key bindings. Each loader registers the keys and forwards its events here. */
public final class RoadWeaverClient {
    /** Translated as key.category.roadweaver.main. */
    public static final KeyMapping.Category KEY_CATEGORY = new KeyMapping.Category(
            Identifier.fromNamespaceAndPath("roadweaver", "main"));

    public static final KeyMapping OPEN_MAP = key("key.roadweaver.open_map", GLFW.GLFW_KEY_H);
    public static final KeyMapping DEBUG_RAW_PATHS = key("key.roadweaver.debug_raw_paths", GLFW.GLFW_KEY_F9);

    private RoadWeaverClient() {}

    private static KeyMapping key(String name, int keyCode) {
        return new KeyMapping(name, InputConstants.Type.KEYSYM, keyCode, KEY_CATEGORY);
    }

    public static String openMapKeyText() {
        return OPEN_MAP.getTranslatedKeyMessage().getString();
    }

    public static void onWorldJoin(Minecraft client) {
        RawPathDebugOverlay.reset();
        ClientMapAccessGuard.reset();
        MapSnapshotCache.setCurrentWorldId(MapDataStorage.getWorldId());
        MapSnapshotCache.clearNow();
        ClientMapTileTextureCache.clear(client);
        ClientMapNotes.onWorldJoin();
    }

    public static void onWorldLeave(Minecraft client) {
        RawPathDebugOverlay.reset();
        ClientMapAccessGuard.reset();
        MapSnapshotCache.clearNow();
        MapSnapshotCache.setCurrentWorldId(null);
        ClientMapTileTextureCache.clear(client);
        ClientMapNotes.onWorldLeave();
    }

    public static void onClientTick(Minecraft client) {
        if (client.player == null) return;
        if (client.screen == null) {
            while (DEBUG_RAW_PATHS.consumeClick()) RawPathDebugOverlay.toggle(client);
        }
        RawPathDebugOverlay.tick(client);
        if (client.screen instanceof RoadMapScreen) return;
        while (OPEN_MAP.consumeClick()) {
            if (ClientMapAccessGuard.canOpen(client)) client.setScreen(new RoadMapScreen());
        }
    }
}
