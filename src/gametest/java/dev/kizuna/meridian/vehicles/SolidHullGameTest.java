package dev.kizuna.meridian.vehicles;

import static dev.kizuna.meridian.vehicles.WatercraftGameTest.check;

import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 车船是实的：走不进去，甲板站得住、带着人走，撞上来会把人推开，两条船不叠在一起。 */
public final class SolidHullGameTest {
    private static final Vec3 DRY = new Vec3(12, 1, 12);
    private static final Vec3 AFLOAT = new Vec3(12, 4.7, 6);
    private static final int SETTLE = 20;
    private static final double STRIDE = 0.2;

    /** 没有主意的活物，只受推和重力。 */
    private static Mob idler(GameTestHelper test, Vec3 at) {
        Mob mob = EntityTypes.COW.create(test.getLevel(), EntitySpawnReason.COMMAND);
        mob.setPersistenceRequired();
        mob.snapTo(at, 0, 0);
        test.getLevel().addFreshEntity(mob);
        mob.removeFreeWill();
        return mob;
    }

    /** 原版按这个判断人站不站得直，站不直就趴下。 */
    private static boolean fits(LivingEntity body) {
        return body.level().noCollision(body, body.getBoundingBox().deflate(1.0e-7));
    }

    /** 从车船旁边 from 朝中心直走三格，走到哪停；都是模型坐标。 */
    private static Vec3 walkIn(GameTestHelper test, Rig rig, Vec3 from) {
        Vec3 start = rig.position().add(VehiclePack.toWorld(from, rig.getYRot()));
        Mob walker = idler(test, start);
        Vec3 step = VehiclePack.toWorld(from.multiply(-1, 0, -1).normalize().scale(STRIDE), rig.getYRot());
        for (int i = 0; i < 3 / STRIDE; i++) {
            walker.move(MoverType.SELF, step);
        }
        check(test, fits(walker), "停在车船边上，却算卡在里面");
        Vec3 stopped = VehiclePack.toLocal(walker.position().subtract(rig.position()), rig.getYRot());
        walker.discard();
        return stopped;
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void nobodyWalksThroughTheCrossbow(GameTestHelper test) {
        Yard.floor(test);
        BedCrossbow crossbow = Yard.spawn(test, "bed_crossbow", BedCrossbow.class, DRY);
        test.runAfterDelay(2, () -> {
            for (float yaw : new float[] {0, 45, 200}) {
                crossbow.place(yaw);
                Vec3 stopped = walkIn(test, crossbow, new Vec3(3, 0, 0));
                // 架子半宽 0.93，牛半宽 0.45；斜着时牛的方角先碰到，停得远一点。
                check(test, stopped.x > 1.2 && stopped.x < 1.75, "朝 " + yaw + " 时停在 " + stopped);
            }
            Vec3 past = walkIn(test, crossbow, new Vec3(3, 0, 3.5));
            check(test, past.horizontalDistance() < 4.7, "弩前的空地不该挡人：" + past);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void besideTheBoatIsFree(GameTestHelper test) {
        Yard.floor(test);
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, DRY);
        boat.setYRot(45);
        test.runAfterDelay(2, () -> {
            // 斜着的船，外框的角上是空的。
            Vec3 corner = boat.position().add(1.7, 0.2, 1.7);
            check(test, boat.getBoundingBox().contains(corner), "这一点该在外框里");
            AABB body = AABB.ofSize(corner, 0.6, 0.3, 0.6);
            check(test, boat.level().noCollision(null, body), "船外的空地挡了人");
            AABB deck = AABB.ofSize(boat.position().add(0, 0.3, 0), 0.6, 0.3, 0.6);
            check(test, !boat.level().noCollision(null, deck), "船身没有挡人");
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 200)
    public void raftCarriesWhoeverStandsOnIt(GameTestHelper test) {
        Yard.pool(test, 2, 4);
        Watercraft raft = Yard.spawn(test, "raft", Watercraft.class, AFLOAT);
        ServerPlayer player = Yard.join(test, AFLOAT);
        player.startRiding(raft);
        Mob[] rider = new Mob[1];
        Vec3[] from = new Vec3[2];
        test.runAfterDelay(SETTLE, () -> rider[0] = idler(test, raft.position().add(0, 0.6, -0.9)));
        test.runAfterDelay(SETTLE * 2, () -> {
            from[0] = raft.position();
            from[1] = rider[0].position().subtract(raft.position());
            check(test, rider[0].onGround() && from[1].y > 0.2, "甲板上站不住：" + from[1]);
            player.setLastClientInput(Yard.AHEAD);
        });
        test.runAfterDelay(SETTLE * 6, () -> {
            double gone = raft.position().distanceTo(from[0]);
            double slipped = rider[0].position().subtract(raft.position()).distanceTo(from[1]);
            Yard.leave(player);
            check(test, gone > 4, "筏子没走远：" + gone);
            check(test, slipped < 0.3, "站在筏上的没跟着走，差了 " + slipped);
            float stride = rider[0].walkAnimation.speed();
            check(test, stride < 0.1, "站着没动，腿在迈步：" + stride);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 200)
    public void bowPushesASwimmerAhead(GameTestHelper test) {
        Yard.pool(test, 3, 4);
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, AFLOAT);
        ServerPlayer player = Yard.join(test, AFLOAT);
        player.startRiding(boat);
        LivingEntity[] swimmer = new LivingEntity[1];
        double[] ahead = new double[1];
        test.runAfterDelay(SETTLE, () -> {
            swimmer[0] = idler(test, boat.position().add(0, 0.2, 4));
            // 泅水的人浮着；牛没了主意只会往下沉，沉到船底下就不算撞上了。
            swimmer[0].setNoGravity(true);
            ahead[0] = swimmer[0].getZ();
            player.setLastClientInput(Yard.AHEAD);
        });
        test.runAfterDelay(SETTLE + 80, () -> {
            check(test, fits(swimmer[0]), "推开以后还有一截卡在船里");
            Vec3 now = swimmer[0].position().subtract(boat.position());
            Yard.leave(player);
            check(test, boat.getZ() > ahead[0] - 2, "船没划到人那里");
            check(test, Math.abs(now.x) > 0.9 || now.z > 2.9, "船从人身上穿过去了：" + now);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 200)
    public void twoBoatsNeverOverlap(GameTestHelper test) {
        Yard.pool(test, 3, 4);
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, AFLOAT);
        Watercraft raft = Yard.spawn(test, "raft", Watercraft.class, AFLOAT.add(0, 0, 8));
        ServerPlayer player = Yard.join(test, AFLOAT);
        player.startRiding(boat);
        test.runAfterDelay(SETTLE, () -> player.setLastClientInput(Yard.AHEAD));
        test.runAfterDelay(SETTLE + 120, () -> {
            double gap = raft.getZ() - boat.getZ();
            Yard.leave(player);
            check(test, gap > 5.6 && gap < 6.6, "渔船应当顶在竹筏后头，两船中心隔 " + gap);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void leavingMidStreamStandsOnDeck(GameTestHelper test) {
        Yard.pool(test, 3, 4);
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, AFLOAT.add(0, 0, 6));
        test.runAfterDelay(SETTLE, () -> {
            Mob rider = idler(test, boat.position().add(0, 1, 0));
            check(test, rider.startRiding(boat), "上不了船");
            boat.positionRider(rider);
            rider.stopRiding();
            Vec3 at = rider.position().subtract(boat.position());
            check(test, at.y > 0.4 && at.y < 1.2 && at.horizontalDistance() < 2.6, "下船没落在甲板上：" + at);
            test.runAfterDelay(SETTLE, () -> {
                double height = rider.getY() - boat.getY();
                check(test, height > 0.4, "从甲板上漏下去了：" + height);
                test.succeed();
            });
        });
    }
}
