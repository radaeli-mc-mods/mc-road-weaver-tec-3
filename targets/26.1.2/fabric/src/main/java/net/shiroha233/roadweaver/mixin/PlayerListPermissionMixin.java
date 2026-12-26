package net.shiroha233.roadweaver.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.shiroha233.roadweaver.network.MapNetwork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.UUID;

@Mixin(PlayerList.class)
public abstract class PlayerListPermissionMixin {
    @Shadow
    public abstract ServerPlayer getPlayer(UUID playerId);

    @Inject(method = "op(Lnet/minecraft/server/players/NameAndId;Ljava/util/Optional;Ljava/util/Optional;)V",
            at = @At("TAIL"))
    private void roadweaver$syncMapAccessOnOp(NameAndId profile, Optional<LevelBasedPermissionSet> permissions,
                                             Optional<Boolean> canBypassPlayerLimit, CallbackInfo ci) {
        sync(profile);
    }

    @Inject(method = "deop", at = @At("TAIL"))
    private void roadweaver$syncMapAccessOnDeop(NameAndId profile, CallbackInfo ci) {
        sync(profile);
    }

    private void sync(NameAndId profile) {
        if (profile == null || profile.id() == null) {
            return;
        }
        ServerPlayer player = getPlayer(profile.id());
        if (player != null) {
            MapNetwork.syncMapAccess(player);
        }
    }
}
