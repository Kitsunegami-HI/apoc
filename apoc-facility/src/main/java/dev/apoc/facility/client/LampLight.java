package dev.apoc.facility.client;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.light.LampBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Sees to it that what the lamps light is lit on this client ({@link LampBlockEntity#relight}). */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class LampLight {
    private static final int EVERY = 20;

    private LampLight() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.getGameTime() % EVERY != 0) return;
        for (LampBlockEntity lamp : LampBlockEntity.SEEN) if (lamp.getLevel() == level && !lamp.isRemoved()) lamp.relight();
    }
}
