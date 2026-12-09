package dev.apoc.raid.gametest;

import com.mojang.serialization.Codec;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Debriefs;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import dev.apoc.raid.sortie.SortieSummary.Outcome;
import dev.apoc.raid.sortie.Sorties;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The summary at the end of a sortie, each of the three ways it ends (#129): what it says, and when it goes out. A batch
 * of its own, as it puts a camp (the ark's anchorage) where it likes.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SummaryGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_summary";
    /** Where the test camp is put from the corpse: 1800 blocks west and 2400 south, so the corpse lies 3000 north-east. */
    private static final int CAMP_DX = -1800;
    private static final int CAMP_DZ = 2400;

    private SummaryGameTests() {}

    private static ItemStack notes(int count) {
        return new ItemStack(Intel.FIELD_NOTES.get(), count);
    }

    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** A sortie for {@code player}, with one monster killed on it; the summaries sent from now on are kept. */
    private static Sortie outWithAKill(GameTestHelper h, ServerPlayer player) {
        SortieTestHooks.keepSummaries();
        Sorties.start(player, player.blockPosition());
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 2, 1, 2);
        zombie.hurt(player.damageSources().playerAttack(player), 1000);
        return Sorties.current(player);
    }

    /** Kills {@code player} and returns the corpse they left, if any. */
    private static @Nullable CorpseEntity die(ServerPlayer player) {
        CorpseTestHooks.record();
        player.kill();
        for (CorpseEvent e : CorpseTestHooks.stop()) {
            if (e instanceof CorpseEvent.Created created && created.owner().equals(player.getUUID())
                    && created.level().getEntity(created.corpseId()) instanceof CorpseEntity corpse) return corpse;
        }
        return null;
    }

    private static <T> T throughNbt(GameTestHelper h, Codec<T> codec, T value) {
        var ops = h.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag tag = codec.encodeStart(ops, value).getOrThrow();
        return codec.parse(ops, tag).getOrThrow();
    }

    private static SortieSummary overTheWire(GameTestHelper h, SortieSummary summary) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        SortieSummary.STREAM_CODEC.encode(buf, summary);
        return SortieSummary.STREAM_CODEC.decode(buf);
    }

    /** Extracting: the summary goes out at once, with the intel settled and what was carried home. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void extractedSaysWhatCameHome(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            outWithAKill(h, player);
            player.getInventory().setItem(0, notes(2));
            Intel.stampInventory(player);
            player.getInventory().setItem(1, new ItemStack(Items.DIRT, 5));
            SortieSummary summary = Sorties.extract(player, Sorties.BY_COMMAND).orElseThrow();
            List<SortieSummary> sent = SortieTestHooks.summariesTo(player.getUUID());
            h.assertTrue(sent.size() == 1 && sent.getFirst() == summary, "extracting sent " + sent);
            h.assertTrue(summary.outcome() == Outcome.EXTRACTED && summary.method().equals(Sorties.BY_COMMAND), "the summary says " + summary.outcome()
                    + " by " + summary.method());
            h.assertTrue(summary.kills() == 1, "kills: " + summary.kills());
            h.assertTrue(summary.intelCount() == 2, "intel settled: " + summary.intel());
            h.assertTrue(count(summary.carried(), Items.DIRT) == 5, "carried home: " + summary.carried());
            h.assertTrue(summary.corpse().isEmpty(), "an extraction has a corpse: " + summary.corpse());
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Giving up: the summary goes out at once, with the time, the kills and the intel voided, and nothing else. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void abandonedSaysWhatWasVoided(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            outWithAKill(h, player);
            Inventory inventory = player.getInventory();
            inventory.setItem(0, notes(2));
            inventory.setItem(1, notes(1));
            Intel.stampInventory(player);
            inventory.setItem(2, new ItemStack(Items.DIRT, 5));
            SortieSummary summary = Sorties.abandon(player).orElseThrow();
            List<SortieSummary> sent = SortieTestHooks.summariesTo(player.getUUID());
            h.assertTrue(sent.size() == 1 && sent.getFirst() == summary, "giving up sent " + sent);
            h.assertTrue(summary.outcome() == Outcome.ABANDONED && summary.method().equals(Outcome.ABANDONED.id()), "the summary says " + summary.outcome());
            h.assertTrue(summary.kills() == 1 && summary.durationTicks() >= 0, "kills " + summary.kills() + ", time " + summary.durationTicks());
            h.assertTrue(summary.intelCount() == 3 && summary.intel().size() == 1, "intel voided: " + summary.intel());
            h.assertTrue(summary.carried().isEmpty() && summary.corpse().isEmpty(), "a sortie given up lists " + summary.carried() + ", " + summary.corpse());
            h.assertTrue(Intel.stamp(inventory.getItem(0)).map(Intel.Stamp::voided).orElse(false), "the intel kept on is not void");
            h.assertTrue(inventory.getItem(2).getCount() == 5, "giving up took the dirt");
            h.assertTrue(Sorties.abandon(player).isEmpty() && SortieTestHooks.summariesTo(player.getUUID()).size() == 1,
                    "giving up again, off any sortie, sent another summary");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Dying: nothing goes out over the death screen; at the respawn the summary does, with the time and kills, what the
     * corpse holds, this sortie's intel on it, where it lies (region, the way from the ark's anchorage) and how long it
     * has. What waits for the respawn is saved with the dead player, and goes once read.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void diedWaitsForTheRespawn(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer back = dead;
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        try {
            Sortie sortie = outWithAKill(h, dead);
            Inventory inventory = dead.getInventory();
            inventory.setItem(0, notes(2));
            Intel.stampInventory(dead);
            // Two full stacks and some, 133 in all: the corpse note keeps them slot by slot (a stack over 99 cannot be saved),
            // and the summary lists them as full stacks and the rest.
            inventory.setItem(1, new ItemStack(Items.STONE, 64));
            inventory.setItem(2, new ItemStack(Items.STONE, 64));
            inventory.setItem(3, new ItemStack(Items.STONE, 5));
            inventory.setItem(36, new ItemStack(Items.IRON_BOOTS));
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(SortieTestHooks.summariesTo(dead.getUUID()).isEmpty(), "a summary went out on the death, over the death screen");
            Debriefs.Fallen fallen = dead.getExistingData(Sorties.FALLEN.get()).orElse(null);
            h.assertTrue(fallen != null && fallen.sortie().equals(sortie.id()) && fallen.kills() == 1, "the death noted " + fallen);
            Corpses.Left left = dead.getExistingData(Corpses.LEFT.get()).orElse(null);
            h.assertTrue(left != null && left.corpse().equals(corpse.getUUID()) && left.items().size() == 5, "the corpse noted " + left);
            // Lying dead they may log out: both notes are saved with them.
            CompoundTag saved = dead.saveWithoutId(new CompoundTag());
            ServerPlayer reloaded = new ServerPlayer(server, level, dead.getGameProfile(), dead.clientInformation());
            reloaded.load(saved);
            h.assertTrue(reloaded.getExistingData(Sorties.FALLEN.get()).equals(Optional.of(fallen)), "the death note did not survive a save");
            Corpses.Left loaded = reloaded.getExistingData(Corpses.LEFT.get()).orElse(null);
            h.assertTrue(loaded != null && count(loaded.items(), Items.STONE) == 133 && loaded.corpse().equals(left.corpse()),
                    "the corpse note did not survive a save: " + loaded);
            h.assertTrue(throughNbt(h, Debriefs.Fallen.CODEC, fallen).equals(fallen), "the death note does not come back as it went");

            BlockPos at = corpse.blockPosition();
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), at.offset(CAMP_DX, 0, CAMP_DZ)));
            back = server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
            List<SortieSummary> sent = SortieTestHooks.summariesTo(dead.getUUID());
            h.assertTrue(sent.size() == 1, "the respawn sent " + sent.size() + " summaries");
            SortieSummary summary = sent.getFirst();
            h.assertTrue(summary.outcome() == Outcome.DIED && summary.method().equals(Outcome.DIED.id()), "the summary says " + summary.outcome());
            h.assertTrue(summary.kills() == 1 && summary.durationTicks() == fallen.durationTicks(), "kills " + summary.kills() + ", time " + summary.durationTicks());
            h.assertTrue(summary.carried().stream().allMatch(s -> s.getCount() <= s.getMaxStackSize()), "a listed stack is over size: " + summary.carried());
            h.assertTrue(count(summary.carried(), Items.STONE) == 133 && count(summary.carried(), Items.IRON_BOOTS) == 1
                    && count(summary.carried(), Intel.FIELD_NOTES.get()) == 2, "left on the corpse: " + summary.carried());
            h.assertTrue(summary.intelCount() == 2, "this sortie's intel on the corpse: " + summary.intel());
            CorpseReport report = summary.corpse().orElse(null);
            h.assertTrue(report != null && report.pos().equals(GlobalPos.of(level.dimension(), at)), "the corpse is at " + report);
            Optional<RegionPos> region = Regions.tracks(level) ? Optional.of(RegionPos.of(at)) : Optional.empty();
            h.assertTrue(report.region().equals(region), "the corpse's region: " + report.region() + ", not " + region);
            Bearing bearing = report.bearing().orElse(null);
            h.assertTrue(bearing != null && bearing.fromArk() && bearing.dx() == -CAMP_DX && bearing.dz() == -CAMP_DZ, "the way from the camp: " + bearing);
            h.assertTrue(bearing.compass() == 1 && bearing.distance() == 3000, "the corpse lies " + bearing.distance() + " towards " + bearing.compass());
            // Died and respawned in the same tick: no active time has passed.
            h.assertTrue(report.privateTicks() == RaidConfig.corpsePrivateMinutes() * 1200L && report.lifeTicks() == RaidConfig.corpseLifetimeMinutes() * 1200L,
                    "the corpse's time: private " + report.privateTicks() + ", life " + report.lifeTicks());
            SortieSummary received = overTheWire(h, summary);
            h.assertTrue(received.outcome() == Outcome.DIED && received.corpse().equals(summary.corpse()) && received.kills() == 1
                    && count(received.carried(), Items.STONE) == 133 && received.intelCount() == 2, "over the wire it came out as " + received);
            h.assertFalse(back.hasData(Sorties.FALLEN) || back.hasData(Corpses.LEFT), "the notes stayed on after the summary went");
            h.assertTrue(corpse.isAlive() && corpse.search().item(0).is(Intel.FIELD_NOTES.get()), "the summary changed the corpse");

            Camps.setTestAnchorage(null);
            Optional<Bearing> fromSpawn = Debriefs.bearing(server, GlobalPos.of(Level.OVERWORLD, new BlockPos(100, 70, -50)));
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            h.assertTrue(fromSpawn.equals(Optional.of(new Bearing(false, 100 - spawn.getX(), -50 - spawn.getZ()))), "without the ark, from " + fromSpawn);
            h.assertTrue(Debriefs.bearing(server, GlobalPos.of(Level.NETHER, BlockPos.ZERO)).isEmpty(), "a way from the overworld into the nether");
        } finally {
            Camps.setTestAnchorage(null);
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(back);
        }
        h.succeed();
    }

    /** Dying with nothing on them leaves no corpse, and the summary says so; dying off any sortie sends none. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void diedWithoutACorpseOrASortie(GameTestHelper h) {
        ServerPlayer bare = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer idle = RaidTestPlayers.at(h, 3.5, 1, 3.5);
        ServerPlayer bareBack = bare;
        ServerPlayer idleBack = idle;
        MinecraftServer server = h.getLevel().getServer();
        try {
            outWithAKill(h, bare);
            h.assertTrue(die(bare) == null, "a player with nothing left a corpse");
            bareBack = server.getPlayerList().respawn(bare, false, Entity.RemovalReason.KILLED);
            List<SortieSummary> sent = SortieTestHooks.summariesTo(bare.getUUID());
            h.assertTrue(sent.size() == 1 && sent.getFirst().outcome() == Outcome.DIED, "the respawn sent " + sent);
            SortieSummary summary = sent.getFirst();
            h.assertTrue(summary.corpse().isEmpty() && summary.carried().isEmpty() && summary.intel().isEmpty() && summary.kills() == 1,
                    "with no corpse the summary says " + summary);

            SortieTestHooks.keepSummaries();
            idle.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
            h.assertFalse(Sorties.current(idle).active(), "the idle player is on a sortie");
            h.assertTrue(die(idle) != null, "the idle player left no corpse");
            idleBack = server.getPlayerList().respawn(idle, false, Entity.RemovalReason.KILLED);
            h.assertTrue(SortieTestHooks.summariesTo(idle.getUUID()).isEmpty(), "a death off any sortie sent a summary");
            h.assertFalse(idleBack.hasData(Corpses.LEFT), "the corpse note stayed on after a respawn off any sortie");
        } finally {
            RaidTestPlayers.leave(bare);
            RaidTestPlayers.leave(bareBack);
            RaidTestPlayers.leave(idle);
            RaidTestPlayers.leave(idleBack);
        }
        h.succeed();
    }
}
