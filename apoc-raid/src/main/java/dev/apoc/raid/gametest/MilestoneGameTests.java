package dev.apoc.raid.gametest;

import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.disaster.DisasterKind;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.milestone.RaidMilestones;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The firsts that are advancements ({@link RaidMilestones}). A batch of its own: surges and storms are the whole server's. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class MilestoneGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_milestones";

    private MilestoneGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        return RaidTestPlayers.at(h, 1.5, 1, 1.5);
    }

    private static ServerPlayer respawn(ServerPlayer dead) {
        return dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
    }

    private static boolean has(GameTestHelper h, ServerPlayer player, ResourceLocation id) {
        AdvancementHolder advancement = player.server.getAdvancements().get(id);
        h.assertTrue(advancement != null && advancement.value().display().isPresent(), id + " is not an advancement that shows");
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    /** Extracting, and extracting with intel; giving up is neither. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void extracting(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Sorties.start(player, player.blockPosition());
            player.getInventory().setItem(0, new ItemStack(Intel.FIELD_NOTES.get()));
            Intel.stampInventory(player);
            Sorties.abandon(player);
            h.assertFalse(has(h, player, RaidMilestones.EXTRACTED) || has(h, player, RaidMilestones.INTEL), "giving up is extracting");
            Sorties.start(player, player.blockPosition());
            Sorties.extract(player, Sorties.BY_COMMAND);
            h.assertTrue(has(h, player, RaidMilestones.EXTRACTED), "extracting is not");
            h.assertFalse(has(h, player, RaidMilestones.INTEL), "void intel is intel");
            Sorties.start(player, player.blockPosition());
            player.getInventory().setItem(1, new ItemStack(Intel.FIELD_NOTES.get()));
            Intel.stampInventory(player);
            Sorties.extract(player, Sorties.BY_COMMAND);
            h.assertTrue(has(h, player, RaidMilestones.INTEL), "intel is not");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void callingAPickup(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            NeoForge.EVENT_BUS.post(new PickupEvent.Called(h.getLevel(), new PickupQuery.Pad(h.absolutePos(BlockPos.ZERO), 2), player, 20, 40));
            h.assertTrue(has(h, player, RaidMilestones.PICKUP), "calling a pickup is not");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Dying with something in the secure box, once back; not with nothing in it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void dyingWithTheSecureBox(GameTestHelper h) {
        List<ServerPlayer> players = new ArrayList<>();
        try {
            for (boolean something : new boolean[] {true, false}) {
                ServerPlayer dead = player(h);
                players.add(dead);
                if (something) SecureBox.of(dead).setStackInSlot(1, new ItemStack(Items.NETHER_STAR));
                dead.kill();
                h.assertFalse(has(h, dead, RaidMilestones.SECURE_BOX), "there before the player is back");
                ServerPlayer back = respawn(dead);
                players.add(back);
                h.assertTrue(has(h, back, RaidMilestones.SECURE_BOX) == something, "back with something in the box: " + something);
            }
        } finally {
            players.forEach(RaidTestPlayers::leave);
        }
        h.succeed();
    }

    private static void surge(MinecraftServer server, SurgePhase from, SurgePhase to) {
        NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, from, to, 1));
    }

    /** Living through a surge's waves from the first to the last: not having come late, left meanwhile, or died in them. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void livingThroughASurge(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        List<ServerPlayer> players = new ArrayList<>();
        try {
            ServerPlayer through = player(h), died = player(h), left = player(h);
            players.addAll(List.of(through, died, left));
            surge(server, SurgePhase.WARNING, SurgePhase.WAVE);
            died.kill();
            ServerPlayer back = respawn(died);
            ServerPlayer again = RaidTestPlayers.relog(left);
            ServerPlayer late = player(h);
            players.addAll(List.of(back, again, late));
            h.assertFalse(has(h, through, RaidMilestones.SURGE), "before the waves are over");
            surge(server, SurgePhase.WAVE, SurgePhase.EBB);
            h.assertTrue(has(h, through, RaidMilestones.SURGE), "living through it is not");
            h.assertFalse(has(h, back, RaidMilestones.SURGE), "dying in it is");
            h.assertFalse(has(h, again, RaidMilestones.SURGE), "logging off meanwhile is");
            h.assertFalse(has(h, late, RaidMilestones.SURGE), "coming late is");
        } finally {
            players.forEach(RaidTestPlayers::leave);
        }
        h.succeed();
    }

    /** Being in an ash storm as it begins to ease, and alive since it began; not coming late, or being where it did not reach. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void livingThroughAnAshStorm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer in = player(h), outside = player(h), late = in;
        try {
            RegionPos eye = RegionPos.of(in.blockPosition());
            BlockPos far = eye.offset(20, 0).center(0);
            outside.moveTo(far.getX(), in.getY(), far.getZ());
            h.assertTrue(Disasters.start(server, Disasters.ASH_STORM, level, eye).isPresent(), "no storm started");
            Disasters.next(server);
            Disasters.elapse(server, 3 * DisasterKind.TICKS_PER_MINUTE); // up to its full force
            h.assertFalse(has(h, in, RaidMilestones.ASH_STORM), "before it eases");
            late = player(h);
            Disasters.next(server);
            h.assertTrue(has(h, in, RaidMilestones.ASH_STORM), "living through it is not");
            h.assertFalse(has(h, outside, RaidMilestones.ASH_STORM), "being out of its reach is");
            h.assertFalse(has(h, late, RaidMilestones.ASH_STORM), "coming late is");
        } finally {
            Disasters.stop(server);
            RaidTestPlayers.leave(in);
            RaidTestPlayers.leave(outside);
            RaidTestPlayers.leave(late);
        }
        h.succeed();
    }
}
