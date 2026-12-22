package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.SlowBubble;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;

/** A slow bubble slows one's walk by the attribute the game narrows the view by as well: half of it gone as one walks in. That is undone. */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
final class SlowedView {
    private SlowedView() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void view(ComputeFovModifierEvent event) {
        float walks = SlowBubble.walks(event.getPlayer()), usual = event.getPlayer().getAbilities().getWalkingSpeed();
        if (walks <= 0 || walks >= 1 || usual <= 0) return;
        float slowed = (float) event.getPlayer().getAttributeValue(Attributes.MOVEMENT_SPEED) / usual;
        event.setNewFovModifier(event.getNewFovModifier() * (slowed / walks + 1) / (slowed + 1));
    }
}
