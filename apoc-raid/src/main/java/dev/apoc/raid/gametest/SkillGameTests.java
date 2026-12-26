package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.noise.NoiseSources;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.skill.Sneaking;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What searching, running and stealth are practised by, and what they are good for (lib's {@code Skills}; {@link StandInSkills}). */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private static final String EMPTY = "gametest/empty";

    private SkillGameTests() {}

    /** One practised at it finds each thing sooner; two at one container go by the better of them. */
    @GameTest(template = EMPTY)
    public static void searchingIsQuicker(GameTestHelper h) {
        ServerPlayer slow = RaidTestPlayers.at(h, 1.5, 1, 1.5), quick = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            StandInSkills.give(quick, Skills.SEARCHING, Skills.SEARCH_TIME, 0.6);
            int plain = searched(List.of(slow)), better = searched(List.of(quick)), both = searched(List.of(slow, quick));
            h.assertTrue(plain > 5 && better == Math.round(plain * 0.6F), "it takes him " + better + " ticks, and one who does not know how " + plain);
            h.assertTrue(both == better, "the two of them take " + both);
        } finally {
            RaidTestPlayers.leave(slow);
            RaidTestPlayers.leave(quick);
        }
        h.succeed();
    }

    /** How many ticks {@code searchers} take to find a diamond. */
    private static int searched(List<ServerPlayer> searchers) {
        SearchState search = new SearchState();
        search.fill(List.of(new ItemStack(Items.DIAMOND)), 1);
        int ticks = 1;
        while (!search.advance(1000 + ticks, searchers)) ticks++;
        return ticks;
    }

    /** A container searched to the end is practice for each who searched it, once; what somebody put in one is not. */
    @GameTest(template = EMPTY)
    public static void aContainerSearchedIsPractice(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5), b = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            SearchState search = new SearchState();
            search.fill(List.of(new ItemStack(Items.STONE), ItemStack.EMPTY, new ItemStack(Items.STONE)), 1);
            long now = 0;
            while (!search.advance(++now, List.of(a, b))) h.assertTrue(now < 1000, "nothing was found");
            h.assertTrue(StandInSkills.done(a, Skills.SEARCHING) == 0, "half searched, it counts already");
            while (!search.searchedFor(a) && now < 2000) search.advance(++now, List.of(a, b));
            for (int i = 0; i < 50; i++) search.advance(++now, List.of(a, b));
            h.assertTrue(StandInSkills.done(a, Skills.SEARCHING) == 1 && StandInSkills.done(b, Skills.SEARCHING) == 1,
                    "one container counts " + StandInSkills.done(a, Skills.SEARCHING) + " and " + StandInSkills.done(b, Skills.SEARCHING));
            search.place(1, new ItemStack(Items.STONE), a.getUUID());
            while (!search.searchedFor(b) && now < 3000) search.advance(++now, List.of(b));
            h.assertTrue(search.revealed(1) && StandInSkills.done(b, Skills.SEARCHING) == 1, "what another put in it counts");
        } finally {
            RaidTestPlayers.leave(a);
            RaidTestPlayers.leave(b);
        }
        h.succeed();
    }

    /** Sprinting costs one who has run much less food, a jump in it too; walking and the like as before. Metres run on a sortie are practice. */
    @GameTest(template = EMPTY)
    public static void runningCostsLess(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setOnGround(true);
            player.setSprinting(true);
            near(h, "a metre sprinted costs", cost(player, () -> player.checkMovementStatistics(1, 0, 0)), 0.1);
            near(h, "a jump in it", cost(player, player::jumpFromGround), 0.2);
            near(h, "off a sortie, practice", StandInSkills.done(player, Skills.RUNNING), 0);
            StandInSkills.give(player, Skills.RUNNING, Skills.RUN_HUNGER, 0.8);
            Sorties.start(player, player.blockPosition());
            near(h, "with the skill a metre costs", cost(player, () -> player.checkMovementStatistics(1, 0, 0)), 0.08);
            near(h, "a jump", cost(player, player::jumpFromGround), 0.16);
            near(h, "a metre on a sortie, practice", StandInSkills.done(player, Skills.RUNNING), 1);
            player.setSprinting(false);
            near(h, "a jump on the spot", cost(player, player::jumpFromGround), 0.05);
            player.checkMovementStatistics(1, 0, 0);
            near(h, "with a metre walked, practice", StandInSkills.done(player, Skills.RUNNING), 1);
        } finally {
            Sorties.abandon(player);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    private static double cost(ServerPlayer player, Runnable does) {
        player.getFoodData().setExhaustion(0);
        does.run();
        return player.getFoodData().getExhaustionLevel();
    }

    /** One practised at stealth is heard less far as he sprints. */
    @GameTest(template = EMPTY)
    public static void stepsAreQuieter(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        List<Float> heard = new ArrayList<>();
        Consumer<NoiseEvent> hear = event -> {
            if (event.source() == player) heard.add(event.loudness());
        };
        NeoForge.EVENT_BUS.addListener(hear);
        try {
            StandInSkills.give(player, Skills.SNEAKING, Skills.FOOTSTEPS, 0.7);
            player.setSprinting(true);
            NoiseSources.sprint(player, RaidConfig.noise());
            h.assertTrue(heard.size() == 1, "heard " + heard.size() + " times");
            near(h, "a sprint is heard", heard.getFirst(), RaidConfig.noise().sprint() * 0.7);
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Past an enemy who is after nobody is practice, once; not past one who saw him, nor out the way he came. */
    @GameTest(template = EMPTY)
    public static void gettingPastAnEnemyIsPractice(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        // Up in the air, away from the other tests' monsters; nothing here moves by itself.
        Mob enemy = enemy(h), pig = h.spawn(EntityType.PIG, 1, 1, 1);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.moveTo(enemy.position());
        try {
            walk(player, enemy, -12, -5, -12);
            h.assertTrue(StandInSkills.done(player, Skills.SNEAKING) == 0, "up to it and back counts");
            walk(player, enemy, -12, -5, 0, 5, 12);
            h.assertTrue(StandInSkills.done(player, Skills.SNEAKING) == 1, "past it counts " + StandInSkills.done(player, Skills.SNEAKING));
            walk(player, enemy, 12, 5, 0, -5, -12);
            h.assertTrue(StandInSkills.done(player, Skills.SNEAKING) == 1, "past the same one again counts too");
            enemy.discard();
            enemy = enemy(h);
            walk(player, enemy, -12, -5, 0);
            enemy.setTarget(player);
            walk(player, enemy, 5);
            enemy.setTarget(null);
            walk(player, enemy, 12);
            h.assertTrue(StandInSkills.done(player, Skills.SNEAKING) == 1, "past one who was after him counts");
            enemy.discard();
            enemy = enemy(h);
            walk(player, enemy, -12, -5, 0);
            enemy.discard();
            walk(player, enemy, 5, 12);
            h.assertTrue(StandInSkills.done(player, Skills.SNEAKING) == 1, "past one who is gone counts");
        } finally {
            enemy.discard();
            pig.discard();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    private static Mob enemy(GameTestHelper h) {
        Mob enemy = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        enemy.setNoAi(true);
        enemy.setNoGravity(true);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 60, 1.5));
        enemy.moveTo(at.x, at.y, at.z);
        return enemy;
    }

    /** {@code player} goes along a line through {@code enemy}, from one of these blocks off it to the next. */
    private static void walk(ServerPlayer player, Mob enemy, double... off) {
        for (double x : off) {
            player.moveTo(enemy.getX() + x, enemy.getY(), enemy.getZ() + 1);
            Sneaking.look(player);
        }
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-4, what + " " + is + ", not " + should);
    }
}
