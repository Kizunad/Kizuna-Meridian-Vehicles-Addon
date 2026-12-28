package dev.kizuna.meridian.vehicles.clienttest;

import dev.kizuna.meridian.vehicles.VehiclesMod;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.ItemStack;

/**
 * 实拍：撑竹筏、推渔船、绞床弩，都用真按键。每段的帧存在运行目录旁的 vehicle-frames/段名/ 下，
 * 回来再合成 mp4。-PvehicleScenes 写段名，逗号隔开，只拍那几段；不写就全拍。
 */
public final class VehicleScenes implements FabricClientGameTest {
    private static final String RESULTS = "../vehicles-client-results.txt";
    private static final int FOV = 60;

    @Override
    public void runTest(ClientGameTestContext test) {
        try (var world = test.worldBuilder().create()) {
            var stage = new Stage(test, world.getServer());
            for (String command : List.of("time set noon", "weather clear", "gamerule advance_time false",
                    "gamerule spawn_mobs false", "gamemode survival @a", "effect give @a saturation infinite 255 true",
                    "tp @a 0 " + Stage.GROUND + " 0 0 0", "fill -16 95 -30 16 99 60 minecraft:dirt",
                    "fill -12 97 -20 12 99 50 minecraft:water", "fill -16 100 -30 16 110 60 minecraft:air",
                    "fill 18 95 -12 40 99 60 minecraft:stone_bricks",
                    "fill 18 100 -12 40 110 60 minecraft:air",
                    "attribute @p minecraft:camera_distance base set 6")) {
                stage.host.runCommand(command);
            }
            world.getConnection().waitForChunksRender();
            test.runOnClient(client -> {
                client.gui.setScreen(null);
                client.options.fov().set(FOV);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            play(stage);
            Files.writeString(Path.of(RESULTS), "success=true\n" + stage.notes());
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static void play(Stage stage) {
        var crafts = new CraftScenes(stage);
        var crossbow = new CrossbowScenes(stage);
        Map<String, Runnable> scenes = new LinkedHashMap<>();
        scenes.put("crossbow", crossbow::alone);
        scenes.put("raft_start", () -> crafts.start("raft"));
        scenes.put("boat_start", () -> crafts.start("fishing_boat"));
        scenes.put("boarding", crafts::boarding);
        scenes.put("raft", () -> crafts.tour("raft"));
        scenes.put("boat", () -> crafts.tour("fishing_boat"));
        scenes.put("icons", () -> icons(stage));
        scenes.put("passenger", crafts::passenger);
        scenes.put("helpers", crossbow::helpers);
        scenes.put("adept", crossbow::adept);
        var solids = new SolidScenes(stage);
        scenes.put("walk_into", solids::walkInto);
        scenes.put("deck", solids::deck);
        scenes.put("shove", solids::shove);
        String wanted = System.getProperty("vehicles.scenes", "");
        List<String> names = wanted.isEmpty() ? List.copyOf(scenes.keySet()) : List.of(wanted.split(","));
        for (String name : names) {
            scenes.get(name).run();
        }
    }

    private static void icons(Stage stage) {
        stage.begin("icons");
        stage.host.runOnServer(server -> {
            var inventory = Stage.player(server).getInventory();
            inventory.clearContent();
            VehiclesMod.items().values().forEach(item -> inventory.add(new ItemStack(item)));
        });
        stage.context.waitTicks(Stage.SECOND);
        stage.context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        stage.roll(2);
        stage.context.setScreen(() -> null);
    }
}
