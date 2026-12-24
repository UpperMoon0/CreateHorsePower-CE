package net.steampn.createhorsepower.blocks.horse_crank;

import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.createmod.catnip.render.CachedBuffers;
import static net.steampn.createhorsepower.utils.CHPBlockPartials.*;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.steampn.createhorsepower.utils.CHPBlockPartials;

public class HorseCrankRender extends KineticBlockEntityRenderer<HorseCrankTileEntity> {
    public HorseCrankRender(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(HorseCrankTileEntity be, float ticks, PoseStack pose, MultiBufferSource buffers,
                              int light, int overlay) {
        // The output spindle alone uses kinetic RPM (or its Flywheel visual).
        super.renderSafe(be, ticks, pose, buffers, light, overlay);
        if (!be.isGin()) return;
        var model = new Assembly(pose, buffers.getBuffer(RenderType.solid()), be.getBlockState(), light);
        var origin = Vec3.atBottomCenterOf(be.getBlockPos());
        double angle = 0;
        boolean anchored = false;
        for (int i = 0; i < 4; i++) {
            var worker = be.sweepWorker(i);
            if (worker == null || (anchored && !be.sweepMoving(i))) continue;
            var relative = worker.getPosition(ticks).subtract(origin);
            angle = Math.atan2(relative.z, relative.x) - i * Math.PI / 2;
            anchored = true;
            if (be.sweepMoving(i)) break;
        }
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotation((float) -angle));
        model.part(DRUM, 0, 0, 0);
        model.part(MAST, 0, 28, 0);
        model.part(CAP, 0, 60, 0);
        for (int i = 0; i < 8; i++) {
            // Adjacent tangential rim segments overlap at their corner joints.
            // Alternate by 1/128 block so neither horizontal surface is coplanar.
            model.part(RIM, 0, 14 + (i % 2) * .125, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-45));
        }
        int radius = Math.round(16 * be.sweepRadius());
        for (int i = 0; i < 4; i++) {
            model.sweep(radius);
            var worker = be.sweepWorker(i);
            if (worker != null) {
                var local = worker.getPosition(ticks).subtract(origin).yRot((float) (angle + i * Math.PI / 2));
                double shoulder = 16 * (local.y + worker.getBbHeight() * .78);
                model.part(YOKE, radius, 47, 0);
                for (int side : new int[]{-1, 1}) {
                    model.trace(radius, side * 7, local.x * 16, shoulder,
                            local.z * 16 + side * worker.getBbWidth() * 6);
                }
            }
            pose.mulPose(Axis.YP.rotationDegrees(-90));
        }
        pose.popPose();
    }

    // All distances below are model pixels. Tile integer lengths instead of stretching UVs.
    private record Assembly(PoseStack pose, VertexConsumer buffer, BlockState state, int light) {
        void part(PartialModel model, double x, double y, double z) {
            pose.pushPose();
            pose.translate(x / 16 - .5, y / 16, z / 16 - .5);
            CachedBuffers.partial(model, state).light(light).renderInto(pose, buffer);
            pose.popPose();
        }

        void span(PartialModel[] models, int length, int x, int y) {
            while (length > 0) {
                int i = Math.min(4, 31 - Integer.numberOfLeadingZeros(length));
                part(models[i], x, y, 0);
                x += 1 << i;
                length -= 1 << i;
            }
        }

        void sweep(int radius) {
            span(BEAMS, radius - 9, 6, 50);
            part(BAND, 11, 50, 0);
            part(BAND, 30, 50, 0);
            if (radius >= 60) part(BAND, radius - 16, 50, 0);
            part(TIP, radius, 50, 0);
            pose.pushPose();
            pose.translate(.25, 1.75, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(45));
            part(BRACE, 0, 0, 0);
            part(BRACE, 16, 0, 0);
            pose.popPose();
        }

        void trace(int x, int z, double endX, double endY, double endZ) {
            double dx = endX - x, dz = endZ - z, dy = endY - 45;
            double horizontal = Math.hypot(dx, dz);
            pose.pushPose();
            pose.translate(x / 16d, 45 / 16d, z / 16d);
            pose.mulPose(Axis.YP.rotation((float) -Math.atan2(dz, dx)));
            pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, horizontal)));
            span(STRAPS, (int) Math.round(Math.hypot(horizontal, dy)), 0, 0);
            pose.popPose();
        }
    }

    @Override
    protected SuperByteBuffer getRotatedModel(HorseCrankTileEntity be, BlockState state) {
        return CachedBuffers.partial(be.isGin() ? CHPBlockPartials.GIN : CHPBlockPartials.HORSE_CRANK_COG, state);
    }
}
