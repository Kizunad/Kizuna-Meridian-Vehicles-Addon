package dev.kizuna.meridian.vehicles.client;

import dev.kizuna.meridian.vehicles.VehiclePack;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 一件车船或弩枪的模型；画之前按状态里的样子摆好每根骨。 */
final class RigModel extends Model<RigModel.State> {
    static final class State extends EntityRenderState {
        Map<String, RigClip.Pose> poses = Map.of();
        Set<String> hidden = Set.of();
        float yRot;
        float xRot;
        float wobble;
        final BlockModelRenderState chest = new BlockModelRenderState();
        Vec3 chestAt = Vec3.ZERO;
    }

    private final Map<String, ModelPart> bones = new HashMap<>();

    RigModel(String id) {
        super(RigGeometry.bake(id + ".geo.json"), RenderTypes::entityCutout);
        var lookup = root().createPartLookup();
        for (var bone : VehiclePack.load(id).pivots().keySet()) {
            bones.put(bone, lookup.apply(bone));
        }
    }

    @Override
    public void setupAnim(State state) {
        super.setupAnim(state);
        bones.forEach((name, part) -> part.visible = !state.hidden.contains(name));
        state.poses.forEach((name, pose) -> {
            ModelPart part = bones.get(name);
            float[] turn = pose.rotation();
            float[] shift = pose.position();
            // 数据里 +Y 朝上，原版部件 +Y 朝下：绕左右轴、前后轴的转向和上下位移都要反过来。
            part.xRot -= turn[0] * Mth.DEG_TO_RAD;
            part.yRot += turn[1] * Mth.DEG_TO_RAD;
            part.zRot -= turn[2] * Mth.DEG_TO_RAD;
            part.x += shift[0];
            part.y -= shift[1];
            part.z += shift[2];
        });
    }
}
