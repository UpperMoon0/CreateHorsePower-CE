package net.steampn.createhorsepower.client.attachment;

import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinAttachmentAppearance;
import net.steampn.createhorsepower.client.ponders.PonderPlaybackProbe;
import net.steampn.createhorsepower.client.ponders.PonderSweepPreview;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;

/** Presentation only. Never changes the actual leash holder or worker ownership. */
public final class GinLeadAnchor {
    private GinLeadAnchor() {}

    public static Vec3 redirect(Entity entity, Entity holder, float partialTick, Vec3 vanilla) {
        if (!(entity instanceof Mob mob) || !(holder instanceof LeashFenceKnotEntity knot)
                || mob.level() != holder.level() || mob.getLeashHolder() != holder) return vanilla;
        var level = mob.level();
        var pos = knot.blockPosition();
        if (!(level instanceof PonderLevel) && !level.hasChunkAt(pos)) return vanilla;
        if (!(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity gin)) return vanilla;
        if (!gin.isGin()) {
            PonderPlaybackProbe.crankLeadRendered(gin, mob, vanilla);
            return vanilla;
        }
        var preview = PonderSweepPreview.get(gin);
        for (int slot = 0; slot < 4; slot++) {
            var worker = preview == null ? gin.sweepWorker(slot) : preview.worker(slot);
            var mode = preview == null ? gin.sweepAttachmentMode(slot) : preview.mode(slot);
            // A vanilla knot can also hold foreign mobs. Redirect only the exact resolved
            // Gin worker and vanilla leash mode, never other animals or the Crank.
            if (worker != mob || mode != AttachmentMode.VANILLA_LEASH) continue;
            double angle = preview == null ? gin.sweepAngle(partialTick) : preview.angle(gin, partialTick);
            Vec3 tip = GinAttachmentAppearance.leadAnchor(pos, gin.sweepRadius(), angle, slot);
            PonderPlaybackProbe.ginLeadRendered(gin, mob, slot, tip, angle);
            return net.steampn.createhorsepower.blocks.crank.MachineSpace.at(level, pos).world(tip);
        }
        return vanilla;
    }
}
