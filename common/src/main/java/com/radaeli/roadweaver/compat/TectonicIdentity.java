package com.radaeli.roadweaver.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.architectury.platform.Platform;
import java.lang.reflect.Field;
import java.util.TreeSet;

/** Optional integration: no Tectonic types are linked when the mod is absent. */
public final class TectonicIdentity {
    public static final int ADAPTER_VERSION = 1;
    private TectonicIdentity() {}

    public static String capture() {
        var mod = Platform.getOptionalMod("tectonic");
        if (mod.isEmpty()) return "tectonic:absent|adapter=" + ADAPTER_VERSION;
        try {
            Class<?> tectonic = Class.forName("dev.worldgen.tectonic.Tectonic");
            Object holder = tectonic.getField("CONFIG").get(null);
            Object state = holder.getClass().getMethod("getState").invoke(holder);
            return "tectonic:" + mod.get().getVersion() + "|adapter=" + ADAPTER_VERSION
                    + "|" + canonicalize(encode(state));
        } catch (ReflectiveOperationException | LinkageError failure) {
            // An unknown config ABI must not reuse caches from another session.
            throw new IllegalStateException("Cannot fingerprint the installed Tectonic configuration", failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static JsonElement encode(Object state) throws ReflectiveOperationException {
        Field field = state.getClass().getField("CODEC");
        Codec<Object> codec = (Codec<Object>) field.get(null);
        return codec.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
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
