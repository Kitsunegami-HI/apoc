package dev.apoc.skills.gametest;

import static dev.apoc.skills.gametest.TestPlayers.join;
import static dev.apoc.skills.gametest.TestPlayers.leave;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.skills.ApocSkills;
import java.util.Map;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Practice kept, and what it comes to, by the lib's {@link Skills} and the data that comes with the mod. A pig stands in for a companion. */
@GameTestHolder(ApocSkills.MODID)
@PrefixGameTestTemplate(false)
public final class SkillsGameTests {
    private static final String EMPTY = "gametest/empty";
    /** Damage enough for the first level with a rifle, and for a good many of them. */
    private static final double SOME = 120, MUCH = 5000;

    private SkillsGameTests() {}

    /** A player gets better at once by what he does, at that alone, and each level gives as much as the one before. */
    @GameTest(template = EMPTY)
    public static void practiceMakesLevels(GameTestHelper h) {
        ServerPlayer player = join(h);
        Skills skills = Skills.get();
        h.assertTrue(skills.level(player, Skills.RIFLE) == 0 && skills.times(player, Skills.RIFLE, Skills.RELOAD_TIME) == 1, "he starts with something");
        skills.did(player, Skills.RIFLE, 50);
        h.assertTrue(skills.level(player, Skills.RIFLE) == 0, "fifty damage make a level");
        skills.did(player, Skills.RIFLE, SOME);
        h.assertTrue(skills.level(player, Skills.RIFLE) == 1, "at " + (50 + SOME) + " he is level " + skills.level(player, Skills.RIFLE));
        near(h, "a reload takes", skills.times(player, Skills.RIFLE, Skills.RELOAD_TIME), 0.98);
        near(h, "a kick is", skills.times(player, Skills.RIFLE, Skills.RECOIL), 0.985);
        near(h, "a number it does not change is", skills.times(player, Skills.RIFLE, Skills.USE_TIME), 1);
        h.assertTrue(skills.level(player, Skills.PISTOL) == 0, "he is better with pistols for it");
        for (double nothing : new double[] {0, -100, Double.NaN, Double.POSITIVE_INFINITY}) skills.did(player, Skills.PISTOL, nothing);
        skills.did(player, ApocSkills.id("no_such_skill"), 1000);
        h.assertTrue(skills.level(player, Skills.PISTOL) == 0 && skills.level(player, ApocSkills.id("no_such_skill")) == 0, "nothing done makes a level");
        leave(player);
        h.succeed();
    }

    /** The same over and over counts for less and less within a sortie; the next one begins afresh. */
    @GameTest(template = EMPTY)
    public static void theSameOverAndOverCountsForLess(GameTestHelper h) {
        ServerPlayer player = join(h);
        out(player);
        int first = levels(player, 100), more = levels(player, 100);
        h.assertTrue(first == 3 && more == 0, "a hundred containers gave " + first + " levels, and as many again " + more);
        out(player);
        int next = levels(player, 100);
        h.assertTrue(next == 1, "on the next sortie they gave " + next);
        leave(player);
        h.succeed();
    }

    private static int levels(ServerPlayer player, double done) {
        int was = Skills.get().level(player, Skills.SEARCHING);
        Skills.get().did(player, Skills.SEARCHING, done);
        return Skills.get().level(player, Skills.SEARCHING) - was;
    }

    private static UUID out(ServerPlayer player) {
        UUID sortie = UUID.randomUUID();
        NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, sortie, player.blockPosition()));
        return sortie;
    }

    /** It is his through his death, and when he comes back to the world. */
    @GameTest(template = EMPTY)
    public static void itIsKept(GameTestHelper h) {
        ServerPlayer player = join(h);
        Skills.get().did(player, Skills.SURGERY, 6);
        int level = Skills.get().level(player, Skills.SURGERY);
        h.assertTrue(level >= 2, "six surgeries make level " + level);
        player.setHealth(0);
        ServerPlayer again = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        h.assertTrue(again != player && Skills.get().level(again, Skills.SURGERY) == level, "dead, he is level " + Skills.get().level(again, Skills.SURGERY) + ", not " + level);
        leave(again);
        ServerPlayer back = join(h, again.getGameProfile());
        h.assertTrue(Skills.get().level(back, Skills.SURGERY) == level, "logged in again, he is level " + Skills.get().level(back, Skills.SURGERY) + ", not " + level);
        leave(back);
        h.succeed();
    }

    /** A companion learns while her owner is out on a sortie and she on duty with him; her own, shared with nobody; it goes with what is saved of her. */
    @GameTest(template = EMPTY)
    public static void aCompanionLearnsOnSorties(GameTestHelper h) {
        ServerPlayer owner = join(h);
        Mob her = h.spawnWithNoFreeWill(EntityType.PIG, 1, 1, 1), stray = h.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 1);
        Skills skills = Skills.get();
        TestCompanions.own(her, owner.getUUID());
        skills.did(her, Skills.RIFLE, MUCH);
        h.assertTrue(skills.level(her, Skills.RIFLE) == 0, "she learns off a sortie");
        UUID sortie = out(owner);
        TestCompanions.OFF_DUTY.add(her.getUUID());
        skills.did(her, Skills.RIFLE, MUCH);
        h.assertTrue(skills.level(her, Skills.RIFLE) == 0, "she learns off duty");
        TestCompanions.OFF_DUTY.remove(her.getUUID());
        skills.did(her, Skills.RIFLE, MUCH);
        skills.did(stray, Skills.RIFLE, MUCH);
        int level = skills.level(her, Skills.RIFLE);
        h.assertTrue(level >= 2, "on duty on a sortie she comes to level " + level);
        near(h, "her rounds stray", 1.7 * skills.times(her, Skills.RIFLE, Skills.SPREAD), 1.7 - 0.1 * level);
        h.assertTrue(skills.times(owner, Skills.RIFLE, Skills.SPREAD) == 1 && skills.level(owner, Skills.RIFLE) == 0 && skills.level(stray, Skills.RIFLE) == 0,
                "others learn by what she does, or one who is nobody's");
        NeoForge.EVENT_BUS.post(new SortieEvent.Fail(owner, sortie, SortieEvent.Reason.DIED));
        skills.did(her, Skills.RIFLE, 1e6);
        h.assertTrue(skills.level(her, Skills.RIFLE) == level, "she learns after it");

        CompoundTag saved = her.saveWithoutId(new CompoundTag());
        Mob another = EntityType.PIG.create(h.getLevel());
        her.discard();
        another.load(saved);
        h.assertTrue(skills.level(another, Skills.RIFLE) == level, "in another body she is level " + skills.level(another, Skills.RIFLE));
        stray.discard();
        leave(owner);
        h.succeed();
    }

    /** One born to a skill starts higher at it and comes further; what she learns is on top of it, and it is said again of each body. */
    @GameTest(template = EMPTY)
    public static void oneIsBornToASkill(GameTestHelper h) {
        ServerPlayer owner = join(h);
        Mob her = h.spawnWithNoFreeWill(EntityType.PIG, 1, 1, 1);
        Skills skills = Skills.get();
        TestCompanions.own(her, owner.getUUID());
        Map<ResourceLocation, Skills.Grade> marksman = Map.of(Skills.SNIPER, new Skills.Grade(6, 12));
        skills.endow(her, marksman);
        h.assertTrue(skills.level(her, Skills.SNIPER) == 6 && skills.level(her, Skills.RIFLE) == 0, "she starts at " + skills.level(her, Skills.SNIPER));
        near(h, "her rounds stray", 1.7 * skills.times(her, Skills.SNIPER, Skills.SPREAD), 1.1);
        for (int i = 0; i < 100; i++) {
            out(owner);
            skills.did(her, Skills.SNIPER, MUCH);
            skills.did(her, Skills.RIFLE, MUCH);
        }
        h.assertTrue(skills.level(her, Skills.SNIPER) == 12 && skills.level(her, Skills.RIFLE) == 10,
                "at the most she is " + skills.level(her, Skills.SNIPER) + " with one, and " + skills.level(her, Skills.RIFLE) + " with the other");
        near(h, "at the most they stray", 1.7 * skills.times(her, Skills.SNIPER, Skills.SPREAD), 0.5);
        skills.endow(owner, Map.of(Skills.SNIPER, new Skills.Grade(6, 12)));
        h.assertTrue(skills.level(owner, Skills.SNIPER) == 0, "a player is born to one");
        her.discard();
        leave(owner);
        h.succeed();
    }

    /** The operators' command. */
    @GameTest(template = EMPTY)
    public static void aLevelIsSet(GameTestHelper h) {
        ServerPlayer player = join(h);
        for (int level : new int[] {5, 10, 99, 0}) {
            player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(), "apoc_skills " + player.getUUID() + " apoc:dressing " + level);
            h.assertTrue(Skills.get().level(player, Skills.DRESSING) == Math.min(level, 10), "set to " + level + " he is " + Skills.get().level(player, Skills.DRESSING));
        }
        leave(player);
        h.succeed();
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-3, what + " " + is + ", not " + should);
    }
}
