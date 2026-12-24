package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;

/** Shared presentation/rigid geometry contract for each stored attachment backend. */
public enum GinAttachmentAppearance {
    LEAD(false, 0, 1), HARNESS(false, 2, .62f), YOKE(true, 2, 1), VIRTUAL(false, 1, .52f);

    private final boolean rigidYoke;
    private final int leatherTraces;
    private final float traceWidth;
    GinAttachmentAppearance(boolean rigidYoke, int leatherTraces, float traceWidth) {
        this.rigidYoke = rigidYoke;
        this.leatherTraces = leatherTraces;
        this.traceWidth = traceWidth;
    }
    public boolean rigidYoke() { return rigidYoke; }
    public int leatherTraces() { return leatherTraces; }
    public float traceWidth() { return traceWidth; }
    public static GinAttachmentAppearance of(AttachmentMode mode) {
        return switch (mode) {
            case VANILLA_LEASH -> LEAD;
            case HARNESS -> HARNESS;
            case YOKE -> YOKE;
            case VIRTUAL_TETHER -> VIRTUAL;
        };
    }
    /** Same quantized radius, slot rotation and metal tip underside as the rendered sweep. */
    public static Vec3 leadAnchor(BlockPos hub, float radius, double angle, int slot) {
        double quantized = Math.round(radius * 16) / 16.0;
        double direction = angle + slot * Math.PI / 2;
        return Vec3.atBottomCenterOf(hub).add(Math.cos(direction) * quantized, 47.0 / 16, Math.sin(direction) * quantized);
    }
}
