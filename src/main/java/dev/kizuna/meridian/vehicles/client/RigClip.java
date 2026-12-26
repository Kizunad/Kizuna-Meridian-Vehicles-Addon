package dev.kizuna.meridian.vehicles.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.kizuna.meridian.vehicles.VehiclePack;
import dev.kizuna.meridian.vehicles.crew.CrewPose;
import java.util.LinkedHashMap;
import java.util.Map;

/** 器械自己的一段动作：每根骨每帧的转角（度）和位移（像素），帧间直线插。 */
record RigClip(double seconds, boolean loop, double step, Map<String, Track> bones, Map<String, Track> added,
               Map<String, Double> shownFrom, Map<String, Double> shownUntil) {
    record Track(float[][] rotation, float[][] position) { }

    /** 一根骨这一刻的样子，坐标是数据包里的模型坐标：+Y 上，头朝 −Z。 */
    record Pose(float[] rotation, float[] position) {
        static final Pose STILL = new Pose(new float[3], new float[3]);

        Pose toward(Pose other, float share) {
            return new Pose(mix(rotation, other.rotation, share), mix(position, other.position, share));
        }

        Pose times(float share) {
            return STILL.toward(this, share);
        }

        Pose plus(Pose other) {
            return new Pose(sum(rotation, other.rotation), sum(position, other.position));
        }
    }

    static Map<String, RigClip> load(String id) {
        JsonObject raw = VehiclePack.read(id + VehiclePack.CLIPS);
        double step = raw.get("tick_seconds").getAsDouble();
        Map<String, RigClip> clips = new LinkedHashMap<>();
        for (var entry : raw.getAsJsonObject("clips").entrySet()) {
            JsonObject clip = entry.getValue().getAsJsonObject();
            var loaded = new RigClip(clip.get("seconds").getAsDouble(), clip.get("loop").getAsBoolean(), step,
                    tracks(clip, "bones"), tracks(clip, "add"),
                    moments(clip, "show_from"), moments(clip, "hide_from"));
            clips.put(entry.getKey().substring(CrewPose.PREFIX.length()), loaded);
        }
        return Map.copyOf(clips);
    }

    /** 放到 time 秒时每根骨的样子。 */
    Map<String, Pose> at(double time) {
        return sample(bones, time);
    }

    /** 加在当时姿势上的那一份。 */
    Map<String, Pose> addedAt(double time) {
        return sample(added, time);
    }

    /** 这一刻画不画这根骨。 */
    boolean shows(String bone, double time) {
        return time >= shownFrom.getOrDefault(bone, 0.0) && time < shownUntil.getOrDefault(bone, Double.MAX_VALUE);
    }

    private Map<String, Pose> sample(Map<String, Track> tracks, double time) {
        double wrapped = loop ? time % seconds : Math.min(time, seconds);
        double frame = wrapped / step;
        Map<String, Pose> poses = new LinkedHashMap<>();
        tracks.forEach((bone, track) ->
                poses.put(bone, new Pose(frame(track.rotation, frame), frame(track.position, frame))));
        return poses;
    }

    private static float[] frame(float[][] frames, double at) {
        int index = Math.min((int) at, frames.length - 1);
        int next = Math.min(index + 1, frames.length - 1);
        return mix(frames[index], frames[next], (float) (at - index));
    }

    private static float[] mix(float[] from, float[] to, float share) {
        float[] mixed = new float[from.length];
        for (int i = 0; i < mixed.length; i++) {
            mixed[i] = from[i] + (to[i] - from[i]) * share;
        }
        return mixed;
    }

    private static float[] sum(float[] left, float[] right) {
        float[] total = new float[left.length];
        for (int i = 0; i < total.length; i++) {
            total[i] = left[i] + right[i];
        }
        return total;
    }

    private static Map<String, Double> moments(JsonObject clip, String key) {
        Map<String, Double> moments = new LinkedHashMap<>();
        if (clip.has(key)) {
            clip.getAsJsonObject(key).entrySet().forEach(entry ->
                    moments.put(entry.getKey(), entry.getValue().getAsDouble()));
        }
        return moments;
    }

    private static Map<String, Track> tracks(JsonObject clip, String key) {
        Map<String, Track> tracks = new LinkedHashMap<>();
        if (clip.has(key)) {
            for (var entry : clip.getAsJsonObject(key).entrySet()) {
                JsonObject bone = entry.getValue().getAsJsonObject();
                float[][] rotation = frames(bone.getAsJsonArray("rotation"));
                float[][] position = bone.has("position") ? frames(bone.getAsJsonArray("position"))
                        : new float[rotation.length][3];
                tracks.put(entry.getKey(), new Track(rotation, position));
            }
        }
        return tracks;
    }

    private static float[][] frames(JsonArray raw) {
        float[][] frames = new float[raw.size()][];
        for (int i = 0; i < frames.length; i++) {
            frames[i] = triple(raw.get(i).getAsJsonArray());
        }
        return frames;
    }

    static float[] triple(JsonArray raw) {
        return new float[] {raw.get(0).getAsFloat(), raw.get(1).getAsFloat(), raw.get(2).getAsFloat()};
    }
}
