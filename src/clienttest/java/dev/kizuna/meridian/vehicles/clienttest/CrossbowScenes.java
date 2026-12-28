package dev.kizuna.meridian.vehicles.clienttest;

import static dev.kizuna.meridian.vehicles.clienttest.Stage.GROUND;
import static dev.kizuna.meridian.vehicles.clienttest.Stage.SECOND;

import dev.kizuna.meridian.human.fabric.TestRealms;
import dev.kizuna.meridian.protocol.pb.BodyMessages.Realm;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.vehicles.CrewOrders;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import dev.kizuna.meridian.vehicles.siege.HeavyBolt;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** 床弩的实拍：绞满、装上、放出去，换几个机位；再拍两个帮手一起绞。 */
final class CrossbowScenes {
    private static final Vec3 SPOT = new Vec3(28, GROUND, 4);
    private static final Vec3 WORKS = SPOT.add(0, 1.1, -0.8);
    private static final Vec3 LEFT_REAR = SPOT.add(3.6, 2.4, -4.2);
    private static final Vec3 RIGHT = SPOT.add(-4.6, 1.8, -1);
    private static final Vec3 DOWNRANGE = SPOT.add(-7, 3.5, -3);
    private static final Vec3 BY_TARGETS = SPOT.add(-6, 2, 13);
    private static final int NEAR_TARGET = 20;
    private static final int FAR_TARGET = 23;
    private static final int TARGETS = 2;
    private static final AABB RANGE = new AABB(18, GROUND - 1, -12, 41, GROUND + 11, 61);

    private final Stage stage;

    CrossbowScenes(Stage stage) {
        this.stage = stage;
    }

    void alone() {
        man("bed_crossbow");
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        Tripod.stand(LEFT_REAR, WORKS);
        shot("left rear", SECOND * 5);
        Tripod.stand(RIGHT, WORKS);
        shot("right", SECOND * 5);
        Tripod.stand(DOWNRANGE, SPOT.add(0, 1, 10));
        shot("downrange", SECOND * 5);
        Tripod.stand(BY_TARGETS, SPOT.add(0, 1, 17.5));
        shot("landing", SECOND * 5);
        Tripod.fold();
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
        shot("first person", SECOND * 5);
        stage.leave();
    }

    /** 两边各站一个帮手，绞得快一截。 */
    void helpers() {
        man("bed_crossbow_helpers");
        stage.host.runOnServer(server -> {
            help(server);
            help(server);
        });
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        Tripod.stand(LEFT_REAR.add(0, 0.6, 0), WORKS);
        shot("helpers, left rear", SECOND * 4);
        Tripod.stand(RIGHT.add(0, 0.6, 0), WORKS);
        shot("helpers, right", SECOND * 4);
        Tripod.fold();
        stage.dismiss();
        stage.leave();
    }

    /** 第三境的人什么都没穿，正面挨一箭：伤了，没倒。 */
    void adept() {
        man("bed_crossbow_adept");
        stage.host.runOnServer(server -> {
            for (Entity left : Stage.player(server).level().getEntities((Entity) null, RANGE,
                    CrossbowScenes::leftover)) {
                left.discard();
            }
            ServerPlayer target = Stage.stranger(server, new Vec3(SPOT.x, GROUND, NEAR_TARGET));
            TestRealms.raise(target, Realm.ESSENCE_TRANSFORMATION);
        });
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        Tripod.stand(BY_TARGETS, SPOT.add(0, 1, 16));
        stage.context.waitTicks(SECOND);
        volley(SECOND * 5);
        stage.roll(SECOND * 2);
        String after = stage.host.computeOnServer(server -> {
            ServerPlayer target = server.getPlayerList().getPlayers().getLast();
            var body = VanillaDamageFabric.inspectBody(target).orElseThrow();
            return target.isAlive() + " realm=" + body.getRealm() + " health=" + target.getHealth();
        });
        stage.note("adept alive=" + after);
        Tripod.fold();
        stage.dismiss();
        stage.leave();
        if (!after.startsWith("true realm=ESSENCE_TRANSFORMATION")) {
            throw new AssertionError("第三境的人挨一箭：" + after);
        }
    }

    /** 带足弩枪，靶子后面立一堵墙，坐上弩手位；每段自己备齐，单拍哪一段都行。 */
    private void man(String footage) {
        stage.begin(footage);
        stage.host.runOnServer(server -> Stage.player(server).getInventory()
                .setItem(1, new ItemStack(VehiclesMod.item("siege_bolt"), 8)));
        stage.host.runCommand("fill 24 100 34 32 105 34 minecraft:oak_planks");
        stage.board("bed_crossbow", SPOT);
    }

    /** 一个按住右键不放的帮手，站上空着的帮手位。 */
    private static void help(MinecraftServer server) {
        CrewOrders.receive(Stage.companion(server), new CrewOrder(false, true));
    }

    /** 立两个靶子射一箭。 */
    private void shot(String view, int winding) {
        stage.host.runOnServer(CrossbowScenes::setTargets);
        volley(winding);
        int hit = stage.host.computeOnServer(server -> TARGETS - unhurt(server));
        stage.note("crossbow, " + view + ": hit=" + hit);
        if (hit < TARGETS) {
            throw new AssertionError(view + "：两个靶子只打中 " + hit + " 个");
        }
    }

    /** 绞满、装上、放出去。 */
    private void volley(int winding) {
        stage.input().lookAt(0, 1);
        stage.input().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        stage.roll(winding);
        stage.input().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        stage.roll(4);
        stage.input().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        stage.roll(SECOND * 2);
        boolean ready = loaded();
        stage.input().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        stage.roll(SECOND * 2);
        boolean fired = ready && !loaded();
        if (!fired) {
            throw new AssertionError("床弩" + (ready ? "没射出去" : "没装上枪"));
        }
    }

    /** 撤掉上一发留下的靶子、弩枪和掉落物，正对弩口重新立两个；用命令召唤会偏到格子正中，擦身射空。 */
    private static void setTargets(MinecraftServer server) {
        var level = Stage.player(server).level();
        for (Entity left : level.getEntities((Entity) null, RANGE, CrossbowScenes::leftover)) {
            left.discard();
        }
        for (int z : new int[] {NEAR_TARGET, FAR_TARGET}) {
            var husk = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
            husk.setNoAi(true);
            husk.setPersistenceRequired();
            husk.snapTo(new Vec3(SPOT.x, GROUND, z), 180, 0);
            level.addFreshEntity(husk);
        }
    }

    private static boolean leftover(Entity entity) {
        return entity instanceof Husk || entity instanceof ItemEntity || entity instanceof HeavyBolt;
    }

    /** 还站着、一点没伤的靶子有几个；打死了的不算在内。 */
    private static int unhurt(MinecraftServer server) {
        return Stage.player(server).level().getEntitiesOfClass(Husk.class, RANGE,
                husk -> husk.isAlive() && husk.getHealth() >= husk.getMaxHealth()).size();
    }

    private boolean loaded() {
        return stage.context.computeOnClient(client ->
                client.player.getVehicle() instanceof BedCrossbow crossbow && crossbow.loaded());
    }
}
