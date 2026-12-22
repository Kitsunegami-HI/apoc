package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.radiation.Geiger;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The clicks of Geiger counters, one's own and those of players and companions near: as many in each tick as chance has
 * it at their reading ({@link Geiger#reading}), as rays come. The sounds (tools/audio, geiger.py) each hold what one tick
 * may, so that they fall anywhere in it.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class GeigerClicks {
    /** Blocks; as in {@code sounds.json}. */
    private static final double HEARD = 16;
    /** Clicks in {@link Geiger#CRACKLE} and {@link Geiger#ROAR}: geiger.py's FILES. */
    static final int FEW = 4, MANY = 10;
    /** The most clicks a second: past it a counter only roars. */
    static final double MOST = 160;

    private GeigerClicks() {}

    /** Clicks a second at {@code reading}: some 2 where there is a tenth of a dose a second, 16 at one, 100 at ten. */
    static double rate(float reading) {
        return reading > 0 ? Math.min(MOST, 16 * Math.pow(reading, 0.8)) : 0;
    }

    /** How many come in a time in which {@code mean} do as a rule (Poisson, by Knuth's product: the mean is small). */
    static int drawn(double mean, RandomSource random) {
        double limit = Math.exp(-mean), product = random.nextDouble();
        int n = 0;
        while (product > limit) {
            product *= random.nextDouble();
            n++;
        }
        return n;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Vec3 ears = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity who) || !who.isAlive() || who.isSpectator()) continue;
            float reading = Geiger.reading(who);
            if (reading > 0 && who.distanceToSqr(ears) < HEARD * HEARD) click(mc, who, drawn(rate(reading) / 20, mc.level.random));
        }
    }

    private static void click(Minecraft mc, LivingEntity who, int n) {
        while (n > 0) {
            int these = n >= MANY ? MANY : n >= FEW ? FEW : 1;
            SoundEvent sound = (these == MANY ? Geiger.ROAR : these == FEW ? Geiger.CRACKLE : Geiger.CLICK).get();
            // At the hip: a step to the side does not throw one's own from ear to ear.
            mc.level.playLocalSound(who.getX(), who.getY() + 0.6, who.getZ(), sound, SoundSource.PLAYERS, 0.7f, 1, false);
            n -= these;
        }
    }
}
