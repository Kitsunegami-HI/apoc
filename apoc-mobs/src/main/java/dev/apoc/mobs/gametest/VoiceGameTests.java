package dev.apoc.mobs.gametest;

import dev.apoc.lib.body.Severing;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.ScreamGoal;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Scream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Those with a voice ({@link Scream}): the breath before it, whom it wakes and calls, what chokes it, and the blow in a
 * resonator's. A scream carries further than one test's ground, so each has a batch to itself. All stand on the arena's
 * ground (y 0).
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class VoiceGameTests {
    private static final Vec3 SCREAMER = new Vec3(8.5, 0, 14.5), PREY = new Vec3(8.5, 0, 3.5);

    private VoiceGameTests() {}

    /** At the sight of anyone a screamer draws breath for a second and a half, and screams: those asleep wake and come, and four more are asked for. */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-call", timeoutTicks = 120)
    public static void aScreamWakesAndCalls(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SCREAMER.get(), SCREAMER);
        Infected asleep = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 14.5));
        asleep.fallDormant();
        IronGolem prey = golem(h, PREY);
        t.setTarget(prey);
        List<ReinforcementEvent> calls = new ArrayList<>();
        Consumer<ReinforcementEvent> hear = e -> {
            if (e.caller() == t) calls.add(e);
        };
        NeoForge.EVENT_BUS.addListener(hear);
        int[] breath = {0};
        h.onEachTick(() -> {
            if (t.act() == 30) breath[0]++;
            if (t.act() == 30) h.assertTrue(asleep.isDormant() && calls.isEmpty(), "it called while it drew breath");
        });
        h.runAfterDelay(110, () -> NeoForge.EVENT_BUS.unregister(hear));
        h.succeedWhen(() -> {
            h.assertTrue(t.act() == -ScreamGoal.SCREAMING, "it does not scream (yet): " + t.act());
            h.assertTrue(breath[0] >= 28, "it drew breath for " + breath[0] + " ticks");
            h.assertTrue(!asleep.isDormant() && (asleep.lead() != null || asleep.getTarget() != null), "one asleep nearby did not wake and come");
            h.assertTrue(calls.size() == 1 && calls.getFirst().size() == 4 && calls.getFirst().cause().equals(Scream.CALL), "it asked for " + calls);
            h.assertTrue(prey.getHealth() == prey.getMaxHealth(), "a screamer's scream struck");
            NeoForge.EVENT_BUS.unregister(hear);
        });
    }

    /** Struck in the head while it draws breath, it chokes: no scream, and none for five seconds. */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-choke", timeoutTicks = 120)
    public static void aBlowToTheHeadChokesIt(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SCREAMER.get(), SCREAMER);
        Infected asleep = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 14.5));
        asleep.fallDormant();
        t.setTarget(golem(h, PREY));
        boolean[] struck = {false};
        long[] at = {0};
        h.onEachTick(() -> {
            if (struck[0]) {
                h.assertTrue(asleep.isDormant() && t.act() >= 0, "it screamed all the same");
                if (h.getTick() > at[0] + 3 && h.getTick() < at[0] + 60) h.assertTrue(t.act() == 0, "it draws breath again already");
                return;
            }
            if (t.act() <= 0 || t.actProgress(0) < 0.5F) return;
            ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 11.5));
            try {
                TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
                TestPlayers.charge(p, false);
                TestPlayers.aim(p, t.position().add(0, 1.55, 0));
                p.attack(t);
            } finally {
                TestPlayers.leave(p);
            }
            h.assertTrue(t.shaken(), "the blow did not land on its head");
            struck[0] = true;
            at[0] = h.getTick();
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(struck[0], "it never drew breath");
            h.succeed();
        });
    }

    /** It lets nobody near: with someone two blocks off it backs away. */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-away", timeoutTicks = 160)
    public static void aScreamerKeepsAway(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SCREAMER.get(), new Vec3(8.5, 0, 8.5));
        IronGolem near = golem(h, new Vec3(8.5, 0, 6));
        t.setTarget(near);
        h.succeedWhen(() -> h.assertTrue(t.distanceTo(near) >= 6, "it is " + t.distanceTo(near) + " off"));
    }

    /**
     * A resonator's scream strikes whoever stands still before it, 1.7 seconds after it began: 6, past shield and armour,
     * no limb's worth, slowed and weak after it. It is a scream all the same.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-strike", timeoutTicks = 120)
    public static void aResonatorStrikes(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.RESONATOR.get(), SCREAMER);
        Infected asleep = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 14.5));
        asleep.fallDormant();
        IronGolem prey = golem(h, PREY);
        t.setTarget(prey);
        int[] breath = {0};
        h.onEachTick(() -> {
            if (t.act() == 34) breath[0]++;
            if (t.act() == 34) h.assertTrue(prey.getHealth() == prey.getMaxHealth(), "it struck while it drew breath");
        });
        h.succeedWhen(() -> {
            h.assertTrue(prey.getHealth() < prey.getMaxHealth(), "it has not struck (yet)");
            h.assertTrue(prey.getHealth() == prey.getMaxHealth() - 6 && breath[0] >= 32, "after " + breath[0] + " ticks it took " + (prey.getMaxHealth() - prey.getHealth()));
            DamageSource source = prey.getLastDamageSource();
            h.assertTrue(source != null && source.is(Scream.DAMAGE) && source.is(DamageTypeTags.BYPASSES_ARMOR) && source.is(DamageTypeTags.BYPASSES_SHIELD), "it struck with " + source);
            h.assertTrue(Severing.of(source) == 0, "against a limb it is worth " + Severing.of(source));
            h.assertTrue(prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && prey.hasEffect(MobEffects.WEAKNESS), "whoever it struck is not dazed");
            h.assertTrue(!asleep.isDormant(), "one asleep nearby slept on");
        });
    }

    /** Halfway through its breath the line is set: whoever steps out of it then is not struck, but the scream goes out. */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-sidestep", timeoutTicks = 120)
    public static void steppingAsideIsEnough(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.RESONATOR.get(), SCREAMER);
        IronGolem prey = golem(h, PREY);
        t.setTarget(prey);
        h.onEachTick(() -> {
            if (t.act() == 34 && t.actProgress(0) > 0.7F) prey.moveTo(h.absoluteVec(PREY.add(3, 0, 0)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(t.act() < 0 && t.actProgress(0) > 0.5F, "it does not scream (yet)");
            h.assertTrue(prey.getHealth() == prey.getMaxHealth(), "it struck one three blocks out of its line");
        });
    }

    /** Nor does it reach through a wall that was not there when it began. */
    @GameTest(template = MobsGameTests.ARENA, batch = "voice-wall", timeoutTicks = 120)
    public static void aWallStopsIt(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.RESONATOR.get(), SCREAMER);
        IronGolem prey = golem(h, PREY);
        t.setTarget(prey);
        h.onEachTick(() -> {
            if (t.act() != 34 || t.actProgress(0) < 0.7F) return;
            for (int x = 6; x <= 10; x++) for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        });
        h.succeedWhen(() -> {
            h.assertTrue(t.act() < 0 && t.actProgress(0) > 0.5F, "it does not scream (yet)");
            h.assertTrue(prey.getHealth() == prey.getMaxHealth(), "it struck through stone");
        });
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.setNoAi(true);
        return golem;
    }
}
