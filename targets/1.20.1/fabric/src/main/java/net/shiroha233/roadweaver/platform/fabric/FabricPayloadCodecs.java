package net.shiroha233.roadweaver.platform.fabric;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.shiroha233.roadweaver.network.CustomPacketPayload;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.network.StreamCodec;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Minecraft 1.20.1 sends raw buffers, so the codec of every packet is kept here for the sending side. */
final class FabricPayloadCodecs {
    private static final Map<ResourceLocation, StreamCodec<FriendlyByteBuf, ? extends RoadWeaverPayload>> CODECS =
            new ConcurrentHashMap<>();

    private FabricPayloadCodecs() {}

    static <T extends RoadWeaverPayload> void register(CustomPacketPayload.Type<T> type,
                                                       StreamCodec<FriendlyByteBuf, T> codec) {
        CODECS.put(type.id(), codec);
    }

    @SuppressWarnings("unchecked")
    static FriendlyByteBuf encode(RoadWeaverPayload payload) {
        ResourceLocation id = payload.type().id();
        var codec = (StreamCodec<FriendlyByteBuf, RoadWeaverPayload>) CODECS.get(id);
        if (codec == null) throw new IllegalStateException("Unregistered payload: " + id);
        FriendlyByteBuf buffer = PacketByteBufs.create();
        codec.encode(buffer, payload);
        return buffer;
    }
}
