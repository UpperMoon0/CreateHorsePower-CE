package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class AnimalPowerDisplay extends SingleLineDisplaySource {
    @Override protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        return context.getSourceBlockEntity() instanceof AbstractHorseCrankBlockEntity machine
                ? Component.literal(machine.statusLine() + " " + machine.workerDetails(false).replace('\n', ' ')) : Component.empty();
    }

    @Override protected boolean allowsLabeling(DisplayLinkContext context) { return true; }
}
