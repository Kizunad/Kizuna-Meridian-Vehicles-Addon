package dev.kizuna.meridian.vehicles;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 车船实实在在的那一身：人和别的船穿不过去，甲板站得住；动起来带着甲板上的人走，把挡在前面的人推开。 */
final class Bulk {
    /** 挨着不算碰到，差这么一点。 */
    private static final double TOUCH = 1.0e-7;
    private static final double SKIN = 1.0e-3;
    private static final double FOOTING = 0.1;
    /** 在甲板上跳起来，离板这么高以内还算在船上。 */
    private static final double HOP = 1.3;
    private static final double AROUND = 0.3;
    /** 比脚下高出这么多的（桅杆）不是落脚的地方。 */
    private static final double FOOTHOLD = 1.2;
    private static final int SHOVES = 3;

    private final Rig rig;
    private List<Slab> slabs = List.of();
    private List<AABB> strips = List.of();
    /** 上一刻的位置和朝向，动没动、动了多少从这里量。 */
    private Vec3 lastAt;
    private float lastYaw;
    /** 再上一刻的。 */
    private Vec3 priorAt;
    private float priorYaw;
    private List<Slab> lastSlabs = List.of();
    private List<AABB> lastStrips = List.of();

    Bulk(Rig rig) {
        this.rig = rig;
    }

    private void shape() {
        List<Slab> now = rig.slabs(rig.getYRot());
        if (!now.equals(slabs)) {
            slabs = now;
            strips = cut(now);
        }
    }

    private static List<AABB> cut(List<Slab> slabs) {
        return slabs.stream().flatMap(slab -> slab.strips().stream()).toList();
    }

    /** 挪到 at、转到 yaw，会不会撞进别的车船。已经卡在一起的那件不算，不然两边谁都动不了。 */
    boolean clear(Vec3 at, float yaw) {
        shape();
        boolean here = at.equals(rig.position()) && yaw == rig.getYRot();
        List<AABB> there = yaw == rig.getYRot() ? strips : cut(rig.slabs(yaw));
        AABB around = rig.getBoundingBox().minmax(rig.getBoundingBox().move(at.subtract(rig.position())))
                .inflate(AROUND);
        return rig.level().getEntitiesOfClass(Rig.class, around, other -> other != rig).stream()
                .allMatch(other -> !other.bulk().meets(there, at)
                        || !here && other.bulk().meets(strips, rig.position()));
    }

    /** others 摆在 at，碰不碰得到这一身。 */
    private boolean meets(List<AABB> others, Vec3 at) {
        shape();
        Vec3 gap = at.subtract(rig.position());
        AABB bounds = rig.getBoundingBox().move(rig.position().scale(-1)).inflate(AROUND);
        return others.stream().map(strip -> strip.move(gap)).filter(bounds::intersects)
                .anyMatch(strip -> strips.stream().anyMatch(strip::intersects));
    }

    /** area 里碰得到的那几条，世界坐标。 */
    List<AABB> within(AABB area, Entity visitor) {
        shape();
        Vec3 at = rig.position();
        AABB reach = area.move(at.scale(-1));
        // 玩家在自己那边已经撞过一遍；服务端的船比他看到的走得靠前，再撞一遍会把人拉回去，只留脚下托着的。
        double ceiling = visitor instanceof ServerPlayer ? visitor.getY() - at.y + SKIN : Double.POSITIVE_INFINITY;
        return strips.stream().filter(strip -> strip.maxY <= ceiling && strip.intersects(reach))
                .map(strip -> strip.move(at)).toList();
    }

    /** box 里落得了脚的板，最高的那块有多高；没有就是 box 的底。 */
    double top(AABB box) {
        shape();
        AABB local = box.move(rig.position().scale(-1));
        double top = strips.stream().filter(local::intersects).mapToDouble(strip -> strip.maxY)
                .filter(height -> height < local.minY + FOOTHOLD).max().orElse(local.minY);
        return top + rig.getY();
    }

    /** 每刻最后调一次。 */
    void settle() {
        shape();
        Vec3 from = lastAt;
        float before = lastYaw;
        List<AABB> old = lastStrips;
        boolean still = rig.position().equals(from) && slabs == lastSlabs;
        priorAt = from;
        priorYaw = before;
        lastAt = rig.position();
        lastYaw = rig.getYRot();
        lastSlabs = slabs;
        lastStrips = strips;
        if (from == null || still) {
            return;
        }
        AABB around = rig.getBoundingBox().inflate(AROUND).expandTowards(0, HOP, 0);
        for (LivingEntity body : rig.level().getEntitiesOfClass(LivingEntity.class, around, this::movable)) {
            if (aboard(body, body.getBoundingBox().move(from.scale(-1)), old)) {
                Vec3 local = VehiclePack.toLocal(body.position().subtract(from), before);
                shift(body, lastAt.add(VehiclePack.toWorld(local, lastYaw)).subtract(body.position()));
            }
            shove(body);
        }
    }

    /** 归这一边管位置、又没骑着东西的活物。 */
    private boolean movable(LivingEntity body) {
        return body.isLocalInstanceAuthoritative() && !body.isPassenger() && !body.noPhysics && body.isAlive()
                && !body.isSpectator() && body.isPushable();
    }

    private static boolean aboard(LivingEntity body, AABB box, List<AABB> strips) {
        boolean hopping = !body.onGround() && body instanceof Player player && !player.getAbilities().flying;
        double gap = hopping ? HOP : FOOTING;
        AABB under = new AABB(box.minX, box.minY - gap, box.minZ, box.maxX, box.minY + SKIN, box.maxZ);
        return strips.stream().anyMatch(strip -> strip.maxY <= box.minY + SKIN && strip.intersects(under));
    }

    /** 推到一点不剩：留一丝重叠，原版就当人卡在里面，让人趴下。 */
    private void shove(LivingEntity body) {
        for (int i = 0; i < SHOVES; i++) {
            AABB box = body.getBoundingBox().deflate(TOUCH).move(lastAt.scale(-1));
            if (strips.stream().noneMatch(box::intersects)) {
                return;
            }
            Slab hit = slabs.stream().filter(slab -> slab.strips().stream().anyMatch(box::intersects))
                    .findFirst().orElseThrow();
            double lift = hit.top() - box.minY;
            Vec3 out = lift < FOOTING ? new Vec3(0, lift, 0) : hit.wayOut(box);
            if (!shift(body, out.add(out.normalize().scale(TOUCH)))) {
                return;
            }
        }
    }

    /** 站在甲板上的 body 这一刻被船带着走了多少；没站在上面就是零。 */
    Vec3 drift(LivingEntity body) {
        if (lastAt == null || priorAt == null
                || !aboard(body, body.getBoundingBox().move(lastAt.scale(-1)), lastStrips)) {
            return Vec3.ZERO;
        }
        Vec3 local = VehiclePack.toLocal(body.position().subtract(lastAt), lastYaw);
        return body.position().subtract(priorAt.add(VehiclePack.toWorld(local, priorYaw)));
    }

    /** 前面是墙就不动。 */
    private static boolean shift(LivingEntity body, Vec3 step) {
        AABB there = body.getBoundingBox().move(step).deflate(SKIN);
        if (!body.level().noBlockCollision(body, there)) {
            return false;
        }
        body.setPos(body.position().add(step));
        if (body.level().isClientSide()) {
            Carried.note(body, step);
        }
        return true;
    }
}
