package net.steampn.createhorsepower.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Version-specific ItemStack serialization preserving per-stack state. */
public interface ItemStackPersistence {
    String ATTACHMENT_WEAR_KEY = "createhorsepower:attachment_work_ticks";

    int attachmentWear(ItemStack stack);
    void setAttachmentWear(ItemStack stack, int workTicks);
    CompoundTag saveOne(ItemStack stack, ServerLevel level);
    ItemStack load(CompoundTag tag, ServerLevel level);
}
