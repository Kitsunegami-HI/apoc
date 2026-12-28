package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.threat.Ability;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Elites (design decision 40, #88): the corroded infected, after vanilla's zombie leaders. Their own entity types and
 * numbers, full health when they spawn, no dormancy, abilities drawn above their threat level, the benchmarks against
 * them, and the call for help.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class EliteGameTests {
    private static final Vec3 PLAYER = new Vec3(8.5, 1, 4.5);
    private static final Vec3 TARGET = new Vec3(8.5, 1, 7.5);

    private EliteGameTests() {}

    /**
     * Each archetype has an elite: an entity type of its own ({@code <archetype>_elite}), in {@code #apoc:elite} and
     * {@code #apoc:infected}, with the config's health, claw, knockback resistance and experience (by default twice, half
     * again, 0.5 and 15), a core of 24 and limbs of 12. The plain ones are none of that.
     */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void eachArchetypeHasAnElite(GameTestHelper h) {
        for (Archetype a : Archetype.values()) {
            if (!a.hasElite()) continue;
            Infected plain = h.spawn(InfectedTypes.of(a), new Vec3(0.5, 1, 0.5));
            Infected elite = h.spawn(InfectedTypes.of(a, true), new Vec3(0.5, 1, 0.5));
            plain.draw(0, true);
            elite.draw(0, true);
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(elite.getType()).toString();
            h.assertTrue(id.equals(ApocMobs.MODID + ":" + a.id() + "_elite"), a + "'s elite is " + id);
            h.assertTrue(elite.isElite() && elite.archetype() == a, id + " is not " + a + "'s elite");
            h.assertFalse(plain.isElite(), a + " counts as an elite");
            h.assertTrue(elite.getType().is(ApocTags.Entities.ELITE) && elite.getType().is(ApocTags.Entities.INFECTED),
                    id + " is not in #apoc:elite and #apoc:infected");
            h.assertFalse(plain.getType().is(ApocTags.Entities.ELITE), a + " is in #apoc:elite");
            h.assertTrue(elite.getMaxHealth() == a.health() * MobsConfig.eliteHealth() && elite.getHealth() == elite.getMaxHealth(),
                    id + " has " + elite.getHealth() + "/" + elite.getMaxHealth() + " health");
            h.assertTrue(Math.abs(elite.getAttributeValue(Attributes.ATTACK_DAMAGE) - plain.getAttributeValue(Attributes.ATTACK_DAMAGE) * MobsConfig.eliteDamage()) < 1e-6,
                    id + " claws for " + elite.getAttributeValue(Attributes.ATTACK_DAMAGE));
            h.assertTrue(elite.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0.5, id + " resists knockback by "
                    + elite.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            h.assertTrue(plain.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0, a + " resists knockback");
            h.assertTrue(elite.getExperienceReward(h.getLevel(), null) == MobsConfig.eliteExperience() && plain.getExperienceReward(h.getLevel(), null) == 5,
                    "experience: elite " + elite.getExperienceReward(h.getLevel(), null) + ", plain " + plain.getExperienceReward(h.getLevel(), null));
            Anatomy anatomy = anatomy(elite), plainAnatomy = anatomy(plain);
            h.assertTrue(anatomy.core().health() == 24 && plainAnatomy.core().health() == 16, id + "'s core is " + anatomy.core().health());
            h.assertTrue(anatomy.limbs().orElseThrow().arm().health() == 12 && anatomy.limbs().orElseThrow().leg().health() == 12, id + "'s limbs are not 12");
        }
        h.succeed();
    }

    /**
     * Every infected spawns at full health, also where the threat level raised its maximum: spawned the director's way
     * (finalized) or added straight (a structure, a command), unlike vanilla 1.21.1's leaders, whose added health stayed
     * empty (design decision 40). The chunk is made 50 hours lived in, so the threat level here is at least 50.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "elite-health")
    public static void spawnsAtFullHealth(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 1, 0.5);
        LevelChunk chunk = h.getLevel().getChunkAt(BlockPos.containing(h.absoluteVec(at)));
        long was = chunk.getInhabitedTime();
        chunk.setInhabitedTime(50 * 72000L);
        List<Infected> added = new ArrayList<>();
        try {
            for (DeferredHolder<EntityType<?>, EntityType<Infected>> type : InfectedTypes.all()) {
                Infected spawned = h.spawn(type.get(), at);
                spawned.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(spawned.blockPosition()), MobSpawnType.NATURAL, null);
                h.assertTrue(spawned.threat() >= 50, type.getId() + " spawned at threat " + spawned.threat());
                full(h, spawned, "spawned " + type.getId());
                // More than two dozen in one place crush each other.
                spawned.discard();
                // Added straight, it draws on its first tick.
                added.add(h.spawn(type.get(), at));
            }
        } catch (RuntimeException e) {
            chunk.setInhabitedTime(was);
            throw e;
        }
        h.runAfterDelay(2, () -> {
            try {
                for (Infected e : added) {
                    h.assertTrue(e.threat() >= 50, e.getType() + " added at threat " + e.threat());
                    full(h, e, "added " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()));
                }
            } finally {
                chunk.setInhabitedTime(was);
            }
            h.succeed();
        });
    }

    /** An elite never falls dormant: not when it spawns the usual way, not when told to. A plain one does. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void elitesNeverSleep(GameTestHelper h) {
        for (Archetype a : Archetype.values()) {
            if (!a.hasElite()) continue;
            Infected elite = h.spawn(InfectedTypes.of(a, true), new Vec3(4.5, 1, 4.5 + a.ordinal() * 4));
            elite.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(elite.blockPosition()), MobSpawnType.NATURAL, null);
            h.assertFalse(elite.isDormant(), a + "'s elite was born dormant");
            elite.fallDormant();
            h.assertFalse(elite.isDormant(), a + "'s elite fell dormant");
            Infected plain = h.spawn(InfectedTypes.of(a), new Vec3(12.5, 1, 4.5 + a.ordinal() * 4));
            plain.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(plain.blockPosition()), MobSpawnType.NATURAL, null);
            h.assertTrue(plain.isDormant(), a + " was born awake");
            // Nor can its data (a /summon with Dormant, a structure's copy).
            CompoundTag tag = new CompoundTag();
            elite.saveWithoutId(tag);
            tag.putByte("Dormant", Infected.LYING);
            Infected copy = InfectedTypes.of(a, true).create(h.getLevel());
            copy.load(tag);
            h.assertFalse(copy.isDormant(), a + "'s elite was loaded dormant");
        }
        h.succeed();
    }

    /**
     * Reinforcements a leader called for (the director finalizes them as {@link MobSpawnType#REINFORCEMENT}) come awake,
     * also out of the call's reach, where nothing would wake them: they are on their way, not lying in wait.
     */
    @GameTest(template = MobsGameTests.ARENA)
    public static void reinforcementsComeAwake(GameTestHelper h) {
        Infected sent = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 1, 4.5));
        sent.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(sent.blockPosition()), MobSpawnType.REINFORCEMENT, null);
        h.assertFalse(sent.isDormant(), "a reinforcement was born dormant");
        Infected natural = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(12.5, 1, 12.5));
        natural.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(natural.blockPosition()), MobSpawnType.NATURAL, null);
        h.assertTrue(natural.isDormant(), "a natural spawn was born awake");
        h.succeed();
    }

    /**
     * An elite draws its abilities 15 above the threat level where it spawns (no further than 100): at 25 it draws at 40,
     * where breaching and the herd are certain. Its numbers still grow with where it spawned.
     */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void elitesDrawAboveTheirThreat(GameTestHelper h) {
        Infected elite = h.spawn(InfectedTypes.SHAMBLER_ELITE.get(), new Vec3(0.5, 1, 0.5));
        Infected plain = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        elite.draw(25, true);
        plain.draw(25, true);
        h.assertTrue(elite.threat() == 25 && elite.abilityThreat() == 40, "the elite draws at " + elite.abilityThreat());
        h.assertTrue(plain.abilityThreat() == 25, "a plain one draws at " + plain.abilityThreat());
        h.assertTrue(elite.has(Ability.BREACH) && elite.has(Ability.HERD), "at 40 an elite should breach and herd: " + elite.abilities());
        double healthBonus = 1 + 25 * MobsConfig.healthPerLevel();
        h.assertTrue(Math.abs(elite.getMaxHealth() - 60 * healthBonus) < 1e-3, "an elite at 25 has " + elite.getMaxHealth() + " health");
        elite.draw(95, true);
        h.assertTrue(elite.abilityThreat() == 100, "at 95 an elite draws at " + elite.abilityThreat());
        h.succeed();
    }

    /** Benchmark: two fully charged iron-sword blows still shatter an elite's core (24: 12 each), so aiming for it pays. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void twoSwordBlowsShatterAnElitesCore(GameTestHelper h) {
        Infected t = target(h);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
            h.assertTrue(t.isAlive() && t.getHealth() == 48, "one blow to the core should take 12 off 60, left " + t.getHealth());
            h.assertTrue(AnatomyGameTests.state(t).core(anatomy(t)) == 12, "the core should be 24 - 12 = 12");
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
            h.assertTrue(t.isDeadOrDying() && AnatomyGameTests.state(t).shattered(), "two sword blows did not shatter an elite's core");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** Benchmark: on the trunk alone an elite takes ten iron-sword blows, twice a plain one's five. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void tenSwordBlowsToAnElitesTrunk(GameTestHelper h) {
        Infected t = target(h);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            for (int blow = 1; blow <= 9; blow++) {
                AnatomyGameTests.strike(h, p, t, e -> AnatomyGameTests.onBody(e, 0, 1.1, 0.3), true);
                h.assertTrue(t.isAlive(), "dead after " + blow + " sword blows to the trunk");
            }
            h.assertTrue(t.getHealth() == 6, "nine blows should leave 6, left " + t.getHealth());
            AnatomyGameTests.strike(h, p, t, e -> AnatomyGameTests.onBody(e, 0, 1.1, 0.3), true);
            h.assertTrue(t.isDeadOrDying(), "ten sword blows to the trunk did not kill an elite");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /**
     * Hurt by a player, an elite calls for help (the chance made certain here): the infected about wake and head for the
     * player, and the director is asked for a small visit. What it sends (finalized as reinforcements) comes awake, and
     * is led to the player by the call. Once is all until the cooldown has passed; a plain one never calls.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "elite-call")
    public static void aHurtEliteCallsForHelp(GameTestHelper h) {
        Infected elite = h.spawn(InfectedTypes.SHAMBLER_ELITE.get(), new Vec3(8.5, 1, 8.5));
        elite.setNoAi(true);
        Infected one = sleeper(h, new Vec3(2.5, 1, 2.5));
        Infected other = sleeper(h, new Vec3(14.5, 1, 14.5));
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(8.5, 1, 5.5));
        double chance = MobsConfig.setCallChanceForTests(1);
        TestDirector.start(2, true);
        try {
            elite.hurt(h.getLevel().damageSources().playerAttack(player), 1);
            h.assertTrue(elite.calls() == 1, "it called " + elite.calls() + " times");
            for (Infected about : List.of(one, other)) {
                h.assertFalse(about.isDormant(), "an infected about slept through the call");
                h.assertTrue(about.lead() != null && about.lead().distanceTo(player.position()) < 1e-3, "an infected about was not led to the player");
            }
            h.assertTrue(TestDirector.CALLS.size() == 1, "the director was asked " + TestDirector.CALLS.size() + " times");
            ReinforcementEvent call = TestDirector.CALLS.getFirst();
            h.assertTrue(call.caller() == elite && call.target() == player && call.size() == MobsConfig.callSize()
                    && call.pos().equals(elite.blockPosition()) && call.cause().equals(Infected.ELITE_CALL), "the call carried the wrong things");
            h.assertTrue(call.granted() == 2 && TestDirector.SENT.size() == 2, "the director sent " + TestDirector.SENT.size() + ", granted " + call.granted());
            // Not set on the player by this director: the call, after it, leads them there.
            for (Infected sent : TestDirector.SENT) {
                h.assertFalse(sent.isDormant(), "a reinforcement came dormant");
                h.assertTrue(sent.lead() != null && sent.lead().distanceTo(player.position()) < 1e-3, "a reinforcement is not on its way to the player");
            }
            elite.invulnerableTime = 0;
            elite.hurt(h.getLevel().damageSources().playerAttack(player), 1);
            h.assertTrue(elite.calls() == 1 && TestDirector.CALLS.size() == 1, "it called again within the cooldown");
            Infected plain = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 10.5));
            plain.hurt(h.getLevel().damageSources().playerAttack(player), 1);
            h.assertTrue(plain.calls() == 0 && TestDirector.CALLS.size() == 1, "a plain one called for help");
        } finally {
            MobsConfig.setCallChanceForTests(chance);
            TestDirector.stop();
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * It calls only when it should: not for a fall or a fire, a monster or a machine (only the players' side, the rule
     * its hearing uses); the call wakes only what is within {@code callRadius}; past the cooldown it calls again, and after
     * {@code callsPerLife} calls no more.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "elite-call-limits")
    public static void itCallsOnlyWhenItShould(GameTestHelper h) {
        Infected elite = h.spawn(InfectedTypes.SHAMBLER_ELITE.get(), new Vec3(8.5, 1, 8.5));
        elite.setNoAi(true);
        Infected near = sleeper(h, new Vec3(8.5, 1, 11.5));
        Infected far = sleeper(h, new Vec3(14.5, 1, 14.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new Vec3(4.5, 1, 4.5));
        zombie.setNoAi(true);
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(8.5, 1, 5.5));
        double chance = MobsConfig.setCallChanceForTests(1);
        double radius = MobsConfig.setCallRadiusForTests(5);
        int cooldown = MobsConfig.setCallCooldownSecondsForTests(0);
        TestDirector.start(0, false);
        try {
            DamageSources damage = h.getLevel().damageSources();
            for (DamageSource source : List.of(damage.fall(), damage.onFire(), damage.mobAttack(zombie),
                    damage.playerAttack(FakePlayerFactory.getMinecraft(h.getLevel())))) {
                elite.invulnerableTime = 0;
                elite.hurt(source, 1);
                h.assertTrue(elite.calls() == 0, "it called for help after " + source.getMsgId());
            }
            h.assertTrue(TestDirector.CALLS.isEmpty(), "the director was asked without a call");
            elite.invulnerableTime = 0;
            elite.hurt(damage.playerAttack(player), 1);
            h.assertTrue(elite.calls() == 1, "a player's blow made no call");
            h.assertFalse(near.isDormant(), "one within the radius slept through the call");
            h.assertTrue(far.isDormant(), "one beyond the radius woke to the call");
            for (int blow = 2; blow <= MobsConfig.callsPerLife() + 2; blow++) {
                elite.invulnerableTime = 0;
                elite.hurt(damage.playerAttack(player), 1);
            }
            h.assertTrue(elite.calls() == MobsConfig.callsPerLife(), "with no cooldown it called " + elite.calls() + " times, not "
                    + MobsConfig.callsPerLife());
            h.assertTrue(TestDirector.CALLS.size() == MobsConfig.callsPerLife(), "the director was asked " + TestDirector.CALLS.size() + " times");
        } finally {
            MobsConfig.setCallChanceForTests(chance);
            MobsConfig.setCallRadiusForTests(radius);
            MobsConfig.setCallCooldownSecondsForTests(cooldown);
            TestDirector.stop();
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Saved and loaded, an elite keeps what it was: full health at the same maximum (its threat level's and its own
     * strength not added again), its calls and when it last called.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "elite-save")
    public static void anEliteSurvivesASave(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 1, 0.5);
        LevelChunk chunk = h.getLevel().getChunkAt(BlockPos.containing(h.absoluteVec(at)));
        long was = chunk.getInhabitedTime();
        chunk.setInhabitedTime(50 * 72000L);
        Infected elite;
        try {
            elite = h.spawn(InfectedTypes.RUNNER_ELITE.get(), at);
            elite.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(elite.blockPosition()), MobSpawnType.NATURAL, null);
        } finally {
            chunk.setInhabitedTime(was);
        }
        elite.setNoAi(true);
        float max = elite.getMaxHealth();
        h.assertTrue(elite.threat() >= 50 && max > 40, "the elite spawned at threat " + elite.threat() + " with " + max + " health");
        elite.callForHelp(h.getLevel(), null);
        CompoundTag tag = new CompoundTag();
        elite.saveWithoutId(tag);
        Infected copy = InfectedTypes.RUNNER_ELITE.get().create(h.getLevel());
        copy.load(tag);
        // The same entity, loaded: the original goes, so the copy (with its UUID) can come in and tick.
        elite.discard();
        h.getLevel().addFreshEntity(copy);
        h.runAfterDelay(2, () -> {
            h.assertTrue(copy.getMaxHealth() == max && copy.getHealth() == max, "loaded, it has " + copy.getHealth() + "/" + copy.getMaxHealth()
                    + " health, not " + max + "/" + max);
            h.assertTrue(copy.threat() == elite.threat(), "loaded, its threat is " + copy.threat());
            CompoundTag again = new CompoundTag();
            copy.saveWithoutId(again);
            h.assertTrue(copy.calls() == 1 && again.getLong("LastCall") == tag.getLong("LastCall") && tag.getLong("LastCall") > 0,
                    "loaded, it has " + copy.calls() + " calls, last at " + again.getLong("LastCall"));
            h.succeed();
        });
    }

    // --- helpers

    /** A still elite shambler at {@link #TARGET}, facing the player (north). */
    private static Infected target(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SHAMBLER_ELITE.get(), TARGET);
        t.setNoAi(true);
        // Drawn now, not on its first tick: it is struck at once. Threat 0, as the benchmarks assume.
        t.draw(0, true);
        AnatomyGameTests.place(h, t);
        return t;
    }

    /** A plain shambler fallen dormant, still. */
    private static Infected sleeper(GameTestHelper h, Vec3 at) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), at);
        s.setNoAi(true);
        s.fallDormant();
        return s;
    }

    private static void full(GameTestHelper h, Infected e, String what) {
        h.assertTrue(e.getMaxHealth() > e.getAttributeBaseValue(Attributes.MAX_HEALTH), what + ": the threat level raised no health");
        h.assertTrue(e.getHealth() == e.getMaxHealth(), what + " has " + e.getHealth() + " of " + e.getMaxHealth() + " health");
    }

    private static Anatomy anatomy(Infected e) {
        Anatomy a = Anatomies.of(e.getType());
        if (a == null) throw new IllegalStateException("no anatomy for " + e.getType());
        return a;
    }
}
