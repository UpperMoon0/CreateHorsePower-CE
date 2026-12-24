package net.steampn.createhorsepower.client.outline;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

@EventBusSubscriber(modid = "createhorsepower", value = Dist.CLIENT)
public final class GinOutlineEvents {
    @SubscribeEvent
    public static void onSelection(RenderHighlightEvent.Block event) {
        if (GinSelectionOutline.render(event.getTarget(), event.getCamera().getPosition(),
                event.getDeltaTracker().getGameTimeDeltaPartialTick(false), event.getPoseStack(), event.getMultiBufferSource())) {
            event.setCanceled(true);
        }
    }
}
