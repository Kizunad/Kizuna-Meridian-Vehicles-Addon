package dev.kizuna.meridian.vehicles.clienttest;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 实拍的固定机位；没架的时候镜头跟着人走。 */
public final class Tripod {
    private static Vec3 at;
    private static Vec3 target;

    private Tripod() { }

    static void stand(Vec3 position, Vec3 lookedAt) {
        at = position;
        target = lookedAt;
    }

    static void fold() {
        at = null;
    }

    public static boolean standing() {
        return at != null;
    }

    public static Vec3 at() {
        return at;
    }

    public static float yaw() {
        Vec3 way = target.subtract(at);
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    public static float pitch() {
        Vec3 way = target.subtract(at);
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }
}
