package dev.apoc.facility.client.radiation;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.reactor.ReactorPayloads;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.client.FxClient;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Black snow round a reactor that has blown up, for ten minutes: for the eye alone, what falls does nothing. Its look is {@code apoc_fx/atmosphere/black_snow.json}. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class Fallout {
    private static final ResourceLocation SOURCE = ApocFacility.id("reactor"), PROFILE = ApocFacility.id("black_snow");
    /** It begins so long after the blast and lasts so long, in ticks; there is all of it so near, and none so far off, in blocks. */
    private static final int BEGINS = 100, LASTS = 12_000;
    private static final double ALL = 120, NONE = 175;
    private static final int EVERY = 20;

    private static float was;

    private Fallout() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || mc.level.getGameTime() % EVERY != 0) return;
        float now = 0;
        for (ReactorPayloads.Known known : ReactorPayloads.known().values()) {
            long since = mc.level.getGameTime() - known.course().blown();
            if (!known.course().gone() || since < BEGINS || since > LASTS) continue;
            double far = mc.gameRenderer.getMainCamera().getPosition().distanceTo(known.sight().pit());
            now = Math.max(now, (float) (Mth.clampedMap(far, ALL, NONE, 1, 0) * Mth.clamp((LASTS - since) / 600.0, 0, 1)));
        }
        if (now == was) return;
        if (now <= 0) FxClient.clearAtmosphere(SOURCE, 100);
        else if (was <= 0) FxClient.atmosphere(SOURCE, PROFILE, now, 100, 0, AtmosphereOptions.NONE);
        else FxClient.atmosphereStrength(SOURCE, now, EVERY, null);
        was = now;
    }

    /** The client lets go of all that it knows, and of all atmospheres, as it leaves a level. */
    @SubscribeEvent
    static void left(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        was = 0;
        ReactorPayloads.known().clear();
    }
}
