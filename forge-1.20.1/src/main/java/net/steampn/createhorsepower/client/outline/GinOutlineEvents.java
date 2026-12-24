package net.steampn.createhorsepower.client.outline;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "createhorsepower", value = Dist.CLIENT)
public final class GinOutlineEvents {
    @SubscribeEvent
    public static void onSelection(RenderHighlightEvent.Block event) {
        if (GinSelectionOutline.render(event.getTarget(), event.getCamera().getPosition(),
                event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource())) {
            event.setCanceled(true);
        }
    }
}
