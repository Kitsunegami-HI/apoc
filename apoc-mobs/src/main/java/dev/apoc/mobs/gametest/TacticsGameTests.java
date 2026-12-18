package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.npc.Senses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What bandits are about (design doc, mobs: the first block of the creature AI, "四"): engaging, closing in, keeping
 * someone down where they were last seen, falling back hurt, closing to hit out of rounds, going to look at a noise or
 * only looking that way. Most with a drill tier (gametest data): range 6, always keeping down whom it lost sight of,
 * falling back at half health to twelve blocks, never going to look, one magazine besides.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class TacticsGameTests {
    private static final ResourceLocation DRILL = ApocMobs.id("gametest/drill");
    private static final long NOON = 6000;
    private static final Senses SHARP = new Senses(48, 360, new Senses.Notice(0.05F, 0), 1, 10, Senses.Modifiers.DEFAULT);

    private TacticsGameTests() {}

    private static Bandit drill(GameTestHelper h, Vec3 at, boolean ai) {
        Bandit b = BanditGameTests.bandit(h, at, DRILL);
        SensesGameTests.Recorder.give(b); // the drill tier has no arms of its own
        b.tick(); // takes up the gun in its hand
        b.setNoAi(!ai);
        return b;
    }

    /** Has {@code b} see {@code p} if it can, and think. */
    private static Brain.Intent think(Bandit b, ServerPlayer p) {
        b.awareness().update(SHARP, b::isFoe, 24);
        if (b.awareness().of(p) != null) b.setTarget(p);
        b.brain().think();
        return b.brain().intent();
    }

    /** In sight and in range it engages; out of range, closes in; just out of sight, keeps them down; hurt, falls back. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-choose")
    public static void whatItIsAbout(GameTestHelper h) {
        ServerPlayer near = TestPlayers.fighter(h, new Vec3(8.5, 0, 10.5)), far = TestPlayers.fighter(h, new Vec3(2.5, 0, 4.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        Bandit a = drill(h, new Vec3(8.5, 0, 14.5), false);
                        h.assertTrue(think(a, near) == Brain.Intent.ENGAGE, "four blocks off, in sight, it is about " + a.brain().intent());
                        Bandit b = drill(h, new Vec3(2.5, 0, 14.5), false);
                        h.assertTrue(think(b, far) == Brain.Intent.ADVANCE, "ten blocks off, in sight, it is about " + b.brain().intent());
                        for (int x = 6; x <= 11; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.STONE);
                        h.assertTrue(think(a, near) == Brain.Intent.SUPPRESS, "just out of sight, it is about " + a.brain().intent());
                        for (int x = 6; x <= 11; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.AIR);
                        a.setHealth(a.getMaxHealth() * 0.4F);
                        h.assertTrue(think(a, near) == Brain.Intent.RETREAT, "hurt, it is about " + a.brain().intent());
                    } finally {
                        h.getLevel().setDayTime(time);
                        TestPlayers.leave(near);
                        TestPlayers.leave(far);
                    }
                })
                .thenSucceed();
    }

    /** Hurt, it falls back from them; past its distance or out of their sight, it fights on. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-retreat", timeoutTicks = 400)
    public static void hurtItFallsBack(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        Bandit b = drill(h, new Vec3(8.5, 0, 8.5), true);
        b.setHealth(b.getMaxHealth() * 0.4F);
        b.setTarget(p);
        double start = b.distanceTo(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.distanceTo(p) > start + 4, "it is " + b.distanceTo(p) + " blocks off, about " + b.brain().intent()))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    /** Lost sight of them, it fires where they were, not where they have gone. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-blind", timeoutTicks = 400)
    public static void itFiresWhereTheyWere(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5));
        Bandit b = drill(h, new Vec3(8.5, 0, 14.5), true);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        SensesGameTests.Recorder gun = SensesGameTests.Recorder.give(b);
        b.setTarget(p);
        int[] before = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!gun.shots.isEmpty(), "it has not fired"))
                .thenExecute(() -> {
                    for (int x = 1; x <= 15; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 11), Blocks.STONE);
                    // Behind the wall and well to the side: half a right angle from where they were, as the bandit sees it.
                    Vec3 gone = h.absoluteVec(new Vec3(2.5, 0, 9.5));
                    p.teleportTo(gone.x, gone.y, gone.z);
                    before[0] = gun.shots.size();
                })
                .thenWaitUntil(() -> h.assertTrue(gun.shots.size() >= before[0] + 3 && b.brain().intent() == Brain.Intent.SUPPRESS,
                        "behind a wall, it fired " + (gun.shots.size() - before[0]) + " more, about " + b.brain().intent()))
                .thenExecute(() -> {
                    // Fired blind, the rounds stray widely: taken together, they go where they were.
                    Vec3 was = h.absoluteVec(new Vec3(8.5, 1, 9.5)), is = p.position().add(0, 1, 0), mean = Vec3.ZERO, from = null;
                    for (SensesGameTests.Recorder.Shot shot : gun.shots.subList(before[0], gun.shots.size())) {
                        mean = mean.add(shot.aim());
                        from = shot.from();
                    }
                    mean = mean.normalize();
                    h.assertTrue(mean.dot(was.subtract(from).normalize()) > mean.dot(is.subtract(from).normalize()),
                            "it fired toward where they went, not where it last saw them");
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Out of rounds, it closes in to hit them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-dry", timeoutTicks = 600)
    public static void outOfRoundsItClosesIn(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5));
        Bandit b = drill(h, new Vec3(8.5, 0, 14.5), true);
        Clip gun = Clip.give(b, 2);
        b.setLoads(1);
        b.setTarget(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hands().reloading(), "it has not begun to reload"))
                .thenExecute(() -> h.assertTrue(b.loads() == 1, "its magazine was taken as it began to reload: " + b.loads() + " left"))
                .thenWaitUntil(() -> h.assertTrue(b.hands().outOfAmmo(), "it is not out: fired " + gun.fired + ", " + b.loads() + " left"))
                .thenExecute(() -> h.assertTrue(gun.fired == 4, "it fired " + gun.fired + ", not two magazines of two"))
                .thenWaitUntil(() -> h.assertTrue(p.getLastHurtByMob() == b, "it has not struck them: about " + b.brain().intent()))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    /** With no gun, it goes at them only seeing them: out of its sight, it goes to look where they were. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-fists")
    public static void barehandedItGoesAtThemOnlySeeingThem(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5));
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 14.5), DRILL);
        b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        b.tick(); // takes up nothing
        b.setNoAi(true);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        for (int x = 6; x <= 11; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.STONE);
                        b.setTarget(p);
                        h.assertTrue(think(b, p) == Brain.Intent.SEARCH, "out of its sight, it is about " + b.brain().intent());
                        for (int x = 6; x <= 11; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.AIR);
                        h.assertTrue(think(b, p) == Brain.Intent.MELEE, "in its sight, it is about " + b.brain().intent());
                    } finally {
                        h.getLevel().setDayTime(time);
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** A noise it does not go to see (its tactics say it never does) it only looks at; one that does goes to see. */
    @GameTest(template = MobsGameTests.ARENA, batch = "tactics-noise")
    public static void aNoiseItLooksAtOrGoesTo(GameTestHelper h) {
        Bandit idle = drill(h, new Vec3(4.5, 0, 4.5), false);
        Bandit keen = BanditGameTests.bandit(h, new Vec3(12.5, 0, 4.5), ApocMobs.id("veteran"));
        keen.setNoAi(true);
        Vec3 at = h.absoluteVec(new Vec3(8.5, 0, 12.5));
        NoiseEvent.post(h.getLevel(), at, 32, ApocMobs.id("test"), null);
        h.assertTrue(idle.awareness().clue() == null, "the drill went to see");
        h.assertTrue(keen.awareness().clue() != null, "the veteran did not");
        keen.brain().think();
        h.assertTrue(keen.brain().intent() == Brain.Intent.SEARCH, "the veteran is about " + keen.brain().intent());
        h.succeed();
    }

    /** A gun with a magazine of so many rounds, that counts what it fires. */
    private static final class Clip {
        private static final Item ITEM = Items.RECOVERY_COMPASS;
        private static final Map<Bandit, Clip> GUNS = new HashMap<>();

        private static final Firearm BY_BANDIT = new Firearm() {
            @Override
            public boolean loaded(Mob by) {
                Clip c = GUNS.get(by);
                return c != null && c.rounds > 0;
            }

            @Override
            public boolean fire(Mob by, Vec3 aim, double distance) {
                Clip c = GUNS.get(by);
                c.rounds--;
                c.fired++;
                return true;
            }

            @Override
            public int reload(Mob by) {
                return 10;
            }

            @Override
            public void load(Mob by) {
                Clip c = GUNS.get(by);
                if (c != null) c.rounds = c.magazine;
            }
        };

        static {
            Firearms.register(stack -> stack.is(ITEM) ? BY_BANDIT : null);
        }

        private final int magazine;
        int rounds, fired;

        private Clip(int magazine) {
            this.magazine = rounds = magazine;
        }

        static Clip give(Bandit b, int magazine) {
            Clip c = new Clip(magazine);
            GUNS.put(b, c);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
            return c;
        }
    }
}
