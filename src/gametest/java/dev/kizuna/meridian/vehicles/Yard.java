package dev.kizuna.meridian.vehicles;

import com.mojang.authlib.GameProfile;
import dev.kizuna.meridian.technique.fabric.testing.RecordingConnection;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 车船测试的场地和假玩家。 */
final class Yard {
    static final String STRUCTURE = "meridian_vehicles_gametest:yard";
    static final int SIZE = 24;
    static final Input AHEAD = new Input(true, false, false, false, false, false, false);
    static final Input LEFT = new Input(false, false, true, false, false, false, false);

    /** 缺了身体界面的通道，Human 会停掉这个玩家的身体。 */
    private static final List<Identifier> CHANNELS = List.of(Identifier.parse("meridian:body_view"));

    private Yard() { }

    /** 走正式进服入口、有真身体的玩家；用完要 leave。 */
    static ServerPlayer join(GameTestHelper test, Vec3 at) {
        var level = test.getLevel();
        UUID id = UUID.randomUUID();
        var profile = new GameProfile(id, "crew" + id.toString().substring(0, 8));
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        TestPlayers.logIn(player, new RecordingConnection(CHANNELS));
        player.setGameMode(GameType.SURVIVAL);
        Vec3 spot = test.absoluteVec(at);
        player.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), 0, 0, false);
        return player;
    }

    static void leave(ServerPlayer player) {
        player.level().getServer().getPlayerList().remove(player);
    }

    /** 一池水，四周和底是石头，水面在 top 那一格。 */
    static void pool(GameTestHelper test, int depth, int top) {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                boolean rim = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
                for (int y = top - depth; y <= top + 1; y++) {
                    boolean stone = y == top - depth || rim;
                    if (stone || y <= top) {
                        put(test, x, y, z, stone ? Blocks.STONE : Blocks.WATER);
                    }
                }
            }
        }
    }

    static void floor(GameTestHelper test) {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                put(test, x, 0, z, Blocks.STONE);
            }
        }
    }

    private static void put(GameTestHelper test, int x, int y, int z, Block block) {
        test.getLevel().setBlock(test.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(),
                Block.UPDATE_CLIENTS);
    }

    static <T extends Rig> T spawn(GameTestHelper test, String name, Class<T> kind, Vec3 at) {
        T rig = kind.cast(VehiclesMod.rig(name).create(test.getLevel(), EntitySpawnReason.COMMAND));
        rig.setPos(test.absoluteVec(at));
        test.getLevel().addFreshEntity(rig);
        return rig;
    }
}
