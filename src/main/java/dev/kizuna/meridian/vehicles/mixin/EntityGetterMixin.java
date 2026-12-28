package dev.kizuna.meridian.vehicles.mixin;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.kizuna.meridian.vehicles.Rig;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 撞到车船时按船身的形状算，不按外面的大框；别的实体照旧。 */
@Mixin(EntityGetter.class)
interface EntityGetterMixin {
    @WrapOperation(method = "getEntityCollisions", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/ImmutableList$Builder;add(Ljava/lang/Object;)Lcom/google/common/collect/ImmutableList$Builder;"))
    private ImmutableList.Builder<VoxelShape> meridian$solidHull(ImmutableList.Builder<VoxelShape> shapes, Object box,
            Operation<ImmutableList.Builder<VoxelShape>> original, @Local(argsOnly = true) Entity visitor,
            @Local(argsOnly = true) AABB area, @Local(name = "entity") Entity entity) {
        if (entity instanceof Rig rig) {
            List<VoxelShape> hull = rig.solids(area, visitor);
            return shapes.addAll(hull);
        }
        return original.call(shapes, box);
    }
}
