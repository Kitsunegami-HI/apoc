package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.relic.Glow;
import dev.apoc.anomaly.relic.Relic;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.anomaly.relic.Relics;
import dev.apoc.anomaly.relic.SealingCaseItem;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** How the sealing case (封印匣) shows what is in it: another picture for a full one, whose window has the colour of the relic's light. */
final class SealingCases {
    /** For one that gives off none. */
    private static final int DARK = 0x767C8C;

    private SealingCases() {}

    static void setup() {
        ItemProperties.register(RelicItems.SEALING_CASE.get(), ApocAnomaly.id("full"), (stack, level, who, seed) -> SealingCaseItem.inside(stack).isEmpty() ? 0 : 1);
    }

    static void colors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> layer == 1 ? 0xFF000000 | light(SealingCaseItem.inside(stack)) : -1, RelicItems.SEALING_CASE.get());
    }

    private static int light(ItemStack relic) {
        Relic of = Relics.of(relic);
        if (of == null) return DARK;
        for (Relic.Working w : of.does()) if (w.effect() instanceof Glow g) return g.tint().color;
        return DARK;
    }
}
