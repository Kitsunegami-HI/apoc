package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.fx.client.veil.Veil;
import dev.apoc.fx.client.veil.Veils;
import dev.apoc.fx.client.warp.Pressure;
import dev.apoc.fx.client.warp.SpaceWarp;
import dev.apoc.fx.client.warp.SpaceWarps;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What tells a player that an anomaly is near, for all of them alike and as its kind's data has it
 * ({@link AnomalyKind.Signs}): it hums, louder the nearer; it is heard as it goes off and as it has recovered; the view
 * closes in right by it. And it hands on where their looks have space bent. A spent one is still.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
public final class AnomalySigns {
    /** How far off an anomaly's look is kept going, in blocks. */
    private static final double SEEN = 48;

    private static final class Noted {
        AnomalyEntity.Phase phase;
        Hum hum;
        int next;

        Noted(AnomalyEntity.Phase phase) {
            this.phase = phase;
        }
    }

    private static final Map<AnomalyEntity, Noted> NOTED = new HashMap<>();

    private AnomalySigns() {}

    static void setup() {
        SpaceWarps.register(AnomalySigns::warps);
        Veils.register(AnomalySigns::veils);
        Pressure.register(AnomalySigns::felt);
    }

    /** How near the edge of {@code one} an ear at {@code at} is, within its signs' reach: 1 at it or in it, 0 past them. */
    static float nearness(AnomalyEntity one, AnomalyKind kind, Vec3 at) {
        float reach = kind.signs().reach();
        return reach <= 0 ? 0 : (float) Mth.clamp(1 - one.outside(at) / reach, 0, 1);
    }

    private static void warps(float partialTick, Consumer<SpaceWarp> warps) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (AnomalyEntity one : About.in(mc.level)) AnomalyLooks.of(one).warps(one, partialTick, warps);
    }

    private static void veils(float partialTick, Consumer<Veil> veils) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (AnomalyEntity one : About.in(mc.level)) if (one.shouldRender(eye.x, eye.y, eye.z)) AnomalyLooks.of(one).veils(one, partialTick, veils);
    }

    private static Pressure.Felt felt() {
        Minecraft mc = Minecraft.getInstance();
        Pressure.Felt worst = Pressure.Felt.NONE;
        if (mc.level == null || mc.player == null || mc.player.isSpectator()) return worst;
        for (AnomalyEntity one : About.in(mc.level)) {
            AnomalyKind kind = one.kind();
            if (kind == null || kind.signs().pressure() <= 0 || one.phase() == AnomalyEntity.Phase.SPENT) continue;
            float near = nearness(one, kind, mc.player.getEyePosition());
            float amount = near * near * kind.signs().pressure();
            if (amount > worst.amount()) worst = new Pressure.Felt(amount, one.middle());
        }
        return worst;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<AnomalyEntity, Noted>> i = NOTED.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<AnomalyEntity, Noted> e = i.next();
            if (!e.getKey().isRemoved() && e.getKey().level() == mc.level) continue;
            AnomalyLooks.of(e.getKey()).gone(e.getKey());
            i.remove();
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        for (AnomalyEntity one : About.in(mc.level)) {
            AnomalyKind kind = one.kind();
            if (kind == null) continue;
            AnomalyEntity.Phase phase = one.phase();
            Noted noted = NOTED.computeIfAbsent(one, o -> new Noted(phase));
            if (noted.phase != phase) {
                // From going off straight to calm is one that is never spent.
                if (phase == AnomalyEntity.Phase.DISCHARGING || phase == AnomalyEntity.Phase.SPENT && noted.phase == AnomalyEntity.Phase.CALM) play(one, kind.signs().goesOff());
                else if (phase == AnomalyEntity.Phase.CALM && noted.phase == AnomalyEntity.Phase.SPENT) play(one, kind.signs().returns());
                noted.phase = phase;
            }
            if (phase != AnomalyEntity.Phase.SPENT && kind.signs().hum().isPresent() && nearness(one, kind, ear) > 0 && one.tickCount >= noted.next
                    // The engine may have dropped it without a word: no free channel, sounds loaded again, the volume at 0.
                    && (noted.hum == null || noted.hum.isStopped() || !mc.getSoundManager().isActive(noted.hum))) {
                noted.hum = new Hum(one, kind.signs().hum().get().value());
                mc.getSoundManager().play(noted.hum);
                noted.next = one.tickCount + 20;
            }
            if (one.outside(ear) < SEEN) AnomalyLooks.of(one).tick(one);
        }
    }

    private static void play(AnomalyEntity one, java.util.Optional<Holder<SoundEvent>> sound) {
        Vec3 at = one.middle();
        sound.ifPresent(s -> Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(s.value(), SoundSource.AMBIENT, 1, 0.95f + one.level().random.nextFloat() * 0.1f,
                one.level().random, at.x, at.y, at.z)));
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        NOTED.keySet().forEach(one -> AnomalyLooks.of(one).gone(one));
        NOTED.clear();
    }

    /** Heard from where it is, as loud as the ear is near its edge; it stops once out of reach or spent. */
    private static final class Hum extends AbstractTickableSoundInstance {
        private static final float PER_TICK = 0.08f;
        private final AnomalyEntity one;
        private float loud;

        Hum(AnomalyEntity one, SoundEvent sound) {
            super(sound, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.one = one;
            looping = true;
            delay = 0;
            attenuation = Attenuation.NONE;
            volume = 0.01f;
            place();
        }

        private void place() {
            // As near as its edge is, on the side its middle is on: a large one is all round whoever is at it.
            Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), middle = one.middle();
            Vec3 way = middle.subtract(ear);
            Vec3 at = way.length() < 1.0e-3 ? ear : ear.add(way.normalize().scale(Math.min(way.length(), one.outside(ear) + 1)));
            x = at.x;
            y = at.y;
            z = at.z;
        }

        @Override
        public void tick() {
            AnomalyKind kind = one.kind();
            boolean on = !one.isRemoved() && kind != null && one.phase() != AnomalyEntity.Phase.SPENT;
            float near = on ? nearness(one, kind, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) : 0;
            float wanted = near * near;
            loud += Mth.clamp(wanted - loud, -PER_TICK, PER_TICK);
            volume = Math.max(loud, 0.001f);
            place();
            if (near <= 0 && loud <= PER_TICK) stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
