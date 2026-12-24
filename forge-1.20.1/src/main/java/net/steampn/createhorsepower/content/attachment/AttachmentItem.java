package net.steampn.createhorsepower.content.attachment;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The loader-specific vanilla tooltip signature delegates to shared guidance. */
public final class AttachmentItem extends Item {
    private final AttachmentItemTooltip.Kind kind;

    public AttachmentItem(Properties properties, AttachmentItemTooltip.Kind kind) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        AttachmentItemTooltip.append(kind, tooltip);
    }
}
