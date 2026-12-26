package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 床弩绞得满、装得上、射得穿；没弄好时不发；左右转有限度；存档不丢弦。 */
public final class BedCrossbowGameTest {
    private static final Vec3 STAND = new Vec3(12, 1, 6);
    private static final CrewOrder USE = new CrewOrder(false, true);
    private static final CrewOrder ATTACK = new CrewOrder(true, false);

    private static BedCrossbow set(GameTestHelper test) {
        Yard.floor(test);
        BedCrossbow crossbow = Yard.spawn(test, "bed_crossbow", BedCrossbow.class, STAND);
        crossbow.place(0);
        return crossbow;
    }

    private static Zombie target(GameTestHelper test, double z) {
        var level = test.getLevel();
        Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        zombie.snapTo(test.absoluteVec(new Vec3(12, 1, z)), 180, 0);
        level.addFreshEntity(zombie);
        return zombie;
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 300)
    public void windsLoadsAndPiercesOne(GameTestHelper test) {
        BedCrossbow crossbow = set(test);
        ServerPlayer gunner = Yard.join(test, STAND);
        gunner.addItem(new ItemStack(VehiclesMod.item("siege_bolt"), 2));
        Zombie first = target(test, 14);
        Zombie second = target(test, 17);
        float whole = first.getHealth();
        WatercraftGameTest.check(test, gunner.startRiding(crossbow), "站不上弩位");
        // 弩口在胸口高度，微微压低打中两个人。
        gunner.setXRot(2);
        CrewOrders.receive(gunner, USE);
        test.runAfterDelay(60, () -> WatercraftGameTest.check(test, crossbow.wound() < 1, "一个人不到四秒不该绞满"));
        test.runAfterDelay(100, () -> {
            WatercraftGameTest.check(test, crossbow.wound() >= 1, "五秒还没绞满：" + crossbow.wound());
            WatercraftGameTest.check(test, !crossbow.loaded(), "一直按着不该自己装枪");
            CrewOrders.receive(gunner, CrewOrder.NONE);
        });
        test.runAfterDelay(102, () -> tap(gunner, USE));
        test.runAfterDelay(125, () -> {
            WatercraftGameTest.check(test, crossbow.loaded(), "弩枪没装上");
            BedCrossbow copy = Saves.reload(test, crossbow, "bed_crossbow");
            WatercraftGameTest.check(test, copy.loaded() && copy.wound() >= 1, "存档丢了弦或弩枪");
            tap(gunner, ATTACK);
        });
        test.runAfterDelay(145, () -> {
            Yard.leave(gunner);
            WatercraftGameTest.check(test, !crossbow.loaded() && crossbow.wound() == 0, "发完弦应当松开");
            WatercraftGameTest.check(test, hurt(first, whole), "第一个没挨到");
            WatercraftGameTest.check(test, hurt(second, whole), "没穿到第二个");
            test.succeed();
        });
    }

    /** 按下和松开挤在同一刻里报到。 */
    private static void tap(ServerPlayer player, CrewOrder order) {
        CrewOrders.receive(player, order);
        CrewOrders.receive(player, CrewOrder.NONE);
    }

    private static boolean hurt(LivingEntity target, float whole) {
        return !target.isAlive() || target.getHealth() < whole;
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 120)
    public void helpersWindFaster(GameTestHelper test) {
        BedCrossbow crossbow = set(test);
        ServerPlayer gunner = Yard.join(test, STAND);
        ServerPlayer helper = Yard.join(test, STAND.add(1, 0, 0));
        gunner.startRiding(crossbow);
        helper.startRiding(crossbow);
        CrewOrders.receive(gunner, USE);
        CrewOrders.receive(helper, USE);
        test.runAfterDelay(60, () -> {
            float wound = crossbow.wound();
            Yard.leave(gunner);
            Yard.leave(helper);
            WatercraftGameTest.check(test, wound >= 1, "两个人三秒应绞满：" + wound);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 120)
    public void turnsWithinLimitsAndKeepsHandsBusy(GameTestHelper test) {
        BedCrossbow crossbow = set(test);
        ServerPlayer gunner = Yard.join(test, STAND);
        Zombie other = target(test, 20);
        gunner.startRiding(crossbow);
        gunner.setYRot(100);
        gunner.setYHeadRot(100);
        CrewOrders.receive(gunner, ATTACK);
        test.runAfterDelay(60, () -> {
            float turned = crossbow.getYRot() + crossbow.stockYaw();
            Vec3 behind = crossbow.position().subtract(gunner.position()).multiply(1, 0, 1).normalize();
            Vec3 aim = crossbow.aimLine().multiply(1, 0, 1).normalize();
            var blocked = AttackEntityCallback.EVENT.invoker().interact(gunner, gunner.level(),
                    InteractionHand.MAIN_HAND, other, null);
            boolean fired = !test.getLevel().getEntities(VehiclesMod.boltType(), crossbow.getBoundingBox().inflate(16),
                    Entity::isAlive).isEmpty();
            Yard.leave(gunner);
            WatercraftGameTest.check(test, Math.abs(turned - 60) < 0.1, "左右最多转六十度：" + turned);
            WatercraftGameTest.check(test, behind.dot(aim) > 0.95, "弩手没跟到弩尾后面");
            WatercraftGameTest.check(test, blocked == InteractionResult.FAIL, "手占着还能打人");
            WatercraftGameTest.check(test, !fired, "没绞弦不该射出去");
            test.succeed();
        });
    }
}
