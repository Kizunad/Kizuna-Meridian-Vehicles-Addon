package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.vehicles.craft.Stroke;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.crew.CrewBody;
import dev.kizuna.meridian.vehicles.crew.Effort;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 船浮得住、撑得动、停得住、装得了箱子、拆得掉。 */
public final class WatercraftGameTest {
    private static final Vec3 START = new Vec3(12, 4.7, 5);
    private static final int SETTLE = 20;

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 260)
    public void raftIsPoledAhead(GameTestHelper test) {
        Yard.pool(test, 2, 4);
        Watercraft raft = Yard.spawn(test, "raft", Watercraft.class, START);
        ServerPlayer player = Yard.join(test, START);
        test.runAfterDelay(SETTLE, () -> {
            double surface = test.absoluteVec(START).y - 4.7 + 4 + 8.0 / 9;
            check(test, Math.abs(raft.getY() + raft.pack().waterline() - surface) < 0.05, "没浮在吃水线上：" + raft.getY());
            check(test, player.startRiding(raft), "上不了船");
            check(test, CrewOrders.busy(player), "撑船的人手应该占着");
            Effort effort = CrewBody.read(player);
            check(test, Math.abs(effort.power() - 1) < 0.15, "寻常身体的出力应接近一倍：" + effort);
            player.setLastClientInput(Yard.AHEAD);
        });
        double from = test.absoluteVec(START).z;
        test.runAfterDelay(SETTLE + 10, () ->
                check(test, raft.getZ() - from > 0.02, "按下前进键半秒了船还没动"));
        test.runAfterDelay(SETTLE + 88, () -> {
            double gone = raft.getZ() - from;
            Yard.leave(player);
            check(test, gone > 8.5 && gone < 12.5, "寻常身体从歇着起撑两下应走十格上下，实际 " + gone);
            check(test, Math.abs(raft.getX() - test.absoluteVec(START).x) < 0.05, "直着撑不该偏");
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 700)
    public void boatStopsAtTheBank(GameTestHelper test) {
        Yard.pool(test, 3, 4);
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, START);
        ServerPlayer player = Yard.join(test, START);
        player.startRiding(boat);
        player.setLastClientInput(Yard.AHEAD);
        test.runAfterDelay(300, () -> {
            check(test, boat.fits(boat.position(), boat.getYRot()), "船身穿进了岸里");
            double bow = boat.getZ() + 2.96;
            double bank = test.absoluteVec(new Vec3(0, 0, Yard.SIZE - 1)).z;
            check(test, bow <= bank + 0.01 && bow > bank - 1.5, "船头应顶在岸边，差 " + (bank - bow));
            player.setLastClientInput(Yard.LEFT);
        });
        test.runAfterDelay(420, () -> {
            check(test, boat.fits(boat.position(), boat.getYRot()), "转舵时船尾扫进了岸里");
            Yard.leave(player);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 200)
    public void raftDriftsWhereThePoleCannotReach(GameTestHelper test) {
        Yard.pool(test, 7, 8);
        Vec3 deep = new Vec3(12, 8.7, 10);
        Watercraft raft = Yard.spawn(test, "raft", Watercraft.class, deep);
        ServerPlayer player = Yard.join(test, deep);
        test.runAfterDelay(SETTLE, () -> {
            player.startRiding(raft);
            player.setLastClientInput(Yard.AHEAD);
        });
        test.runAfterDelay(SETTLE + 80, () -> {
            Stroke stroke = raft.stroke();
            double gone = raft.getZ() - test.absoluteVec(deep).z;
            Yard.leave(player);
            check(test, stroke == Stroke.DRIFT && gone < 0.3, "够不着底应当撑空：" + stroke + "，走了 " + gone);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 200)
    public void chestIsStowedAndComesBack(GameTestHelper test) {
        Yard.pool(test, 2, 4);
        Watercraft raft = Yard.spawn(test, "raft", Watercraft.class, START);
        ServerPlayer player = Yard.join(test, START.add(0, 1, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
        raft.interact(player, InteractionHand.MAIN_HAND, raft.cargoAt());
        check(test, raft.carriesChest() && player.getMainHandItem().isEmpty(), "箱子没装上");
        player.setShiftKeyDown(true);
        raft.interact(player, InteractionHand.MAIN_HAND, raft.cargoAt());
        check(test, player.containerMenu instanceof ChestMenu, "潜行点箱子应打开");
        player.containerMenu.getSlot(0).set(new ItemStack(Items.APPLE, 3));
        player.closeContainer();
        Watercraft copy = Saves.reload(test, raft, "raft");
        check(test, copy.carriesChest(), "存档丢了箱子");
        // 空手潜行按住船头，两秒后拆掉，箱子和东西掉出来。
        for (int tick = 0; tick <= 44; tick += 4) {
            test.runAfterDelay(tick + 1, () -> raft.interact(player, InteractionHand.MAIN_HAND, new Vec3(0, 0.3, 2)));
        }
        test.runAfterDelay(60, () -> {
            boolean back = player.getInventory().contains(new ItemStack(VehiclesMod.item("raft")));
            boolean gone = raft.isRemoved();
            Yard.leave(player);
            check(test, gone && back, "两秒没拆下来");
            test.assertItemEntityPresent(Items.APPLE);
            test.assertItemEntityPresent(Items.CHEST);
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE)
    public void aimOnlyCatchesTheHull(GameTestHelper test) {
        Watercraft boat = Yard.spawn(test, "fishing_boat", Watercraft.class, new Vec3(12, 4, 12));
        boat.setNoGravity(true);
        check(test, aimed(boat, new Vec3(3, 0.3, 0)), "正对船帮应当点得中");
        check(test, !aimed(boat, new Vec3(3, 1.6, -2)), "船尾上方是空的，不该挡准星");
        test.succeed();
    }

    /** 从船左边 from 往右平着看过去，点不点得中船。 */
    private static boolean aimed(Watercraft boat, Vec3 from) {
        Vec3 start = boat.position().add(from);
        Vec3 end = start.add(-from.x * 2, 0, 0);
        return ProjectileUtil.getEntityHitResult(boat.level(), null, start, end, new AABB(start, end).inflate(1),
                entity -> entity == boat, 0) != null;
    }


    static void check(GameTestHelper test, boolean ok, String message) {
        test.assertTrue(ok, message);
    }
}
