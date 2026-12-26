package dev.kizuna.meridian.vehicles.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.kizuna.meridian.vehicles.VehiclePack;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/** 把数据包里的几何搭成能画的部件：逐面贴图，方块三个轴都能转。 */
final class RigGeometry {
    private static final float GROUND = 24;
    private static final int QUARTER_TURN = 90;

    private RigGeometry() { }

    /** 贴图多大。 */
    private record Sheet(float width, float height) { }

    /** 最外一层是空的，几何的 root 是它的子部件。 */
    static ModelPart bake(String path) {
        JsonObject geometry = VehiclePack.read(path).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geometry.getAsJsonObject("description");
        var sheet = new Sheet(description.get("texture_width").getAsFloat(),
                description.get("texture_height").getAsFloat());
        Map<String, ModelPart> top = new LinkedHashMap<>();
        Map<String, Map<String, ModelPart>> children = new HashMap<>();
        Map<String, float[]> pivots = new HashMap<>();
        for (var element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            float[] pivot = point(bone.getAsJsonArray("pivot"));
            String parent = bone.has("parent") ? bone.get("parent").getAsString() : null;
            Map<String, ModelPart> siblings = parent == null ? top : children.get(parent);
            if (siblings == null || children.containsKey(name)) {
                throw new IllegalStateException("几何 " + path + " 的骨 " + name + " 重名，或写在父骨 " + parent + " 前面");
            }
            List<ModelPart.Cube> straight = new ArrayList<>();
            Map<String, ModelPart> own = new LinkedHashMap<>();
            if (bone.has("cubes")) {
                for (var raw : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = raw.getAsJsonObject();
                    if (cube.has("rotation")) {
                        own.put(name + "_" + own.size(), turned(cube, pivot, sheet));
                    } else {
                        straight.add(faced(cube, pivot, sheet));
                    }
                }
            }
            float[] from = parent == null ? new float[3] : pivots.get(parent);
            siblings.put(name, posed(straight, own,
                    PartPose.offset(pivot[0] - from[0], pivot[1] - from[1], pivot[2] - from[2])));
            children.put(name, own);
            pivots.put(name, pivot);
        }
        return posed(List.of(), top, PartPose.ZERO);
    }

    /** 原版的方块不能单独转，转着的自成一个子部件。几何到原版只翻 X 和 Y，三个转角正好原样用；次序同为先 X 后 Y 再 Z。 */
    private static ModelPart turned(JsonObject cube, float[] pivot, Sheet sheet) {
        float[] at = cube.has("pivot") ? point(cube.getAsJsonArray("pivot")) : pivot;
        JsonArray turn = cube.getAsJsonArray("rotation");
        return posed(List.of(faced(cube, at, sheet)), Map.of(),
                PartPose.offsetAndRotation(at[0] - pivot[0], at[1] - pivot[1], at[2] - pivot[2],
                        radians(turn, 0), radians(turn, 1), radians(turn, 2)));
    }

    private static ModelPart posed(List<ModelPart.Cube> cubes, Map<String, ModelPart> children, PartPose pose) {
        ModelPart part = new ModelPart(cubes, children);
        part.setInitialPose(pose);
        part.loadPose(pose);
        return part;
    }

    private static float radians(JsonArray degrees, int axis) {
        return (float) Math.toRadians(degrees.get(axis).getAsFloat());
    }

    /** 逐面贴图的方块：先按原版建一个，再把每个面换成自己算的。 */
    private static ModelPart.Cube faced(JsonObject cube, float[] pivot, Sheet sheet) {
        JsonArray origin = cube.getAsJsonArray("origin");
        JsonArray size = cube.getAsJsonArray("size");
        float[] span = {size.get(0).getAsFloat(), size.get(1).getAsFloat(), size.get(2).getAsFloat()};
        float[] min = {-(origin.get(0).getAsFloat() + span[0]) - pivot[0],
                GROUND - (origin.get(1).getAsFloat() + span[1]) - pivot[1], origin.get(2).getAsFloat() - pivot[2]};
        JsonObject faces = cube.getAsJsonObject("uv");
        EnumSet<Direction> shown = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.values()) {
            if (faces.has(side.getName())) {
                shown.add(side);
            }
        }
        var built = new ModelPart.Cube(0, 0, min[0], min[1], min[2], span[0], span[1], span[2], 0, 0, 0, false,
                sheet.width, sheet.height, shown);
        int index = 0;
        for (Direction side : shown) {
            built.polygons[index++] = face(side, faces.getAsJsonObject(side.getName()), min, span, sheet);
        }
        return built;
    }

    private static ModelPart.Polygon face(Direction side, JsonObject raw, float[] min, float[] span,
                                          Sheet sheet) {
        JsonArray start = raw.getAsJsonArray("uv");
        JsonArray extent = raw.getAsJsonArray("uv_size");
        float u = start.get(0).getAsFloat();
        float v = start.get(1).getAsFloat();
        float width = extent.get(0).getAsFloat();
        float height = extent.get(1).getAsFloat();
        // 顶面和底面在几何里两端是倒着记的，和 PA 的读法一致。
        if (side.getAxis() == Direction.Axis.Y) {
            u += width;
            v += height;
            width = -width;
            height = -height;
        }
        int turns = raw.has("uv_rotation") ? raw.get("uv_rotation").getAsInt() / QUARTER_TURN : 0;
        // 从左上起绕一圈，绕向和原版方块的面相同。
        float[][] ring = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        var vertices = new ModelPart.Vertex[ring.length];
        for (int i = 0; i < ring.length; i++) {
            float across = ring[i][0];
            float down = ring[i][1];
            float[] unit = switch (side) {
                case NORTH -> new float[] {1 - across, down, 0};
                case SOUTH -> new float[] {across, down, 1};
                case WEST -> new float[] {0, down, across};
                case EAST -> new float[] {1, down, 1 - across};
                case UP -> new float[] {across, 0, down};
                case DOWN -> new float[] {across, 1, 1 - down};
            };
            for (int turn = 0; turn < turns; turn++) {
                float previous = across;
                across = down;
                down = 1 - previous;
            }
            vertices[i] = new ModelPart.Vertex(min[0] + span[0] * unit[0], min[1] + span[1] * unit[1],
                    min[2] + span[2] * unit[2], (u + width * across) / sheet.width,
                    (v + height * down) / sheet.height);
        }
        return new ModelPart.Polygon(vertices, new Vector3f(side.getStepX(), -side.getStepY(), side.getStepZ()));
    }

    /** 几何坐标 → 原版模型坐标。 */
    private static float[] point(JsonArray raw) {
        return new float[] {-raw.get(0).getAsFloat(), GROUND - raw.get(1).getAsFloat(), raw.get(2).getAsFloat()};
    }
}
