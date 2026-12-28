package dev.kizuna.meridian.vehicles;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 客户端：车船先走、人后走的那一刻，原版会把带过去的这段当成早就在那儿，画出来一顿一顿；这里补成连着的。 */
public final class Carried {
    private static final double STILL = 1.0e-3;
    private static final double NEAR = 0.2;
    private static final List<Move> MOVES = new ArrayList<>();

    private record Move(LivingEntity body, Vec3 step, int tick) { }

    private Carried() { }

    static void note(LivingEntity body, Vec3 step) {
        MOVES.add(new Move(body, step, body.tickCount));
    }

    /** 所有实体都走完以后调一次。 */
    public static void smooth() {
        MOVES.stream().filter(move -> move.body.tickCount != move.tick).forEach(move -> {
            LivingEntity body = move.body;
            body.xo -= move.step.x;
            body.yo -= move.step.y;
            body.zo -= move.step.z;
            body.xOld -= move.step.x;
            body.yOld -= move.step.y;
            body.zOld -= move.step.z;
        });
        MOVES.clear();
    }

    /** 走路动作按人自己走的算，船带着走的不算。moved 是这一刻实际挪了多少。 */
    public static double stride(LivingEntity body, Vec3 moved) {
        double whole = moved.horizontalDistance();
        if (whole < STILL || body.isPassenger()) {
            return whole;
        }
        return body.level().getEntitiesOfClass(Rig.class, body.getBoundingBox().inflate(NEAR)).stream()
                .mapToDouble(rig -> moved.subtract(rig.bulk().drift(body)).horizontalDistance())
                .reduce(whole, Math::min);
    }
}
