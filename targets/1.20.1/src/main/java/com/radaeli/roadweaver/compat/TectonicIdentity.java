package com.radaeli.roadweaver.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.shiroha233.roadweaver.platform.PlatformServices;
import java.lang.reflect.Field;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Optional integration: no Tectonic types are linked when the mod is absent. */
public final class TectonicIdentity {
    public static final int ADAPTER_VERSION = 1;
    private static final Logger LOGGER = LoggerFactory.getLogger("RoadWeaver/Tectonic");
    private static final String SESSION = UUID.randomUUID().toString();

    private TectonicIdentity() {}

    public static String capture() {
        var mod = PlatformServices.get().findMod("tectonic");
        if (mod.isEmpty()) return "tectonic:absent|adapter=" + ADAPTER_VERSION;
        try {
            // Tectonic 3.0.17, the version for Minecraft 1.20.1, keeps the effective settings in its config handler.
            Class<?> handler = Class.forName("dev.worldgen.tectonic.config.ConfigHandler");
            Object state = handler.getMethod("getState").invoke(null);
            if (state == null) throw new NoSuchFieldException("Tectonic has not loaded its configuration");
            return "tectonic:" + mod.get().version() + "|adapter=" + ADAPTER_VERSION
                    + "|" + canonicalize(encode(state));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            // Without the effective settings, caches from another session may describe different terrain.
            LOGGER.warn("Cannot read the installed Tectonic configuration; terrain caches will not be reused", failure);
            return "tectonic:" + mod.get().version() + "|adapter=" + ADAPTER_VERSION + "|unknown=" + SESSION;
        }
    }

    @SuppressWarnings("unchecked")
    private static JsonElement encode(Object state) throws ReflectiveOperationException {
        Field field = state.getClass().getField("CODEC");
        Codec<Object> codec = (Codec<Object>) field.get(null);
        return codec.encodeStart(JsonOps.INSTANCE, state).getOrThrow(false, message -> LOGGER.warn("Cannot encode the Tectonic configuration: {}", message));
    }

    public static JsonElement canonicalize(JsonElement value) {
        if (value.isJsonObject()) {
            JsonObject sorted = new JsonObject();
            for (String key : new TreeSet<>(value.getAsJsonObject().keySet())) {
                sorted.add(key, canonicalize(value.getAsJsonObject().get(key)));
            }
            return sorted;
        }
        if (value.isJsonArray()) {
            JsonArray array = new JsonArray();
            value.getAsJsonArray().forEach(element -> array.add(canonicalize(element)));
            return array;
        }
        return value.deepCopy();
    }
}
