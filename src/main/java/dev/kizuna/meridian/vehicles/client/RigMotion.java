package dev.kizuna.meridian.vehicles.client;

import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.VehiclePack;
import dev.kizuna.meridian.vehicles.client.RigClip.Pose;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import dev.kizuna.meridian.vehicles.siege.Winding;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** 算出一件车船这一帧每根骨的样子：放着的动作、弩身的瞄准、弦绞了几成。 */
final class RigMotion {
    private static final Set<String> BENT = Set.of("bow_l", "bow_r", "string_l", "string_r");
    /** 换动作时从旧样子过渡过来的秒数；横篙和别的撑篙动作架势差得远，给得长些。 */
    private static final float BLEND = 0.1F;
    private static final float LONG_BLEND = 0.4F;
    private static final String FAR_CLIP = "raft_drift";
    /** 弦钩伸到弦上占绞弦的前几成。 */
    private static final float CLAW_REACH = 0.08F;
    private static final String WINCH = "winch";
    private static final String BOLT = "bolt";
    /** 绞弦剪辑第 0 秒绞盘的转角：弩手手边那根杠正好在他手里。 */
    private static final float CRANK_FROM = 46;
    /** 绞盘四根杠一样，差一个直角看不出来。 */
    private static final int BAR_ANGLE = 90;

    private final Map<String, RigClip> clips;
    private final Map<String, Pose> drawn = new HashMap<>();
    private final Map<Rig, Shown> shown = new WeakHashMap<>();

    private static final class Shown {
        private String clip = "";
        private Map<String, Pose> from = Map.of();
        private Map<String, Pose> now = Map.of();
        private float changedAt;
        private float blend;
    }

    RigMotion(String id) {
        clips = RigClip.load(id);
        var poses = VehiclePack.read(id + ".json").getAsJsonObject("poses");
        if (poses.has("drawn")) {
            for (var entry : poses.getAsJsonObject("drawn").entrySet()) {
                var bone = entry.getValue().getAsJsonObject();
                drawn.put(entry.getKey(), new Pose(RigClip.triple(bone.getAsJsonArray("rotation")),
                        RigClip.triple(bone.getAsJsonArray("position"))));
            }
        }
    }

    Map<String, Pose> poses(Rig rig, float partial) {
        Shown state = shown.computeIfAbsent(rig, key -> new Shown());
        float now = rig.tickCount + partial;
        String name = rig.clip();
        if (!name.equals(state.clip)) {
            boolean far = name.equals(FAR_CLIP) || state.clip.equals(FAR_CLIP);
            state.from = state.now;
            state.changedAt = now;
            state.blend = far ? LONG_BLEND : BLEND;
            state.clip = name;
        }
        Pose winch = state.now.getOrDefault(WINCH, drawn.get(WINCH));
        Map<String, Pose> wanted = rig instanceof BedCrossbow crossbow ? crossbow(crossbow, winch, partial)
                : playing(rig, partial);
        float share = Math.clamp((now - state.changedAt) / (state.blend * 20), 0, 1);
        state.now = share < 1 ? blend(state.from, wanted, share) : wanted;
        return state.now;
    }

    private Map<String, Pose> playing(Rig rig, float partial) {
        RigClip clip = clips.get(rig.clip());
        return clip == null ? Map.of() : clip.at(rig.clipSeconds(partial));
    }

    /** winch 是绞盘上一帧的样子：没人绞就停在那里。 */
    private Map<String, Pose> crossbow(BedCrossbow crossbow, Pose winch, float partial) {
        Map<String, Pose> poses = new LinkedHashMap<>();
        float wound = crossbow.wound();
        BENT.forEach(bone -> poses.put(bone, drawn.get(bone).times(wound)));
        float reached = Math.min(1, wound / CLAW_REACH);
        Pose idle = drawn.get("claw");
        Pose hooked = new Pose(new float[3], new float[] {0, 0, (float) Winding.claw(wound)});
        poses.put("claw", idle.toward(hooked, reached));
        poses.put(BOLT, drawn.get(BOLT));
        double seconds = crossbow.clipSeconds(partial);
        poses.put(WINCH, crossbow.clip().equals(BedCrossbow.CRANK_CLIP) ? cranked(seconds) : winch);
        Pose stock = new Pose(new float[] {crossbow.raised(), crossbow.stockYaw(), 0}, new float[3]);
        RigClip clip = current(crossbow, seconds);
        if (clip != null) {
            poses.putAll(clip.at(seconds));
            stock = stock.plus(clip.addedAt(seconds).getOrDefault("stock", Pose.STILL));
        }
        poses.put("stock", stock);
        return poses;
    }

    /** 正放着的装枪、击发；放完了就是空。 */
    private RigClip current(Rig rig, double seconds) {
        RigClip clip = clips.get(rig.clip());
        return clip != null && seconds < clip.seconds() ? clip : null;
    }

    private static Pose cranked(double seconds) {
        return new Pose(new float[] {(float) (CRANK_FROM + Winding.turned(seconds)), 0, 0}, new float[3]);
    }

    /** 从 from 转到 to，挑最近的那根杠过去，不倒转大半圈。 */
    private static Pose nearestBar(Pose from, Pose to) {
        float gap = to.rotation()[0] - from.rotation()[0];
        float near = to.rotation()[0] - (gap - BAR_ANGLE * Math.round(gap / BAR_ANGLE));
        return new Pose(new float[] {near, 0, 0}, from.position());
    }

    private static Map<String, Pose> blend(Map<String, Pose> from, Map<String, Pose> to, float share) {
        Map<String, Pose> mixed = new LinkedHashMap<>();
        Set<String> bones = new HashSet<>(from.keySet());
        bones.addAll(to.keySet());
        for (String bone : bones) {
            Pose start = from.getOrDefault(bone, Pose.STILL);
            Pose end = to.getOrDefault(bone, Pose.STILL);
            mixed.put(bone, (bone.equals(WINCH) ? nearestBar(start, end) : start).toward(end, share));
        }
        return mixed;
    }

    /** 这一刻不画的骨。 */
    Set<String> hidden(Rig rig, float partial) {
        if (rig instanceof Watercraft craft && !craft.carriesChest()) {
            return Set.of(Watercraft.LOAD_BONE);
        }
        if (rig instanceof BedCrossbow crossbow) {
            double seconds = crossbow.clipSeconds(partial);
            RigClip clip = current(crossbow, seconds);
            boolean shown = clip == null ? crossbow.loaded() : clip.shows(BOLT, seconds);
            return shown ? Set.of() : Set.of(BOLT);
        }
        return Set.of();
    }
}
