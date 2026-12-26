package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.strike;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Blast;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Those that go off ({@link Blast}): what lights each one's fuse, what puts it out, whom it hurts and what it breaks. The
 * numbers are the ones shipped.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class BlastGameTests {
    private static final Vec3 PLAYER = new Vec3(8.5, 1, 4.5);
    private static final Vec3 TARGET = new Vec3(8.5, 1, 7.5);

    private BlastGameTests() {}

    /** A lunger runs up to whom it is after, and half a second later it goes off: it never claws, and leaves nothing of itself. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 160)
    public static void aLungerGoesOffAtWhoeverItReaches(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.LUNGER.get(), new Vec3(8.5, 1, 13.5));
        IronGolem prey = golem(h, new Vec3(8.5, 1, 3.5));
        t.setTarget(prey);
        h.succeedWhen(() -> {
            h.assertTrue(t.isRemoved(), "it has not gone off (yet), " + t.distanceTo(prey) + " from its prey, fuse " + t.fuseBurns());
            float lost = prey.getMaxHealth() - prey.getHealth();
            h.assertTrue(lost > 16 && lost <= 43, "beside it, the blast took " + lost);
            h.assertTrue(prey.getLastDamageSource() != null && prey.getLastDamageSource().is(Blast.DAMAGE), "it struck with " + prey.getLastDamageSource());
        });
    }

    /**
     * Vanilla power 3 and 6, at ground zero, halfway to the edge and beyond it. The charged one is the festerer's, slow and two
     * seconds dead before it goes off, not the lunger's, which there is no running from (the lead, 2026-12-27).
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "ordinary-blast")
    public static void aLungerHitsLikeACreeper(GameTestHelper h) {
        checkBlast(h, Archetype.LUNGER, 3, 43, 16.75F);
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "charged-blast")
    public static void aFestererHitsLikeAChargedCreeper(GameTestHelper h) {
        checkBlast(h, Archetype.FESTERER, 6, 85, 32.5F);
    }

    private static void checkBlast(GameTestHelper h, Archetype kind, int power, float full, float half) {
        Vec3 at = new Vec3(2.5, 1, 8.5);
        Infected t = h.spawn(InfectedTypes.of(kind), at);
        IronGolem on = golem(h, at);
        IronGolem midway = golem(h, at.add(power, 0, 0));
        IronGolem out = golem(h, at.add(2 * power + 0.5, 0, 0));
        Blast.ALL.of(t.getType()).goOff(h.getLevel(), t, t.getBoundingBox().getCenter());
        h.assertTrue(on.getHealth() == on.getMaxHealth() - full, "at its feet: " + on.getHealth());
        h.assertTrue(midway.getHealth() == midway.getMaxHealth() - half, "halfway out: " + midway.getHealth());
        h.assertTrue(out.getHealth() == out.getMaxHealth(), "the blast reached too far");
        h.succeed();
    }

    /** One a story sends ({@code Harmless}) goes off as any other does, and shoves whom it goes off at, but hurts nobody; read back, it is one still. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 160)
    public static void aHarmlessOneOnlyLooksIt(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.LUNGER.get(), new Vec3(8.5, 1, 13.5));
        CompoundTag said = t.saveWithoutId(new CompoundTag());
        h.assertFalse(said.contains("Harmless"), "an ordinary one says it is harmless");
        said.putBoolean("Harmless", true);
        t.load(said);
        h.assertTrue(t.harmless() && t.saveWithoutId(new CompoundTag()).getBoolean("Harmless"), "it does not stay harmless");
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 1, 3.5));
        prey.setNoAi(true);
        h.assertTrue(Targets.best(t) == null, "of itself it is after " + Targets.best(t));
        t.setTarget(prey);
        h.succeedWhen(() -> {
            h.assertTrue(t.isRemoved(), "it has not gone off (yet), " + t.distanceTo(prey) + " from its prey, fuse " + t.fuseBurns());
            h.assertTrue(prey.isAlive() && prey.getHealth() == prey.getMaxHealth() && prey.getLastDamageSource() == null, "it hurt him: " + prey.getHealth() + ", " + prey.getLastDamageSource());
            // Upwards: bumping into him as it ran up would only have pushed him along.
            h.assertTrue(prey.getDeltaMovement().y > 0.05, "it did not shove him, but " + prey.getDeltaMovement());
        });
    }

    /** Killed before it has reached anyone, a lunger just dies. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void aLungerKilledInTimeOnlyDies(GameTestHelper h) {
        Infected t = target(h, Archetype.LUNGER);
        IronGolem by = golem(h, new Vec3(8.5, 1, 9));
        t.hurt(h.getLevel().damageSources().generic(), 100);
        h.assertTrue(t.isDeadOrDying() && !t.fuseBurns() && Ash.crumbling(t), "its fuse burns though it is dead");
        h.runAfterDelay(Ash.DYING_TICKS + 5, () -> {
            h.assertTrue(t.isRemoved() && by.getHealth() == by.getMaxHealth(), "it went off all the same");
            h.succeed();
        });
    }

    /** Doors do not stop a lunger: it goes off against the one between it and whom it is after. */
    @GameTest(template = MobsGameTests.ARENA, batch = "blast-door", timeoutTicks = 200)
    public static void aLungerGoesOffAgainstADoor(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        // A closed cell with the lunger in it, and one wooden door.
        for (int x = 6; x <= 10; x++) {
            for (int z = 8; z <= 12; z++) {
                boolean wall = x == 6 || x == 10 || z == 8 || z == 12;
                for (int y = 1; y <= 3; y++) if (wall || y == 3) h.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
            }
        }
        BlockPos door = new BlockPos(8, 1, 8);
        h.setBlock(door, Blocks.OAK_DOOR.defaultBlockState());
        h.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        Infected t = h.spawn(InfectedTypes.LUNGER.get(), new Vec3(8.5, 1, 10.5));
        IronGolem prey = golem(h, new Vec3(8.5, 1, 3.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.succeedWhen(() -> {
            h.assertTrue(t.isRemoved(), "it has not gone off (yet)");
            h.assertBlockNotPresent(Blocks.OAK_DOOR, door);
            h.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(7, 1, 8));
        });
    }

    /** A bloater at half its health stands and swells, and a second and a half later it goes off, on its own kind too. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void aBloaterGoesOffAtHalfItsHealth(GameTestHelper h) {
        Infected t = target(h, Archetype.BLOATER);
        Infected friend = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 9.5));
        friend.setNoAi(true);
        t.hurt(h.getLevel().damageSources().generic(), 24);
        h.assertFalse(t.fuseBurns(), "at 26 of 50 its fuse burns");
        t.invulnerableTime = 0;
        t.hurt(h.getLevel().damageSources().generic(), 1);
        h.assertTrue(t.fuseBurns() && t.act() == 30, "at 25 of 50 its fuse does not burn");
        h.runAfterDelay(28, () -> h.assertTrue(t.isAlive() && friend.getHealth() == friend.getMaxHealth(), "it went off before its time"));
        h.runAfterDelay(32, () -> {
            h.assertTrue(t.isRemoved(), "it has not gone off");
            h.assertTrue(friend.getHealth() < friend.getMaxHealth() - 6, "its friend two blocks off has " + friend.getHealth());
            h.succeed();
        });
    }

    /** One blow that kills a bloater outright sets nothing off; and with its core broken in time, a fuse that burns goes out. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 80)
    public static void aBrokenCorePutsTheFuseOut(GameTestHelper h) {
        Infected killed = h.spawn(InfectedTypes.BLOATER.get(), new Vec3(3.5, 1, 3.5));
        killed.setNoAi(true);
        killed.hurt(h.getLevel().damageSources().generic(), 60);
        h.assertTrue(killed.isDeadOrDying() && !killed.fuseBurns(), "killed at one blow, its fuse burns");
        Infected t = target(h, Archetype.BLOATER);
        IronGolem by = golem(h, new Vec3(8.5, 1, 9.5));
        t.hurt(h.getLevel().damageSources().generic(), 30);
        h.assertTrue(t.fuseBurns(), "at 20 of 50 its fuse does not burn");
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, AnatomyGameTests::core, true);
            strike(h, p, t, AnatomyGameTests::core, true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(state(t).shattered() && t.isDeadOrDying() && !t.fuseBurns(), "its core is broken and its fuse burns on");
        h.runAfterDelay(40, () -> {
            h.assertTrue(t.isRemoved() && killed.isRemoved(), "they still lie there");
            h.assertTrue(by.getHealth() == by.getMaxHealth(), "one of them went off");
            h.succeed();
        });
    }

    /** One killed while its fuse burns goes off all the same: the body lies there until it does. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void killedWithItsFuseLitItStillGoesOff(GameTestHelper h) {
        Infected t = target(h, Archetype.BLOATER);
        IronGolem by = golem(h, new Vec3(8.5, 1, 9.5));
        t.hurt(h.getLevel().damageSources().generic(), 30);
        t.invulnerableTime = 0;
        t.hurt(h.getLevel().damageSources().generic(), 30);
        h.assertTrue(t.isDeadOrDying() && t.fuseBurns(), "dead, its fuse went out");
        h.runAfterDelay(32, () -> {
            h.assertTrue(t.isRemoved() && by.getHealth() < by.getMaxHealth(), "it did not go off");
            h.succeed();
        });
    }

    /** A festerer goes off two seconds after it died, longer than any other body lies. One whose core was broken crumbles. */
    @GameTest(template = MobsGameTests.ARENA, batch = "festerer-dead", timeoutTicks = 80)
    public static void aFestererGoesOffDead(GameTestHelper h) {
        Infected t = target(h, Archetype.FESTERER);
        IronGolem by = golem(h, new Vec3(8.5, 1, 9.5));
        t.hurt(h.getLevel().damageSources().generic(), 60);
        h.assertTrue(t.isDeadOrDying() && t.fuseBurns() && !Ash.crumbling(t), "dead, its fuse does not burn");
        h.runAfterDelay(36, () -> h.assertTrue(!t.isRemoved() && by.getHealth() == by.getMaxHealth(), "it went off, or was gone, before its time"));
        h.runAfterDelay(42, () -> {
            h.assertTrue(t.isRemoved() && by.getHealth() < by.getMaxHealth(), "it did not go off");
            h.succeed();
        });
    }

    /** The same with its core broken: it crumbles where it stands, as any other. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 80)
    public static void aFestererWithoutItsCoreCrumbles(GameTestHelper h) {
        Infected t = target(h, Archetype.FESTERER);
        Villager by = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 1, 9.5));
        by.setNoAi(true);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, AnatomyGameTests::core, true);
            strike(h, p, t, AnatomyGameTests::core, true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(t.isDeadOrDying() && !t.fuseBurns() && Ash.crumbling(t), "with its core broken it does not crumble");
        h.runAfterDelay(50, () -> {
            h.assertTrue(t.isRemoved() && by.getHealth() == by.getMaxHealth(), "it went off without its core");
            h.succeed();
        });
    }

    /** The core goes with the head: a festerer beheaded with a sword only dies, and a bloater's fuse goes out. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 80)
    public static void beheadedItDoesNotGoOff(GameTestHelper h) {
        Infected festerer = target(h, Archetype.FESTERER);
        IronGolem by = golem(h, new Vec3(8.5, 1, 9.5));
        behead(h, festerer);
        h.assertTrue(festerer.isDeadOrDying() && !festerer.fuseBurns() && Ash.crumbling(festerer), "without its head a festerer's fuse burns");
        Infected bloater = target(h, Archetype.BLOATER);
        bloater.hurt(h.getLevel().damageSources().generic(), 30);
        h.assertTrue(bloater.fuseBurns(), "at 20 of 50 its fuse does not burn");
        behead(h, bloater);
        h.assertTrue(bloater.isDeadOrDying() && !bloater.fuseBurns(), "without its head a bloater's fuse burns on");
        h.runAfterDelay(50, () -> {
            h.assertTrue(festerer.isRemoved() && bloater.isRemoved(), "they still lie there");
            h.assertTrue(by.getHealth() == by.getMaxHealth(), "one of them went off");
            h.succeed();
        });
    }

    /** Three iron-sword blows to the head, clear of the core. */
    private static void behead(GameTestHelper h, Infected t) {
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            for (int i = 0; i < 3; i++) strike(h, p, t, e -> AnatomyGameTests.onBody(e, 0, 1.55, 0.3), true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(state(t).limb(Limb.HEAD) == Limb.State.SEVERED && !state(t).shattered(), "its head is " + state(t).limb(Limb.HEAD));
    }

    /** A blast breaks only what the infected may, out of the same budget: not stone, and no more in a chunk than that has room for. */
    @GameTest(template = MobsGameTests.ARENA, batch = "blast-budget")
    public static void aBlastBreaksWithinTheBudget(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        int budget = MobsConfig.setPerChunkForTests(3);
        try {
            Infected t = target(h, Archetype.BLOATER);
            BlockPos middle = BlockPos.containing(TARGET);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    h.setBlock(middle.offset(dx, 3, dz), Blocks.OAK_PLANKS);
                    if (dx != 0 || dz != 0) h.setBlock(middle.offset(dx, 2, dz), Blocks.STONE);
                }
            }
            Blast.ALL.of(t.getType()).goOff(h.getLevel(), t, h.absoluteVec(TARGET).add(0, 1, 0));
            int planks = 0, stone = 0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (h.getBlockState(middle.offset(dx, 3, dz)).is(Blocks.OAK_PLANKS)) planks++;
                    if (h.getBlockState(middle.offset(dx, 2, dz)).is(Blocks.STONE)) stone++;
                }
            }
            h.assertTrue(stone == 8, "of 8 stone " + stone + " stand");
            // The nine planks may lie across a chunk's edge: three a chunk, of at most four chunks, and eight a second in all.
            h.assertTrue(planks < 9 && planks >= 1, "of 9 planks " + planks + " stand");
        } finally {
            MobsConfig.setPerChunkForTests(budget);
            Breaking.resetBudget();
        }
        h.succeed();
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.setNoAi(true);
        return golem;
    }
}
