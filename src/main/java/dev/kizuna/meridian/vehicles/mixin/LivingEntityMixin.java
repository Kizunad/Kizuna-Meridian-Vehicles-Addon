package dev.kizuna.meridian.vehicles.mixin;

import dev.kizuna.meridian.vehicles.Carried;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 站在开动的车船上不迈步。 */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @ModifyArg(method = "calculateEntityAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;updateWalkAnimation(F)V"))
    private float meridian$ownStride(float distance) {
        var self = (LivingEntity) (Object) this;
        Vec3 moved = new Vec3(self.getX() - self.xo, 0, self.getZ() - self.zo);
        return Math.min(distance, (float) Carried.stride(self, moved));
    }
}
