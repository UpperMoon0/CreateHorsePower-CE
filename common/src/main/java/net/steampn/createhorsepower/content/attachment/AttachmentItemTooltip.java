package net.steampn.createhorsepower.content.attachment;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Stock-profile guidance, not a promise about server-owned datapack rules. */
public final class AttachmentItemTooltip {
    public enum Kind { HARNESS, YOKE }

    private static final String PREFIX = "tooltip.createhorsepower.attachment.";

    private AttachmentItemTooltip() {}

    public static void append(Kind kind, List<Component> tooltip) {
        tooltip.add(Component.translatable(PREFIX + (kind == Kind.HARNESS ? "harness.default" : "yoke.default"))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable(PREFIX + "use").withStyle(ChatFormatting.GRAY));
    }
}
