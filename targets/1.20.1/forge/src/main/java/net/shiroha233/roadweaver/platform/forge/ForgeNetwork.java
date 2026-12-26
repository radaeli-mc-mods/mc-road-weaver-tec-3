package net.shiroha233.roadweaver.platform.forge;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.shiroha233.roadweaver.network.CustomPacketPayload;
import net.shiroha233.roadweaver.network.PayloadRegistration;
import net.shiroha233.roadweaver.network.RoadWeaverPayload;
import net.shiroha233.roadweaver.network.StreamCodec;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** One channel per packet, named like the packet id of the other loaders and versions. */
final class ForgeNetwork {
    private static final String PROTOCOL = "1";
    private static final Map<ResourceLocation, SimpleChannel> CHANNELS = new ConcurrentHashMap<>();

    /** The channel already identifies the packet, so every channel carries this single message type. */
    private record Message(RoadWeaverPayload payload) {
    }

    private ForgeNetwork() {}

    static void register() {
        PayloadRegistration.register(new PayloadRegistration.Registrar() {
            @Override
            public <T extends RoadWeaverPayload> void toServer(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               BiConsumer<ServerPlayer, T> handler) {
                channel(type, codec, NetworkDirection.PLAY_TO_SERVER, (context, payload) -> {
                    ServerPlayer player = context.getSender();
                    if (player != null) handler.accept(player, payload);
                });
            }

            @Override
            public <T extends RoadWeaverPayload> void toClient(CustomPacketPayload.Type<T> type,
                                                               StreamCodec<FriendlyByteBuf, T> codec,
                                                               Consumer<T> handler) {
                channel(type, codec, NetworkDirection.PLAY_TO_CLIENT, (context, payload) -> handler.accept(payload));
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static <T extends RoadWeaverPayload> void channel(CustomPacketPayload.Type<T> type,
                                                              StreamCodec<FriendlyByteBuf, T> codec,
                                                              NetworkDirection direction,
                                                              BiConsumer<NetworkEvent.Context, T> handler) {
        SimpleChannel channel = NetworkRegistry.newSimpleChannel(type.id(), () -> PROTOCOL,
                PROTOCOL::equals, PROTOCOL::equals);
        channel.registerMessage(0, Message.class,
                (message, buffer) -> codec.encode(buffer, (T) message.payload()),
                buffer -> new Message(codec.decode(buffer)),
                (message, supplier) -> {
                    NetworkEvent.Context context = supplier.get();
                    context.enqueueWork(() -> handler.accept(context, (T) message.payload()));
                    context.setPacketHandled(true);
                },
                Optional.of(direction));
        CHANNELS.put(type.id(), channel);
    }

    private static SimpleChannel channelOf(RoadWeaverPayload payload) {
        SimpleChannel channel = CHANNELS.get(payload.type().id());
        if (channel == null) throw new IllegalStateException("Unregistered payload: " + payload.type().id());
        return channel;
    }

    static void sendToPlayer(ServerPlayer player, RoadWeaverPayload payload) {
        channelOf(payload).send(PacketDistributor.PLAYER.with(() -> player), new Message(payload));
    }

    static void sendToServer(RoadWeaverPayload payload) {
        channelOf(payload).sendToServer(new Message(payload));
    }
}
