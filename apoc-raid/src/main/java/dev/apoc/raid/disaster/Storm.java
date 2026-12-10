package dev.apoc.raid.disaster;

import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.region.RegionPos;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * One disaster under way (design doc: apoc-raid, M2 disasters): it gathers over an eye region, reaches each ring of regions
 * around it {@link #spreadTicks} later than the one inside, and draws back the same way, the outer rings clearing first and
 * the eye last. Times are active ticks. Everything here follows from the fields and the time asked about; the schedule
 * ({@link Disasters}) moves it along and does what each step means.
 */
public final class Storm {
    /** Near a region's edge, its strength blends into its neighbour's over this many blocks on each side. */
    public static final double EDGE_BLEND = 32;

    /** How far along it is, as a whole: before, the four lib phases in order, and over. */
    public enum Stage {
        WARNING(DisasterEvent.Phase.WARNING), ACTIVE(DisasterEvent.Phase.ACTIVE), EASING(DisasterEvent.Phase.EASING),
        OVER(DisasterEvent.Phase.CALM);

        public final DisasterEvent.Phase phase;

        Stage(DisasterEvent.Phase phase) {
            this.phase = phase;
        }
    }

    final ResourceLocation kind;
    final ResourceKey<Level> dimension;
    final RegionPos eye;
    final int reach;
    long warningAt;
    long activeAt;
    final long activeTicks;
    final long spreadTicks;
    final long rampTicks;
    final long easingTicks;
    /** {@link #forcedEase} when nothing made it clear. Not a negative time: the tests, making time pass, get to those. */
    private static final long UNFORCED = Long.MAX_VALUE;
    /** When everything began clearing at once (the surge came, or an admin's command), or {@link #UNFORCED}. */
    long forcedEase = UNFORCED;
    /** Full strength by region ({@link RegionPos#asLong}), for each region it covers. */
    final Long2FloatOpenHashMap strengths;
    /** Which way the wind blows, as a vanilla yaw (0 towards the south, 90 towards the west); it veers a little about this. */
    final float wind;
    /** Which disaster this is since the world began, from 1. */
    final int index;
    /** The regions it has reached (what it leaves there is left once). */
    final LongOpenHashSet arrived = new LongOpenHashSet();
    /** The players told it has reached them, and those told what the open sky costs in it (each once a disaster). */
    final Set<UUID> told = new HashSet<>();
    final Set<UUID> hinted = new HashSet<>();
    /** The stage last told to everyone. */
    Stage posted = Stage.WARNING;
    /** Stopped by command: it ends without what its end would do. */
    boolean stopped;
    /** Made to end now (stopped, or the last phase skipped by command). */
    boolean ended;

    /**
     * @param spreadTicks shortened, if need be, so even the outer ring has it for a moment
     */
    public Storm(ResourceLocation kind, ResourceKey<Level> dimension, RegionPos eye, int reach, long warningAt, long activeAt,
                 long activeTicks, long spreadTicks, long rampTicks, long easingTicks, Long2FloatOpenHashMap strengths, float wind,
                 int index) {
        this.kind = kind;
        this.dimension = dimension;
        this.eye = eye;
        this.reach = Math.max(0, reach);
        this.warningAt = warningAt;
        this.activeAt = Math.max(warningAt, activeAt);
        this.activeTicks = Math.max(1, activeTicks);
        this.spreadTicks = this.reach == 0 ? 0 : Math.max(0, Math.min(spreadTicks, (this.activeTicks - 1) / (2L * this.reach)));
        this.rampTicks = Math.max(0, rampTicks);
        this.easingTicks = Math.max(1, easingTicks);
        this.strengths = strengths;
        this.wind = wind;
        this.index = index;
    }

    public ResourceLocation kind() {
        return kind;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public RegionPos eye() {
        return eye;
    }

    public int reach() {
        return reach;
    }

    public int index() {
        return index;
    }

    public float wind() {
        return wind;
    }

    /** The ring a region is in: 0 for the eye; past {@link #reach} it is not covered. */
    public int ring(RegionPos region) {
        return eye.distance(region);
    }

    public boolean covers(RegionPos region) {
        return ring(region) <= reach;
    }

    /** When it reaches ring {@code ring}. */
    public long arrival(int ring) {
        return activeAt + ring * spreadTicks;
    }

    /** When ring {@code ring} begins to clear: the outer rings first, or all at once if it was made to. */
    public long easeStart(int ring) {
        return Math.min(forcedEase, activeAt + activeTicks - ring * spreadTicks);
    }

    /** Whether it reaches ring {@code ring} at all (it may begin clearing first). */
    public boolean reaches(int ring) {
        return arrival(ring) < easeStart(ring);
    }

    /** When it is over everywhere: the eye clears last. */
    public long end() {
        return easeStart(0) + (reaches(0) ? easingTicks : 0);
    }

    /** How far along it is as a whole at {@code now}. */
    public Stage stage(long now) {
        if (ended || now >= end()) return Stage.OVER;
        if (now >= easeStart(reach)) return Stage.EASING;
        if (now >= activeAt) return Stage.ACTIVE;
        return Stage.WARNING;
    }

    /** Active ticks left until the next stage. */
    public long left(long now) {
        long next = switch (stage(now)) {
            case WARNING -> activeAt;
            case ACTIVE -> easeStart(reach);
            case EASING -> end();
            case OVER -> now;
        };
        return Math.max(0, next - now);
    }

    /** The phase in ring {@code ring} at {@code now}, if it is on there. */
    public Optional<DisasterEvent.Phase> phase(int ring, long now) {
        if (ended || ring < 0 || ring > reach || now < warningAt) return Optional.empty();
        long arrival = arrival(ring);
        long ease = easeStart(ring);
        boolean reached = arrival < ease;
        if (now < Math.min(arrival, ease)) return Optional.of(DisasterEvent.Phase.WARNING);
        if (reached && now < ease) return Optional.of(DisasterEvent.Phase.ACTIVE);
        if (reached && now < ease + easingTicks) return Optional.of(DisasterEvent.Phase.EASING);
        return Optional.empty();
    }

    /** How far up its strength is in ring {@code ring} at {@code now}, 0-1: rising after it arrives, falling as it clears. */
    public float level(int ring, long now) {
        if (ended || ring < 0 || ring > reach) return 0;
        long arrival = arrival(ring);
        long ease = easeStart(ring);
        if (arrival >= ease || now < arrival) return 0;
        if (now < ease) return ramp(now - arrival);
        if (now >= ease + easingTicks) return 0;
        return ramp(ease - arrival) * (1 - (float) (now - ease) / easingTicks);
    }

    private float ramp(long since) {
        return rampTicks <= 0 ? 1 : Mth.clamp((float) since / rampTicks, 0, 1);
    }

    /** Full strength in a region; 0 outside. */
    public float strength(RegionPos region) {
        return covers(region) ? strengths.getOrDefault(region.asLong(), 0f) : 0;
    }

    /** Its strength in a region at {@code now}, 0-1. */
    public float intensity(RegionPos region, long now) {
        return strength(region) * level(ring(region), now);
    }

    /**
     * Its strength at block column {@code x, z} at {@code now}, 0-1. Within {@link #EDGE_BLEND} blocks of a region's edge
     * it blends into the neighbour's (half each right on the edge), so it never changes along a straight line.
     *
     * @param regionSize the region side in blocks
     */
    public float intensity(double x, double z, long now, int regionSize) {
        Here h = here(x, z, now, regionSize);
        return h == null ? 0 : h.intensity;
    }

    /**
     * Its phase and strength at block column {@code x, z} at {@code now}, or null where it is not on: the phase of the
     * region there, or of the neighbour its strength blends in from, just outside.
     */
    public @Nullable Here here(double x, double z, long now, int regionSize) {
        int size = Math.max(1, regionSize);
        double band = Math.min(EDGE_BLEND, size / 2.0);
        int rx = Mth.floor(x / size);
        int rz = Mth.floor(z / size);
        double fx = x - (double) rx * size;
        double fz = z - (double) rz * size;
        int nx = 0, nz = 0;
        double wx = 0, wz = 0;
        if (band > 0) {
            if (fx < band) {
                nx = -1;
                wx = 0.5 * (1 - fx / band);
            } else if (fx > size - band) {
                nx = 1;
                wx = 0.5 * (1 - (size - fx) / band);
            }
            if (fz < band) {
                nz = -1;
                wz = 0.5 * (1 - fz / band);
            } else if (fz > size - band) {
                nz = 1;
                wz = 0.5 * (1 - (size - fz) / band);
            }
        }
        RegionPos own = new RegionPos(rx, rz);
        RegionPos[] regions = {own, own.offset(nx, 0), own.offset(0, nz), own.offset(nx, nz)};
        double[] weights = {(1 - wx) * (1 - wz), wx * (1 - wz), (1 - wx) * wz, wx * wz};
        double sum = 0;
        DisasterEvent.Phase phase = phase(ring(own), now).orElse(null);
        double best = 0;
        for (int i = 0; i < 4; i++) {
            if (weights[i] <= 0) continue;
            double part = weights[i] * intensity(regions[i], now);
            sum += part;
            if (phase == null && part > best) {
                best = part;
                phase = phase(ring(regions[i]), now).orElse(null);
            }
        }
        if (phase == null) return null;
        return new Here(phase, (float) Mth.clamp(sum, 0, 1));
    }

    /** The wind swings this many degrees either way, once in {@link #VEER_TICKS}. */
    private static final double VEER = 20;
    private static final double VEER_TICKS = 5 * DisasterKind.TICKS_PER_MINUTE;

    /** Which way the wind blows at {@code now}, as a vanilla yaw. */
    public float wind(long now) {
        return (float) (wind + VEER * Math.sin(2 * Math.PI * (now - warningAt) / VEER_TICKS));
    }

    /**
     * How strongly its signs show at block column {@code x, z} at {@code now}, 0-1 (the dark band on the horizon, the
     * wind rising): more and more through the warning, over all it will reach, thinning out over one region past that;
     * giving way to the disaster itself as that comes up; gone as the whole clears.
     */
    public float signs(double x, double z, long now, int regionSize) {
        if (stage(now) == Stage.OVER) return 0;
        int size = Math.max(1, regionSize);
        double gathered = activeAt <= warningAt ? 1 : Mth.clamp((double) (now - warningAt) / (activeAt - warningAt), 0, 1);
        long easing = easeStart(reach);
        double left = now <= easing ? 1 : Mth.clamp(1 - (double) (now - easing) / Math.max(1, end() - easing), 0, 1);
        double outside = Math.max(outside(x, eye.x(), size), outside(z, eye.z(), size));
        double near = Mth.clamp(1 - outside / size, 0, 1);
        return (float) (gathered * gathered * (3 - 2 * gathered) * left * near * (1 - intensity(x, z, now, size)));
    }

    /** How far {@code at} lies outside the regions covered, along one axis, in blocks. */
    private double outside(double at, int eyeRegion, int size) {
        double from = (double) (eyeRegion - reach) * size;
        double to = (double) (eyeRegion + reach + 1) * size;
        return Math.max(0, Math.max(from - at, at - to));
    }

    /** Its phase and strength at one place. */
    public record Here(DisasterEvent.Phase phase, float intensity) {}

    /** Everything begins clearing at {@code now}, if it was not already. */
    public void easeNow(long now) {
        easeBy(now);
    }

    /**
     * Everything begins clearing at {@code at} at the latest (it may lie ahead); returns whether that is sooner than it
     * would have.
     */
    public boolean easeBy(long at) {
        if (forcedEase <= at) return false;
        forcedEase = at;
        return true;
    }

    /** The warning ends now: it reaches the eye at once, and the rest of its time line moves up with it. */
    public void arriveNow(long now) {
        if (now < activeAt) activeAt = now;
    }

    /**
     * Makes it over everywhere by {@code deadline} if it would last longer: it begins clearing {@code easingTicks} before
     * (or at {@code now}, if that is already past). Returns whether it changed anything.
     */
    public boolean fit(long deadline, long now) {
        if (ended || end() <= deadline) return false;
        return easeBy(Math.max(now, deadline - easingTicks));
    }

    /** It is over now, everywhere. */
    public void endNow() {
        ended = true;
    }

    /** Moves every time it holds by {@code ticks} (a pause, or a test making time pass). */
    public void shift(long ticks) {
        warningAt += ticks;
        activeAt += ticks;
        if (forcedEase != UNFORCED) forcedEase += ticks;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind.toString());
        tag.putString("dimension", dimension.location().toString());
        tag.putInt("eye_x", eye.x());
        tag.putInt("eye_z", eye.z());
        tag.putInt("reach", reach);
        tag.putLong("warning_at", warningAt);
        tag.putLong("active_at", activeAt);
        tag.putLong("active_ticks", activeTicks);
        tag.putLong("spread_ticks", spreadTicks);
        tag.putLong("ramp_ticks", rampTicks);
        tag.putLong("easing_ticks", easingTicks);
        if (forcedEase != UNFORCED) tag.putLong("forced_ease", forcedEase);
        ListTag list = new ListTag();
        strengths.long2FloatEntrySet().forEach(e -> {
            CompoundTag s = new CompoundTag();
            s.putLong("region", e.getLongKey());
            s.putFloat("strength", e.getFloatValue());
            list.add(s);
        });
        tag.put("strengths", list);
        tag.putFloat("wind", wind);
        tag.putInt("index", index);
        tag.putLongArray("arrived", arrived.toLongArray());
        tag.put("told", uuids(told));
        tag.put("hinted", uuids(hinted));
        tag.putString("posted", posted.name());
        tag.putBoolean("stopped", stopped);
        tag.putBoolean("ended", ended);
        return tag;
    }

    private static ListTag uuids(Set<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) list.add(NbtUtils.createUUID(id));
        return list;
    }

    public static @Nullable Storm load(CompoundTag tag) {
        ResourceLocation kind = ResourceLocation.tryParse(tag.getString("kind"));
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        if (kind == null || dimension == null) return null;
        Long2FloatOpenHashMap strengths = new Long2FloatOpenHashMap();
        for (Tag t : tag.getList("strengths", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            strengths.put(s.getLong("region"), s.getFloat("strength"));
        }
        Storm storm = new Storm(kind, ResourceKey.create(Registries.DIMENSION, dimension), new RegionPos(tag.getInt("eye_x"), tag.getInt("eye_z")),
                tag.getInt("reach"), tag.getLong("warning_at"), tag.getLong("active_at"), tag.getLong("active_ticks"),
                tag.getLong("spread_ticks"), tag.getLong("ramp_ticks"), tag.getLong("easing_ticks"), strengths, tag.getFloat("wind"),
                tag.getInt("index"));
        // The first saves wrote -1 for none.
        if (tag.contains("forced_ease") && tag.getLong("forced_ease") != -1) storm.forcedEase = tag.getLong("forced_ease");
        for (long r : tag.getLongArray("arrived")) storm.arrived.add(r);
        for (Tag t : tag.getList("told", Tag.TAG_INT_ARRAY)) storm.told.add(NbtUtils.loadUUID(t));
        for (Tag t : tag.getList("hinted", Tag.TAG_INT_ARRAY)) storm.hinted.add(NbtUtils.loadUUID(t));
        try {
            storm.posted = Stage.valueOf(tag.getString("posted"));
        } catch (IllegalArgumentException e) {
            storm.posted = Stage.WARNING;
        }
        storm.stopped = tag.getBoolean("stopped");
        storm.ended = tag.getBoolean("ended");
        return storm;
    }
}
