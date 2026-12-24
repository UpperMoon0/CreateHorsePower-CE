package net.steampn.createhorsepower.client.outline;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinHitboxes;
import net.minecraft.core.BlockPos;

/**
 * The actual collision shape remains a fine vanilla-compatible voxel shape.
 * Draw a single oriented rectangular wireframe instead of all its stair-step
 * voxel edges, following Create's TrackBlockOutline transformed selection path.
 */
public final class GinSelectionOutline {
    private GinSelectionOutline() {}
    private static BlockPos lastRenderedOwner;
    private static GinHitboxes.SelectionBox lastRenderedBox;

    /** Used exclusively by the opt-in native graphical acceptance runner. */
    public static GinHitboxes.SelectionBox renderedFor(BlockPos owner) {
        return owner.equals(lastRenderedOwner) ? lastRenderedBox : null;
    }

    public static boolean render(BlockHitResult target, Vec3 cameraPosition, float partialTick,
                                 PoseStack pose, MultiBufferSource buffers) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        var pos = target.getBlockPos();
        if (!mc.level.getWorldBorder().isWithinBounds(pos)) return false;
        if (!(mc.level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity gin)
                || !gin.isGin() || gin.isRemoved()) return false;
        var geometry = gin.ginGeometry();
        Vec3 eye = mc.player.getEyePosition(partialTick);
        Vec3 hit = target.getLocation();
        Vec3 delta = hit.subtract(eye);
        int index = geometry.selectionIndex(eye,hit.add(delta.normalize().scale(.125)),pos);
        if (index < 0) index = geometry.selectionIndexAtPoint(hit,pos);
        if (index < 0) return false;

        // The selected part index belongs to the authoritative tick geometry.
        // Render the corresponding cuboid at the same interpolated orientation
        // as HorseCrankRender so the outline follows rotating hardware smoothly.
        // Reorient the picked snapshot instead of deriving a second mask from
        // occupied sweeps: leads and harnesses have no rigid yoke cuboids.
        var frame = geometry.atAngle(gin.sweepAngle(partialTick));
        var box = frame.selectionBox(index);
        if (box == null) return false;

        Vec3 center = Vec3.atLowerCornerOf(pos).add(box.center()).subtract(cameraPosition);

        Vec3 half = box.halfExtents();
        // Match vanilla's thin black highlight; slight outward expansion
        // avoids drawing the line precisely inside the selected surface.
        final double margin = .002;
        pose.pushPose();
        try {
            pose.translate(center.x,center.y,center.z);
            pose.mulPose(box.orientation());
            LevelRenderer.renderLineBox(pose,buffers.getBuffer(RenderType.lines()),
                    -half.x-margin,-half.y-margin,-half.z-margin,
                    half.x+margin,half.y+margin,half.z+margin,0f,0f,0f,.4f);
        } finally {
            pose.popPose();
        }
        lastRenderedOwner = pos.immutable();
        lastRenderedBox = box;
        return true;
    }
}
