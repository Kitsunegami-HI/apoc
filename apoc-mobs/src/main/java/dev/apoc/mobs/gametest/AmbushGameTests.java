package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.anatomy;
import static dev.apoc.mobs.gametest.AnatomyGameTests.core;
import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.anatomy.Weapon;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Struck in the head by one they have not noticed (design doc, mobs: the ambush), how near one may creep to it, and how far
 * a blow is heard. With apoc-gear's weapons: apoc-companion's {@code BladeGameTests}, whose runs have both.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class AmbushGameTests {
    private static final Vec3 BEFORE = new Vec3(8.5, 1, 5.5), BEHIND = new Vec3(8.5, 1, 9.5), BESIDE = new Vec3(10.5, 1, 7.5);

    private AmbushGameTests() {}

    /** One full blow with {@code weapon} at {@code at}. */
    private static void blow(ServerPlayer p, Item weapon, LivingEntity target, Vec3 at) {
        TestPlayers.wield(p, new ItemStack(weapon));
        TestPlayers.charge(p, true);
        TestPlayers.aim(p, at);
        target.invulnerableTime = 0;
        p.attack(target);
    }

    private static Vec3 head(Infected t) {
        return onBody(t, 0, 1.75, 0);
    }

    /** Asleep against a wall, or awake and after nobody: a sword to its head from the side or from behind goes to the core, and is enough. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void anyBladeToTheHeadOfOneUnaware(GameTestHelper h) {
        ServerPlayer behind = TestPlayers.fighter(h, BEHIND), beside = TestPlayers.fighter(h, BESIDE);
        try {
            Infected idle = target(h, Archetype.SHAMBLER);
            blow(behind, Items.IRON_SWORD, idle, head(idle));
            h.assertTrue(idle.isDeadOrDying() && state(idle).shattered(), "from behind it has " + idle.getHealth() + " left, its core " + state(idle).core(anatomy(idle)));
            idle.discard();
            h.setBlock(new BlockPos(8, 1, 8), Blocks.STONE);
            h.setBlock(new BlockPos(8, 2, 8), Blocks.STONE);
            Infected asleep = target(h, Archetype.SHAMBLER);
            asleep.fallDormant();
            h.assertTrue(asleep.dormancy() == Infected.LEANING, "it does not lean: " + asleep.dormancy());
            blow(beside, Items.STONE_SWORD, asleep, head(asleep));
            h.assertTrue(asleep.isDeadOrDying() && state(asleep).shattered(), "asleep, from the side, it has " + asleep.getHealth() + " left");
        } finally {
            TestPlayers.leave(behind);
            TestPlayers.leave(beside);
        }
        h.succeed();
    }

    /** One playing dead, from beyond its feet: over its back to its head. In the back it only wakes. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void onePlayingDead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER), other = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(3.5, 1, 7.5));
        other.setNoAi(true);
        t.fallDormant();
        other.fallDormant();
        h.runAfterDelay(2, () -> {
            ServerPlayer p = TestPlayers.fighter(h, BEHIND);
            try {
                AnatomyGameTests.place(h, t);
                blow(p, Items.IRON_SWORD, t, onBody(t, 0, 0.4, 0));
                h.assertTrue(t.isDeadOrDying() && state(t).shattered() && t.dormancy() == Infected.LYING, "struck in the head it has " + t.getHealth() + " left, " + t.dormancy());
                p.moveTo(h.absoluteVec(new Vec3(3.5, 1, 9.5)));
                other.setYBodyRot(180);
                other.setYHeadRot(180);
                blow(p, Items.IRON_SWORD, other, onBody(other, 0, 0.3, -0.5));
                h.assertTrue(Math.abs(other.getMaxHealth() - 6 - other.getHealth()) < 1e-3 && !other.isDormant(), "struck in the back it has " + other.getHealth() + " left, " + other.dormancy());
            } finally {
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    /** After somebody, whoever that is, or struck elsewhere than in the head, or before the blow is charged: a blow as any other. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void otherwiseItIsABlowAsAnyOther(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEHIND);
        Pig pig = h.spawn(EntityType.PIG, new Vec3(2.5, 1, 2.5));
        try {
            Infected t = target(h, Archetype.SHAMBLER);
            t.setTarget(pig);
            blow(p, Items.IRON_SWORD, t, head(t));
            h.assertTrue(t.getHealth() == 24 && state(t).core(anatomy(t)) == 16, "after a pig, it has " + t.getHealth() + " left, its core " + state(t).core(anatomy(t)));
            t.setTarget(null);
            AnatomyGameTests.place(h, t);
            blow(p, Items.IRON_SWORD, t, onBody(t, 0, 1.1, 0));
            h.assertTrue(t.getHealth() == 18, "in the back, it has " + t.getHealth() + " left");
            AnatomyGameTests.place(h, t);
            TestPlayers.charge(p, false);
            TestPlayers.aim(p, head(t));
            p.attack(t);
            h.assertTrue(t.getHealth() > 16 && t.getHealth() < 18 && state(t).core(anatomy(t)) == 16, "uncharged, it has " + t.getHealth() + " left");
            AnatomyGameTests.place(h, t);
            blow(p, Items.AIR, t, head(t));
            h.assertTrue(t.getHealth() > 14 && state(t).core(anatomy(t)) == 16, "with a bare hand, it has " + t.getHealth() + " left");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /**
     * A bandit who does not know of him: twice the blow in the head, as much of it as fully charged though it was not quite; no
     * more for the jump he strikes it from. In the back, or once he knows, a blow as any other, and half again from a jump.
     */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aBanditWhoDoesNotKnowOfHim(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEHIND);
        try {
            h.assertTrue(Math.abs(took(h, p, false, 1.7, 1, false) - 18) < 1e-3, "in the head: " + took(h, p, false, 1.7, 1, false));
            h.assertTrue(Math.abs(took(h, p, false, 1.7, 0.93F, false) - 18) < 1e-3, "all but charged: " + took(h, p, false, 1.7, 0.93F, false));
            h.assertTrue(Math.abs(took(h, p, false, 1.7, 1, true) - 18) < 1e-3, "from a jump: " + took(h, p, false, 1.7, 1, true));
            h.assertTrue(Math.abs(took(h, p, false, 1.7, 0.85F, false) - 9 * (0.2F + 0.8F * 0.85F * 0.85F)) < 0.3F, "half charged: " + took(h, p, false, 1.7, 0.85F, false));
            h.assertTrue(Math.abs(took(h, p, false, 1.1, 1, false) - 9) < 1e-3, "in the back: " + took(h, p, false, 1.1, 1, false));
            h.assertTrue(Math.abs(took(h, p, true, 1.7, 1, false) - 9) < 1e-3, "in the head of one who knows: " + took(h, p, true, 1.7, 1, false));
            h.assertTrue(Math.abs(took(h, p, true, 1.7, 1, true) - 13.5) < 1e-3, "of one who knows, from a jump: " + took(h, p, true, 1.7, 1, true));
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** What an iron axe, 9, takes off a bandit with nothing on, who knows of {@code p} or not, struck so far up, so charged, from a jump or not. */
    private static float took(GameTestHelper h, ServerPlayer p, boolean knows, double up, float charge, boolean jump) {
        Bandit b = stranger(h, new Vec3(8.5, 1, 7.5), BanditTier.THUG);
        for (EquipmentSlot slot : EquipmentSlot.values()) b.setItemSlot(slot, ItemStack.EMPTY);
        b.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        b.setHealth(100);
        if (knows) b.awareness().tell(p, p.position(), 0);
        TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
        // As vanilla reckons it: so many ticks, and half a one, of all it takes.
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, p, (int) (charge * p.getCurrentItemAttackStrengthDelay()), "attackStrengthTicker");
        TestPlayers.aim(p, b.position().add(0, up, 0));
        p.setOnGround(!jump);
        p.fallDistance = jump ? 1 : 0;
        p.attack(b);
        p.fallDistance = 0;
        b.discard();
        return 100 - b.getHealth();
    }

    private static Bandit stranger(GameTestHelper h, Vec3 at, net.minecraft.resources.ResourceLocation tier) {
        Bandit b = BanditGameTests.bandit(h, at, tier);
        b.setNoAi(true);
        b.setYHeadRot(180);
        b.setYBodyRot(180);
        return b;
    }

    /** As much harder as is said of the weapon; with one said to be worth no more, not from behind to the core either. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theWeaponSaysHowMuch(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEHIND);
        var was = Weapon.setSaidForTests(stack -> stack.is(Items.IRON_AXE) ? new Weapon(3, 0) : stack.is(Items.IRON_SWORD) ? new Weapon(1, 0) : null);
        try {
            h.assertTrue(Math.abs(took(h, p, false, 1.7, 1, false) - 27) < 1e-3, "at three times: " + took(h, p, false, 1.7, 1, false));
            Infected t = target(h, Archetype.SHAMBLER);
            blow(p, Items.IRON_SWORD, t, head(t));
            h.assertTrue(t.getHealth() == 24 && state(t).core(anatomy(t)) == 16, "with a weapon that is not for it, it has " + t.getHealth() + " left");
        } finally {
            Weapon.setSaidForTests(was);
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** What each is said to be: swords, axes, blunt things; twice for all, a trident as a sword; a stick is no weapon. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void whatIsSaidOfVanillas(GameTestHelper h) {
        record Said(Item item, float noise) {}
        for (Said said : List.of(new Said(Items.IRON_SWORD, 4), new Said(Items.IRON_AXE, 12), new Said(Items.IRON_SHOVEL, 8), new Said(Items.MACE, 8), new Said(Items.TRIDENT, 4), new Said(Items.IRON_PICKAXE, 4))) {
            h.assertValueEqual(Weapon.of(new ItemStack(said.item)), new Weapon(2, said.noise), said.item.toString());
        }
        h.assertTrue(Weapon.of(new ItemStack(Items.STICK)) == null && Weapon.of(ItemStack.EMPTY) == null, "a stick or a hand is a weapon");
        h.succeed();
    }

    /**
     * Two asleep side by side, one struck in the head from the ground with a sword, which sweeps: that one dies of it; the other,
     * swept along, takes a sweep's share on the trunk, though it is in line, and wakes. (With the axe: {@code BladeGameTests}.)
     */
    @GameTest(template = MobsGameTests.ARENA)
    public static void whomASweepCatchesIsNotAmbushed(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        try {
            Infected first = target(h, Archetype.SHAMBLER), second = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 8.3));
            for (Infected t : List.of(first, second)) {
                t.setNoAi(true);
                t.fallDormant();
                t.setYHeadRot(180);
                t.setYBodyRot(180);
            }
            List<NoiseEvent> heard = new ArrayList<>();
            Consumer<NoiseEvent> ear = heard(p, heard);
            p.setOnGround(true);
            try {
                blow(p, Items.IRON_SWORD, first, head(first));
            } finally {
                NeoForge.EVENT_BUS.unregister(ear);
            }
            h.assertTrue(first.isDeadOrDying() && state(first).shattered(), "the one struck at has " + first.getHealth() + " left");
            h.assertTrue(second.getHealth() == 29 && state(second).core(anatomy(second)) == 16 && state(second).limbHealth(anatomy(second), Limb.HEAD) == 15,
                    "the one swept along has " + second.getHealth() + " left, its core " + state(second).core(anatomy(second)));
            h.assertFalse(second.isDormant(), "swept along it sleeps on");
            h.assertTrue(heard.size() == 1, "one blow is heard " + heard.size() + " times");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** Writes down what noises {@code by} makes until it is taken off the bus. */
    private static Consumer<NoiseEvent> heard(ServerPlayer by, List<NoiseEvent> heard) {
        Consumer<NoiseEvent> ear = e -> {
            if (e.source() == by) heard.add(e);
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, ear);
        return ear;
    }

    /** A blow that lands is heard where it lands, as far as is said of the weapon; one that does nothing, or a bare hand's, is not. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aBlowThatLandsIsHeard(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEHIND);
        List<NoiseEvent> heard = new ArrayList<>();
        Consumer<NoiseEvent> ear = heard(p, heard);
        try {
            Infected t = target(h, Archetype.SHAMBLER);
            t.setTarget(p);
            blow(p, Items.IRON_SWORD, t, onBody(t, 0, 1.1, 0));
            h.assertTrue(heard.size() == 1 && heard.getFirst().loudness() == 4 && heard.getFirst().pos().equals(t.position()), "a sword is heard " + heard.size() + " times");
            TestPlayers.charge(p, true);
            p.attack(t); // before it can be hurt again
            h.assertTrue(t.getHealth() == 24 && heard.size() == 1, "a blow that does nothing is heard");
            blow(p, Items.AIR, t, onBody(t, 0, 1.1, 0));
            h.assertTrue(t.getHealth() < 24 && heard.size() == 1, "a bare hand is heard");
            blow(p, Items.IRON_AXE, t, onBody(t, 0, 1.1, 0));
            h.assertTrue(heard.size() == 2 && heard.get(1).loudness() == 12, "an axe is heard " + heard.size() + " times");
        } finally {
            NeoForge.EVENT_BUS.unregister(ear);
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** One who creeps wakes it from two blocks off, not from three; how near is in the config. */
    @GameTest(template = MobsGameTests.ARENA, batch = "ambush-creep", timeoutTicks = 200)
    public static void howNearOneCreeps(GameTestHelper h) {
        Infected s = DormancyGameTests.spawned(h, new Vec3(8.5, 0, 8.5), net.minecraft.world.entity.MobSpawnType.NATURAL);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 6));
        p.setShiftKeyDown(true);
        h.assertTrue(MobsConfig.wakeRange() == 8 && MobsConfig.creepingWakeRange() == 2, "the ranges are " + MobsConfig.wakeRange() + " and " + MobsConfig.creepingWakeRange());
        h.startSequence().thenIdle(30).thenExecute(() -> {
            h.assertTrue(s.isDormant(), "creeping two and a half blocks off he woke it");
            h.assertTrue(p.canInteractWithEntity(s.getBoundingBox(), -0.5), "from there a knife does not reach it");
            Vec3 nearer = h.absoluteVec(new Vec3(8.5, 0, 6.7));
            p.moveTo(nearer.x, nearer.y, nearer.z);
        }).thenIdle(30).thenExecute(() -> {
            TestPlayers.leave(p);
            h.assertFalse(s.isDormant(), "creeping under two blocks off he did not wake it");
        }).thenSucceed();
    }
}
