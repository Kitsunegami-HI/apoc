package dev.apoc.mobs.ai.boat;

import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the infected know of the boats one walks about on ({@link WalkableBoats}; apoc-ark has them, and without it there are
 * none): who is aboard, whom they can get at past her walls, how many of them hold her and are on her, who treads about there,
 * and how long her doors have been pounded at. On the server thread.
 */
public final class Decks {
    /** Around her middle, all that is on her or at her side. */
    private static final double ACROSS = 18, HIGH = 12;
    /** From one at her side to the place on deck beside that; and how near two places are the same, in blocks. */
    private static final double BESIDE = 1.5, SAME = 0.3;
    /** Whoever is on her ladder, or up against her, is no further off her than this, in blocks. */
    private static final double LADDER = 1;
    /** Whoever is aboard is looked at again after this long to see whether they went, and that is forgotten after {@link #STALE}. In ticks, and in blocks a tick. */
    private static final int LOOKS = 4, STALE = 20;
    private static final double GOES = 0.01;
    /** The doors of one boat are further apart than this; and one left alone for so many ticks is as good as new. */
    private static final double ONE_DOOR = 2;
    private static final int FORGETS = 60;

    private record Step(long when, Vec3 at, boolean went) {}

    private static final class Door {
        final Vec3 at;
        int ticks;
        long last;

        Door(Vec3 at) {
            this.at = at;
        }
    }

    private static final Map<Entity, Step> STEPS = new WeakHashMap<>();
    private static final Map<Entity, List<Door>> DOORS = new WeakHashMap<>();

    private Decks() {}

    static WalkableBoats boats() {
        return Boats.walkable();
    }

    /** The boat {@code e} stands on or sits in; null if on none. */
    public static @Nullable Entity under(Entity e) {
        return boats().under(e).orElse(null);
    }

    /** The boat on which whom or what {@code mob} is after is; null if that is on none, or it is after nobody. */
    public static @Nullable Entity after(Infected mob) {
        LivingEntity target = mob.getTarget();
        return target != null ? under(target) : mob.leadOn();
    }

    /** Whether nothing of a boat is between {@code mob} and {@code e}, who are near enough for a blow: her cabin's wall, or a shut door. Over her bulwark it reaches. */
    public static boolean reaches(Infected mob, Entity e) {
        Entity hers = under(e), its = mob.aboard();
        if (hers == null && its == null) return true;
        if (hers != null && hers == its) return clear(e, mob.position());
        return hers != null ? beside(hers, mob, e) : beside(its, e, mob);
    }

    /** Whether {@code out}, beside the boat or over her side, is where nothing is between them and {@code in}, who is aboard. */
    private static boolean beside(Entity boat, Entity out, Entity in) {
        Vec3 deck = boats().deck(boat, out).orElse(null);
        return deck != null && deck.subtract(out.position()).horizontalDistance() < BESIDE && clear(in, deck);
    }

    /** Whether {@code who} gets to {@code to}, on the same boat, straight. */
    private static boolean clear(Entity who, Vec3 to) {
        return boats().way(who, to).filter(way -> !way.shut() && way.next().subtract(to).horizontalDistance() < SAME).isPresent();
    }

    // ---- How many of them are at her, and on her.

    /** Those of the water at {@code boat}'s side: who hang there, and who are on their way up from there. */
    static List<Infected> holders(Entity boat) {
        return of(boat, o -> o.overSide() == boat && o instanceof WaterInfected);
    }

    /** Whether there is room for {@code one} aboard beside the others; whoever is on the way over her side or on her ladder counts. */
    static boolean room(Entity boat, Infected one) {
        return of(boat, o -> o != one && (under(o) == boat || o.overSide() == boat && !(o instanceof WaterInfected of && of.clings()))).size() < MobsConfig.aboard();
    }

    /** Whether a boat's ladder is none to {@code one}: for it is of a kind that does not come aboard, or there are as many as there can be. */
    public static boolean barred(Infected one) {
        if (one.aboard() != null || one.getInBlockState().is(BlockTags.CLIMBABLE) || !(one.level() instanceof ServerLevel level)) return false;
        Entity boat = Boats.near(level, one.position(), LADDER);
        return boat != null && (!one.boards() || !room(boat, one));
    }

    /** Whether {@code one} is at a boat's side or her ladder, or on her. */
    public static boolean beside(Infected one) {
        return one.level() instanceof ServerLevel level && Boats.near(level, one.position(), LADDER) != null;
    }

    /** Those that do not come aboard are none of them, wherever they swim. */
    private static List<Infected> of(Entity boat, Predicate<Infected> which) {
        return boat.level().getEntitiesOfClass(Infected.class, AABB.ofSize(boat.position(), ACROSS, HIGH, ACROSS), o -> o.isAlive() && o.boards() && which.test(o));
    }

    // ---- Treading about.

    /** Whether {@code e} walks about on {@code boat}: not whether she takes them along. */
    public static boolean treads(Entity e, Entity boat) {
        long now = boat.level().getGameTime();
        Step last = STEPS.get(e);
        if (last != null && now >= last.when && now - last.when < LOOKS) return last.went;
        Vec3 at = Place.on(boat, e.position()).at();
        boolean known = last != null && now > last.when && now - last.when <= STALE;
        Step step = new Step(now, at, known && at.subtract(last.at).horizontalDistance() > GOES * (now - last.when));
        STEPS.put(e, step);
        return step.went;
    }

    // ---- Her doors.

    /** The shut door at {@code at} is pounded at in this tick, by whoever, or by several. How many ticks that makes in all. */
    static int pounded(Entity boat, Vec3 at) {
        long now = boat.level().getGameTime();
        Vec3 on = Place.on(boat, at).at();
        List<Door> doors = DOORS.computeIfAbsent(boat, b -> new ArrayList<>());
        doors.removeIf(door -> now < door.last || now - door.last > FORGETS);
        Door door = doors.stream().filter(d -> d.at.subtract(on).horizontalDistance() < ONE_DOOR).findFirst().orElse(null);
        if (door == null) doors.add(door = new Door(on));
        if (door.last != now) door.ticks++;
        door.last = now;
        return door.ticks;
    }

    /** It gave: shut again, it has to be pounded at anew. */
    static void gave(Entity boat, Vec3 at) {
        Vec3 on = Place.on(boat, at).at();
        DOORS.getOrDefault(boat, List.of()).removeIf(d -> d.at.subtract(on).horizontalDistance() < ONE_DOOR);
    }
}
