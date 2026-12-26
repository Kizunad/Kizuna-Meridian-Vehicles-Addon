package dev.kizuna.meridian.vehicles.mixin.client;

import dev.kizuna.meridian.vehicles.CrewOrders;
import dev.kizuna.meridian.vehicles.client.CrewControls;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 手被车船占着时，左右键归车船管，不挥手、不挖、不用东西。 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Shadow
    public LocalPlayer player;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void meridian$holdAttack(CallbackInfoReturnable<Boolean> result) {
        if (player != null && CrewOrders.busy(player)) {
            CrewControls.tapAttack();
            result.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void meridian$holdDigging(boolean down, CallbackInfo info) {
        if (player != null && CrewOrders.busy(player)) {
            info.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void meridian$holdUse(CallbackInfo info) {
        if (player != null && CrewOrders.busy(player)) {
            CrewControls.tapUse();
            info.cancel();
        }
    }
}
