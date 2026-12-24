package net.steampn.createhorsepower.command;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankAccess;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.content.path.PathEvaluator;
import net.steampn.createhorsepower.content.stats.PathStats;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.content.stats.WorkerStats;

import java.util.Optional;

/**
 * Shared command diagnostics. Platform command classes resolve their
 * version-specific arguments (entity/block ids) and hand the resolved
 * objects to these handlers, so both versions print identical output.
 */
public final class CHPCommandHandlers {
    static String pathSummary(float efficiency, boolean valid, int invalid) {
        return "Path Efficiency: " + Math.round(efficiency) + "% (Valid: " + valid + ", Invalid Tiles: " + invalid + ")";
    }


    private CHPCommandHandlers() {}

    public static int inspectTargetCrank(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("This command must be executed by a player looking at a Horse Crank or Gin."));
            return 0;
        }

        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getViewVector(1.0f).scale(10.0);
        Vec3 endPos = eyePos.add(lookVec);
        BlockHitResult hit = player.level().clip(new ClipContext(eyePos, endPos, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));

        if (hit.getType() != HitResult.Type.BLOCK) {
            source.sendFailure(Component.literal("No block in line of sight (range 10 blocks)."));
            return 0;
        }

        BlockPos hitPos = hit.getBlockPos();
        BlockPos owner = GinStructure.owner(player.level(), hitPos);
        BlockPos pos = owner == null ? hitPos : owner;
        if (!GinStructure.loaded(player.level(), pos)
                || !(player.level().getBlockEntity(pos) instanceof HorseCrankAccess crank)) {
            source.sendFailure(Component.literal("Target block at " + hitPos.toShortString() + " is not an animal power machine."));
            return 0;
        }

        if (crank instanceof net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity machine) {
            source.sendSuccess(() -> Component.literal(machine.statusLine()), false);
            machine.workerDetails(true).lines().forEach(line -> source.sendSuccess(() -> Component.literal(line), false));
        }
        source.sendSuccess(() -> Component.literal("=== Animal Power Diagnostics (" + pos.toShortString() + ") ===").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal("Redstone Mode: ").withStyle(ChatFormatting.YELLOW)
                .append(crank.getRedstoneMode().getDisplayName())
                .append(" (Stopped: " + crank.isStoppedByRedstone() + ")"), false);

        if (crank instanceof AbstractHorseCrankBlockEntity machine && machine.isGin()) {
            source.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                    "Team output: %.2f RPM, %.2f SU | path efficiency %.1f%%",
                    machine.getGeneratedSpeed(), machine.getMachineStress(),
                    machine.getEfficiencyPercent())).withStyle(ChatFormatting.BLUE), false);
            int slot = 0;
            for (var arm : machine.diagnosticArms()) {
                int number = ++slot;
                if (arm.getWorkerUuid() == null) continue;
                source.sendSuccess(() -> Component.literal("=== Sweep " + number + " ===").withStyle(ChatFormatting.GOLD), false);
                inspectDrive(source, player, arm);
            }
            if (machine.occupied() == 0) source.sendSuccess(() -> Component.literal("No workers attached"), false);
        } else {
            inspectDrive(source, player, crank.engine());
        }
        return 1;
    }

    private static void inspectDrive(CommandSourceStack source, ServerPlayer player, HorseCrankEngine crank) {
        if (!crank.getCachedWorkerName().isEmpty()) {
            source.sendSuccess(() -> Component.literal("Worker: ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(crank.getCachedWorkerName()).withStyle(ChatFormatting.WHITE)), false);
            source.sendSuccess(() -> Component.literal(String.format("  Effective Base RPM: %.2f", crank.getEffectiveBaseRpm())), false);
            source.sendSuccess(() -> Component.literal(String.format("  Effective Base Stress: %.2f SU", crank.getEffectiveBaseStress())), false);
            if (crank.getSpeedBonusPercent() != 0) {
                source.sendSuccess(() -> Component.literal(String.format("  Speed Bonus: %+.1f%%", crank.getSpeedBonusPercent())).withStyle(ChatFormatting.AQUA), false);
            }
            if (crank.getHealthBonusPercent() != 0) {
                source.sendSuccess(() -> Component.literal(String.format("  Health Bonus: %+.1f%%", crank.getHealthBonusPercent())).withStyle(ChatFormatting.LIGHT_PURPLE), false);
            }
        } else {
            source.sendSuccess(() -> Component.literal("Worker: None attached").withStyle(ChatFormatting.GRAY), false);
        }

        source.sendSuccess(() -> Component.literal(pathSummary(crank.getEfficiencyPercent(), crank.hasValidWorkingBlocks, crank.getInvalidBlockCount())).withStyle(ChatFormatting.GREEN), false);
        source.sendSuccess(() -> Component.literal(String.format("Mechanical Output: %.2f RPM", crank.generatedSpeed())).withStyle(ChatFormatting.BLUE), false);
        source.sendSuccess(() -> Component.literal(String.format("Visual Gait: %.2f blocks/s at radius %.2f",
                crank.getVisualGroundSpeed(), crank.getWorkerRadius())).withStyle(ChatFormatting.AQUA), false);

        if (crank.getWorkerUuid() != null) {
            source.sendSuccess(() -> Component.literal("Worker UUID: " + crank.getWorkerUuid()), false);
        }
        Mob loadedWorker = crank.getLoadedWorkerForDiagnostics();
        if (loadedWorker != null) {
            ResourceLocation workerType = BuiltInRegistries.ENTITY_TYPE.getKey(loadedWorker.getType());
            Entity holder = loadedWorker.getLeashHolder();
            String leash = holder == null ? "none"
                    : holder.getType().toString() + " @ " + holder.blockPosition().toShortString();
            source.sendSuccess(() -> Component.literal("Worker Type: " + workerType), false);
            WorkerResolver.ResolvedWorker resolved = WorkerResolver.resolve(loadedWorker, crank.machinePolicy().id().toString());
            source.sendSuccess(() -> Component.literal("Profile Source: " + resolved.source()), false);
            source.sendSuccess(() -> Component.literal("Machine Override: " + resolved.machineOverrideApplied()
                    + " (" + resolved.machineId() + ")"), false);
            source.sendSuccess(() -> Component.literal("Leash Holder: " + leash), false);
            source.sendSuccess(() -> Component.literal("Markers: attachment=" + WorkerAttachmentControl.hasMarker(loadedWorker)
                    + " ai=" + WorkerActivityControl.hasMarker(loadedWorker)), false);
            BlockPos recoveryPos = WorkerAttachmentControl.markerCrankPos(loadedWorker);
            if (recoveryPos != null) {
                source.sendSuccess(() -> Component.literal("Recovery Anchor: " + recoveryPos.toShortString()
                        + " (chunk loaded=" + player.level().hasChunkAt(recoveryPos) + ")"), false);
            }
        }

    }

    public static int inspectWorker(CommandSourceStack source, EntityType<?> type, ResourceLocation id) {
        Optional<WorkerStats> statsOpt = WorkerResolver.getBaseStats(type);
        if (statsOpt.isEmpty()) {
            source.sendFailure(Component.literal("No WorkerStats profile found for " + id));
            return 0;
        }

        WorkerStats stats = statsOpt.get();
        source.sendSuccess(() -> Component.literal("=== Worker Profile: " + id + " ===").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal(String.format("Base RPM: %.2f", stats.baseRpm())), false);
        source.sendSuccess(() -> Component.literal(String.format("Base Stress: %.2f SU", stats.stressCapacity())), false);
        source.sendSuccess(() -> Component.literal(String.format("Movement Radius: %.2f blocks", stats.movementRadius())), false);
        source.sendSuccess(() -> Component.literal(String.format("Speed Scaling: %.2f", stats.speedScaling())), false);
        source.sendSuccess(() -> Component.literal(String.format("Health Scaling: %.2f", stats.healthScaling())), false);
        source.sendSuccess(() -> Component.literal("Requires Tamed: " + stats.requiresTamed()), false);
        source.sendSuccess(() -> Component.literal("Allow Baby: " + stats.allowBaby()), false);

        return 1;
    }

    public static int inspectPath(CommandSourceStack source, Block block, ResourceLocation id) {
        Optional<PathStats> statsOpt = PathEvaluator.getPathStats(block);
        if (statsOpt.isEmpty()) {
            source.sendFailure(Component.literal("Block " + id + " is not a valid Horse Crank path material."));
            return 0;
        }

        PathStats stats = statsOpt.get();
        source.sendSuccess(() -> Component.literal("=== Path Material: " + id + " ===").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal(String.format("Speed Multiplier: %.2fx (%d%% efficiency)", stats.speedMultiplier(), Math.round(stats.speedMultiplier() * 100))), false);
        source.sendSuccess(() -> Component.literal(String.format("Stress Multiplier: %.2fx", stats.stressMultiplier())), false);

        return 1;
    }
}
