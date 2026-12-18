package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import dev.apoc.mobs.bandit.Throwing;
import dev.apoc.mobs.npc.Senses;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Bandits throwing (design doc, mobs: the first block of the creature AI, "七"): snowballs stand for grenades and eggs for
 * flashbangs (apoc-guns is not here), thrown as vanilla throws them. Each in a batch of its own: what counts as a grenade
 * is set for all.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class ThrowingGameTests {
    private static final long NOON = 6000;
    private static final Senses SHARP = new Senses(48, 360, new Senses.Notice(0.05F, 0), 1, 10, Senses.Modifiers.DEFAULT);
    /** How far from where it comes down a thrown thing may be seen last, in blocks. */
    private static final double SEEN = 1.5;

    private ThrowingGameTests() {}

    private static void kinds() {
        Throwing.setKindsForTests(s -> s.is(Items.SNOWBALL), s -> s.is(Items.EGG));
    }

    private static int carried(Bandit b) {
        return b.pouch().stream().mapToInt(ItemStack::getCount).sum();
    }

    /** Where each thing thrown in the test was last, kept once it is gone. */
    private static Map<ThrowableItemProjectile, Vec3> watch(GameTestHelper h) {
        Map<ThrowableItemProjectile, Vec3> last = new LinkedHashMap<>();
        AABB box = h.getBounds().inflate(2, 24, 2);
        h.onEachTick(() -> {
            for (ThrowableItemProjectile t : h.getLevel().getEntitiesOfClass(ThrowableItemProjectile.class, box)) last.put(t, t.position());
        });
        return last;
    }

    /** How high a throw from {@code from} at {@code v} gets, as vanilla moves it. */
    private static double top(Vec3 from, Vec3 v) {
        double y = from.y, vy = v.y, most = y;
        for (int t = 0; t < 400 && (vy > 0 || t == 0); t++) {
            y += vy;
            vy = vy * 0.99 - 0.03;
            most = Math.max(most, y);
        }
        return most;
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    /** Where it lands: anywhere within the radius, evenly (on average two thirds of the way out). */
    @GameTest(template = MobsGameTests.EMPTY, batch = "throw-land")
    public static void whereItLands(GameTestHelper h) {
        RandomSource random = RandomSource.create(7);
        double sum = 0, most = 0;
        int n = 4000;
        for (int i = 0; i < n; i++) {
            Vec3 at = Throwing.landing(new Vec3(5, 2, 5), 3, random);
            double d = flat(at, new Vec3(5, 2, 5));
            h.assertTrue(d <= 3 + 1e-9 && at.y == 2, "it landed " + d + " off, at height " + at.y);
            sum += d;
            most = Math.max(most, d);
        }
        h.assertTrue(Math.abs(sum / n - 2) < 0.1, "on average " + sum / n + " off, not 2");
        h.assertTrue(most > 2.9, "never further than " + most);
        h.succeed();
    }

    /** It throws to get there: the flattest way if clear, higher over a wall, not at all past a high one. */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-arc", timeoutTicks = 200, skyAccess = true)
    public static void theThrowGetsThere(GameTestHelper h) {
        for (int z = 3; z <= 5; z++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(3, y, z), Blocks.STONE);
        for (int z = 7; z <= 9; z++) for (int y = 0; y < 10; y++) h.setBlock(new BlockPos(3, y, z), Blocks.STONE);
        Map<ThrowableItemProjectile, Vec3> last = watch(h);
        Map<Snowball, Vec3> aimed = new LinkedHashMap<>();
        double[] angles = new double[2];
        int i = 0;
        for (double z : new double[] {12.5, 4.5}) {
            Vec3 from = h.absoluteVec(new Vec3(1.5, 1.62, z)), to = h.absoluteVec(new Vec3(13.5, 0, z));
            Vec3 v = Throwing.solve(h.getLevel(), null, from, to, 0.03);
            h.assertTrue(v != null, "it found no way to throw at " + z);
            angles[i++] = Math.toDegrees(Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z)));
            Snowball s = new Snowball(h.getLevel(), from.x, from.y, from.z);
            s.setDeltaMovement(v);
            h.getLevel().addFreshEntity(s);
            aimed.put(s, to);
        }
        h.assertTrue(Math.abs(angles[0] - 35) < 0.5, "in the open it threw at " + angles[0] + " degrees");
        h.assertTrue(angles[1] > 40, "over the wall it threw at " + angles[1] + " degrees");
        Vec3 from = h.absoluteVec(new Vec3(1.5, 1.62, 8.5));
        h.assertTrue(Throwing.solve(h.getLevel(), null, from, h.absoluteVec(new Vec3(13.5, 0, 8.5)), 0.03) == null, "it threw past a high wall");
        // Up onto a height it must throw higher than that: an arc that tops out below it does not get there.
        Vec3 low = h.absoluteVec(new Vec3(1.5, 1.62, 1.5)), high = h.absoluteVec(new Vec3(13.5, 10, 1.5));
        Vec3 up = Throwing.solve(h.getLevel(), null, low, high, 0.03);
        h.assertTrue(up != null && top(low, up) >= high.y, "to a height 10 up it threw to top out at " + (up == null ? "nothing" : top(low, up) - h.absoluteVec(Vec3.ZERO).y));
        // A wall at the foot of where it would come down: it does not throw short against it.
        for (int y = 0; y < 2; y++) h.setBlock(new BlockPos(12, y, 15), Blocks.STONE);
        Vec3 behind = h.absoluteVec(new Vec3(13.5, 0, 15.5)), fromBehind = h.absoluteVec(new Vec3(1.5, 1.62, 15.5));
        Vec3 over = Throwing.solve(h.getLevel(), null, fromBehind, behind, 0.03);
        if (over != null) {
            Snowball s = new Snowball(h.getLevel(), fromBehind.x, fromBehind.y, fromBehind.z);
            s.setDeltaMovement(over);
            h.getLevel().addFreshEntity(s);
            aimed.put(s, behind);
        }
        h.succeedWhen(() -> {
            h.assertTrue(aimed.keySet().stream().allMatch(s -> s.isRemoved() && last.containsKey(s)), "not down yet");
            aimed.forEach((s, to) -> {
                double off = flat(last.get(s), to);
                h.assertTrue(off < SEEN, "the one thrown at " + h.relativeVec(to) + " came down " + off + " off");
            });
        });
    }

    /**
     * Someone hiding from it two seconds and more it throws a grenade at: not before; not with a bandit near where it would
     * land; nor another of its squad for four seconds, nor itself for eight.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-hide", timeoutTicks = 400, skyAccess = true)
    public static void aGrenadeAtOneHiding(GameTestHelper h) {
        kinds();
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = SquadGameTests.drill(h, new Vec3(8.5, 0, 14.5), false);
        Bandit mate = SquadGameTests.drill(h, new Vec3(6.5, 0, 14.5), false);
        b.pouch().add(new ItemStack(Items.SNOWBALL, 2));
        mate.pouch().add(new ItemStack(Items.SNOWBALL, 1));
        b.setTarget(p);
        mate.setTarget(p);
        b.brain().think();
        mate.brain().think();
        h.assertTrue(carried(b) == 2, "it threw at one that had only just hidden");
        Map<ThrowableItemProjectile, Vec3> last = watch(h);
        Vec3 aim = p.position();
        h.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    Bandit inTheWay = SquadGameTests.drill(h, new Vec3(9.5, 0, 4.5), false);
                    b.brain().think();
                    h.assertTrue(carried(b) == 2, "it threw with a bandit near where it would land");
                    inTheWay.discard();
                    b.brain().think();
                    h.assertTrue(carried(b) == 1, "it did not throw at one hiding two seconds");
                    mate.brain().think();
                    h.assertTrue(carried(mate) == 1, "one of its squad threw just after it");
                })
                .thenIdle(85)
                .thenExecute(() -> {
                    b.brain().think();
                    h.assertTrue(carried(b) == 1, "it threw again four seconds after");
                    mate.brain().think();
                    h.assertTrue(carried(mate) == 0, "its mate did not throw four seconds after it");
                })
                .thenWaitUntil(() -> h.assertTrue(last.size() == 2 && last.keySet().stream().allMatch(ThrowableItemProjectile::isRemoved), "not down yet"))
                .thenExecute(() -> {
                    for (Vec3 at : last.values()) {
                        double off = flat(at, aim);
                        h.assertTrue(off < SEEN, "one came down " + off + " off");
                    }
                    TestPlayers.leave(p);
                    Throwing.setKindsForTests(null, null);
                })
                .thenSucceed();
    }

    private static final net.minecraft.resources.ResourceLocation MARKSMAN = ApocMobs.id("gametest/marksman");

    /** What counts as smoke (a splash potion) and as a decoy (a bottle o' enchanting), in place of the tags. */
    private static void ownKinds() {
        Throwing.setOwnKindsForTests(s -> s.is(Items.SPLASH_POTION), s -> s.is(Items.EXPERIENCE_BOTTLE));
    }

    /**
     * One it sees nearer than its {@code smoke_within} (10), it throws smoke a little way towards them; further off, not. Its
     * own: one of its squad throws a grenade just after it, and another throws smoke just after that.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-smoke", timeoutTicks = 200, skyAccess = true)
    public static void smokeAsOneComesNear(GameTestHelper h) {
        kinds();
        ownKinds();
        ServerPlayer one = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        ServerPlayer two = TestPlayers.fighter(h, new Vec3(10.5, 0, 2.5));
        Bandit first = SquadGameTests.armed(h, new Vec3(8.5, 0, 14.5), MARKSMAN, false);
        Bandit second = SquadGameTests.armed(h, new Vec3(7.5, 0, 14.5), MARKSMAN, false);
        Bandit mate = SquadGameTests.drill(h, new Vec3(6.5, 0, 16.5), false);
        h.assertTrue(first.squad().equals(mate.squad()) && second.squad().equals(mate.squad()), "they are not one squad");
        for (Bandit b : List.of(first, second, mate)) b.pouch().clear();
        first.pouch().add(new ItemStack(Items.SPLASH_POTION, 1));
        second.pouch().add(new ItemStack(Items.SPLASH_POTION, 1));
        mate.pouch().add(new ItemStack(Items.SNOWBALL, 1));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        Map<ThrowableItemProjectile, Vec3> last = watch(h);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    first.awareness().update(SHARP, first::isFoe, 24);
                    first.setTarget(one);
                    h.assertTrue(first.awareness().inSight(one), "it does not see them");
                    first.brain().think();
                    h.assertTrue(carried(first) == 1, "it threw smoke at one 12 blocks off");
                    // 7 blocks off them, and further than 6 from where its mate's grenade will come down (at them).
                    Vec3 near = h.absoluteVec(new Vec3(8.5, 0, 9.5)), nearToo = h.absoluteVec(new Vec3(7.5, 0, 9.5));
                    first.moveTo(near.x, near.y, near.z, first.getYRot(), first.getXRot());
                    second.moveTo(nearToo.x, nearToo.y, nearToo.z, second.getYRot(), second.getXRot());
                    first.awareness().update(SHARP, first::isFoe, 24);
                    first.brain().think();
                    h.assertTrue(carried(first) == 0, "it did not throw smoke at one 7 blocks off");
                    mate.awareness().update(SHARP, mate::isFoe, 24);
                    mate.setTarget(one);
                    mate.brain().think();
                    h.assertTrue(carried(mate) == 0, "its mate did not throw at the two together just after its smoke");
                    second.awareness().update(SHARP, second::isFoe, 24);
                    second.setTarget(one);
                    second.brain().think();
                    h.assertTrue(carried(second) == 0, "the other did not throw smoke at one 7 blocks off, its mate having just thrown");
                })
                .thenWaitUntil(() -> h.assertTrue(last.size() == 3 && last.keySet().stream().allMatch(ThrowableItemProjectile::isRemoved), "not down yet"))
                .thenExecute(() -> {
                    Vec3 target = one.position();
                    for (Map.Entry<ThrowableItemProjectile, Vec3> e : last.entrySet()) {
                        if (!e.getKey().getItem().is(Items.SPLASH_POTION)) continue;
                        Vec3 from = e.getKey().getOwner().position();
                        Vec3 meant = from.add(target.subtract(from).multiply(1, 0, 1).normalize().scale(2.5));
                        double off = flat(e.getValue(), meant);
                        h.assertTrue(off < 1 + SEEN, "the smoke came down " + off + " off 2.5 blocks towards them");
                    }
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(one);
                    TestPlayers.leave(two);
                    Throwing.setKindsForTests(null, null);
                    Throwing.setOwnKindsForTests(null, null);
                })
                .thenSucceed();
    }

    /**
     * Whom it was after hidden from it three seconds, it throws a decoy a dozen blocks off to the side of the way between
     * them, half way to them (either side; the other, if one is blocked); not before.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-decoy", timeoutTicks = 200, skyAccess = true)
    public static void aDecoyOffToItsSide(GameTestHelper h) {
        ownKinds();
        // Near its west side, so that the east, in the arena, is open to throw to whatever is about it.
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(2.5, 0, 4.5));
        Bandit b = SquadGameTests.armed(h, new Vec3(2.5, 0, 14.5), MARKSMAN, false);
        b.pouch().clear();
        b.pouch().add(new ItemStack(Items.EXPERIENCE_BOTTLE, 1));
        b.setTarget(p);
        b.brain().think();
        h.assertTrue(carried(b) == 1, "it threw a decoy at once");
        AABB box = h.getBounds().inflate(24, 24, 24);
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    b.brain().think();
                    h.assertTrue(carried(b) == 1, "it threw a decoy with them hidden two seconds");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    b.brain().think();
                    h.assertTrue(carried(b) == 0, "it threw no decoy with them hidden three seconds");
                    List<ThrowableItemProjectile> thrown = h.getLevel().getEntitiesOfClass(ThrowableItemProjectile.class, box, t -> t.getItem().is(Items.EXPERIENCE_BOTTLE));
                    h.assertTrue(thrown.size() == 1, "thrown: " + thrown);
                    ThrowableItemProjectile decoy = thrown.getFirst();
                    Vec3 v = decoy.getDeltaMovement().multiply(1, 0, 1).normalize();
                    // Them 10 blocks to its north: 12 to the east or west, 5 on north.
                    boolean aside = false;
                    for (int side : new int[] {-1, 1}) aside |= v.dot(new Vec3(12 * side, 0, -5).normalize()) > Math.cos(Math.toRadians(8));
                    h.assertTrue(aside, "the decoy went " + v);
                    decoy.discard();
                    TestPlayers.leave(p);
                    Throwing.setOwnKindsForTests(null, null);
                })
                .thenSucceed();
    }

    /** Two standing together in its sight it throws a grenade at; one alone, not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-together", timeoutTicks = 100, skyAccess = true)
    public static void aGrenadeAtThoseTogether(GameTestHelper h) {
        kinds();
        ServerPlayer one = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = SquadGameTests.drill(h, new Vec3(8.5, 0, 14.5), false);
        b.pouch().add(new ItemStack(Items.SNOWBALL, 1));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        ServerPlayer[] two = new ServerPlayer[1];
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    b.awareness().update(SHARP, b::isFoe, 24);
                    b.setTarget(one);
                    h.assertTrue(b.awareness().inSight(one), "it does not see them");
                    b.brain().think();
                    h.assertTrue(carried(b) == 1, "it threw at one alone in its sight");
                    two[0] = TestPlayers.fighter(h, new Vec3(10.5, 0, 2.5));
                    b.awareness().update(SHARP, b::isFoe, 24);
                    b.brain().think();
                    h.assertTrue(carried(b) == 0, "it did not throw at two together");
                })
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(one);
                    TestPlayers.leave(two[0]);
                    Throwing.setKindsForTests(null, null);
                })
                .thenSucceed();
    }

    /** As its squad goes at them it throws a flashbang, and they rush them; with none going at them, it does not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-flash", timeoutTicks = 200, skyAccess = true)
    public static void aFlashbangAsTheyGoIn(GameTestHelper h) {
        kinds();
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = SquadGameTests.drill(h, new Vec3(8.5, 0, 12.5), false);
        Bandit mate = SquadGameTests.drill(h, new Vec3(12.5, 0, 12.5), false);
        Bandit sees = SquadGameTests.armed(h, new Vec3(8.5, 0, 9.5), ApocMobs.id("veteran"), false);
        Bandit keeps = SquadGameTests.armed(h, new Vec3(4.5, 0, 9.5), ApocMobs.id("gametest/lob"), false); // range 16
        keeps.pouch().clear();
        b.pouch().add(new ItemStack(Items.EGG, 1));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        b.setTarget(p);
                        b.setHealth(b.getMaxHealth() * 0.4F); // it falls back
                        mate.setTarget(p);
                        mate.brain().force(Brain.Intent.COVER, 200);
                        sees.awareness().update(SHARP, sees::isFoe, 24);
                        sees.setTarget(p);
                        sees.brain().think();
                        h.assertTrue(sees.brain().intent() == Brain.Intent.ENGAGE, "the one that sees them is about " + sees.brain().intent());
                        keeps.setTarget(p);
                        keeps.order(Squad.Order.SUPPRESS, p, h.getLevel().getGameTime() + 200); // as if one went round
                        keeps.brain().think();
                        h.assertTrue(keeps.brain().intent() == Brain.Intent.SUPPRESS, "the one told to keep them down is about " + keeps.brain().intent());
                        b.brain().think();
                        h.assertTrue(carried(b) == 1, "it threw a flashbang with none going at them");
                        mate.brain().force(Brain.Intent.ADVANCE, 200);
                        b.brain().think();
                        h.assertTrue(carried(b) == 0, "it threw no flashbang as one went at them");
                        sees.brain().think();
                        h.assertTrue(sees.brain().intent() == Brain.Intent.ADVANCE, "after the flash, the one that sees them is about " + sees.brain().intent());
                        keeps.brain().think();
                        h.assertTrue(keeps.brain().intent() == Brain.Intent.SEARCH, "after the flash, the one told to keep them down is about " + keeps.brain().intent());
                    } catch (RuntimeException e) {
                        h.getLevel().setDayTime(time);
                        TestPlayers.leave(p);
                        Throwing.setKindsForTests(null, null);
                        throw e;
                    }
                })
                // The rush lasts three seconds from when it comes down, not from when it was thrown.
                .thenIdle(65)
                .thenExecute(() -> {
                    try {
                        keeps.brain().think();
                        h.assertTrue(keeps.brain().intent() == Brain.Intent.SEARCH, "three seconds after the throw, the rush is over");
                    } finally {
                        h.getLevel().setDayTime(time);
                        TestPlayers.leave(p);
                        Throwing.setKindsForTests(null, null);
                    }
                })
                .thenSucceed();
    }

    /** It carries what its tier says, keeps it saved, and leaves what it has left dead. */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-pouch")
    public static void itCarriesWhatItsTierSays(GameTestHelper h) {
        Bandit b = SquadGameTests.armed(h, new Vec3(8.5, 0, 8.5), ApocMobs.id("gametest/lob"), false);
        h.assertTrue(carried(b) == 2 && b.pouch().stream().allMatch(s -> s.is(Items.SNOWBALL)), "it carries " + b.pouch());
        Bandit copy = Bandits.BANDIT.get().create(h.getLevel()); // not in the world: what it carries is only what was saved
        copy.load(b.saveWithoutId(new CompoundTag()));
        h.assertTrue(carried(copy) == 2 && b.squad().equals(copy.squad()), "saved and loaded it carries " + copy.pouch() + " in squad " + copy.squad());
        List<ItemStack> dropped = new ArrayList<>();
        Consumer<LivingDropsEvent> see = e -> {
            if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
        };
        NeoForge.EVENT_BUS.addListener(see);
        b.setNoAi(false);
        b.hurt(h.getLevel().damageSources().generic(), 1000);
        NeoForge.EVENT_BUS.unregister(see);
        int snowballs = dropped.stream().filter(s -> s.is(Items.SNOWBALL)).mapToInt(ItemStack::getCount).sum();
        h.assertTrue(snowballs == 2, "it left " + snowballs + " snowballs");
        h.succeed();
    }

    /** What they throw comes down within their tactics' scatter of where they aimed: not all on the spot. */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-scatter", timeoutTicks = 300, skyAccess = true)
    public static void itScattersAsItsTacticsSay(GameTestHelper h) {
        kinds();
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        List<Bandit> row = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Bandit b = SquadGameTests.armed(h, new Vec3(1.5 + 2 * i, 0, 16.5), ApocMobs.id("gametest/lob"), false);
            b.setSquad(UUID.randomUUID()); // each throws for itself
            b.setTarget(p);
            b.brain().think();
            row.add(b);
        }
        Map<ThrowableItemProjectile, Vec3> last = watch(h);
        Vec3 aim = p.position();
        h.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    row.forEach(b -> b.brain().think());
                    h.assertTrue(row.stream().allMatch(b -> carried(b) == 1), "not all threw");
                })
                .thenWaitUntil(() -> h.assertTrue(last.size() == 8 && last.keySet().stream().allMatch(ThrowableItemProjectile::isRemoved), "not all down yet"))
                .thenExecute(() -> {
                    double most = 0;
                    for (Map.Entry<ThrowableItemProjectile, Vec3> e : last.entrySet()) {
                        Bandit by = (Bandit) e.getKey().getOwner();
                        double radius = 1 + 0.2 * by.position().distanceTo(aim), off = flat(e.getValue(), aim);
                        h.assertTrue(off < radius + SEEN, "one came down " + off + " off, its scatter " + radius);
                        most = Math.max(most, off);
                    }
                    h.assertTrue(most > 2, "all came down within " + most + " of where they aimed");
                    TestPlayers.leave(p);
                    Throwing.setKindsForTests(null, null);
                })
                .thenSucceed();
    }

    /**
     * One with {@code flash_within} (10) holds its flashbang far off (12) or too close (&lt; 6), throws it when an enemy comes
     * inside 10 (8) even while retreating, and does not rush after that defensive flash.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "throw-ward-flash", timeoutTicks = 150, skyAccess = true)
    public static void wardFlashWhenFoeComesNear(GameTestHelper h) {
        kinds();
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = SquadGameTests.armed(h, new Vec3(8.5, 0, 14.5), ApocMobs.id("gametest/ward_flash"), false);
        b.pouch().clear();
        b.pouch().add(new ItemStack(Items.EGG, 1));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        b.awareness().update(SHARP, b::isFoe, 24);
                        b.setTarget(p);
                        h.assertTrue(b.awareness().inSight(p), "it does not see them at 12");
                        b.brain().think();
                        h.assertTrue(carried(b) == 1, "it threw a ward flashbang 12 blocks off");
                        Vec3 tooClose = h.absoluteVec(new Vec3(8.5, 0, 11.5));
                        p.moveTo(tooClose.x, tooClose.y, tooClose.z, 0, 0);
                        b.awareness().update(SHARP, b::isFoe, 24);
                        h.assertTrue(b.awareness().inSight(p), "it does not see them at 3");
                        b.brain().think();
                        h.assertTrue(carried(b) == 1, "it threw a ward flashbang within CLEAR (3 blocks)");
                        Vec3 mid = h.absoluteVec(new Vec3(8.5, 0, 6.5));
                        p.moveTo(mid.x, mid.y, mid.z, 0, 0);
                        b.awareness().update(SHARP, b::isFoe, 24);
                        h.assertTrue(b.awareness().inSight(p), "it does not see them at 8");
                        b.brain().think();
                        h.assertTrue(carried(b) == 0, "it did not throw a ward flashbang 8 blocks off");
                        b.brain().think();
                        h.assertTrue(b.brain().intent() == Brain.Intent.RETREAT, "after a ward flash, it should retreat instead of " + b.brain().intent());
                    } finally {
                        h.getLevel().setDayTime(time);
                        TestPlayers.leave(p);
                        Throwing.setKindsForTests(null, null);
                        SquadBossGameTests.gone(b);
                    }
                })
                .thenSucceed();
    }
}
