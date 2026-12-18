package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Tactics;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * Bandits throwing grenades and flashbangs (design doc, mobs: the first block of the creature AI, "七"). What it carries
 * is in its pouch ({@link Bandit#pouch}); which is which, the tags {@code #apoc_mobs:grenades} and
 * {@code #apoc_mobs:flashbangs} (apoc-gear writes its hand grenades, molotov and thermite into the first, its three
 * flashbangs into the second); how it throws one, vanilla's {@link ProjectileItem}.
 *
 * <p>A grenade at someone it knows of eight to twenty-five blocks off, who has hidden from it two seconds or more or stands
 * with another within four blocks; a flashbang at one eight to fifteen blocks off as its squad goes at them (one of them
 * closing in, going round or going to look), and once it has gone off (not while it is on its way) they rush them a while.
 * And, if its tactics give a {@code flash_within}, a flashbang of its own at one nearer than that and six blocks or more
 * off, in its sight or hidden from it two seconds or more, to hold them off: after that one nobody rushes. Never with a
 * bandit within six blocks of where it would land, nor with the way there blocked; one every eight seconds, its squad one
 * every four. It lands within its tactics' {@code throw_scatter} of where it is aimed, at random.
 *
 * <p>A flashbang blinds whoever sees it go off within its reach, its own side too: it is never thrown where it would go
 * off within that reach of the eyes of the one who throws it or of anyone in its squad, however far off. How far each
 * reaches is data ({@link #BLINDS_WITHIN}); one without is taken to reach {@link #BLINDS} blocks.
 *
 * <p>Two more, if its tactics say so: smoke ({@code #apoc_mobs:smokes}) a few blocks towards one it sees come nearer than
 * its {@code smoke_within}, to fall back behind; and a decoy ({@code #apoc_mobs:decoys}) a dozen blocks off to the side of
 * the way between them, half way to them (sixteen blocks at most, so they hear it), once the one it was after has been hidden
 * from it three seconds, no more than 48 blocks off, to draw them that way.
 * These are its own: they land where it means them to within a block, its squad's last throw does not hold them back, and
 * they do not hold back the squad's.
 */
public final class Throwing {
    public static final TagKey<Item> GRENADES = TagKey.create(Registries.ITEM, ApocMobs.id("grenades"));
    public static final TagKey<Item> FLASHBANGS = TagKey.create(Registries.ITEM, ApocMobs.id("flashbangs"));
    /** Smoke to fall back behind, and a decoy to draw them off ({@code #apoc_mobs:smokes}, {@code #apoc_mobs:decoys}; apoc-gear's). */
    public static final TagKey<Item> SMOKES = TagKey.create(Registries.ITEM, ApocMobs.id("smokes"));
    public static final TagKey<Item> DECOYS = TagKey.create(Registries.ITEM, ApocMobs.id("decoys"));
    /**
     * How far towards them smoke lands (blocks). A decoy: how far to the side, and towards them (half the way, no more than
     * {@code DECOY_ON}), so that they hear it; how far off they may be at most; after how long hidden (ticks).
     */
    static final double SMOKE_OFF = 2.5, DECOY_SIDE = 12, DECOY_ON = 16, DECOY_FAR = 48;
    static final int DECOY_AFTER = 60;

    /** Blocks off: a grenade, a flashbang; within this of each other, two stand together. */
    static final double GRENADE_NEAR = 8, GRENADE_FAR = 25, FLASH_NEAR = 8, FLASH_FAR = 15, TOGETHER = 4;
    /** No bandit within this many blocks of where it would land. */
    static final double CLEAR = 6;
    /** How long (ticks) its squad rushes them once a flashbang of theirs has gone off. */
    static final int RUSH_FOR = 60;
    /** How near a flashbang blinds, in blocks, if its data does not say ({@link #BLINDS_WITHIN}). */
    static final double BLINDS = 12;

    /**
     * How near a flashbang blinds as it goes off, in blocks: {@code data/<namespace>/data_maps/item/blinds_within.json},
     * {@code {"blocks": 13.5}} for each item.
     */
    public record BlindsWithin(float blocks) {
        public static final Codec<BlindsWithin> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 64).fieldOf("blocks").forGetter(BlindsWithin::blocks)
        ).apply(i, BlindsWithin::new));
    }

    public static final DataMapType<Item, BlindsWithin> BLINDS_WITHIN = DataMapType.builder(ApocMobs.id("blinds_within"), Registries.ITEM, BlindsWithin.CODEC).build();
    /** Ticks between its throws, and its squad's; how long one must have hidden for a grenade. */
    static final int OWN_EVERY = 160, SQUAD_EVERY = 80, HIDING = 40;
    /** The angles it tries to throw at, the flattest first (degrees up). */
    private static final double[] ANGLES = {35, 50, 65};
    /** How much of its speed what is thrown keeps each tick in the air, as vanilla has it; how many ticks a throw is followed. */
    private static final double DRAG = 0.99;
    static final int LONGEST = 400;
    /** How near where it was meant to come down a throw must, to be one (not short against what is in the way). */
    private static final double THERE = 1.5;

    /** What counts as a grenade and a flashbang; tests put their own in place. */
    private static Predicate<ItemStack> grenade = s -> s.is(GRENADES), flashbang = s -> s.is(FLASHBANGS), smoke = s -> s.is(SMOKES), decoy = s -> s.is(DECOYS);
    private static @Nullable ToDoubleFunction<ItemStack> blindsForTests;

    private Throwing() {}

    /** For tests: what counts as smoke and as a decoy, in place of the tags; null puts the tags back. */
    public static void setOwnKindsForTests(@Nullable Predicate<ItemStack> smokes, @Nullable Predicate<ItemStack> decoys) {
        smoke = smokes != null ? smokes : s -> s.is(SMOKES);
        decoy = decoys != null ? decoys : s -> s.is(DECOYS);
    }

    /** For tests: what counts as a grenade and as a flashbang, in place of the tags; null puts the tags back. */
    public static void setKindsForTests(@Nullable Predicate<ItemStack> grenades, @Nullable Predicate<ItemStack> flashbangs) {
        grenade = grenades != null ? grenades : s -> s.is(GRENADES);
        flashbang = flashbangs != null ? flashbangs : s -> s.is(FLASHBANGS);
    }

    /** For tests: how near a flashbang blinds, in place of its data; null puts the data back. */
    public static void setBlindsForTests(@Nullable ToDoubleFunction<ItemStack> blinds) {
        blindsForTests = blinds;
    }

    /** How near {@code flashbang} blinds as it goes off, in blocks: its data's, else {@link #BLINDS}. */
    public static double blindsWithin(ItemStack flashbang) {
        if (blindsForTests != null) return blindsForTests.applyAsDouble(flashbang);
        BlindsWithin data = flashbang.getItemHolder().getData(BLINDS_WITHIN);
        return data == null ? BLINDS : data.blocks();
    }

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(BLINDS_WITHIN);
    }

    /** Whether {@code bandit} throws something now; if so it is thrown. */
    static boolean consider(Bandit bandit, List<Bandit> squad) {
        long now = bandit.level().getGameTime();
        Squad together = Squad.of(bandit);
        if (bandit.pouch().isEmpty() || now - bandit.lastThrow() < OWN_EVERY) return false;
        boolean squadReady = together == null || now - together.threw >= SQUAD_EVERY; // for what goes at them
        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        if (seen == null) return false;
        double distance = bandit.position().distanceTo(seen.at());
        boolean hiding = !seen.inSight() && bandit.brain().lostFor() >= HIDING;
        Tactics tactics = bandit.tier().fighting();
        ItemStack item = null;
        if (squadReady && distance >= GRENADE_NEAR && distance <= GRENADE_FAR && (hiding || together(bandit, seen.at()))) item = find(bandit, grenade);
        if (item == null && squadReady && distance >= FLASH_NEAR && distance <= FLASH_FAR && squad.stream().anyMatch(Throwing::pushing)) item = find(bandit, flashbang);
        boolean wardFlash = false;
        if (item == null && squadReady && tactics.flashWithin() > 0 && distance >= CLEAR && distance < tactics.flashWithin() && (seen.inSight() || hiding)) {
            item = find(bandit, flashbang);
            wardFlash = item != null;
        }
        // Smoke between them as one comes too near, to fall back behind; a decoy off to its side once they hide from it
        // (either side: the one it can throw to, if only one).
        List<Vec3> own = List.of();
        Vec3 toward = seen.at().subtract(bandit.position()).multiply(1, 0, 1);
        toward = toward.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : toward.normalize();
        if (item == null && tactics.smokeWithin() > 0 && seen.inSight() && distance < tactics.smokeWithin() && (item = find(bandit, smoke)) != null) {
            own = List.of(bandit.position().add(toward.scale(SMOKE_OFF)));
        }
        if (item == null && tactics.decoy() && !seen.inSight() && bandit.brain().lostFor() >= DECOY_AFTER && distance <= DECOY_FAR
                && (item = find(bandit, decoy)) != null) {
            Vec3 side = new Vec3(-toward.z, 0, toward.x).scale(bandit.getRandom().nextBoolean() ? DECOY_SIDE : -DECOY_SIDE);
            Vec3 on = bandit.position().add(toward.scale(Math.min(distance / 2, DECOY_ON)));
            own = List.of(on.add(side), on.subtract(side));
        }
        if (item == null) return false;
        boolean flash = flashbang.test(item);
        List<Vec3> lands;
        if (!own.isEmpty()) {
            lands = own.stream().map(at -> landing(at, 1, bandit.getRandom())).toList(); // harmless: no need to keep it off its own
        } else {
            Vec3 at = landing(seen.at(), tactics.throwScatter().near() + tactics.throwScatter().perBlock() * distance, bandit.getRandom());
            if (!bandit.level().getEntitiesOfClass(Bandit.class, new AABB(at, at).inflate(CLEAR), b -> b.position().distanceTo(at) < CLEAR).isEmpty()) {
                return false;
            }
            if (flash && blinds(bandit, at, blindsWithin(item))) return false;
            lands = List.of(at);
        }
        Projectile thrown = ((ProjectileItem) item.getItem()).asProjectile(bandit.level(), bandit.getEyePosition(), item.copyWithCount(1), Direction.UP);
        Vec3 eye = bandit.getEyePosition(), velocity = null;
        for (Vec3 at : lands) {
            velocity = solve(bandit.level(), bandit, eye, at, thrown.getGravity());
            if (velocity != null) break;
        }
        thrown.setOwner(bandit);
        thrown.setPos(eye);
        if (velocity != null) thrown.setDeltaMovement(velocity);
        if (velocity == null || !bandit.level().addFreshEntity(thrown)) {
            thrown.discard();
            return false;
        }
        item.shrink(1);
        bandit.pouch().removeIf(ItemStack::isEmpty);
        bandit.threw(now);
        if (together != null && own.isEmpty()) together.threw = now;
        bandit.swing(InteractionHand.OFF_HAND);
        bandit.playSound(MobsSounds.BANDIT_THROW.get(), 2, 0.95F + bandit.getRandom().nextFloat() * 0.1F);
        // Once it has gone off, their eyes full of it, the squad goes at them; not while it is on its way. Not after one
        // thrown to hold them off.
        if (flash && !wardFlash) for (Bandit b : squad) b.brain().rushAfter(thrown);
        return true;
    }

    /**
     * Whether a flashbang going off at {@code at} would be within {@code reach} of the eyes of anyone in {@code bandit}'s
     * squad in the world, however far off, itself among them.
     */
    private static boolean blinds(Bandit bandit, Vec3 at, double reach) {
        for (Bandit b : Squad.all(bandit)) if (b.getEyePosition().distanceTo(at) <= reach) return true;
        return false;
    }

    /** Whether {@code b} goes at them: closing in, going round or going to look. */
    private static boolean pushing(Bandit b) {
        Brain.Intent i = b.brain().intent();
        return i == Brain.Intent.ADVANCE || i == Brain.Intent.FLANK || i == Brain.Intent.SEARCH;
    }

    /** Whether another of those it would fight stands within {@link #TOGETHER} of {@code at}. */
    private static boolean together(Bandit bandit, Vec3 at) {
        int near = 0;
        for (Awareness.Sighting s : bandit.awareness().known().values()) if (s.at().distanceTo(at) <= TOGETHER) near++;
        return near >= 2;
    }

    private static @Nullable ItemStack find(Bandit bandit, Predicate<ItemStack> kind) {
        for (ItemStack s : bandit.pouch()) if (!s.isEmpty() && kind.test(s) && s.getItem() instanceof ProjectileItem) return s;
        return null;
    }

    /** Where something aimed at {@code at} lands: anywhere within {@code radius} of it, evenly. */
    public static Vec3 landing(Vec3 at, double radius, RandomSource random) {
        double r = radius * Math.sqrt(random.nextDouble()), a = random.nextDouble() * Math.PI * 2;
        return at.add(Math.cos(a) * r, 0, Math.sin(a) * r);
    }

    /**
     * How to throw from {@code from} to land at {@code to}, as vanilla moves what is thrown (drag {@link #DRAG} a tick, then
     * {@code gravity}): at the flattest of {@link #ANGLES} that comes down there, not short of it against something in the
     * way; null for none.
     */
    public static @Nullable Vec3 solve(Level level, @Nullable LivingEntity thrower, Vec3 from, Vec3 to, double gravity) {
        Vec3 flat = new Vec3(to.x - from.x, 0, to.z - from.z);
        double reach = flat.length();
        if (reach < 0.5) return null;
        Vec3 dir = flat.normalize();
        for (double angle : ANGLES) {
            double lo = 0.05, hi = 4;
            Vec3 best = null;
            for (int i = 0; i < 40; i++) {
                double speed = (lo + hi) / 2;
                Vec3 v = launch(dir, angle, speed);
                Flight flight = fly(null, null, from, v, to.y, gravity);
                // Not coming down through its height (it never gets so high) counts as falling short.
                if (flight == null || flat(flight.at(), from) < reach) lo = speed;
                else {
                    hi = speed;
                    best = v;
                }
            }
            if (best == null) continue;
            Flight flight = fly(level, thrower, from, best, to.y, gravity);
            if (flight != null && flight.at().distanceTo(to) <= THERE) return best;
        }
        return null;
    }

    private static Vec3 launch(Vec3 dir, double angle, double speed) {
        double rad = Math.toRadians(angle);
        return new Vec3(dir.x * Math.cos(rad) * speed, Math.sin(rad) * speed, dir.z * Math.cos(rad) * speed);
    }

    /** Where, and after how many ticks, a throw comes down: through height {@code y}, or onto a block (with a {@code level}). */
    public record Flight(Vec3 at, double ticks) {}

    /**
     * How a throw from {@code from} at {@code v} goes: where and when it first hits a block (given a {@code level} to hit
     * them in), or comes down through height {@code y}, whichever first; null if neither, in {@link #LONGEST} ticks.
     */
    public static @Nullable Flight fly(@Nullable Level level, @Nullable LivingEntity thrower, Vec3 from, Vec3 v, double y, double gravity) {
        CollisionContext by = thrower == null ? CollisionContext.empty() : CollisionContext.of(thrower);
        Vec3 at = from;
        for (int t = 0; t < LONGEST; t++) {
            Vec3 next = at.add(v);
            if (level != null) {
                BlockHitResult hit = level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by));
                if (hit.getType() != HitResult.Type.MISS) return new Flight(hit.getLocation(), t + part(at, next, hit.getLocation()));
            }
            if (at.y > y && next.y <= y) {
                double part = (at.y - y) / (at.y - next.y);
                return new Flight(at.add(next.subtract(at).scale(part)), t + part);
            }
            v = v.scale(DRAG).subtract(0, gravity, 0);
            at = next;
        }
        return null;
    }

    private static double part(Vec3 at, Vec3 next, Vec3 on) {
        double whole = next.distanceTo(at);
        return whole < 1e-9 ? 0 : on.distanceTo(at) / whole;
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }
}
