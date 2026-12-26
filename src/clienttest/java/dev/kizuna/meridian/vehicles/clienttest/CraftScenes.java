package dev.kizuna.meridian.vehicles.clienttest;

import static dev.kizuna.meridian.vehicles.clienttest.Stage.SECOND;

import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import net.minecraft.client.CameraType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** 竹筏、渔船的实拍。 */
final class CraftScenes {
    private static final Vec3 AFLOAT = new Vec3(0, 99.7, -8);
    /** 从身后、侧面、斜前方看，单位度，加在船的朝向上。 */
    private static final float BEHIND = 0;
    private static final float SIDE = 90;
    private static final float FRONT = 215;
    private static final float QUARTER = 40;
    private static final int LOOK_AT_RAFT = 40;
    private static final double MOVED = 0.02;

    private final Stage stage;

    CraftScenes(Stage stage) {
        this.stage = stage;
    }

    /** 站在岸上，对着竹筏按右键上去，再撑出去。 */
    void boarding() {
        stage.begin("raft_boarding");
        stage.place("raft", new Vec3(0, 99.7, -17), new Vec3(0, Stage.GROUND, -20.8));
        stage.context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        stage.input().lookAt(0, LOOK_AT_RAFT);
        stage.roll(SECOND);
        stage.input().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        stage.roll(SECOND * 2);
        boolean aboard = stage.context.computeOnClient(client -> client.player.getVehicle() instanceof Rig);
        stage.note("raft boarded=" + aboard);
        if (!aboard) {
            throw new AssertionError("对着竹筏按右键没上去");
        }
        stage.view(CameraType.THIRD_PERSON_BACK, QUARTER);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 7);
        stage.leave();
    }

    /** 各个方向撑划一遍。 */
    void tour(String name) {
        stage.begin(name);
        stage.board(name, AFLOAT);
        stage.view(CameraType.THIRD_PERSON_BACK, BEHIND);
        stage.roll(SECOND * 2);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 5);
        stage.view(CameraType.THIRD_PERSON_BACK, SIDE);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 5);
        stage.view(CameraType.THIRD_PERSON_BACK, FRONT);
        stage.held(GLFW.GLFW_KEY_A, SECOND * 5);
        stage.held(GLFW.GLFW_KEY_D, SECOND * 5);
        stage.held(GLFW.GLFW_KEY_S, SECOND * 4);
        stage.view(CameraType.FIRST_PERSON, BEHIND);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 4);
        stage.leave();
    }

    /** 装上箱子，从歇着起手：看起手接得顺不顺，量按下前进键到船在屏幕上动起来过了几刻。 */
    void start(String name) {
        stage.begin(name + "_start");
        stage.board(name, AFLOAT);
        stage.host.runOnServer(server -> {
            var player = Stage.player(server);
            var craft = (Watercraft) player.getVehicle();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
            craft.interact(player, InteractionHand.MAIN_HAND, craft.cargoAt());
        });
        stage.view(CameraType.THIRD_PERSON_BACK, QUARTER);
        stage.roll(SECOND);
        Vec3 from = position();
        stage.input().holdKey(GLFW.GLFW_KEY_W);
        int ticks = 0;
        while (position().distanceTo(from) < MOVED && ticks < SECOND * 4) {
            stage.roll(1);
            ticks++;
        }
        stage.note(name + " key-to-move ticks=" + ticks);
        stage.roll(SECOND * 3);
        stage.input().releaseKey(GLFW.GLFW_KEY_W);
        stage.roll(SECOND * 2);
        stage.leave();
    }

    /** 渔船船头站一个乘客：先停着等，再划出去。 */
    void passenger() {
        stage.begin("fishing_boat_passenger");
        stage.board("fishing_boat", AFLOAT);
        stage.host.runOnServer(Stage::companion);
        stage.view(CameraType.THIRD_PERSON_BACK, FRONT);
        stage.roll(SECOND * 5);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 4);
        stage.view(CameraType.THIRD_PERSON_BACK, SIDE);
        stage.roll(SECOND * 4);
        stage.held(GLFW.GLFW_KEY_W, SECOND * 4);
        stage.dismiss();
        stage.leave();
    }

    private Vec3 position() {
        return stage.context.computeOnClient(client -> client.player.getVehicle().position().multiply(1, 0, 1));
    }
}
