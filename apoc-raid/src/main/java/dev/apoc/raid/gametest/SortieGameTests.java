package dev.apoc.raid.gametest;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.RiskZones;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.raid.squad.Squads;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Sorties, intel and settlement (design doc: core loop; apoc-raid, sortie and extraction). The batch turns the extraction
 * layer on with the whole overworld as the risk zone, so test players start a sortie as they log in.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SortieGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_sortie";
    private static RaidConfig.SortieLayer wasLayer;
    private static List<? extends String> wasDimensions;
    private static double wasDistance;
    private static RaidConfig.SortieStart wasStart;

    private SortieGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void layerOn(ServerLevel level) {
        wasLayer = RaidConfig.SORTIE_LAYER.get();
        wasDimensions = RaidConfig.RISK_DIMENSIONS.get();
        wasDistance = RaidConfig.RISK_MIN_DISTANCE.get();
        RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.ON);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        // Being found in the risk zone starts the sortie here, as without apoc-ark: with it, auto would wait for a landing.
        wasStart = RaidConfig.SORTIE_START.get();
        RaidConfig.SORTIE_START.set(RaidConfig.SortieStart.ZONE);
    }

    @AfterBatch(batch = BATCH)
    public static void layerOff(ServerLevel level) {
        RaidTestPlayers.leaveAll();
        RaidConfig.SORTIE_LAYER.set(wasLayer);
        RaidConfig.RISK_DIMENSIONS.set(wasDimensions);
        RaidConfig.RISK_MIN_DISTANCE.set(wasDistance);
        RaidConfig.SORTIE_START.set(wasStart);
    }

    private static ItemStack notes(int count) {
        return new ItemStack(Intel.FIELD_NOTES.get(), count);
    }

    private static <T extends SortieEvent> List<T> events(List<SortieEvent> all, Class<T> type, ServerPlayer player) {
        return all.stream().filter(type::isInstance).map(type::cast).filter(e -> e.player() == player).toList();
    }

    /** A player found in the risk zone starts a sortie, once; risk zones follow the dimensions and the distance from spawn. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void startsInTheRiskZone(GameTestHelper h) {
        SortieTestHooks.record();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            Sorties.check(player);
            List<SortieEvent> all = SortieTestHooks.stop();
            List<SortieEvent.Start> starts = events(all, SortieEvent.Start.class, player);
            Sortie sortie = Sorties.current(player);
            h.assertTrue(sortie.active(), "no sortie in the risk zone");
            h.assertTrue(starts.size() == 1, starts.size() + " starts for one player");
            h.assertTrue(starts.getFirst().sortieId().equals(sortie.id()), "the start event names another sortie");
            ResourceLocation overworld = Level.OVERWORLD.location();
            ResourceLocation nether = Level.NETHER.location();
            BlockPos spawn = BlockPos.ZERO;
            h.assertTrue(RiskZones.contains(overworld, new BlockPos(5, 64, 5), spawn, List.of(overworld), 0), "distance 0 is not the whole dimension");
            h.assertFalse(RiskZones.contains(nether, new BlockPos(5, 64, 5), spawn, List.of(overworld), 0), "a dimension not listed has a risk zone");
            h.assertFalse(RiskZones.contains(overworld, new BlockPos(60, 64, 80), spawn, List.of(overworld), 101), "99 blocks out is past 101");
            h.assertTrue(RiskZones.contains(overworld, new BlockPos(60, 64, 80), spawn, List.of(overworld), 100), "100 blocks out is not past 100");
        } finally {
            SortieTestHooks.stop();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Other mods are told the danger zone as sorties have it (lib 1.52.0 {@code RegionQuery#risk}): dimension, distance, layer. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void othersAreToldTheRiskZone(GameTestHelper h) {
        ServerLevel level = h.getLevel(), nether = level.getServer().getLevel(Level.NETHER);
        BlockPos here = h.absolutePos(BlockPos.ZERO), spawn = level.getSharedSpawnPos();
        double distance = Math.hypot(here.getX() - spawn.getX(), here.getZ() - spawn.getZ());
        try {
            h.assertTrue(RegionQuery.get().risk(level, here), "the overworld is no danger zone");
            h.assertFalse(RegionQuery.get().risk(nether, here), "the nether is one");
            RaidConfig.RISK_MIN_DISTANCE.set(distance + 5);
            h.assertFalse(RegionQuery.get().risk(level, here), "nearer the spawn than it begins is in it");
            RaidConfig.RISK_MIN_DISTANCE.set(0.0);
            RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.OFF);
            h.assertFalse(RegionQuery.get().risk(level, here), "there is one with the extraction layer off");
        } finally {
            RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.ON);
            RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        }
        h.succeed();
    }

    /** Intel is stamped with the sortie as it is picked up, and as the player closes a container; other things are not. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void intelIsStamped(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            Sorties.check(player);
            UUID sortie = Sorties.current(player).id();
            ItemEntity dropped = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), notes(1));
            dropped.setNoPickUpDelay();
            h.getLevel().addFreshEntity(dropped);
            dropped.playerTouch(player);
            Inventory inventory = player.getInventory();
            ItemStack picked = ItemStack.EMPTY;
            for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(Intel.FIELD_NOTES.get())) picked = inventory.getItem(i);
            h.assertTrue(Intel.stampedWith(picked, sortie), "picked-up intel is not stamped: " + picked.getComponents());

            ItemStack carried = notes(1);
            ItemStack dirt = new ItemStack(Items.DIRT);
            inventory.setItem(20, carried);
            inventory.setItem(21, dirt);
            h.assertFalse(Intel.stampedWith(carried, sortie), "intel put in by hand is stamped before any container closed");
            h.setBlock(new BlockPos(1, 1, 1), Loot.BLOCK.get());
            LootContainerBlockEntity container = h.getBlockEntity(new BlockPos(1, 1, 1));
            container.open(player);
            player.closeContainer();
            h.assertTrue(Intel.stampedWith(inventory.getItem(20), sortie), "intel was not stamped as the player closed a container");
            h.assertTrue(Intel.stamp(inventory.getItem(21)).isEmpty(), "dirt was stamped");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Extracting settles the intel stamped with this sortie (used up, its reward granted per item), leaves other intel
     * alone, ends the sortie and posts the extraction.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void extractingSettlesThisSortiesIntel(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SortieTestHooks.record();
        try {
            Sorties.check(player);
            Sortie sortie = Sorties.current(player);
            Inventory inventory = player.getInventory();
            ItemStack mine = notes(2);
            Intel.stampWith(h.getLevel().getServer(), mine, sortie.id());
            ItemStack other = notes(1);
            Intel.stampWith(h.getLevel().getServer(), other, UUID.randomUUID());
            ItemStack dirt = new ItemStack(Items.DIRT, 5);
            inventory.setItem(0, mine);
            inventory.setItem(1, other);
            inventory.setItem(2, dirt);
            int xp = player.totalExperience;
            Optional<SortieSummary> summary = Sorties.extract(player, Sorties.BY_COMMAND);
            List<SortieEvent> all = SortieTestHooks.stop();
            h.assertTrue(summary.isPresent(), "extracting from a sortie gave no summary");
            h.assertFalse(Sorties.current(player).active(), "the sortie still runs after extracting");
            h.assertTrue(inventory.getItem(0).isEmpty(), "settled intel was not used up: " + inventory.getItem(0));
            h.assertTrue(player.totalExperience - xp == 60, "two field notes gave " + (player.totalExperience - xp) + " experience, not 2 x 30");
            h.assertTrue(inventory.getItem(1).is(Intel.FIELD_NOTES.get()) && !Intel.stampedWith(inventory.getItem(1), sortie.id()),
                    "intel from another sortie was settled");
            List<ItemStack> intel = summary.get().intel().stacks();
            h.assertTrue(intel.size() == 1 && intel.getFirst().getCount() == 2, "the summary lists " + intel);
            h.assertTrue(summary.get().carried().stacks().stream().anyMatch(s -> s.is(Items.DIRT) && s.getCount() == 5), "the summary misses the dirt carried home");
            h.assertTrue(summary.get().method().equals(Sorties.BY_COMMAND), "the summary's method is " + summary.get().method());
            List<SortieEvent.Extract> extracts = events(all, SortieEvent.Extract.class, player);
            h.assertTrue(extracts.size() == 1 && extracts.getFirst().sortieId().equals(sortie.id()) && extracts.getFirst().method().equals(Sorties.BY_COMMAND),
                    "extract events: " + extracts);
            h.assertTrue(Sorties.extract(player, Sorties.BY_COMMAND).isEmpty(), "extracted twice from one sortie");
        } finally {
            SortieTestHooks.stop();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Extracting while hurt (lib 1.31.0; the lead, 2026-12-19): one up and one down extract, each is sent home and only then
     * is apoc-medical told ({@code MedicalApi#extracted}: it takes the lethal wound and bleeding, and brings one down round);
     * the one down comes back as a casualty (the ark's infirmary), the other as a normal extraction. Walking out over the
     * edge tells it nothing: he stays where he is, as hurt as he was.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void extractingHomeTellsMedicalAfterwards(GameTestHelper h) {
        ServerPlayer up = RaidTestPlayers.at(h, 1.5, 1, 1.5), down = RaidTestPlayers.at(h, 1.5, 1, 1.5), walker = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Vec3 start = up.position(), home = Vec3.atBottomCenterOf(h.getLevel().getSharedSpawnPos()).subtract(start).multiply(1, 0, 1);
        StandInMedical.EXTRACTED.clear();
        try {
            for (ServerPlayer player : List.of(up, down)) {
                Sorties.check(player);
                h.assertTrue(Sorties.current(player).active(), "no sortie");
            }
            StandInMedical.down(down, true);
            h.assertTrue(Sorties.returnFor(down) == ArkQuery.Return.CASUALTY && Sorties.returnFor(up) == ArkQuery.Return.EXTRACTED,
                    "the down one comes back as " + Sorties.returnFor(down) + ", the other as " + Sorties.returnFor(up));
            Sorties.extract(up, Sorties.BY_COMMAND);
            Sorties.extract(down, Sorties.BY_COMMAND);
            h.assertTrue(StandInMedical.EXTRACTED.size() == 2, "told of " + StandInMedical.EXTRACTED.size() + " extractions");
            for (StandInMedical.Extracted e : StandInMedical.EXTRACTED) {
                h.assertTrue(e.at().distanceTo(start) > 2 && e.at().equals(e.who().position()), "told before " + e.who() + " was home: at " + e.at());
            }
            h.assertTrue(StandInMedical.EXTRACTED.getFirst().who() == up && !StandInMedical.EXTRACTED.getFirst().wasDown()
                    && StandInMedical.EXTRACTED.get(1).who() == down && StandInMedical.EXTRACTED.get(1).wasDown(), "told of " + StandInMedical.EXTRACTED);
            StandInMedical.EXTRACTED.clear();
            RaidConfig.RISK_MIN_DISTANCE.set(home.length() - 5);
            Sorties.check(walker);
            StandInMedical.down(walker, true);
            walker.moveTo(start.add(home.normalize().scale(15)));
            Sorties.check(walker);
            h.assertFalse(Sorties.current(walker).active(), "walking out did not end the sortie");
            h.assertTrue(StandInMedical.EXTRACTED.isEmpty() && MedicalApi.get().isDowned(walker), "walking out told of " + StandInMedical.EXTRACTED);
        } finally {
            RaidConfig.RISK_MIN_DISTANCE.set(0.0);
            StandInMedical.down(down, false);
            StandInMedical.down(walker, false);
            StandInMedical.EXTRACTED.clear();
            RaidTestPlayers.leave(up);
            RaidTestPlayers.leave(down);
            RaidTestPlayers.leave(walker);
        }
        h.succeed();
    }

    /** Leaving the risk zone without extracting (here by teleport to the nether) gives the sortie up and voids its intel. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void leavingTheZoneAbandons(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SortieTestHooks.record();
        try {
            Sorties.check(player);
            UUID sortie = Sorties.current(player).id();
            ItemStack stamped = notes(1);
            Intel.stampWith(h.getLevel().getServer(), stamped, sortie);
            player.getInventory().setItem(0, stamped);
            ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
            player.teleportTo(nether, 0.5, 100, 0.5, 0, 0);
            List<SortieEvent.Fail> fails = events(SortieTestHooks.stop(), SortieEvent.Fail.class, player);
            h.assertTrue(fails.size() == 1 && fails.getFirst().reason() == SortieEvent.Reason.ABANDONED, "fail events: " + fails);
            h.assertFalse(Sorties.current(player).active(), "the sortie still runs outside the risk zone");
            ItemStack after = player.getInventory().getItem(0);
            h.assertTrue(Intel.stamp(after).map(Intel.Stamp::voided).orElse(false), "the intel was not voided: " + after.getComponents());
            h.assertFalse(Intel.stampWith(h.getLevel().getServer(), after, UUID.randomUUID()), "void intel took a new stamp");
        } finally {
            SortieTestHooks.stop();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Where the risk zone is a distance from spawn, walking out over its edge extracts and leaves the player where they
     * are; found farther in, they teleported, and gave the sortie up.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void walkingOutExtracts(GameTestHelper h) {
        ServerPlayer walker = RaidTestPlayers.at(h, 1.5, 1, 1.5), teleporter = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Vec3 start = walker.position(), home = Vec3.atBottomCenterOf(h.getLevel().getSharedSpawnPos()).subtract(start).multiply(1, 0, 1);
        Vec3 towardsHome = home.normalize();
        SortieTestHooks.record();
        try {
            RaidConfig.RISK_MIN_DISTANCE.set(home.length() - 5);
            for (ServerPlayer player : List.of(walker, teleporter)) {
                Sorties.check(player);
                h.assertTrue(Sorties.current(player).active(), "no sortie past the edge");
                ItemStack stamped = notes(1);
                Intel.stampWith(player.server, stamped, Sorties.current(player).id());
                player.getInventory().setItem(0, stamped);
            }
            Vec3 out = start.add(towardsHome.scale(15));
            walker.moveTo(out);
            Sorties.check(walker);
            h.assertFalse(Sorties.current(walker).active(), "the sortie still runs past the edge");
            h.assertTrue(walker.getInventory().getItem(0).isEmpty(), "walking out did not settle the intel: " + walker.getInventory().getItem(0));
            h.assertTrue(walker.position().equals(out), "walking out took the player to " + walker.position());
            teleporter.moveTo(start.add(towardsHome.scale(500)));
            Sorties.check(teleporter);
            h.assertFalse(Sorties.current(teleporter).active(), "the sortie still runs far out of the zone");
            List<SortieEvent> all = SortieTestHooks.stop();
            List<SortieEvent.Extract> extracts = events(all, SortieEvent.Extract.class, walker);
            h.assertTrue(extracts.size() == 1 && extracts.getFirst().method().equals(Sorties.ON_FOOT), "walking out: " + extracts);
            List<SortieEvent.Fail> fails = events(all, SortieEvent.Fail.class, teleporter);
            h.assertTrue(fails.size() == 1 && fails.getFirst().reason() == SortieEvent.Reason.ABANDONED, "teleporting out: " + fails);
            h.assertTrue(events(all, SortieEvent.Extract.class, teleporter).isEmpty(), "teleporting out extracted");
            // The next check, still outside, starts nothing.
            Sorties.check(walker);
            h.assertFalse(Sorties.current(walker).active(), "a sortie started outside the zone");
        } finally {
            RaidConfig.RISK_MIN_DISTANCE.set(0.0);
            SortieTestHooks.stop();
            RaidTestPlayers.leave(walker);
            RaidTestPlayers.leave(teleporter);
        }
        h.succeed();
    }

    /** startOn landing: being in the risk zone starts nothing; a landing pod coming down starts the sortie at its landing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void landingStartsTheSortie(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        RaidConfig.SortieStart was = RaidConfig.SORTIE_START.get();
        try {
            Sorties.abandon(player);
            RaidConfig.SORTIE_START.set(RaidConfig.SortieStart.LANDING);
            Sorties.check(player);
            h.assertFalse(Sorties.current(player).active(), "startOn landing: the risk zone alone started a sortie");
            BlockPos landing = player.blockPosition().offset(3, 0, 3);
            SortieTestHooks.record();
            NeoForge.EVENT_BUS.post(new LandingEvent(player, landing, ResourceLocation.fromNamespaceAndPath("apoc_ark", "emergency")));
            List<SortieEvent.Start> starts = events(SortieTestHooks.stop(), SortieEvent.Start.class, player);
            h.assertTrue(Sorties.current(player).active(), "the landing started no sortie");
            h.assertTrue(starts.size() == 1 && starts.getFirst().landing().equals(landing), "start events: " + starts);
            h.assertTrue(Sorties.current(player).landing().pos().equals(landing), "the sortie landed at " + Sorties.current(player).landing());
            RaidConfig.SORTIE_START.set(RaidConfig.SortieStart.ZONE);
            Sorties.abandon(player);
            NeoForge.EVENT_BUS.post(new LandingEvent(player, landing, ResourceLocation.fromNamespaceAndPath("apoc_ark", "emergency")));
            h.assertFalse(Sorties.current(player).active(), "startOn zone: a landing started a sortie");
        } finally {
            SortieTestHooks.stop();
            RaidConfig.SORTIE_START.set(was);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Decided item 27: no one joins a squad while it is out on a sortie (by invitation or by accepting); leaving is fine. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void noJoiningASquadOnSortie(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        MinecraftServer server = h.getLevel().getServer();
        Squads squads = Squads.of(server);
        java.util.function.BiConsumer<ServerPlayer, String> run = (p, command) ->
                server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), "apoc_raid squad " + command);
        try {
            h.assertTrue(Sorties.current(a).active(), "a is not on a sortie");
            run.accept(a, "invite " + b.getScoreboardName());
            h.assertTrue(squads.inviterOf(b.getUUID(), server.overworld().getGameTime()).isEmpty(), "a player on a sortie invited someone");
            for (ServerPlayer p : List.of(a, b, c)) Sorties.abandon(p);
            run.accept(a, "invite " + b.getScoreboardName());
            Sorties.start(a, a.blockPosition());
            run.accept(b, "accept");
            h.assertFalse(squads.sameSquad(a.getUUID(), b.getUUID()), "b joined while a was out");
            Sorties.abandon(a);
            run.accept(a, "invite " + b.getScoreboardName());
            run.accept(b, "accept");
            h.assertTrue(squads.sameSquad(a.getUUID(), b.getUUID()), "b could not join once a was back");
            Sorties.start(b, b.blockPosition());
            run.accept(a, "invite " + c.getScoreboardName());
            h.assertTrue(squads.inviterOf(c.getUUID(), server.overworld().getGameTime()).isEmpty(), "invited while a squadmate is out");
            run.accept(b, "leave");
            h.assertFalse(squads.sameSquad(a.getUUID(), b.getUUID()), "b could not leave during a sortie");
        } finally {
            for (ServerPlayer p : List.of(a, b, c)) squads.leave(p.getUUID());
            RaidTestPlayers.leave(a);
            RaidTestPlayers.leave(b);
            RaidTestPlayers.leave(c);
        }
        h.succeed();
    }

    /**
     * Intel of an abandoned sortie is void wherever it was (here: not on the player as they gave up, as if in an ender
     * chest), and never takes a new sortie's stamp; intel of a sortie that ended in death does.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void abandonedIntelCannotBeLaundered(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer other = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            UUID first = Sorties.current(player).id();
            ItemStack stashed = notes(1);
            Intel.stampWith(server, stashed, first);
            Sorties.abandon(player);
            Sorties.start(player, player.blockPosition());
            UUID second = Sorties.current(player).id();
            player.getInventory().setItem(0, stashed);
            player.closeContainer();
            Intel.stampInventory(player);
            ItemStack after = player.getInventory().getItem(0);
            h.assertFalse(Intel.stampedWith(after, second), "intel of the abandoned sortie took the new sortie's stamp");
            h.assertTrue(Intel.stamp(after).map(Intel.Stamp::voided).orElse(false), "intel of the abandoned sortie is not marked void");

            UUID died = Sorties.current(other).id();
            ItemStack dropped = notes(1);
            Intel.stampWith(server, dropped, died);
            other.kill();
            player.getInventory().setItem(1, dropped);
            Intel.stampInventory(player);
            h.assertTrue(Intel.stampedWith(player.getInventory().getItem(1), second), "intel of a sortie that ended in death did not take the looter's stamp");

            ItemStack live = notes(1);
            Intel.stampWith(server, live, UUID.randomUUID());
            h.assertFalse(Intel.stampWith(server, live, second), "intel of another sortie still out took a new stamp");
        } finally {
            RaidTestPlayers.leave(player);
            RaidTestPlayers.leave(other);
        }
        h.succeed();
    }

    /** Decided item 27 with a squadmate out on a sortie and logged off: the squad still takes no one in. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void squadStaysClosedWhileAMemberIsOutOffline(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        MinecraftServer server = h.getLevel().getServer();
        Squads squads = Squads.of(server);
        java.util.function.BiConsumer<ServerPlayer, String> run = (p, command) ->
                server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), "apoc_raid squad " + command);
        try {
            for (ServerPlayer p : List.of(a, b, c)) Sorties.abandon(p);
            run.accept(a, "invite " + b.getScoreboardName());
            run.accept(b, "accept");
            h.assertTrue(squads.sameSquad(a.getUUID(), b.getUUID()), "the squad did not form");
            Sorties.start(b, b.blockPosition());
            RaidTestPlayers.leave(b);
            run.accept(a, "invite " + c.getScoreboardName());
            h.assertTrue(squads.inviterOf(c.getUUID(), server.overworld().getGameTime()).isEmpty(), "invited while an offline squadmate is out");
        } finally {
            for (ServerPlayer p : List.of(a, b, c)) {
                squads.leave(p.getUUID());
                squads.setOut(p.getUUID(), false);
            }
            RaidTestPlayers.leave(a);
            RaidTestPlayers.leave(c);
        }
        h.succeed();
    }

    /** Final death fails the sortie; kills of monsters (not animals) count towards it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void deathFailsAndKillsCount(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SortieTestHooks.record();
        try {
            Sorties.check(player);
            UUID sortie = Sorties.current(player).id();
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
            zombie.hurt(player.damageSources().playerAttack(player), 1000);
            Pig pig = h.spawn(EntityType.PIG, 1, 1, 1);
            pig.hurt(player.damageSources().playerAttack(player), 1000);
            h.assertTrue(Sorties.current(player).kills() == 1, "kills: " + Sorties.current(player).kills() + ", not 1 (the zombie)");
            player.kill();
            List<SortieEvent.Fail> fails = events(SortieTestHooks.stop(), SortieEvent.Fail.class, player);
            h.assertTrue(fails.size() == 1 && fails.getFirst().reason() == SortieEvent.Reason.DIED && fails.getFirst().sortieId().equals(sortie),
                    "fail events: " + fails);
            h.assertFalse(Sorties.current(player).active(), "a dead player is still on the sortie");
        } finally {
            SortieTestHooks.stop();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
