package dev.kizuna.meridian.vehicles.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.kizuna.meridian.vehicles.Rig;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 准星和弹丸碰到车船时按分块算，不按外面的大框；别的实体照旧。 */
@Mixin(ProjectileUtil.class)
abstract class ProjectileUtilMixin {
    private static final String CLIP =
            "Lnet/minecraft/world/phys/AABB;clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Optional;";

    // 三个方法里循环到的那个实体，参数表不同，都按局部变量名取。
    @WrapOperation(method = {
            "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;",
            "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;",
            "getManyEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;FLnet/minecraft/world/level/ClipContext$Block;Z)Ljava/util/Collection;"
    }, at = @At(value = "INVOKE", target = CLIP))
    private static Optional<Vec3> meridian$clipHull(AABB box, Vec3 from, Vec3 to, Operation<Optional<Vec3>> original,
                                                     @Local(name = "entity") Entity entity) {
        if (entity instanceof Rig rig) {
            // 传进来的箱子已经按弹丸粗细放大过，放大多少从宽度差里读回来。
            double margin = Math.max(0, (box.getXsize() - entity.getBoundingBox().getXsize()) / 2);
            return rig.clipHull(from, to, margin);
        }
        return original.call(box, from, to);
    }
}
