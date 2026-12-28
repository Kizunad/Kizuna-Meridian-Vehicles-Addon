package dev.kizuna.meridian.vehicles;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 一件车船器械的数据：人站哪坐哪、受击箱、骨的枢轴、吃水多深、每段动作的节拍。
 * 长度单位是格，+X 左、+Y 上、+Z 前，原点在底面正中。
 */
public record VehiclePack(String id, Map<String, Mount> mounts, List<HullBox> hull, Map<String, Vec3> pivots,
                          double waterline, Map<String, Beat> beats) {
    private static final String FOLDER = "/assets/" + VehiclesMod.MOD_ID + "/vehicle/";
    public static final String CLIPS = ".clips.json";

    /** 一个挂点；yaw 是脸朝哪，0 朝前，正数往左。 */
    public record Mount(Vec3 at, Pose pose, float yaw) { }

    public enum Pose { STAND, SIT, NONE }

    /** 跟着一根骨的受击箱。 */
    public record HullBox(String bone, AABB box) { }

    public static VehiclePack load(String id) {
        JsonObject raw = read(id + ".json");
        Map<String, Mount> mounts = new LinkedHashMap<>();
        for (var entry : raw.getAsJsonObject("mounts").entrySet()) {
            JsonObject mount = entry.getValue().getAsJsonObject();
            Pose pose = Pose.valueOf(mount.get("pose").getAsString().toUpperCase(Locale.ROOT));
            mounts.put(entry.getKey(), new Mount(vec(mount.getAsJsonArray("at")), pose, mount.get("yaw").getAsFloat()));
        }
        List<HullBox> hull = new ArrayList<>();
        for (var element : raw.getAsJsonArray("hitboxes")) {
            JsonObject box = element.getAsJsonObject();
            Vec3 center = vec(box.getAsJsonArray("center"));
            Vec3 half = vec(box.getAsJsonArray("half"));
            hull.add(new HullBox(box.get("bone").getAsString(), new AABB(center.subtract(half), center.add(half))));
        }
        Map<String, Vec3> pivots = new LinkedHashMap<>();
        raw.getAsJsonObject("pivots_blocks").entrySet()
                .forEach(entry -> pivots.put(entry.getKey(), vec(entry.getValue().getAsJsonArray())));
        var waterline = raw.get("waterline_blocks");
        double draught = waterline.isJsonNull() ? 0 : waterline.getAsDouble();
        boolean moving = VehiclePack.class.getResource(FOLDER + id + CLIPS) != null;
        Map<String, Beat> beats = moving ? Beat.read(read(id + CLIPS)) : Map.of();
        return new VehiclePack(id, Map.copyOf(mounts), List.copyOf(hull), Map.copyOf(pivots), draught, beats);
    }

    /** 模组自带的 json；缺了就是包坏了，直接报错。 */
    public static JsonObject read(String file) {
        try (var stream = VehiclePack.class.getResourceAsStream(FOLDER + file)) {
            if (stream == null) {
                throw new IllegalStateException("模组里缺文件 " + file);
            }
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return JsonParser.parseString(text).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("读不了文件 " + file, exception);
        }
    }

    public Mount mount(String name) {
        Mount mount = mounts.get(name);
        if (mount == null) {
            throw new IllegalArgumentException(id + " 没有挂点 " + name);
        }
        return mount;
    }

    /** 从 from 到 to 这条线最先碰到这些块的地方；两点都在模型坐标里。 */
    public static Optional<Vec3> clip(List<HullBox> parts, Vec3 from, Vec3 to, double margin) {
        Vec3 nearest = null;
        for (HullBox part : parts) {
            AABB box = part.box().inflate(margin);
            Vec3 hit = box.contains(from) ? from : box.clip(from, to).orElse(null);
            if (hit != null && (nearest == null || hit.distanceToSqr(from) < nearest.distanceToSqr(from))) {
                nearest = hit;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** 模型坐标里的一段位移转到世界里；yaw 是原版的朝向角。 */
    public static Vec3 toWorld(Vec3 local, float yaw) {
        return local.yRot(-yaw * Mth.DEG_TO_RAD);
    }

    public static Vec3 toLocal(Vec3 offset, float yaw) {
        return offset.yRot(yaw * Mth.DEG_TO_RAD);
    }

    /** 一个箱子转过 yaw 之后的外框。 */
    public static AABB turned(AABB box, float yaw) {
        Vec3 center = toWorld(box.getCenter(), yaw);
        double sin = Math.abs(Mth.sin(yaw * Mth.DEG_TO_RAD));
        double cos = Math.abs(Mth.cos(yaw * Mth.DEG_TO_RAD));
        double width = box.getXsize() * cos + box.getZsize() * sin;
        double length = box.getXsize() * sin + box.getZsize() * cos;
        return AABB.ofSize(center, width, box.getYsize(), length);
    }

    private static Vec3 vec(JsonArray raw) {
        return new Vec3(raw.get(0).getAsDouble(), raw.get(1).getAsDouble(), raw.get(2).getAsDouble());
    }
}
