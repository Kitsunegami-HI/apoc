package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.GearQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The boss squad (design doc, mobs: bosses, the squad): Nikita, Vyacheslav and Anton are one crew, a squad of their own
 * that hears each other by radio however far apart; their lead goes about where they keep to and the rest follow; Anton
 * keeps his distance; they wear apoc-gear's pieces and leave them, and what else their tiers say, dead.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SquadBossGameTests {
    private static final ResourceLocation NIKITA = ApocMobs.id("nikita"), VYACHESLAV = ApocMobs.id("vyacheslav"), ANTON = ApocMobs.id("anton");
    private static final long NOON = 6000;

    private SquadBossGameTests() {}

    /** Each is what the lead set out: health, the crew and who leads it, the look and the rounds. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void theyAreWhatTheirTiersSay(GameTestHelper h) {
        BanditTier nikita = BanditTier.of(NIKITA), vyacheslav = BanditTier.of(VYACHESLAV), anton = BanditTier.of(ANTON);
        h.assertTrue(nikita.health() == 60 && vyacheslav.health() == 80 && anton.health() == 45,
                "their health is " + nikita.health() + ", " + vyacheslav.health() + ", " + anton.health());
        for (BanditTier t : List.of(nikita, vyacheslav, anton)) h.assertTrue(t.crewName().equals("goons"), "one is of crew " + t.crewName());
        h.assertTrue(nikita.crew().orElseThrow().lead() && !vyacheslav.crew().orElseThrow().lead() && !anton.crew().orElseThrow().lead(), "Nikita does not lead them alone");
        h.assertTrue(anton.crew().orElseThrow().follow().min() >= 15 && anton.fighting().keepOff() >= 20, "Anton does not keep back");
        h.assertTrue(anton.sensing().sight() > nikita.sensing().sight() && anton.shooting().spread() < nikita.shooting().spread(), "Anton is no keener than Nikita");
        h.assertTrue(vyacheslav.rounds().map(ResourceLocation::getPath).orElse("").equals("incendiary"), "Vyacheslav's rounds are " + vyacheslav.rounds());
        // Second weapons (TaCZ's, not here: the weapons themselves are left out): Nikita's only with hers dry.
        h.assertTrue(nikita.sidearm().orElseThrow().within() == 0 && vyacheslav.sidearm().orElseThrow().within() == 10
                && anton.sidearm().orElseThrow().within() == 15, "they take up their second weapons at other distances");
        h.assertTrue(anton.fighting().smokeWithin() == 15 && anton.fighting().decoy() && nikita.fighting().smokeWithin() == 0
                && !nikita.fighting().decoy() && !vyacheslav.fighting().decoy(), "Anton alone does not smoke and decoy");
        h.succeed();
    }

    /** Those that came together are one squad, of the crew alone: bandits about them at the same time are not in it. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theCrewIsASquadOfItsOwn(GameTestHelper h) {
        Bandit before = BanditGameTests.bandit(h, new Vec3(5.5, 0, 8.5), BanditTier.THUG);
        Bandit nikita = BossGameTests.boss(h, new Vec3(7.5, 0, 8.5), NIKITA);
        Bandit vyacheslav = BossGameTests.boss(h, new Vec3(8.5, 0, 8.5), VYACHESLAV);
        Bandit anton = BossGameTests.boss(h, new Vec3(9.5, 0, 8.5), ANTON);
        Bandit after = BanditGameTests.bandit(h, new Vec3(11.5, 0, 8.5), BanditTier.THUG);
        h.assertTrue(nikita.squad().equals(vyacheslav.squad()) && nikita.squad().equals(anton.squad()), "the three are not one squad");
        h.assertTrue(!before.squad().equals(nikita.squad()) && !after.squad().equals(nikita.squad()), "a bandit is in their squad");
        h.assertTrue(before.squad().equals(after.squad()), "the bandits about them are in no squad together");
        h.assertTrue(Squad.crewLead(anton) == nikita && Squad.crewLead(vyacheslav) == nikita, "Nikita does not lead them");
        h.assertTrue(Squad.crewLead(before) == null, "a bandit has a crew lead");
        nikita.kill();
        h.assertTrue(Squad.crewLead(anton) == vyacheslav, "with Nikita dead, the first of the rest does not lead");
        gone(before, vyacheslav, anton, after);
        h.succeed();
    }

    /**
     * One saved with its chunk is of the squad again as that loads. One discarded as it was to join (a marker's, of an epoch
     * gone by) is not, though it is told it was added: with the rest gone, nothing is kept of the squad.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-dropped")
    public static void oneNotLetInIsInNoSquad(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Bandit nikita = BossGameTests.boss(h, new Vec3(7.5, 0, 8.5), NIKITA);
        Bandit anton = BossGameTests.boss(h, new Vec3(9.5, 0, 8.5), ANTON);
        CompoundTag saved = new CompoundTag();
        nikita.save(saved);
        nikita.discard();
        Bandit back = (Bandit) EntityType.loadEntityRecursive(saved, level, e -> e);
        level.addLegacyChunkEntities(Stream.of(back));
        Bandit with = Squad.crewLead(anton);
        back.discard();
        Bandit dropped = (Bandit) EntityType.loadEntityRecursive(saved, level, e -> e);
        Consumer<EntityJoinLevelEvent> drop = event -> {
            if (event.getEntity() != dropped) return;
            dropped.discard();
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(drop);
        try {
            level.addLegacyChunkEntities(Stream.of(dropped));
        } finally {
            NeoForge.EVENT_BUS.unregister(drop);
        }
        boolean kept = Squad.of(anton) != null;
        gone(anton);
        h.assertTrue(with == back, "loaded with her chunk, Nikita does not lead again, but " + with);
        h.assertTrue(level.getEntity(dropped.getUUID()) == null && kept && Squad.of(anton) == null, "one not let in is kept in the squad, or the rest are not");
        h.succeed();
    }

    /**
     * One of the crew who spots someone tells the rest by radio, however far off (here further than a bandit's call carries),
     * and no bandit.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-radio", timeoutTicks = 300)
    public static void theCrewHearsByRadio(GameTestHelper h) {
        Bandit anton = BossGameTests.boss(h, new Vec3(8.5, 0, 2.5), ANTON);
        Bandit nikita = BossGameTests.boss(h, new Vec3(9.5, 0, 2.5), NIKITA);
        Bandit vyacheslav = BossGameTests.boss(h, new Vec3(10.5, 0, 2.5), VYACHESLAV);
        Bandit thug = BanditGameTests.bandit(h, new Vec3(6.5, 0, 1.5), BanditTier.THUG);
        // Vyacheslav goes far off, out of a bandit's call (32 blocks), once his chunk there is loaded (an entity put in one
        // not yet loaded leaves the world); blind, he can know of them by the radio alone. None of them walks: Anton stays by
        // the lead and keeps his eyes on them.
        Vec3 far = h.absoluteVec(new Vec3(10.5, 0, -40.5));
        ChunkPos chunk = new ChunkPos(BlockPos.containing(far));
        h.getLevel().setChunkForced(chunk.x, chunk.z, true);
        for (Bandit b : List.of(anton, nikita, vyacheslav, thug)) {
            b.setPersistenceRequired();
            b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        }
        thug.setNoAi(true);
        thug.moveTo(thug.getX(), thug.getY(), thug.getZ(), 180, 0); // its back to whom Anton sees
        thug.setYHeadRot(180);
        ServerPlayer[] p = {null};
        long time = h.getLevel().getDayTime();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(h.getLevel().isPositionEntityTicking(BlockPos.containing(far)), "the far chunk is not loaded"))
                .thenExecute(() -> {
                    vyacheslav.moveTo(far.x, far.y, far.z, 180, 0);
                    vyacheslav.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400));
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(vyacheslav.isAlive() && !vyacheslav.isRemoved() && Squad.all(anton).contains(vyacheslav), "Vyacheslav left the world, going off");
                    h.getLevel().setDayTime(NOON);
                    p[0] = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
                })
                .thenWaitUntil(() -> h.assertTrue(anton.awareness().of(p[0]) != null && anton.awareness().inSight(p[0]), "Anton has not seen them"))
                .thenIdle(25) // a call takes 10 to 20 ticks to be taken in
                .thenExecute(() -> {
                    h.assertTrue(vyacheslav.distanceTo(anton) > 32, "Vyacheslav is but " + vyacheslav.distanceTo(anton) + " off");
                    h.assertTrue(vyacheslav.awareness().of(p[0]) != null, "Vyacheslav, far off, was not told");
                    h.assertTrue(thug.awareness().of(p[0]) == null, "a bandit beside Anton was told");
                    h.getLevel().setDayTime(time);
                    h.getLevel().setChunkForced(chunk.x, chunk.z, false);
                    TestPlayers.leave(p[0]);
                    gone(anton, nikita, vyacheslav, thug); // Vyacheslav is out of the test's ground, which is cleared alone
                })
                .thenSucceed();
    }

    /**
     * With nothing to do, the lead goes about where they keep to: picks a place in it and goes there. One of the crew keeps
     * after it. They see no one (a test's own senses), so as to have nothing to do though other tests' players are about.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-patrol", timeoutTicks = 600)
    public static void theLeadGoesAboutAndTheRestFollow(GameTestHelper h) {
        Bandit lead = BanditGameTests.bandit(h, new Vec3(8.5, 0, 8.5), ApocMobs.id("gametest/crew_lead"));
        Bandit mate = BanditGameTests.bandit(h, new Vec3(9.5, 0, 8.5), ApocMobs.id("gametest/crew_mate"));
        for (Bandit b : List.of(lead, mate)) b.setPersistenceRequired();
        // Each place it picks: how far it was from it then, and how near it has come since (across); and whether it got
        // to one (as it lets the place go, near it).
        Vec3[] place = {null};
        double[] from = {0}, nearest = {0}, best = {0};
        boolean[] any = {false}, reached = {false};
        h.onEachTick(() -> {
            Vec3 now = lead.patrolPlace();
            if (now == null && place[0] != null && nearest[0] < 7) reached[0] = true;
            if (now != null && !now.equals(place[0])) {
                any[0] = true;
                from[0] = nearest[0] = across(lead.position(), now);
            }
            place[0] = now;
            if (now != null) {
                nearest[0] = Math.min(nearest[0], across(lead.position(), now));
                best[0] = Math.max(best[0], from[0] - nearest[0]);
            }
        });
        h.runAfterDelay(500, () -> {
            double apart = mate.distanceTo(lead);
            gone(lead, mate); // first, whatever comes of it: left, they would walk into other tests
            h.assertTrue(any[0], "the lead picked no place to go to");
            // Not all the way, it may be: the test's ground has walls and a roof, and some places in it no way to them.
            h.assertTrue(reached[0] || best[0] >= 3, "the lead went no nearer to a place it picked than " + best[0] + " blocks");
            h.assertTrue(apart <= 7, "the other is " + apart + " off the lead");
            h.succeed();
        });
    }

    private static double across(Vec3 a, Vec3 b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    /** Anton, seeing one come within his distance, falls back; Nikita, the same, does not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-distance", timeoutTicks = 300)
    public static void aMarksmanKeepsHisDistance(GameTestHelper h) {
        Bandit anton = BossGameTests.boss(h, new Vec3(4.5, 0, 2.5), ANTON);
        Bandit nikita = BossGameTests.boss(h, new Vec3(12.5, 0, 2.5), NIKITA);
        for (Bandit b : List.of(anton, nikita)) {
            SensesGameTests.Recorder.give(b);
            b.setPersistenceRequired();
        }
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        anton.setTarget(p);
        nikita.setTarget(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(anton.awareness().inSight(p), "Anton does not see them"))
                .thenWaitUntil(() -> h.assertTrue(anton.brain().intent() == Brain.Intent.RETREAT, "Anton, them 11 off, is about " + anton.brain().intent()))
                .thenExecute(() -> {
                    h.assertTrue(nikita.brain().intent() != Brain.Intent.RETREAT, "Nikita falls back too");
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    gone(anton, nikita);
                })
                .thenSucceed();
    }

    /** Anton falls back from one within his distance he cannot see (behind his smoke, blinded here), rather than go to look. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-distance-blind", timeoutTicks = 200)
    public static void aMarksmanFallsBackFromOneUnseen(GameTestHelper h) {
        Bandit anton = BossGameTests.boss(h, new Vec3(4.5, 0, 2.5), ANTON);
        anton.setPersistenceRequired();
        anton.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        anton.setTarget(p);
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(!anton.awareness().inSight(p), "Anton sees them, blinded");
                    h.assertTrue(anton.brain().intent() == Brain.Intent.RETREAT, "Anton, them 11 off and unseen, is about " + anton.brain().intent());
                    TestPlayers.leave(p);
                    gone(anton);
                })
                .thenSucceed();
    }

    /** It wears in apoc-gear's slots what its tier says, one of each slot's, and leaves those dead with what else it has. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-boss-gear")
    public static void itWearsAndLeavesWhatItsTierSays(GameTestHelper h) {
        Bandit b = BossGameTests.boss(h, new Vec3(8.5, 0, 8.5), ApocMobs.id("gametest/geared"));
        List<ItemStack> worn = GearQuery.get().worn(b);
        h.assertTrue(worn.get(GearQuery.EYES).is(Items.GLASS_PANE), "on its eyes, " + worn.get(GearQuery.EYES));
        h.assertTrue(worn.get(GearQuery.RIG).is(Items.LEATHER) || worn.get(GearQuery.RIG).is(Items.RABBIT_HIDE), "as its rig, " + worn.get(GearQuery.RIG));
        h.assertTrue(worn.get(GearQuery.BACKPACK).is(Items.BUNDLE) && worn.get(GearQuery.BACKPACK).getHoverName().getString().equals("pack"),
                "as its backpack, " + worn.get(GearQuery.BACKPACK));
        h.assertTrue(worn.get(GearQuery.FACE).isEmpty(), "on its face, " + worn.get(GearQuery.FACE));
        List<ItemStack> dropped = new ArrayList<>();
        Consumer<LivingDropsEvent> see = e -> {
            if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
        };
        NeoForge.EVENT_BUS.addListener(see);
        b.hurt(h.getLevel().damageSources().generic(), 1000);
        NeoForge.EVENT_BUS.unregister(see);
        for (ItemStack piece : worn) if (!piece.isEmpty()) h.assertTrue(dropped.stream().anyMatch(d -> ItemStack.matches(d, piece)), "it left not " + piece + ": " + dropped);
        h.assertTrue(dropped.stream().filter(d -> d.is(Items.PAPER)).mapToInt(ItemStack::getCount).sum() == 2, "it left paper so: " + dropped);
        h.assertTrue(dropped.stream().noneMatch(d -> d.is(Items.DIAMOND)), "it left what it never has: " + dropped);
        h.assertTrue(dropped.stream().filter(d -> d.is(Items.EMERALD) || d.is(Items.LAPIS_LAZULI)).mapToInt(ItemStack::getCount).sum() == 1,
                "it left not one of an emerald and lapis: " + dropped);
        h.assertTrue(GearQuery.get().worn(b).stream().allMatch(ItemStack::isEmpty), "dead, it still wears " + GearQuery.get().worn(b));
        h.succeed();
    }

    /** A drop of several items leaves one of them, by weight: one each time, now one, now the other. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aDropOfSeveralIsOneOfThem(GameTestHelper h) {
        int emeralds = 0, lapis = 0;
        for (int i = 0; i < 20; i++) {
            Bandit b = BossGameTests.boss(h, new Vec3(2.5, 0, 2.5), ApocMobs.id("gametest/geared"));
            List<ItemStack> dropped = new ArrayList<>();
            Consumer<LivingDropsEvent> see = e -> {
                if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
            };
            NeoForge.EVENT_BUS.addListener(see);
            b.hurt(h.getLevel().damageSources().generic(), 1000);
            NeoForge.EVENT_BUS.unregister(see);
            int e = dropped.stream().filter(d -> d.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum();
            int l = dropped.stream().filter(d -> d.is(Items.LAPIS_LAZULI)).mapToInt(ItemStack::getCount).sum();
            h.assertTrue(e + l == 1, "it left " + e + " emeralds and " + l + " lapis");
            emeralds += e;
            lapis += l;
            gone(b);
        }
        h.assertTrue(emeralds > 0 && lapis > 0, "of 20, " + emeralds + " left an emerald and " + lapis + " lapis");
        h.succeed();
    }

    /**
     * Takes them out of the world at a test's end: they keep where they came, and a boss's home reaches far beyond the test's
     * ground (which alone is cleared), where they would walk into other tests (an infected after them, not its own job).
     */
    static void gone(Bandit... them) {
        for (Bandit b : them) b.discard();
    }
}
