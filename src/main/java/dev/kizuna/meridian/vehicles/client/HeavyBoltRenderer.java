package dev.kizuna.meridian.vehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.kizuna.meridian.vehicles.siege.HeavyBolt;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** 画飞着的和扎住的弩枪。 */
final class HeavyBoltRenderer extends EntityRenderer<HeavyBolt, RigModel.State> {
    private static final String ID = "siege_bolt";
    private static final float HALF_TURN = 180;
    /** 扎住时枪头进去多深。 */
    private static final double TIP = 0.9;
    private final RigModel model = new RigModel(ID);
    private final Identifier texture = RigRenderer.texture(ID);

    HeavyBoltRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public RigModel.State createRenderState() {
        return new RigModel.State();
    }

    @Override
    public void extractRenderState(HeavyBolt bolt, RigModel.State state, float partial) {
        super.extractRenderState(bolt, state, partial);
        state.yRot = bolt.getYRot(partial);
        state.xRot = bolt.getXRot(partial);
    }

    @Override
    public void submit(RigModel.State state, PoseStack pose, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        pose.pushPose();
        // 箭的朝向角从 +Z 往 +X，俯仰往上为正，和生物的相反。
        pose.mulPose(Axis.YP.rotationDegrees(HALF_TURN + state.yRot));
        pose.mulPose(Axis.XP.rotationDegrees(state.xRot));
        pose.translate(0, 0, TIP);
        pose.scale(-1, -1, 1);
        pose.translate(0, -RigRenderer.MODEL_HEIGHT, 0);
        collector.submitModel(model, state, pose, model.renderType(texture), state.lightCoords,
                OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
