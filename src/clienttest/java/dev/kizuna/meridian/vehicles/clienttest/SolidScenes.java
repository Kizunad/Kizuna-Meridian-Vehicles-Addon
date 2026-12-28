package dev.kizuna.meridian.vehicles.clienttest;

import static dev.kizuna.meridian.vehicles.clienttest.Stage.GROUND;
import static dev.kizuna.meridian.vehicles.clienttest.Stage.SECOND;

import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** 船身和床弩是实的：真按键走上去，看挡不挡、站不站得住、会不会被推开。 */
final class SolidScenes {
    private static final Vec3 SPOT = new Vec3(28, GROUND, 4);
    private static final Vec3 AFLOAT = new Vec3(0, 99.7, -8);
    private static final Input AHEAD = new Input(true, false, false, false, false, false, false);
    private static final int EAST = -90;
    private static final int LOOK_DOWN = 20;
    private static final int SLANT = 40;

    private final Stage stage;

    SolidScenes(Stage stage) {
        this.stage = stage;
    }

    /** 从侧面朝床弩走，先正着放，再斜着放。 */
    void walkInto() {
        stage.begin("solid_walk_into");
        for (int yaw : new int[] {0, SLANT}) {
            stage.place("bed_crossbow", SPOT, SPOT.add(-3.2, 0, 0));
            stage.host.runOnServer(server -> ((BedCrossbow) Stage.rig(server)).place(yaw));
            stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
            Tripod.stand(SPOT.add(-4.5, 3.4, -5), SPOT.add(-0.8, 0.8, 0));
            stage.input().lookAt(EAST, LOOK_DOWN);
            stage.roll(SECOND);
            stage.held(GLFW.GLFW_KEY_W, SECOND * 3);
            double left = SPOT.x - feet().x;
            Pose pose = stage.context.computeOnClient(client -> client.player.getPose());
            stage.note("walk into crossbow, yaw " + yaw + ": stopped " + left + " from its middle, " + pose);
            clearAway();
            if (left < 0.9) {
                throw new AssertionError("走进床弩里了，离正中只剩 " + left);
            }
            if (pose != Pose.STANDING) {
                throw new AssertionError("贴着床弩站不直：" + pose);
            }
        }
        Tripod.fold();
    }

    /** 船夫撑筏，玩家站在筏上：跟着走，走两步，跳一下。 */
    void deck() {
        stage.begin("solid_deck");
        stage.place("raft", AFLOAT, AFLOAT.add(0, 0.8, -0.8));
        stage.host.runOnServer(server -> {
            ServerPlayer boatman = Stage.stranger(server, AFLOAT.add(0, 1, -2));
            boatman.startRiding(Stage.rig(server));
        });
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        stage.input().lookAt(SLANT, LOOK_DOWN);
        stage.roll(SECOND);
        Vec3 from = feet();
        stage.host.runOnServer(server -> server.getPlayerList().getPlayers().getLast().setLastClientInput(AHEAD));
        stage.roll(SECOND * 5);
        double carried = feet().distanceTo(from);
        float stride = stage.context.computeOnClient(client -> client.player.walkAnimation.speed());
        double height = height();
        stage.input().pressKey(GLFW.GLFW_KEY_SPACE);
        stage.roll(SECOND * 2);
        double landed = height();
        stage.note("deck: carried " + carried + ", stride " + stride + ", height " + height + ", after a hop " + landed);
        clearAway();
        if (carried < 5 || height < 0.2 || landed < 0.2) {
            throw new AssertionError("没站住：带出去 " + carried + "，离船底 " + height + "，跳完 " + landed);
        }
        if (stride > 0.1) {
            throw new AssertionError("站着没动，腿在迈步：" + stride);
        }
    }

    /** 船夫划渔船撞过来，玩家在水里站着不动。 */
    void shove() {
        stage.begin("solid_shove");
        stage.place("fishing_boat", AFLOAT, AFLOAT.add(0.2, 0, 7));
        stage.host.runOnServer(server -> {
            Rig boat = Stage.player(server).level().getEntitiesOfClass(Rig.class,
                    Stage.player(server).getBoundingBox().inflate(SECOND)).getFirst();
            ServerPlayer boatman = Stage.stranger(server, AFLOAT.add(0, 1, -2));
            boatman.startRiding(boat);
            boatman.setLastClientInput(AHEAD);
        });
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        stage.input().lookAt(180 + SLANT, LOOK_DOWN);
        stage.input().holdKey(GLFW.GLFW_KEY_SPACE);
        Vec3 from = feet();
        stage.roll(SECOND * 6);
        stage.input().releaseKey(GLFW.GLFW_KEY_SPACE);
        double pushed = feet().multiply(1, 0, 1).distanceTo(from.multiply(1, 0, 1));
        stage.note("shove: pushed " + pushed);
        clearAway();
        if (pushed < 0.8) {
            throw new AssertionError("船从人身上穿过去了，人只挪了 " + pushed);
        }
    }

    private Vec3 feet() {
        return stage.context.computeOnClient(client -> client.player.position());
    }

    /** 脚离船底多高。 */
    private double height() {
        return stage.context.computeOnClient(client -> {
            var rigs = client.level.getEntitiesOfClass(Rig.class, client.player.getBoundingBox().inflate(1));
            return rigs.isEmpty() ? -1 : client.player.getY() - rigs.getFirst().getY();
        });
    }

    private void clearAway() {
        stage.dismiss();
        stage.host.runCommand("kill @e[type=meridian_vehicles:raft]");
        stage.host.runCommand("kill @e[type=meridian_vehicles:fishing_boat]");
        stage.host.runCommand("kill @e[type=meridian_vehicles:bed_crossbow]");
        stage.context.waitTicks(SECOND);
    }
}
