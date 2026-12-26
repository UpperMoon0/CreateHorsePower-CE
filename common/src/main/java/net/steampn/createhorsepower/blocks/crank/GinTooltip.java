package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shared compact presentation of authoritative Gin observations for Jade and Create goggles. */
public final class GinTooltip {
    public static final String DATA_KEY = "GinTooltip";
    private static final String PREFIX = "tooltip.createhorsepower.gin.";
    private static final String[] TRAITS = {"Rpm", "Stress", "Efficiency", "Workload", "Fatigue"};
    private GinTooltip() {}

    static CompoundTag capture(AbstractHorseCrankBlockEntity machine, HorseCrankEngine[] arms,
                               MachineRules rules, String structureProblem, float capacity) {
        var tag = new CompoundTag();
        tag.putInt("Occupied", machine.occupied());
        tag.putInt("Slots", rules.slots());
        tag.putInt("Minimum", rules.minimum());
        float rpm = machine.getGeneratedSpeed();
        tag.putFloat("Rpm", rpm);
        tag.putFloat("Stress", PowerOutput.stressFromCapacity(rpm, capacity));
        tag.putInt("Efficiency", Math.round(machine.getEfficiencyPercent()));
        tag.putString("Redstone", machine.getRedstoneMode().getSerializedName());
        tag.putString("Comparator", rules.comparator());
        if (machine.level() != null)
            tag.putInt("Signal", HorseCrankInteractions.comparatorOutput(machine.level(), machine.pos()));
        String status;
        if (!structureProblem.isEmpty()) status = structureStatus(structureProblem);
        else if (machine.occupied() == 0) status = "empty";
        else if (machine.isStoppedByRedstone()) status = "redstone";
        else if (rpm != 0) status = "working";
        else if (machine.occupied() < rules.minimum()) status = "minimum";
        else status = "idle";
        tag.putString("Status", status);
        var workers = new ListTag();
        for (int i = 0; i < arms.length; i++) {
            if (arms[i].getWorkerUuid() == null) continue;
            var worker = arms[i].ginTooltipWorker();
            worker.putInt("Slot", i + 1);
            worker.putFloat("AttachmentRpmMultiplier", arms[i].attachmentRpmMultiplier());
            worker.putFloat("AttachmentStressMultiplier", arms[i].attachmentStressMultiplier());
            workers.add(worker);
        }
        tag.put("Workers", workers);
        return tag;
    }

    static String structureStatus(String problem) {
        return switch (problem) {
            case "Waiting for sweep area" -> "waiting_area";
            case "Sweep obstructed" -> "sweep_obstructed";
            case "Missing 3x3 foundation" -> "missing_foundation";
            case "Crown obstructed" -> "crown_obstructed";
            case GinStructure.UNAVAILABLE -> "waiting_area";
            case GinStructure.OBSTRUCTED -> "base_obstructed";
            default -> "structure_invalid";
        };
    }

    /** No snapshot means no authoritative inspection, never "zero workers" or "zero output". */
    public static List<Component> lines(CompoundTag tag, boolean advanced, boolean includeCapacity) {
        if (!tag.contains("Status", Tag.TAG_STRING) || !tag.contains("Workers", Tag.TAG_LIST))
            return List.of();
        var lines = new ArrayList<Component>();
        String status = tag.getString("Status");
        var statusText = status.equals("minimum")
                ? Component.translatable(PREFIX + "status.minimum", tag.getInt("Minimum"))
                : status(status);
        lines.add(Component.translatable(PREFIX + "workers_status", tag.getInt("Occupied"),
                tag.getInt("Slots"), statusText.withStyle(color(status))).withStyle(ChatFormatting.GRAY));
        var workers = tag.getList("Workers", Tag.TAG_COMPOUND);
        for (int i = 0; i < workers.size(); i++) {
            var worker = workers.getCompound(i);
            String workerState = worker.getString("Status");
            String name = worker.getString("Name");
            var nameText = name.isBlank() ? Component.translatable(PREFIX + "unknown_worker") : Component.literal(shortName(name));
            lines.add(Component.translatable(PREFIX + "slot", worker.getInt("Slot"), nameText,
                    (workerState.equals("radius_limit")
                            ? Component.translatable(PREFIX + "status.radius_limit", worker.getFloat("AttachmentRadius"),
                                    worker.getFloat("RequiredRadius"))
                            : status(workerState)).withStyle(color(workerState)),
                    attachment(worker))
                    .withStyle(ChatFormatting.GRAY));
            if (advanced) {
                if (workerState.equals("rest") && worker.getInt("RestTicks") > 0)
                    lines.add(Component.translatable(PREFIX + "rest_remaining",
                            decimal(worker.getInt("RestTicks") / 20f)).withStyle(ChatFormatting.YELLOW));
                for (String trait : TRAITS) addModifier(lines, worker, trait);
            } else if (worker.contains("Fatigue", Tag.TAG_FLOAT) && worker.getFloat("Fatigue") < 0.995f) {
                lines.add(Component.translatable(PREFIX + "fatigue",
                        Math.round(worker.getFloat("Fatigue") * 100)).withStyle(ChatFormatting.YELLOW));
            }
        }
        lines.add((includeCapacity
                ? Component.translatable(PREFIX + "output", decimal(tag.getFloat("Rpm")), decimal(tag.getFloat("Stress")))
                : Component.translatable(PREFIX + "speed", decimal(tag.getFloat("Rpm")))).withStyle(ChatFormatting.AQUA));
        if (tag.getInt("Occupied") > 0)
            lines.add(Component.translatable(PREFIX + "efficiency", tag.getInt("Efficiency")).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.createhorsepower.goggles.redstone_mode",
                Component.translatable("tooltip.createhorsepower.redstone_mode." + tag.getString("Redstone")))
                .withStyle(ChatFormatting.GRAY));
        if (advanced && tag.contains("Signal", Tag.TAG_INT))
            lines.add(Component.translatable(PREFIX + "comparator",
                    Component.translatable(PREFIX + "comparator." + tag.getString("Comparator")),
                    tag.getInt("Signal")).withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static Component attachment(CompoundTag worker) {
        return attachmentBonus(worker).orElseGet(() -> Component.translatable(PREFIX + "attachment." + worker.getString("Attachment")));
    }

    /** Used by both Gin worker slots and single Crank Jade. A neutral attachment needs no extra Crank row. */
    public static java.util.Optional<Component> attachmentBonus(CompoundTag worker) {
        String mode = worker.getString("Attachment");
        if (mode.isBlank()) return java.util.Optional.empty();
        var attachment = Component.translatable(PREFIX + "attachment." + mode);
        float rpm = worker.contains("AttachmentRpmMultiplier", Tag.TAG_FLOAT)
                ? worker.getFloat("AttachmentRpmMultiplier") : 1;
        float stress = worker.contains("AttachmentStressMultiplier", Tag.TAG_FLOAT)
                ? worker.getFloat("AttachmentStressMultiplier") : 1;
        if (!Float.isFinite(rpm)) rpm = 1;
        if (!Float.isFinite(stress)) stress = 1;
        boolean rpmChanged = Math.abs(rpm - 1f) >= .00005f;
        boolean stressChanged = Math.abs(stress - 1f) >= .00005f;
        if (!rpmChanged && !stressChanged) return java.util.Optional.empty();

        Component bonus;
        if (rpmChanged && stressChanged) {
            String rpmText = adjustment(rpm);
            String stressText = adjustment(stress);
            bonus = rpmText.equals(stressText)
                    ? Component.translatable(PREFIX + "attachment_bonus.both", rpmText)
                    : Component.translatable(PREFIX + "attachment_bonus.mixed", rpmText, stressText);
        } else if (rpmChanged) {
            bonus = Component.translatable(PREFIX + "attachment_bonus.rpm", adjustment(rpm));
        } else {
            bonus = Component.translatable(PREFIX + "attachment_bonus.su", adjustment(stress));
        }
        return java.util.Optional.of(attachment.append(Component.literal(" ")).append(bonus.copy().withStyle(ChatFormatting.AQUA)));
    }

    private static String adjustment(float factor) {
        return (factor >= 1f ? "+" : "-") + decimal(Math.abs((double) factor - 1) * 100) + "%";
    }

    private static void addModifier(List<Component> lines, CompoundTag data, String key) {
        if (!data.contains(key, Tag.TAG_FLOAT)) return;
        float factor = data.getFloat(key);
        if (!Float.isFinite(factor) || Math.abs(factor - 1f) < 0.005f) return;
        lines.add(Component.translatable(PREFIX + "modifier." + key.toLowerCase(Locale.ROOT),
                String.format(Locale.ROOT, "%.2f", factor)).withStyle(ChatFormatting.DARK_GRAY));
    }

    private static net.minecraft.network.chat.MutableComponent status(String status) { return Component.translatable(PREFIX + "status." + status); }

    private static ChatFormatting color(String status) {
        return switch (status) {
            case "working" -> ChatFormatting.GREEN;
            case "empty", "idle" -> ChatFormatting.GRAY;
            case "rest", "unloaded", "waiting_area", "minimum", "vetoed", "zero_override" -> ChatFormatting.YELLOW;
            default -> ChatFormatting.RED;
        };
    }

    private static String decimal(double value) {
        if (!Double.isFinite(value)) return "0";
        if (Math.abs(value) >= 1_000_000) return String.format(Locale.ROOT, "%.2e", value);
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("\\.?0+$", "");
    }

    private static String shortName(String name) {
        return name.codePointCount(0, name.length()) <= 24 ? name : name.substring(0, name.offsetByCodePoints(0, 23)) + "…";
    }
}
