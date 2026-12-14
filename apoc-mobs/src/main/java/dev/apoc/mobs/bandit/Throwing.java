package dev.apoc.mobs.bandit;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Tactics;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Bandits throwing grenades and flashbangs (design doc, mobs: the first block of the creature AI, "七"). What it carries
 * is in its pouch ({@link Bandit#pouch}); which is which, the tags {@code #apoc_mobs:grenades} and
 * {@code #apoc_mobs:flashbangs} (apoc-guns writes its own into them); how it throws one, vanilla's {@link ProjectileItem}.
 *
 * <p>A grenade at someone it knows of eight to twenty-five blocks off, who has hidden from it two seconds or more or stands
 * with another within four blocks; a flashbang at one eight to fifteen blocks off as its squad goes at them (one of them
 * closing in, going round or going to look), after which they rush them a while. Never with a bandit within six blocks of
 * where it would land, nor with the way there blocked; one every eight seconds, its squad one every four. It lands within
 * its tactics' {@code throw_scatter} of where it is aimed, at random.
 */
public final class Throwing {
    public static final TagKey<Item> GRENADES = TagKey.create(Registries.ITEM, ApocMobs.id("grenades"));
    public static final TagKey<Item> FLASHBANGS = TagKey.create(Registries.ITEM, ApocMobs.id("flashbangs"));

    /** Blocks off: a grenade, a flashbang; within this of each other, two stand together. */
    static final double GRENADE_NEAR = 8, GRENADE_FAR = 25, FLASH_NEAR = 8, FLASH_FAR = 15, TOGETHER = 4;
    /** No bandit within this many blocks of where it would land. */
    static final double CLEAR = 6;
    /** How long (ticks) its squad rushes them after a flashbang of theirs. */
    static final int RUSH_FOR = 60;
    /** Ticks between its throws, and its squad's; how long one must have hidden for a grenade. */
    static final int OWN_EVERY = 160, SQUAD_EVERY = 80, HIDING = 40;
    /** The angles it tries to throw at, the flattest first (degrees up). */
    private static final double[] ANGLES = {35, 50, 65};

    /** What counts as a grenade and a flashbang; tests put their own in place. */
    private static Predicate<ItemStack> grenade = s -> s.is(GRENADES), flashbang = s -> s.is(FLASHBANGS);

    private Throwing() {}

    /** For tests: what counts as a grenade and as a flashbang, in place of the tags; null puts the tags back. */
    public static void setKindsForTests(@Nullable Predicate<ItemStack> grenades, @Nullable Predicate<ItemStack> flashbangs) {
        grenade = grenades != null ? grenades : s -> s.is(GRENADES);
        flashbang = flashbangs != null ? flashbangs : s -> s.is(FLASHBANGS);
    }

    /** Whether {@code bandit} throws something now; if so it is thrown. */
    static boolean consider(Bandit bandit, List<Bandit> squad) {
        long now = bandit.level().getGameTime();
        if (bandit.pouch().isEmpty() || now - bandit.lastThrow() < OWN_EVERY) return false;
        for (Bandit b : squad) if (now - b.lastThrow() < SQUAD_EVERY) return false;
        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        if (seen == null) return false;
        double distance = bandit.position().distanceTo(seen.at());
        boolean hiding = !seen.inSight() && bandit.brain().lostFor() >= HIDING;
        ItemStack item = null;
        if (distance >= GRENADE_NEAR && distance <= GRENADE_FAR && (hiding || together(bandit, seen.at()))) item = find(bandit, grenade);
        if (item == null && distance >= FLASH_NEAR && distance <= FLASH_FAR && squad.stream().anyMatch(Throwing::pushing)) item = find(bandit, flashbang);
        if (item == null) return false;
        Tactics tactics = bandit.tier().fighting();
        Vec3 aim = seen.at();
        Vec3 lands = landing(aim, tactics.throwScatter().near() + tactics.throwScatter().perBlock() * distance, bandit.getRandom());
        if (!bandit.level().getEntitiesOfClass(Bandit.class, new AABB(lands, lands).inflate(CLEAR), b -> b.position().distanceTo(lands) < CLEAR).isEmpty()) {
            return false;
        }
        boolean flash = flashbang.test(item);
        Projectile thrown = ((ProjectileItem) item.getItem()).asProjectile(bandit.level(), bandit.getEyePosition(), item.copyWithCount(1), Direction.UP);
        Vec3 velocity = solve(bandit.level(), bandit, bandit.getEyePosition(), lands, thrown.getGravity());
        if (velocity == null) {
            thrown.discard();
            return false;
        }
        thrown.setOwner(bandit);
        thrown.setPos(bandit.getEyePosition());
        thrown.setDeltaMovement(velocity);
        bandit.level().addFreshEntity(thrown);
        item.shrink(1);
        bandit.pouch().removeIf(ItemStack::isEmpty);
        bandit.threw(now);
        bandit.swing(InteractionHand.OFF_HAND);
        bandit.playSound(MobsSounds.BANDIT_THROW.get(), 2, 0.95F + bandit.getRandom().nextFloat() * 0.1F);
        // Their eyes full of the flash, the squad goes at them.
        if (flash) for (Bandit b : squad) b.brain().rush(now + RUSH_FOR);
        return true;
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
     * How to throw from {@code from} to land at {@code to}, as vanilla moves what is thrown (drag 0.99 a tick, then
     * {@code gravity}): at the flattest of {@link #ANGLES} that gets there with nothing in the way; null for none.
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
                double got = carry(from, v, to.y, gravity);
                if (got < reach) lo = speed;
                else {
                    hi = speed;
                    best = v;
                }
            }
            if (best != null && clear(level, thrower, from, best, to, gravity)) return best;
        }
        return null;
    }

    private static Vec3 launch(Vec3 dir, double angle, double speed) {
        double rad = Math.toRadians(angle);
        return new Vec3(dir.x * Math.cos(rad) * speed, Math.sin(rad) * speed, dir.z * Math.cos(rad) * speed);
    }

    /** How far it gets, flat, by the time it comes down to {@code y}. */
    static double carry(Vec3 from, Vec3 v, double y, double gravity) {
        Vec3 at = from;
        for (int t = 0; t < 400; t++) {
            Vec3 next = at.add(v);
            v = v.scale(0.99).subtract(0, gravity, 0);
            if (v.y < 0 && next.y <= y) {
                double over = (at.y - y) / Math.max(1e-6, at.y - next.y);
                Vec3 down = at.add(next.subtract(at).scale(Mth.clamp(over, 0, 1)));
                return Math.sqrt((down.x - from.x) * (down.x - from.x) + (down.z - from.z) * (down.z - from.z));
            }
            at = next;
        }
        return Double.MAX_VALUE;
    }

    /** Whether nothing stands in the way of a throw at {@code v} before it is most of the way to {@code to}. */
    private static boolean clear(Level level, @Nullable LivingEntity thrower, Vec3 from, Vec3 v, Vec3 to, double gravity) {
        double reach = Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
        Vec3 at = from;
        for (int t = 0; t < 400; t++) {
            Vec3 next = at.add(v);
            v = v.scale(0.99).subtract(0, gravity, 0);
            CollisionContext by = thrower == null ? CollisionContext.empty() : CollisionContext.of(thrower);
            if (level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by)).getType() != HitResult.Type.MISS) {
                double went = Math.sqrt((next.x - from.x) * (next.x - from.x) + (next.z - from.z) * (next.z - from.z));
                return went >= reach * 0.85;
            }
            double went = Math.sqrt((next.x - from.x) * (next.x - from.x) + (next.z - from.z) * (next.z - from.z));
            if (went >= reach) return true;
            at = next;
        }
        return false;
    }
}
