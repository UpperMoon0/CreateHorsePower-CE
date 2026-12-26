package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayerGameMode;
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

    // Only the exact native call carrying a normalized hit may suppress item callbacks.
    // The scope is not a reach grant, and its lifetime never includes another packet.
    private record NormalizedUse(ServerPlayer player, InteractionHand hand, BlockHitResult hit, boolean enteredWithWrench) {}
    private static final ThreadLocal<NormalizedUse> NORMALIZED = new ThreadLocal<>();

    public static InteractionResult useNormalized(ServerPlayerGameMode gameMode, ServerPlayer player,
                                                  Level level, ItemStack stack, InteractionHand hand,
                                                  BlockHitResult hit) {
        NormalizedUse previous = NORMALIZED.get();
        NORMALIZED.set(new NormalizedUse(player, hand, hit, AllItems.WRENCH.isIn(stack)));
        try {
            return gameMode.useItemOn(player, level, stack, hand, hit);
        } finally {
            if (previous == null) NORMALIZED.remove();
            else NORMALIZED.set(previous);
        }
    }

    /** A normalized hit is valid only for the Gin's block interaction.
     * Create's actual wrench invokes IWrenchable through its item callback. */
    public static boolean machineOnlyItemUse(ServerPlayer player, InteractionHand hand,
                                             BlockPos pos, BlockHitResult hit) {
        NormalizedUse use = NORMALIZED.get();
        return use != null && use.player() == player && use.hand() == hand && use.hit() == hit
                && pos.equals(hit.getBlockPos())
                && (!use.enteredWithWrench() || !AllItems.WRENCH.isIn(player.getItemInHand(hand)));
    }

    private static AbstractHorseCrankBlockEntity owner(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        if(!level.hasChunkAt(pos))return null;
        return level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be && be.isGin() && !be.isRemoved()?be:null;
    }
    public static boolean isMachineInteraction(net.minecraft.world.item.ItemStack stack){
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
        if(be==null||!isMachineInteraction(player.getItemInHand(hand)))return null;
        Vec3 eye=player.getEyePosition(),delta=MachineSpace.at(player.serverLevel(), pos).world(reported).subtract(eye);
        double distance=delta.length();
        if(!finite(delta)||distance<1e-6||distance>reach+TICK_TOLERANCE)return null;
        Vec3 end=eye.add(delta.normalize().scale(Math.min(reach+TICK_TOLERANCE,distance+TICK_TOLERANCE)));
        var hit=player.serverLevel().clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos)
                ||hit.getLocation().distanceToSqr(reported)>TICK_TOLERANCE*TICK_TOLERANCE)return null;
        // Keep vanilla controller interaction and permission logic; only the
        // validated part hit is normalized to the controller's accepted local hit.
        return new BlockHitResult(center,hit.getDirection(),pos,false);
    }
    /** Invoked only after the loader has processed the original clicked proxy.
     * The canonical master hit is passed through native useItemOn a second time,
     * so claim and item-use rules apply to both physical cells. */
    public static BlockHitResult canonicalProxyHit(ServerPlayer player,InteractionHand hand,BlockHitResult packet,double reach) {
        var level = player.serverLevel();
        BlockPos proxy = packet.getBlockPos();
        BlockPos hub = GinStructure.owner(level, proxy);
        if (hub == null || hub.equals(proxy) || !level.mayInteract(player, proxy) || !level.mayInteract(player, hub)
                || owner(player,hub) == null || !isMachineInteraction(player.getItemInHand(hand))) return null;
        Vec3 reported = packet.getLocation();
        if (!finite(reported) || !insideCell(proxy, reported)) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 delta = MachineSpace.at(level, proxy).world(reported).subtract(eye);
        double distance = delta.length();
        if (!finite(delta) || distance < 1e-6 || distance > reach + TICK_TOLERANCE) return null;
        Vec3 end = eye.add(delta.normalize().scale(Math.min(reach + TICK_TOLERANCE, distance + TICK_TOLERANCE)));
        var hit = level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if (hit.getType() != HitResult.Type.BLOCK
                || !hub.equals(GinStructure.owner(level, hit.getBlockPos())) || !insideCell(proxy, hit.getLocation())
                || hit.getLocation().distanceToSqr(reported) > TICK_TOLERANCE * TICK_TOLERANCE) return null;
        return new BlockHitResult(Vec3.atCenterOf(hub),hit.getDirection(),hub,false);
    }

    private static boolean insideCell(BlockPos cell, Vec3 point) {
        Vec3 offset = point.subtract(Vec3.atCenterOf(cell));
        return Math.abs(offset.x) <= .50001 && Math.abs(offset.y) <= .50001 && Math.abs(offset.z) <= .50001;
    }

    /** Dig packets contain no hit point. Only the currently aimed, visible part qualifies. */
    public static boolean canBreakPart(ServerPlayer player,BlockPos pos,double reach){
        if(owner(player,pos)==null)return false;
        Vec3 eye=player.getEyePosition(),end=eye.add(player.getViewVector(1).scale(reach+TICK_TOLERANCE));
        var hit=player.serverLevel().clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
}
