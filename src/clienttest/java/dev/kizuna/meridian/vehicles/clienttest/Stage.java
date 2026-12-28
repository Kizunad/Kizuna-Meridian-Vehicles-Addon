package dev.kizuna.meridian.vehicles.clienttest;

import com.mojang.authlib.GameProfile;
import dev.kizuna.meridian.technique.fabric.testing.RecordingConnection;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** 实拍各段共用的：放车船、上下、按键、存帧。每走一刻存一帧，二十帧一秒。 */
final class Stage {
    static final int SECOND = 20;
    static final int GROUND = 100;
    private static final Path FRAMES = Path.of("../vehicle-frames");
    private static final int WIDTH = 960;
    private static final int HEIGHT = 540;
    private static final int SETTLE = 40;
    private static final int LOOK_DOWN = 18;
    private static final int SEARCH = 4;
    /** 缺了身体界面的通道，Human 会停掉这个玩家的身体。 */
    private static final List<Identifier> CHANNELS = List.of(Identifier.parse("meridian:body_view"));

    final ClientGameTestContext context;
    final TestServerContext host;
    private final StringBuilder notes = new StringBuilder();
    private Path folder;
    private int frame;

    Stage(ClientGameTestContext context, TestServerContext host) {
        this.context = context;
        this.host = host;
    }

    void note(String line) {
        notes.append(line).append('\n');
    }

    String notes() {
        return notes.toString();
    }

    TestInput input() {
        return context.getInput();
    }

    void begin(String name) {
        folder = FRAMES.resolve(name);
        frame = 0;
        try {
            Files.createDirectories(folder);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    void roll(int ticks) {
        for (int i = 0; i < ticks; i++) {
            context.waitTick();
            Path path = folder.resolve(String.format("%05d.png", frame++));
            context.runOnClient(client -> ClientFrames.capture(client, path, WIDTH, HEIGHT));
        }
    }

    /** 按住 key 拍 ticks 刻，松开再拍一秒。 */
    void held(int key, int ticks) {
        input().holdKey(key);
        roll(ticks);
        input().releaseKey(key);
        roll(SECOND);
    }

    /** 镜头跟着人，朝车船的方向加 around 度看。 */
    void view(CameraType camera, float around) {
        float yaw = context.computeOnClient(client -> client.player.getVehicle().getYRot());
        context.runOnClient(client -> client.options.setCameraType(camera));
        input().lookAt(yaw + around, LOOK_DOWN);
    }

    /** 放一件车船，人拿着剑站在 feet。 */
    void place(String name, Vec3 at, Vec3 feet) {
        host.runOnServer(server -> {
            ServerPlayer player = player(server);
            player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
            player.teleportTo(feet.x, feet.y, feet.z);
            Rig rig = VehiclesMod.rig(name).create(player.level(), EntitySpawnReason.COMMAND);
            rig.setPos(at);
            if (rig instanceof BedCrossbow crossbow) {
                crossbow.place(0);
            }
            player.level().addFreshEntity(rig);
        });
        context.waitTicks(SETTLE);
    }

    /** 手里拿着东西上去，好看出操作时手里的东西收没收起来。 */
    void board(String name, Vec3 at) {
        place(name, at, at.add(0, 1, 0));
        host.runOnServer(server -> player(server).startRiding(rig(server)));
        context.waitTicks(SETTLE);
    }

    void leave() {
        host.runOnServer(server -> {
            ServerPlayer player = player(server);
            var rig = player.getVehicle();
            player.stopRiding();
            if (rig != null) {
                rig.discard();
            }
        });
        context.waitTicks(SECOND);
    }

    /** 一个假玩家，坐上玩家那件车船里空着的下一个位子。 */
    static ServerPlayer companion(MinecraftServer server) {
        ServerPlayer companion = stranger(server, player(server).position());
        if (!companion.startRiding(player(server).getVehicle())) {
            throw new AssertionError("同伴坐不上空位");
        }
        return companion;
    }

    /** 一个站在 feet 的假玩家。 */
    static ServerPlayer stranger(MinecraftServer server, Vec3 feet) {
        ServerPlayer host = player(server);
        UUID id = UUID.randomUUID();
        var profile = new GameProfile(id, "crew" + id.toString().substring(0, 8));
        var companion = new ServerPlayer(server, host.level(), profile, ClientInformation.createDefault());
        TestPlayers.logIn(companion, new RecordingConnection(CHANNELS));
        companion.setGameMode(GameType.SURVIVAL);
        companion.teleportTo(host.level(), feet.x, feet.y, feet.z, Set.of(), 0, 0, false);
        return companion;
    }

    /** 假玩家全部下线。 */
    void dismiss() {
        host.runOnServer(server -> List.copyOf(server.getPlayerList().getPlayers()).stream().skip(1)
                .forEach(server.getPlayerList()::remove));
    }

    static Rig rig(MinecraftServer server) {
        ServerPlayer player = player(server);
        return player.level().getEntitiesOfClass(Rig.class, player.getBoundingBox().inflate(SEARCH)).getFirst();
    }

    static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }
}
