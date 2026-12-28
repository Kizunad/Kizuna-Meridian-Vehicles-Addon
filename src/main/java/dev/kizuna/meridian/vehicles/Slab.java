package dev.kizuna.meridian.vehicles;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 船身上的一块，已经摆到眼下的朝向；center 从车船的位置量起。原版只认正着的箱子，斜放的切成一条条的来凑。 */
record Slab(Vec3 center, Vec3 half, float yaw) {
    private static final double STRIP = 0.125;
    private static final double PARALLEL = 1.0e-6;
    private static final int QUARTER_TURN = 90;

    double top() {
        return center.y + half.y;
    }

    /** 顺着世界的 Z 轴切，每条取中线上的宽度，斜边两头各差半条。 */
    List<AABB> strips() {
        AABB bounds = VehiclePack.turned(new AABB(half.scale(-1), half), yaw).move(center);
        if (yaw % QUARTER_TURN == 0) {
            return List.of(bounds);
        }
        int count = (int) Math.ceil(bounds.getZsize() / STRIP);
        double step = bounds.getZsize() / count;
        List<AABB> strips = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double front = bounds.minZ + step * i;
            double[] span = across(front + step / 2 - center.z);
            if (span[0] < span[1]) {
                strips.add(new AABB(center.x + span[0], bounds.minY, front,
                        center.x + span[1], bounds.maxY, front + step));
            }
        }
        return strips;
    }

    /** 离中心 dz 的那条线从哪进、从哪出；没碰着时两头是反的。 */
    private double[] across(double dz) {
        Vec3 right = VehiclePack.toLocal(new Vec3(1, 0, 0), yaw);
        Vec3 ahead = VehiclePack.toLocal(new Vec3(0, 0, dz), yaw);
        double[] span = {Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY};
        narrow(span, right.x, ahead.x, half.x);
        narrow(span, right.z, ahead.z, half.z);
        return span;
    }

    /** 只留 |slope·x + offset| 不超过 reach 的那一段。 */
    private static void narrow(double[] span, double slope, double offset, double reach) {
        if (Math.abs(slope) < PARALLEL) {
            if (Math.abs(offset) > reach) {
                span[1] = Double.NEGATIVE_INFINITY;
            }
            return;
        }
        double one = (reach - offset) / slope;
        double other = (-reach - offset) / slope;
        span[0] = Math.max(span[0], Math.min(one, other));
        span[1] = Math.min(span[1], Math.max(one, other));
    }

    /** 让 body 从这块里平着退出来的最短一步；没碰着就是零。body 也从车船的位置量起，按它在船身两个方向上的影子算，斜着时再让出锯齿的一截。 */
    Vec3 wayOut(AABB body) {
        if (body.maxY <= center.y - half.y || body.minY >= center.y + half.y) {
            return Vec3.ZERO;
        }
        Vec3 at = VehiclePack.toLocal(body.getCenter().subtract(center), yaw);
        double turn = Math.toRadians(yaw);
        double shadow = Math.abs(Math.cos(turn)) + Math.abs(Math.sin(turn));
        double width = body.getXsize() / 2 * shadow + (yaw % QUARTER_TURN == 0 ? 0 : STRIP / 2);
        double aside = half.x + width - Math.abs(at.x);
        double along = half.z + width - Math.abs(at.z);
        if (aside <= 0 || along <= 0) {
            return Vec3.ZERO;
        }
        Vec3 step = aside < along ? new Vec3(Math.copySign(aside, at.x), 0, 0)
                : new Vec3(0, 0, Math.copySign(along, at.z));
        return VehiclePack.toWorld(step, yaw);
    }
}
