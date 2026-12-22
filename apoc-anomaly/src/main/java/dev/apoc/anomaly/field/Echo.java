package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.event.NoiseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The echo (回声): a noise made in it is made again a while later on the far side of its middle ({@link #across}), as loud,
 * so whatever hears it goes there. It harms nobody and is never set off by anyone; it only keeps what it hears.
 *
 * <p>There are two halves to it, which nothing is sent between. Here, on the server, are the noises creatures go by
 * ({@link NoiseEvent}). What a player hears is played again by their own client, out of what it played the first time
 * ({@code client.EchoLook}): a noise does not say what it sounded like, and steps too soft to be one are heard again too,
 * which is what tells of it. Both ask {@link #across} where, and so agree.
 *
 * @param delay  how long after, in ticks
 * @param volume how loud a sound is again, as a share of what it was
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record Echo(int delay, float volume) implements Behaviour {
    public static final MapCodec<Echo> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("delay", 240).forGetter(Echo::delay),
            Codec.floatRange(0, 1).optionalFieldOf("volume", 0.6f).forGetter(Echo::volume)
    ).apply(i, Echo::new));
    /** The kind of noise it makes; none is made again a second time, by this echo or another. */
    public static final ResourceLocation AGAIN = ApocAnomaly.id("echo");
    /** It keeps no more noises than this. */
    private static final int MOST = 128;
    /** One it did not get to in time, as nobody was about, is lost. */
    private static final int LATE = 20;
    /** How much higher or lower than where it was heard there may be ground for it, in blocks. */
    private static final int HIGHER = 4, LOWER = 6;

    private record Heard(long due, Vec3 at, float loudness) {}

    @Override
    public MapCodec<Echo> codec() {
        return TYPE;
    }

    @Override
    public boolean harms() {
        return false;
    }

    /** What {@code one} does, if it is an echo. */
    public static Optional<Echo> of(AnomalyEntity one) {
        return one.kind() != null && one.kind().behaviour() instanceof Echo echo ? Optional.of(echo) : Optional.empty();
    }

    @SubscribeEvent
    static void heard(NoiseEvent event) {
        if (event.kind().equals(AGAIN)) return;
        for (AnomalyEntity one : About.in(event.level())) {
            of(one).filter(echo -> one.watched() && one.outside(event.pos()) == 0).ifPresent(echo -> {
                List<Heard> kept = one.memory(ArrayList::new);
                if (kept.size() < MOST) kept.add(new Heard(event.level().getGameTime() + echo.delay, event.pos(), event.loudness()));
            });
        }
    }

    @Override
    public void tick(AnomalyEntity self, ServerLevel level) {
        List<Heard> kept = self.memory(ArrayList::new);
        if (kept.isEmpty()) return;
        long now = level.getGameTime();
        List<Heard> due = kept.stream().filter(h -> h.due() <= now).toList();
        // First: whoever hears it may cry out, and that is kept as well.
        kept.removeAll(due);
        due.stream().filter(h -> now - h.due() <= LATE).forEach(h -> again(self, level, h));
    }

    /** Roused, it lets go of all it has at once. */
    @Override
    public void over(AnomalyEntity self, ServerLevel level) {
        List<Heard> kept = self.memory(ArrayList::new);
        List.copyOf(kept).forEach(h -> again(self, level, h));
    }

    private static void again(AnomalyEntity self, ServerLevel level, Heard heard) {
        // Nobody's: who made it first is not there.
        NoiseEvent.post(level, across(self, heard.at()), heard.loudness(), AGAIN, null);
    }

    /**
     * Where what is heard at {@code from} is heard again: straight across its middle, as far beyond as it was before it, but
     * never nearer the middle than half way out, or it would be heard again where it was. Just over the ground there, or
     * nearer in if there is no room.
     */
    public static Vec3 across(AnomalyEntity self, Vec3 from) {
        Vec3 middle = self.middle();
        double x = middle.x - from.x, z = middle.z - from.z, far = Math.sqrt(x * x + z * z), half = Math.min(self.bounds().getXsize(), self.bounds().getZsize()) / 4;
        double way = far < 1.0e-3 ? 0 : Mth.atan2(z, x), out = Math.max(far, half);
        for (double at = out; at >= Math.max(1, half - far); at--) {
            Optional<Vec3> there = ground(self.level(), middle.x + Math.cos(way) * at, from.y, middle.z + Math.sin(way) * at);
            if (there.isPresent()) return there.get();
        }
        return new Vec3(middle.x + Math.cos(way) * out, from.y, middle.z + Math.sin(way) * out);
    }

    /** Half a block over the ground at {@code x}, {@code z}: what is under the height of {@code y}, or, if that is in the ground, the top of it. */
    private static Optional<Vec3> ground(Level level, double x, double y, double z) {
        BlockPos on = BlockPos.containing(x, y, z);
        int most;
        if (top(level, on) > 0) {
            for (most = HIGHER; top(level, on.above()) > 0; on = on.above()) if (most-- == 0) return Optional.empty();
        } else {
            for (most = LOWER; !(top(level, on) > 0); on = on.below()) if (most-- == 0) return Optional.empty();
        }
        return Optional.of(new Vec3(x, on.getY() + Math.min(top(level, on), 1) + 0.5, z));
    }

    /** How high up its block what can be stood on in {@code p} is; not more than 0 for nothing. */
    private static double top(Level level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).max(Direction.Axis.Y);
    }
}
