package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 拿在手里的车船：对着水面或平地用，朝人面对的方向放下。 */
public final class VehicleItem extends Item {
    private static final double LIFT = 0.05;
    private final Supplier<EntityType<? extends Rig>> type;

    VehicleItem(Supplier<EntityType<? extends Rig>> type, Properties properties) {
        super(properties);
        this.type = type;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        Rig rig = type.get().create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (rig == null) {
            return InteractionResult.FAIL;
        }
        String refusal = settle(rig, hit, player.getYRot());
        if (refusal != null) {
            if (player instanceof ServerPlayer placer) {
                placer.sendOverlayMessage(Component.translatable("message.meridian_vehicles." + refusal));
            }
            return InteractionResult.FAIL;
        }
        level.addFreshEntity(rig);
        player.getItemInHand(hand).consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** 摆到点中的地方；放不下时说出原因，放下了返回空。 */
    private static String settle(Rig rig, BlockHitResult hit, float yaw) {
        Vec3 at = hit.getLocation();
        rig.setPos(at);
        if (rig instanceof Watercraft craft) {
            if (rig.level().getFluidState(hit.getBlockPos()).isEmpty()) {
                return "needs_water";
            }
            rig.setYRot(yaw);
            Vec3 floating = at.subtract(0, rig.pack().waterline(), 0);
            rig.setPos(floating);
            return craft.fits(floating, yaw) ? null : "no_room";
        }
        if (hit.getDirection() != Direction.UP) {
            return "needs_ground";
        }
        ((BedCrossbow) rig).place(yaw);
        for (var part : rig.pack().hull()) {
            AABB box = VehiclePack.turned(part.box(), yaw).move(at).setMinY(at.y + LIFT);
            if (!rig.level().noCollision(rig, box)) {
                return "no_room";
            }
        }
        return null;
    }
}
