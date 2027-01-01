package dev.apoc.mobs.client;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.horde.HordeSea;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The roar of a {@link HordeSea}, from everywhere at once, for they are on all sides: louder the more of them there are and
 * the nearer they have come. Nothing in it goes round: one recording begins before the last has ended, each at a pitch of its own.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
final class SeaSounds {
    /** One begins so long after the last, in ticks, more or less: they last eleven seconds, and swell and sink for two and a half. */
    private static final int EVERY = 130;
    /** So many are as loud as it gets. */
    private static final float ALL = 3000;
    private static int next;

    private SeaSounds() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused() || next > 0 && --next > 0) return;
        float loud = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof HordeSea sea) || !sea.ready() || sea.left() == 0) continue;
            float far = Mth.clamp(1 - (sea.distanceTo(mc.player) - 60) / 120, 0, 1);
            loud = Math.max(loud, Mth.sqrt(Math.min(1, sea.left() / ALL)) * far * (0.35F + 0.65F * Math.min(1, sea.age() / 40)));
        }
        if (loud < 0.02F) return;
        next = EVERY + mc.level.random.nextInt(30);
        mc.getSoundManager().play(new SimpleSoundInstance(MobsSounds.HORDE_SEA.get().getLocation(), SoundSource.HOSTILE, loud * 0.9F,
                0.86F + 0.2F * mc.level.random.nextFloat(), SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }
}
