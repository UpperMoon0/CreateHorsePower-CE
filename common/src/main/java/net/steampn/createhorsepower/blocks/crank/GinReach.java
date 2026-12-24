package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.utils.CHPTags;

/** Server evidence for interactions on a visible remote part of the owning block.
 * Never expands reach for another block, bypasses claim/permission checks, or
 * turns an arbitrary item placement at a distant Gin controller into a valid use. */
public final class GinReach {
    private GinReach(){}
    private static final double TICK_TOLERANCE=.25;

    private static AbstractHorseCrankBlockEntity owner(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        if(!level.hasChunkAt(pos))return null;
        return level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be && be.isGin() && !be.isRemoved()?be:null;
    }
    private static boolean allowedItem(ServerPlayer player,InteractionHand hand,AbstractHorseCrankBlockEntity be){
        var stack=player.getItemInHand(hand);
        if(stack.isEmpty()||AllItems.WRENCH.isIn(stack)||stack.is(CHPTags.Items.ATTACHMENT_ITEMS)
                ||AttachmentProfileRegistry.resolve(stack).isPresent())return true;
        var rules=MachineRules.gin();
        return rules.feed()>0 && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(rules.food());
    }
    private static boolean finite(Vec3 vec){
        return Double.isFinite(vec.x)&&Double.isFinite(vec.y)&&Double.isFinite(vec.z);
    }
    /** A real OUTLINE ray towards the packet hit, not a distance to the machine center. */
    public static BlockHitResult canonicalRemoteHit(ServerPlayer player,InteractionHand hand,BlockHitResult packet,double reach){
        BlockPos pos=packet.getBlockPos();
        Vec3 reported=packet.getLocation(), center=Vec3.atCenterOf(pos);
        Vec3 offset=reported.subtract(center);
        if(!finite(reported)||Math.abs(offset.x)<1.0000001&&Math.abs(offset.y)<1.0000001&&Math.abs(offset.z)<1.0000001)return null;
        var be=owner(player,pos);
        if(be==null||!allowedItem(player,hand,be))return null;
        Vec3 eye=player.getEyePosition(),delta=reported.subtract(eye);
        double distance=delta.length();
        if(distance<1e-6||distance>reach+TICK_TOLERANCE)return null;
        Vec3 end=eye.add(delta.normalize().scale(Math.min(reach+TICK_TOLERANCE,distance+TICK_TOLERANCE)));
        var hit=player.serverLevel().clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos)
                ||hit.getLocation().distanceToSqr(reported)>TICK_TOLERANCE*TICK_TOLERANCE)return null;
        // Keep vanilla controller interaction and permission logic; only the
        // validated part hit is normalized to the controller's accepted local hit.
        return new BlockHitResult(center,hit.getDirection(),pos,false);
    }
    /** Dig packets contain no hit point. Only the currently aimed, visible part qualifies. */
    public static boolean canBreakPart(ServerPlayer player,BlockPos pos,double reach){
        if(owner(player,pos)==null)return false;
        Vec3 eye=player.getEyePosition(),end=eye.add(player.getViewVector(1).scale(reach+TICK_TOLERANCE));
        var hit=player.serverLevel().clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
}
