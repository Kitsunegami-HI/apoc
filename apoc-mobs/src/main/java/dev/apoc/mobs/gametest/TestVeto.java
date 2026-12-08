package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;

/** For tests: a protection mod that refuses one block to everyone, the way a claim or the ark's hull would. */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class TestVeto {
    static @Nullable BlockPos protectedPos;

    private TestVeto() {}

    @SubscribeEvent
    static void destroy(LivingDestroyBlockEvent event) {
        if (event.getPos().equals(protectedPos)) event.setCanceled(true);
    }
}
