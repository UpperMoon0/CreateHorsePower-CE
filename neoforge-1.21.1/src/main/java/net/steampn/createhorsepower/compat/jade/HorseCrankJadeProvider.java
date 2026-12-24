package net.steampn.createhorsepower.compat.jade;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.CreateHorsePower;
import net.steampn.createhorsepower.blocks.crank.GinTooltip;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankBlock;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankTileEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

public enum HorseCrankJadeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    private static final ResourceLocation UID = CreateHorsePower.asResource("horse_crank_info");

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (!(accessor.getBlockEntity() instanceof HorseCrankTileEntity crank)) return;
        if (crank.isGin()) {
            data.put(GinTooltip.DATA_KEY, crank.ginTooltipSnapshot());
            return;
        }
        boolean hasWorker = accessor.getBlockState().getValue(HorseCrankBlock.HAS_WORKER);
        data.putBoolean("HasWorker", hasWorker);
        data.putString("ArmStatus", crank.workerDetails(false));

        data.putBoolean("StoppedRedstone", crank.isStoppedByRedstone());
        data.putBoolean("WorkerResolved", crank.isWorkerResolved());
        data.putBoolean("WorkerEligible", crank.isWorkerEligible());
        data.putBoolean("ValidPath", crank.hasValidWorkingBlocks());
        data.putBoolean("ZeroOutputPath", crank.engine().hasZeroPathOutput());
        data.putBoolean("ZeroOutputOverride", crank.engine().hasNonPathZeroOutput());
        data.putBoolean("ScriptVetoed", crank.isScriptVetoed());
        data.putBoolean("IsWorking", crank.isWorking());
        data.putString("WorkerName", crank.getCachedWorkerName());
        if (hasWorker) {
            data.putString("Attachment", crank.engine().attachmentMode().serializedName());
            data.putFloat("AttachmentRpmMultiplier", crank.engine().attachmentRpmMultiplier());
            data.putFloat("AttachmentStressMultiplier", crank.engine().attachmentStressMultiplier());
        }
        data.putFloat("SpeedBonus", crank.getSpeedBonusPercent());
        data.putFloat("HealthBonus", crank.getHealthBonusPercent());
        data.putInt("Efficiency", (int) crank.getEfficiencyPercent());
        data.putInt("Coverage", crank.getCoveragePercent());
        data.putInt("InvalidBlocks", crank.getInvalidBlockCount());
        data.putString("RedstoneMode", crank.getRedstoneMode().getDisplayName().getString());
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (data.contains(GinTooltip.DATA_KEY)) {
            GinTooltip.lines(data.getCompound(GinTooltip.DATA_KEY), accessor.showDetails(), true).forEach(tooltip::add);
            return;
        }
        if (!data.contains("HasWorker")) return;
        data.getString("ArmStatus").lines().forEach(line -> tooltip.add(Component.literal(line)));

        boolean hasWorker = data.getBoolean("HasWorker");
        if (!hasWorker) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.no_worker").withStyle(ChatFormatting.GRAY));
            return;
        }

        if (data.getBoolean("StoppedRedstone")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.stopped_redstone").withStyle(ChatFormatting.RED));
        } else if (!data.getBoolean("WorkerResolved")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.worker_unloaded").withStyle(ChatFormatting.YELLOW));
        } else if (!data.getBoolean("WorkerEligible")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.worker_ineligible").withStyle(ChatFormatting.RED));
        } else if (!data.getBoolean("ValidPath")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.invalid_path", data.getInt("InvalidBlocks")).withStyle(ChatFormatting.RED));
        } else if (data.getBoolean("ScriptVetoed")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.vetoed").withStyle(ChatFormatting.YELLOW));
        } else if (data.getBoolean("ZeroOutputPath")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.zero_output_path").withStyle(ChatFormatting.RED));
        } else if (data.getBoolean("ZeroOutputOverride")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.zero_output_override").withStyle(ChatFormatting.YELLOW));
        } else if (data.getBoolean("IsWorking")) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.working").withStyle(ChatFormatting.GREEN));
        }

        String workerName = data.getString("WorkerName");
        var attachmentBonus = GinTooltip.attachmentBonus(data);
        if (!workerName.isEmpty()) {
            tooltip.add((attachmentBonus.isPresent()
                    ? Component.translatable("tooltip.createhorsepower.goggles.worker_with_attachment", workerName, attachmentBonus.get())
                    : Component.translatable("tooltip.createhorsepower.goggles.worker", workerName)).withStyle(ChatFormatting.WHITE));
        } else {
            attachmentBonus.ifPresent(attachment -> tooltip.add(
                    Component.translatable("tooltip.createhorsepower.goggles.attachment", attachment).withStyle(ChatFormatting.GRAY)));
        }

        int eff = data.getInt("Efficiency");
        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.path_efficiency", eff + "%").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.path_coverage", data.getInt("Coverage") + "%").withStyle(ChatFormatting.GRAY));

        float speedBonus = data.getFloat("SpeedBonus");
        if (speedBonus != 0) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.speed_bonus", String.format("%+.1f%%", speedBonus)).withStyle(ChatFormatting.AQUA));
        }
        float healthBonus = data.getFloat("HealthBonus");
        if (healthBonus != 0) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.health_bonus", String.format("%+.1f%%", healthBonus)).withStyle(ChatFormatting.LIGHT_PURPLE));
        }

        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.redstone_mode", data.getString("RedstoneMode")).withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
