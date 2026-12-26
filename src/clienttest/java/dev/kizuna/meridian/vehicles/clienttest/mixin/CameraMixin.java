package dev.kizuna.meridian.vehicles.clienttest.mixin;

import dev.kizuna.meridian.vehicles.clienttest.Tripod;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 架了三脚架就从那里拍，人照样看自己的准星。 */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void meridian$fromTripod(float partial, CallbackInfo info) {
        if (Tripod.standing()) {
            setRotation(Tripod.yaw(), Tripod.pitch());
            setPosition(Tripod.at());
        }
    }
}
