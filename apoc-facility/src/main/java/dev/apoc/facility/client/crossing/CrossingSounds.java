package dev.apoc.facility.client.crossing;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.crossing.CrossingSignalBlockEntity;
import dev.apoc.facility.crossing.Crossings;
import dev.apoc.facility.crossing.Ringing;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.town.TownBlocks;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What is heard of a level crossing that rings, and what stirs beside its rails, by the one thing the server says of it
 * ({@link Ringing}): each signal has its own bell; the rails, and the gust at last, are the crossing's.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class CrossingSounds {
    /** The second bell is lower and slower than the first by so much: they beat, and drift apart. */
    private static final float SECOND = 0.983f;
    /** As long as the rails' sound is, in ticks. */
    private static final float RAILS_LAST = 600;
    /** How far down the line it seems to be when one first hears it, and how far it comes, in blocks. */
    private static final double FAR = 44, CLOSE = 5;
    /** The gust begins so many ticks before the rails are cut off, and goes along the track from end to end in so many. */
    private static final int GUST = 9, PASSES = 34;

    /** A signal's own part in one ringing. */
    private static final class Bell {
        final Ringing ringing;
        @Nullable Sounding bell;
        int strokes;
        boolean on, over;

        Bell(Ringing ringing) {
            this.ringing = ringing;
        }
    }

    /** The part of the whole crossing in it. */
    private static final class Line {
        @Nullable Sounding rails;
        boolean gust;
        Vec3 middle = Vec3.ZERO, along = Vec3.ZERO;
    }

    private static final Map<CrossingSignalBlockEntity, Bell> BELLS = new IdentityHashMap<>();
    private static final Map<Ringing, Line> LINES = new HashMap<>();

    private CrossingSounds() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        CrossingSignalBlockEntity.SEEN.removeIf(s -> s.isRemoved() || s.getLevel() != level);
        BELLS.keySet().retainAll(CrossingSignalBlockEntity.SEEN);           // one that is broken makes no sound any more
        Map<Ringing, Vec3> sum = new HashMap<>();
        Map<Ringing, Integer> many = new HashMap<>();
        for (CrossingSignalBlockEntity signal : CrossingSignalBlockEntity.SEEN) {
            Ringing ringing = signal.ringing();
            if (ringing == null) {
                // The server may say that it is over a moment before it is by the time here.
                Bell was = BELLS.remove(signal);
                if (was != null) over(level, signal, was, was.ringing.length());
                continue;
            }
            int t = (int) (level.getGameTime() - ringing.start());
            Bell bell = BELLS.get(signal);
            if (bell == null || !bell.ringing.equals(ringing)) BELLS.put(signal, bell = new Bell(ringing));
            if (t < 0) continue;
            bell(mc, level, signal, bell, t);
            if (t >= ringing.length()) continue;
            Vec3 at = signal.getBlockPos().below().getBottomCenter();
            sum.merge(ringing, at, Vec3::add);
            many.merge(ringing, 1, Integer::sum);
            Direction side = signal.getBlockState().getValue(CrossingSignalBlock.FACING).getClockWise();
            LINES.computeIfAbsent(ringing, r -> new Line()).along = side.getAxis() == Direction.Axis.X ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
        }
        for (Iterator<Map.Entry<Ringing, Line>> it = LINES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Ringing, Line> e = it.next();
            Ringing ringing = e.getKey();
            if (!many.containsKey(ringing)) {
                it.remove(); // nobody is left that rings: the rails fall silent by themselves
                continue;
            }
            e.getValue().middle = sum.get(ringing).scale(1.0 / many.get(ringing));
            line(mc, level, ringing, e.getValue(), (int) (level.getGameTime() - ringing.start()));
        }
    }

    private static void bell(Minecraft mc, ClientLevel level, CrossingSignalBlockEntity signal, Bell its, int t) {
        Ringing ringing = its.ringing;
        Vec3 at = CrossingLamps.bell(signal);
        float pitch = signal.voice() % 2 == 0 ? 1 : SECOND;
        if (!its.on) {
            its.on = true;
            if (t < 10) relay(level, at, pitch);
        }
        // The second a hair behind the first.
        if (its.bell == null && t >= signal.voice() % 2 && t < ringing.bell()) {
            its.bell = new Sounding(Crossings.BELL.get(), true, pitch, 3, tick -> BELLS.get(signal) == its && !signal.isRemoved() && ringing.equals(signal.ringing()) && tick < ringing.bell(), ringing.start(), tick -> at);
            mc.getSoundManager().play(its.bell);
        }
        for (int last = ringing.last(t); its.strokes < last; its.strokes++) level.playLocalSound(at.x, at.y, at.z, Crossings.STROKE.get(), SoundSource.BLOCKS, 1, pitch * (1 - 0.012f * its.strokes), false);
        if (t >= ringing.length()) over(level, signal, its, t);
    }

    private static void over(ClientLevel level, CrossingSignalBlockEntity signal, Bell its, int t) {
        if (its.over) return;
        its.over = true;
        long now = level.getGameTime() - its.ringing.start();
        if (now >= its.ringing.length() - 10 && now < t + 10) relay(level, CrossingLamps.bell(signal), 0.94f);
    }

    /** In the box on the post, under the bell. */
    private static void relay(ClientLevel level, Vec3 bell, float pitch) {
        level.playLocalSound(bell.x, bell.y - 1.6, bell.z, Crossings.RELAY.get(), SoundSource.BLOCKS, 0.7f, pitch, false);
    }

    private static void line(Minecraft mc, ClientLevel level, Ringing ringing, Line its, int t) {
        if (ringing.hum() == 0) return;
        // Whoever comes later than its first second hears none of it: it cannot be begun in the middle.
        if (its.rails == null && t >= Ringing.RAILS && t < Ringing.RAILS + 20) {
            its.rails = new Sounding(Crossings.RAILS.get(), false, RAILS_LAST / ringing.hum(), 1, tick -> LINES.get(ringing) == its && tick < ringing.bell(), ringing.start(),
                    tick -> its.middle.add(its.along.scale(ringing.side() * Mth.lerp(ringing.near(tick), FAR, CLOSE))));
            mc.getSoundManager().play(its.rails);
        }
        double near = ringing.near(t);
        for (double n = 2.6 * (near - 0.2); n > 0; n--) if (level.random.nextDouble() < n) stir(mc, level, its, near * 0.05 * -ringing.side(), 0.06 + 0.2 * near);
        if (ringing.kind() != Ringing.Kind.WHOLE) return;
        if (!its.gust && t >= ringing.bell() - GUST) {
            its.gust = true;
            if (t < ringing.bell() + 10) mc.getSoundManager().play(new Sounding(Crossings.GUST.get(), false, 1, 1, tick -> true, ringing.start(),
                    tick -> its.middle.add(its.along.scale(ringing.side() * Mth.clampedLerp(24, -24, (tick - ringing.bell() + GUST) / (double) PASSES)))));
        }
        if (t >= ringing.bell() - 3 && t < ringing.bell() + 14) for (int i = 0; i < 5; i++) stir(mc, level, its, -ringing.side() * (0.3 + 0.35 * level.random.nextDouble()), 0.2);
    }

    /** A bit of grass or gravel, from somewhere beside the rails: driven along them, and up. */
    private static void stir(Minecraft mc, ClientLevel level, Line its, double along, double up) {
        if (mc.options.particles().get() == ParticleStatus.MINIMAL || !its.middle.closerThan(mc.gameRenderer.getMainCamera().getPosition(), 48)) return;
        RandomSource random = level.random;
        double far = Mth.nextDouble(random, -13, 13), aside = (random.nextBoolean() ? 1 : -1) * Mth.nextDouble(random, 1.2, 2.8);
        double x = its.middle.x + its.along.x * far + its.along.z * aside, z = its.middle.z + its.along.z * far + its.along.x * aside;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
        if (Math.abs(y - its.middle.y) > 3) return;
        BlockState of = (switch (random.nextInt(3)) {
            case 0 -> TownBlocks.WEEDS;
            case 1 -> LandBlocks.DRY_GRASS;
            default -> TownBlocks.ROAD_GRAVEL_SHOULDER;
        }).get().defaultBlockState();
        Particle bit = mc.particleEngine.createParticle(new BlockParticleOption(ParticleTypes.BLOCK, of), x, y + 0.1 + 0.3 * random.nextDouble(), z, 0, 0, 0);
        if (bit == null) return;
        bit.setParticleSpeed(along * its.along.x + 0.02 * random.nextGaussian(), up * (0.6 + 0.8 * random.nextDouble()), along * its.along.z + 0.02 * random.nextGaussian());
        bit.setLifetime(random.nextIntBetweenInclusive(12, 30));
    }

    @SubscribeEvent
    static void gone(ClientPlayerNetworkEvent.LoggingOut event) {
        BELLS.clear();
        LINES.clear();
    }

    /** A sound that lasts while something is so, and is where it is said to be at each tick of the ringing. */
    private static final class Sounding extends AbstractTickableSoundInstance {
        private final IntPredicate lasts;
        private final IntFunction<Vec3> where;
        private final long start;
        private final float fades;

        Sounding(SoundEvent sound, boolean loops, float pitch, int fades, IntPredicate lasts, long start, IntFunction<Vec3> where) {
            super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.looping = loops;
            this.delay = 0;
            this.volume = 1;
            this.pitch = pitch;
            this.fades = 1f / fades;
            this.lasts = lasts;
            this.where = where;
            this.start = start;
            move(0);
        }

        private void move(int t) {
            Vec3 at = where.apply(t);
            x = at.x;
            y = at.y;
            z = at.z;
        }

        @Override
        public void tick() {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null) {
                stop();
                return;
            }
            int t = (int) (level.getGameTime() - start);
            if (lasts.test(t)) {
                move(t);
                return;
            }
            volume -= fades;
            if (volume <= 0) stop();
        }
    }
}
