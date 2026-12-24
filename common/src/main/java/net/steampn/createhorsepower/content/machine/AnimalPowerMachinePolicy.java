package net.steampn.createhorsepower.content.machine;

import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.blocks.crank.MachineRules;
import net.steampn.createhorsepower.content.path.MachineWorkArea;
import net.steampn.createhorsepower.platform.CHPApi;

/**
 * Explicit policy for a single durable drive. A crank owns one drive; a gin
 * composes four. Machine selection is centralized here, not in ownership,
 * path evaluation or worker recovery.
 */
public record AnimalPowerMachinePolicy(ResourceLocation id, int maxWorkers) {
    public AnimalPowerMachinePolicy {
        if (id == null) throw new IllegalArgumentException("machine id cannot be null");
        if (maxWorkers < 1) throw new IllegalArgumentException("maxWorkers must be >= 1");
    }

    private enum Drive {
        CRANK(MachineWorkArea.CRANK, false, true, false, 1),
        GIN_SWEEP(MachineWorkArea.GIN, true, false, true, 4);

        final MachineWorkArea workArea;
        final boolean team;
        final boolean nearbyRecovery;
        final boolean refreshAfterDetach;
        final int slots;

        Drive(MachineWorkArea workArea, boolean team, boolean nearbyRecovery, boolean refreshAfterDetach, int slots) {
            this.workArea = workArea;
            this.team = team;
            this.nearbyRecovery = nearbyRecovery;
            this.refreshAfterDetach = refreshAfterDetach;
            this.slots = slots;
        }
    }

    private Drive drive() {
        return id.getPath().equals("horse_gin") ? Drive.GIN_SWEEP : Drive.CRANK;
    }

    /** Retained for existing integrations; the engine uses behavior-specific methods. */
    public boolean gin() { return drive().team; }
    public int physicalSlots() { return drive().slots; }
    public boolean teamMotion() { return drive().team; }
    public MachineWorkArea workArea() { return drive().workArea; }
    public MachineRules rules() { return MachineRules.forMachine(drive().team); }
    public boolean allowsNearbyRecovery() { return drive().nearbyRecovery; }
    public boolean refreshAfterDetach() { return drive().refreshAfterDetach; }

    /** Gin applies its configured speed once, during machine-level aggregation. */
    public float individualSpeedMultiplier() {
        return drive().team ? 1 : rules().speed();
    }

    /** A Gin has one common sweep radius; an undersized attachment must stop, not shorten its arm. */
    public boolean supportsAttachmentRadius(float attachmentRadiusLimit) {
        return !drive().team || rules().radius() <= attachmentRadiusLimit;
    }

    public float workingRadius(float profileRadius, float attachmentRadiusLimit) {
        return drive().team ? rules().radius() : Math.min(profileRadius, attachmentRadiusLimit);
    }

    public static AnimalPowerMachinePolicy ginArm() {
        return new AnimalPowerMachinePolicy(CHPApi.modId("horse_gin"), 1);
    }

    public static AnimalPowerMachinePolicy horseCrank() {
        return new AnimalPowerMachinePolicy(CHPApi.modId("horse_crank"), 1);
    }
}
