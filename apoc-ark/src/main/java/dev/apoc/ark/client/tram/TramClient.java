package dev.apoc.ark.client.tram;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.Deck;
import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramLine;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.client.FxClient;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** The tram on the client: how it comes out of nothing and goes back there, and what is heard of it. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class TramClient {
    /** The pale light of what it comes out of. */
    private static final int SPARKS = 0xBFE3FF;
    /** The light each throws. */
    private static final Map<Tram, TramGlow> GLOWS = new WeakHashMap<>();

    private TramClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TramLine.TRAM.get(), TramRenderer::new);
        event.registerEntityRenderer(TramLine.SEAT.get(), NoopRenderer::new);
    }

    /** Her parts are models no block has. */
    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        TramRenderer.register(event);
    }

    /** {@code light} for {@code entity}: by the lamps of the tram it is in, if they are on. */
    public static int lit(int light, Entity entity) {
        return Aboard.deck(entity) instanceof Tram tram && tram.lit() ? TramRenderer.lit(light) : light;
    }

    private static DissolveShape along(Tram tram, boolean ahead) {
        Vec3 way = tram.pose().turnOut(new Vec3(0, 0, ahead ? 1 : -1));
        return DissolveShape.sweep((float) way.x, 0, (float) way.z).rough(0.55f);
    }

    @SubscribeEvent
    static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Tram tram) || !tram.level().isClientSide()) return;
        long now = tram.level().getGameTime();
        GLOWS.computeIfAbsent(tram, t -> new TramGlow()).tick(tram, tram.lit() && !tram.fading && (tram.formed() == 0 || now - tram.formed() > Tram.FORMS / 2));
        if (tram.formed() != 0 && !tram.forming) {
            tram.forming = true;
            int since = (int) Math.max(0, now - tram.formed());
            if (since < Tram.FORMS) FxClient.formEntity(tram, along(tram, true), Tram.FORMS, SPARKS, since);
        }
        if (tram.faded() != 0 && !tram.fading) {
            tram.fading = true;
            FxClient.dissolveEntity(tram, along(tram, false), Tram.FADES, SPARKS);
        }
    }

    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof Tram tram)) return;
        TramGlow glow = GLOWS.remove(tram);
        if (glow != null) glow.out(event.getLevel());
    }

    @SubscribeEvent
    static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Tram tram) Minecraft.getInstance().getSoundManager().queueTickingSound(new Runs(tram));
    }

    /** Its motor and its wheels: the faster it goes, the louder and the higher; still to be heard, low, as it stands. */
    private static final class Runs extends AbstractTickableSoundInstance {
        private final Tram tram;
        private float pace;

        Runs(Tram tram) {
            super(TramLine.RUNS.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.tram = tram;
            looping = true;
            delay = 0;
            volume = 0.01f;
            follow();
        }

        @Override
        public void tick() {
            if (tram.isRemoved()) stop();
            else follow();
        }

        private void follow() {
            x = tram.getX();
            y = tram.getY() + 1;
            z = tram.getZ();
            pace = Mth.lerp(0.2f, pace, Math.min(1, (float) tram.pose().minus(tram.drawn(0)).horizontalDistance() / 0.45f));
            volume = tram.fading ? Math.max(0, volume - 0.02f) : tram.formed() != 0 && !tram.forming ? 0.01f : Mth.lerp(pace, 0.12f, 1);
            pitch = Mth.lerp(pace, 0.55f, 1);
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
