package net.steampn.createhorsepower.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlock;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.api.SubLevelAssemblyHelper", remap = false)
public abstract class SableAssemblyMixin {
    @WrapMethod(method = "moveBlocks", remap = false)
    private static void chp$moveWorkers(ServerLevel level, @Coerce Object transform, Iterable<BlockPos> blocks,
                                        Operation<Void> original) throws ReflectiveOperationException {
        // Preserve iteration order and duplicates, including one-shot iterables.
        var cells = new ArrayList<BlockPos>();
        var hubs = new ArrayList<BlockPos>();
        for (var cursor : blocks) {
            var pos = cursor.immutable();
            cells.add(pos);
            if (level.getBlockState(pos).getBlock() instanceof AbstractHorseCrankBlock) hubs.add(pos);
        }
        if (hubs.isEmpty() || transform.getClass().getMethod("getLevel").invoke(transform) != level) {
            original.call(level, transform, cells);
            return;
        }
        var members = new HashSet<>(cells);
        var machines = new HashMap<BlockPos, BlockPos>();
        for (var pos : hubs) {
            if (!(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be)) continue;
            if (be.isGin() && !members.containsAll(GinStructure.parts(pos))) continue;
            var target = (BlockPos) transform.getClass().getMethod("apply", BlockPos.class).invoke(transform, pos);
            machines.put(pos, target);
        }
        GinStructure.movingTogether(level, machines.keySet(), () -> original.call(level, transform, cells));
        machines.forEach((from, to) -> {
            if (!(level.getBlockEntity(to) instanceof AbstractHorseCrankBlockEntity moved)) return;
            for (var arm : moved.diagnosticArms()) {
                var id = arm.getWorkerUuid();
                if (id != null && level.getEntity(id) instanceof Mob worker)
                    WorkerAttachmentControl.relocate(worker, from, to, arm.crankInstanceUuid());
            }
        });
    }
}
