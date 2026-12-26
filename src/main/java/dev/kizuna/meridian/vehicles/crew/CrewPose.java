package dev.kizuna.meridian.vehicles.crew;

import dev.kizuna.playeranimation.server.ServerPlayerAnimations;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** 就位的人眼下在做哪个动作；换动作时停掉旧的。 */
public final class CrewPose {
    public static final String PREFIX = "vehicle_";

    private record Playing(String clip, long start, double rate) { }

    private final Map<UUID, Playing> playing = new HashMap<>();

    /** 从 start 起按 rate 放 clip；和正在放的一模一样就不动。 */
    public void play(ServerPlayer player, String clip, long start, double rate) {
        var wanted = new Playing(PREFIX + clip, start, rate);
        Playing current = playing.put(player.getUUID(), wanted);
        if (wanted.equals(current)) {
            return;
        }
        if (current != null && !current.clip.equals(wanted.clip)) {
            ServerPlayerAnimations.stop(player, current.clip);
        }
        ServerPlayerAnimations.playFrom(player, wanted.clip, start, (float) rate);
    }

    /** 一直做着 clip：已经在做就接着做，不从头来。 */
    public void steady(ServerPlayer player, String clip, long now, double rate) {
        Playing current = playing.get(player.getUUID());
        boolean same = current != null && current.clip.equals(PREFIX + clip) && current.rate == rate;
        if (!same) {
            play(player, clip, now, rate);
        }
    }

    public void stop(ServerPlayer player) {
        Playing current = playing.remove(player.getUUID());
        if (current != null) {
            ServerPlayerAnimations.stop(player, current.clip);
        }
    }
}
