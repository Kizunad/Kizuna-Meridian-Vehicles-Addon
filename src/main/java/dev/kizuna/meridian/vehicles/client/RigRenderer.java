package dev.kizuna.meridian.vehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** 画一种车船器械。 */
final class RigRenderer extends EntityRenderer<Rig, RigModel.State> {
    static final float MODEL_HEIGHT = 1.5F;
    private static final float HALF_TURN = 180;
    private static final float WOBBLE = 0.15F;
    private static final double MARGIN = 1;
    private static final BlockDisplayContext CHEST = BlockDisplayContext.create();
    private static final double HALF_BLOCK = 0.5;
    private final BlockModelResolver blocks;
    private final RigModel model;
    private final RigMotion motion;
    private final Identifier texture;

    RigRenderer(EntityRendererProvider.Context context, String id) {
        super(context);
        blocks = context.getBlockModelResolver();
        model = new RigModel(id);
        motion = new RigMotion(id);
        texture = texture(id);
    }

    static Identifier texture(String id) {
        return VehiclesMod.id("textures/entity/" + id + ".png");
    }

    @Override
    public RigModel.State createRenderState() {
        return new RigModel.State();
    }

    @Override
    public void extractRenderState(Rig rig, RigModel.State state, float partial) {
        super.extractRenderState(rig, state, partial);
        state.yRot = rig.getYRot(partial);
        state.poses = motion.poses(rig, partial);
        state.hidden = motion.hidden(rig, partial);
        float hurt = Math.max(0, rig.getHurtTime() - partial);
        state.wobble = Mth.sin(hurt) * hurt * rig.getDamage() * rig.getHurtDir() * WOBBLE / 2;
        state.chest.clear();
        boolean ownLoad = rig.pack().pivots().containsKey(Watercraft.LOAD_BONE);
        if (rig instanceof Watercraft craft && craft.carriesChest() && !ownLoad) {
            blocks.update(state.chest, Blocks.CHEST.defaultBlockState(), CHEST);
            state.chestAt = craft.cargoAt();
        }
    }

    @Override
    protected AABB getBoundingBoxForCulling(Rig rig) {
        return rig.getBoundingBox().inflate(MARGIN);
    }

    @Override
    public void submit(RigModel.State state, PoseStack pose, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(HALF_TURN - state.yRot));
        pose.mulPose(Axis.ZP.rotationDegrees(state.wobble));
        pose.scale(-1, -1, 1);
        pose.translate(0, -MODEL_HEIGHT, 0);
        collector.submitModel(model, state, pose, model.renderType(texture), state.lightCoords,
                OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        pose.popPose();
        if (!state.chest.isEmpty()) {
            submitChest(state, pose, collector);
        }
        super.submit(state, pose, collector, camera);
    }

    private static void submitChest(RigModel.State state, PoseStack pose, SubmitNodeCollector collector) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-state.yRot));
        pose.translate(state.chestAt.x - HALF_BLOCK, state.chestAt.y, state.chestAt.z - HALF_BLOCK);
        state.chest.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }
}
