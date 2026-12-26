package net.shiroha233.roadweaver.network;

import net.minecraft.resources.ResourceLocation;

/** Stand-in for the vanilla packet payload interface, which Minecraft 1.20.1 does not have. */
public interface CustomPacketPayload {
    Type<? extends CustomPacketPayload> type();

    record Type<T extends CustomPacketPayload>(ResourceLocation id) {
    }
}
