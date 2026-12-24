package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class AnimalPowerDisplay extends SingleLineDisplaySource {
    @Override protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        var level = context.level();
        var source = context.getSourcePos();
        if (!GinStructure.loaded(level, source)) return Component.empty();
        var machine = context.getSourceBlockEntity() instanceof AbstractHorseCrankBlockEntity direct
                ? direct : GinPerimeter.displayMachine(level, source, context.blockEntity().getBlockPos());
        return machine == null ? Component.empty()
                : Component.literal(machine.statusLine() + " " + machine.workerDetails(false).replace('\n', ' '));
    }

    @Override protected boolean allowsLabeling(DisplayLinkContext context) { return true; }
}
