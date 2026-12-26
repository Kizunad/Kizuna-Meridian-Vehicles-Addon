package dev.kizuna.meridian.vehicles;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.SharedConstants;

/** 一段动作的节拍，从剪辑里读：全长几刻，吃力那段从来回的几成到几成。没有吃力段的 from 等于 to。 */
public record Beat(double ticks, double from, double to) {
    static Map<String, Beat> read(JsonObject clips) {
        Map<String, Beat> beats = new LinkedHashMap<>();
        for (var entry : clips.getAsJsonObject("clips").entrySet()) {
            JsonObject clip = entry.getValue().getAsJsonObject();
            JsonObject marks = clip.getAsJsonObject("marks");
            double seconds = clip.get("seconds").getAsDouble();
            double from = mark(marks, "plant", "catch") / seconds;
            double to = mark(marks, "lift", "release") / seconds;
            beats.put(entry.getKey(), new Beat(seconds * SharedConstants.TICKS_PER_SECOND, from, Math.max(from, to)));
        }
        return Map.copyOf(beats);
    }

    private static double mark(JsonObject marks, String pole, String oar) {
        String name = marks.has(pole) ? pole : oar;
        return marks.has(name) ? marks.get(name).getAsDouble() : 0;
    }

    /** 从 start 走到 end（都是来回里的份额）之间，吃了全部力气的几成。 */
    public double drive(double start, double end) {
        double shared = Math.min(end, to) - Math.max(start, from);
        return shared <= 0 ? 0 : shared / (to - from);
    }
}
