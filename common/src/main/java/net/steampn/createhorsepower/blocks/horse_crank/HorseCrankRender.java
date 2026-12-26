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
import net.steampn.createhorsepower.blocks.crank.GinAttachmentAppearance;

public class HorseCrankRender extends KineticBlockEntityRenderer<HorseCrankTileEntity> {
    public HorseCrankRender(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(HorseCrankTileEntity be, float ticks, PoseStack pose, MultiBufferSource buffers,
                              int light, int overlay) {
        // The output spindle alone uses kinetic RPM (or its Flywheel visual).
        super.renderSafe(be, ticks, pose, buffers, light, overlay);
        net.steampn.createhorsepower.client.ponders.PonderPlaybackProbe.spindleRendered(be);
        var model = new Assembly(pose, buffers.getBuffer(RenderType.solid()), be.getBlockState(), light);
        var origin = Vec3.atBottomCenterOf(be.getBlockPos());
        var space = net.steampn.createhorsepower.blocks.crank.MachineSpace.at(be.getLevel(), be.getBlockPos());
        var preview = net.steampn.createhorsepower.client.ponders.PonderSweepPreview.get(be);
        if (!be.isGin()) {
            var worker = preview == null ? be.sweepWorker(0) : preview.worker(0);
            var mode = preview == null ? be.sweepAttachmentMode(0) : preview.mode(0);
            if (worker != null && worker.getLeashHolder() == null) {
                var appearance = GinAttachmentAppearance.of(mode);
                if (appearance.leatherTraces() > 0) {
                    // Fixed crank housing to worker's shoulders, with no fake vanilla knot.
                    Vec3 relative = space.local(worker.getPosition(ticks)).subtract(origin);
                    double bearing = Math.atan2(relative.z, relative.x);
                    Vec3 local = relative.yRot((float) bearing);
                    double shoulder = 16 * (local.y + worker.getBbHeight() * .78);
                    pose.pushPose();
                    pose.translate(.5, 0, .5);
                    pose.mulPose(Axis.YP.rotation((float) -bearing));
                    if (appearance.leatherTraces() == 2) {
                        for (int side : new int[]{-1, 1}) model.trace(5, 7, side,
                                local.x*16, shoulder, local.z*16+side*worker.getBbWidth()*6, appearance.traceWidth());
                    } else model.trace(5, 7, 0, local.x*16, shoulder, local.z*16, appearance.traceWidth());
                    pose.popPose();
                    net.steampn.createhorsepower.client.ponders.PonderPlaybackProbe.crankHarnessRendered(be, worker, appearance);
                }
            }
            return;
        }
        double angle = preview == null ? be.sweepAngle(ticks) : preview.angle(be, ticks);
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotation((float) -angle));
        model.part(DRUM, 0, 0, 0);
        model.part(MAST, 0, 28, 0);
        model.part(CAP, 0, 60, 0);
        for (int i = 0; i < 8; i++) {
            // Adjacent tangential rim segments overlap at their corner joints.
            // Alternate by 1/128 block so neither horizontal surface is coplanar.
            if (i % 2 == 0) model.part(RIM_CLIP, 0, 14, 0);
            model.part(RIM, 0, 14 + (i % 2) * .125, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-45));
        }
        int radius = Math.round(16 * be.sweepRadius());
        for (int i = 0; i < 4; i++) {
            model.sweep(radius);
            var worker = preview == null ? be.sweepWorker(i) : preview.worker(i);
            if (worker != null) {
                var mode = preview == null ? be.sweepAttachmentMode(i) : preview.mode(i);
                var appearance = GinAttachmentAppearance.of(mode);
                var local = space.local(worker.getPosition(ticks)).subtract(origin).yRot((float) (angle + i * Math.PI / 2));
                double shoulder = 16 * (local.y + worker.getBbHeight() * .78);
                // Vanilla lead uses the actual native rope renderer with its endpoint
                // redirected to this arm. Do not draw a duplicate trace or crossbar.
                if (appearance.rigidYoke()) model.part(YOKE, radius, 47, 0);
                if (appearance.leatherTraces() == 2) {
                    for (int side : new int[]{-1, 1}) {
                        model.trace(radius, appearance.rigidYoke() ? 45 : 47, side * (appearance.rigidYoke() ? 7 : 2),
                                local.x * 16, shoulder, local.z * 16 + side * worker.getBbWidth() * 6, appearance.traceWidth());
                    }
                } else if (appearance.leatherTraces() == 1) {
                    model.trace(radius, 47, 0, local.x * 16, shoulder, local.z * 16, appearance.traceWidth());
                }
                net.steampn.createhorsepower.client.ponders.PonderPlaybackProbe.ginEquipmentRendered(be, i, appearance);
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
            part(BAND, 7, 50, 0);
            part(TIP, radius, 50, 0);
            pose.pushPose();
            pose.translate(.25, 1.75, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(45));
            part(BRACE, 0, 0, 0);
            part(BRACE, 16, 0, 0);
            pose.popPose();
        }

        void trace(int x, int y, int z, double endX, double endY, double endZ, float width) {
            double dx = endX - x, dz = endZ - z, dy = endY - y;
            double horizontal = Math.hypot(dx, dz);
            pose.pushPose();
            pose.translate(x / 16d, y / 16d, z / 16d);
            pose.mulPose(Axis.YP.rotation((float) -Math.atan2(dz, dx)));
            pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, horizontal)));
            pose.scale(1, width, width);
            span(STRAPS, (int) Math.round(Math.hypot(horizontal, dy)), 0, 0);
            pose.popPose();
        }
    }

    @Override
    protected SuperByteBuffer getRotatedModel(HorseCrankTileEntity be, BlockState state) {
        return CachedBuffers.partial(be.isGin() ? CHPBlockPartials.GIN : CHPBlockPartials.HORSE_CRANK_COG, state);
    }
}
