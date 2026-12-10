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
import dev.apoc.raid.sortie.Settlement;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import dev.apoc.raid.sortie.SortieSummary.Listing;
import dev.apoc.raid.sortie.SortieSummary.Outcome;
import dev.apoc.raid.sortie.Sorties;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    private static int count(Listing listing, Item item) {
        return count(listing.stacks(), item);
    }

    private static ServerPlayer respawn(ServerPlayer dead) {
        return dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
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
            h.assertTrue(summary.intelCount() == 3 && summary.intel().stacks().size() == 1, "intel voided: " + summary.intel());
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
            h.assertTrue(summary.sortie().equals(sortie.id()), "the summary is of sortie " + summary.sortie());
            h.assertTrue(summary.carried().stacks().stream().allMatch(s -> s.getCount() <= s.getMaxStackSize()) && summary.carried().unlisted() == 0,
                    "a listed stack is over size, or some are left out: " + summary.carried());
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
            h.assertTrue(received.outcome() == Outcome.DIED && received.sortie().equals(sortie.id()) && received.corpse().equals(summary.corpse())
                    && received.kills() == 1 && count(received.carried(), Items.STONE) == 133 && received.intelCount() == 2,
                    "over the wire it came out as " + received);
            // A test player has no client to say it showed the summary: nothing to wait for.
            h.assertFalse(back.hasData(Sorties.FALLEN) || back.hasData(Corpses.LEFT), "the notes stayed on a player whose client cannot show the summary");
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

    /**
     * A list holds at most {@link Settlement#MAX_LISTED} stacks, in the order given, none bigger than its item stacks to;
     * the items in the stacks past them are counted, so nothing leaves the list unsaid.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void longListsSayWhatIsLeftOut(GameTestHelper h) {
        List<ItemStack> many = new ArrayList<>();
        for (int i = 0; i < 3; i++) many.add(new ItemStack(Items.STONE, 50));
        for (int i = 0; i < 60; i++) many.add(new ItemStack(Items.IRON_SWORD));
        many.add(new ItemStack(Items.DIRT, 40));
        many.add(new ItemStack(Items.DIRT, 40));
        Listing listing = Settlement.listed(many);
        // 150 stone as 64, 64 and 22; 60 swords; 80 dirt as 64 and 16: 65 stacks, of which the last 11 are left out.
        h.assertTrue(listing.stacks().size() == Settlement.MAX_LISTED, "listed " + listing.stacks().size() + " stacks");
        h.assertTrue(listing.stacks().subList(0, 3).stream().allMatch(st -> st.is(Items.STONE)) && count(listing, Items.STONE) == 150,
                "the stone first, merged: " + listing.stacks().subList(0, 3));
        h.assertTrue(listing.stacks().stream().allMatch(st -> st.getCount() <= st.getMaxStackSize()), "a listed stack is over size");
        h.assertTrue(count(listing, Items.IRON_SWORD) == 51 && count(listing, Items.DIRT) == 0, "listed " + listing.stacks());
        h.assertTrue(listing.unlisted() == 9 + 80 && listing.count() == 150 + 60 + 80, "left out " + listing.unlisted() + " of " + listing.count());
        h.assertTrue(many.getFirst().getCount() == 50, "listing changed the stacks it was given");
        Listing short_ = Settlement.listed(List.of(new ItemStack(Items.STONE, 5), ItemStack.EMPTY));
        h.assertTrue(short_.stacks().size() == 1 && short_.unlisted() == 0 && short_.count() == 5, "a short list: " + short_);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        Listing.STREAM_CODEC.encode(buf, listing);
        Listing received = Listing.STREAM_CODEC.decode(buf);
        h.assertTrue(received.stacks().size() == Settlement.MAX_LISTED && received.unlisted() == 89, "over the wire: " + received);
        h.succeed();
    }

    /**
     * The summary says where the corpse lies by the respawn: one left in the air has fallen to the ground since. Open to
     * the sky, as the test area would otherwise have a barrier ceiling for it to land on.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200, skyAccess = true)
    public static void aCorpseIsFoundWhereItFell(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 6, 1.5);
        outWithAKill(h, dead);
        dead.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
        CorpseEntity corpse = die(dead);
        BlockPos noted;
        try {
            h.assertTrue(corpse != null, "no corpse");
            noted = dead.getExistingData(Corpses.LEFT.get()).orElseThrow().pos().pos();
            h.assertTrue(noted.equals(h.absolutePos(new BlockPos(1, 6, 1))), "the corpse was noted at " + noted + ", not where they died");
        } catch (RuntimeException e) {
            RaidTestPlayers.leave(dead);
            throw e;
        }
        h.runAfterDelay(60, () -> {
            ServerPlayer back = dead;
            try {
                BlockPos lies = corpse.blockPosition();
                h.assertTrue(corpse.onGround() && lies.getY() < noted.getY() - 2, "the corpse has not fallen: it is at " + lies);
                back = respawn(dead);
                CorpseReport report = SortieTestHooks.summariesTo(dead.getUUID()).getFirst().corpse().orElseThrow();
                h.assertTrue(report.pos().equals(GlobalPos.of(h.getLevel().dimension(), lies)), "the summary has the corpse at " + report.pos()
                        + ", not where it lies, " + lies);
                h.assertTrue(report.lifeTicks() > 0, "the corpse lying there is said to be gone");
            } finally {
                RaidTestPlayers.leave(dead);
                RaidTestPlayers.leave(back);
            }
            h.succeed();
        });
    }

    /**
     * A corpse is only said to be gone once its time is up. One not where it was last seen, though that is loaded (here
     * destroyed; it may as well have been washed into a chunk that is not loaded), may have moved: it is reported where it
     * was last seen, with its time counted on, and what it held then. One where nothing is loaded is taken as noted.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aCorpseIsGoneOnlyOnceItsTimeIsUp(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer back = dead;
        MinecraftServer server = h.getLevel().getServer();
        long life = RaidConfig.corpseLifetimeMinutes() * 1200L;
        long open = RaidConfig.corpsePrivateMinutes() * 1200L;
        try {
            outWithAKill(h, dead);
            dead.getInventory().setItem(0, notes(1));
            Intel.stampInventory(dead);
            dead.getInventory().setItem(1, new ItemStack(Items.STONE, 3));
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            BlockPos at = corpse.blockPosition();
            corpse.discard();
            back = respawn(dead);
            SortieSummary summary = SortieTestHooks.summariesTo(dead.getUUID()).getFirst();
            CorpseReport report = summary.corpse().orElseThrow();
            // Died and respawned in the same tick: all its time is left.
            h.assertTrue(report.mayHaveMoved() && !report.gone() && report.lifeTicks() == life && report.privateTicks() == open,
                    "a corpse not found where it was is said to be " + report);
            h.assertTrue(report.pos().pos().equals(at), "the corpse was last seen at " + report.pos() + ", not " + at);
            h.assertTrue(count(summary.carried(), Items.STONE) == 3 && summary.intelCount() == 1, "what it held: " + summary.carried());

            long now = Regions.now(server);
            GlobalPos here = GlobalPos.of(h.getLevel().dimension(), at);
            report = noted(back, here, now - 1200).corpse().orElseThrow();
            h.assertTrue(report.mayHaveMoved() && report.lifeTicks() == life - 1200, "a corpse missing here, a minute old: " + report);
            report = noted(back, here, now - life).corpse().orElseThrow();
            h.assertTrue(report.gone() && report.privateTicks() == 0 && !report.mayHaveMoved(), "a corpse missing here whose time is up: " + report);
            // Far away, where nothing is loaded: as noted, its time counted from the death.
            GlobalPos far = GlobalPos.of(h.getLevel().dimension(), new BlockPos(1_000_000, 64, 1_000_000));
            report = noted(back, far, now - 1200).corpse().orElseThrow();
            h.assertTrue(report.pos().equals(far) && !report.mayHaveMoved() && report.lifeTicks() == life - 1200
                    && report.privateTicks() == Math.max(0, open - 1200), "a corpse far away, a minute old: " + report);
            report = noted(back, far, now - life - 1).corpse().orElseThrow();
            h.assertTrue(report.gone() && !report.mayHaveMoved(), "a corpse far away whose time is up: " + report);
        } finally {
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(back);
        }
        h.succeed();
    }

    /**
     * Where the corpse is found is noted as where it was last seen, with what it holds then: a summary sent again later,
     * when it is no longer there to be found, says that, not where the player died.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aCorpseFoundIsNotedWhereItWasFound(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SortieTestHooks.showsSummaries(dead);
        ServerPlayer back = dead;
        try {
            Sortie sortie = outWithAKill(h, dead);
            dead.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            BlockPos died = dead.getExistingData(Corpses.LEFT.get()).orElseThrow().pos().pos();
            // Carried off a block east and south, as water would; and someone took a stone.
            corpse.setPos(corpse.getX() + 1, corpse.getY(), corpse.getZ() + 1);
            corpse.search().setItem(0, new ItemStack(Items.STONE, 2));
            BlockPos lies = corpse.blockPosition();
            h.assertFalse(lies.equals(died), "the corpse did not move");
            back = respawn(dead);
            CorpseReport report = SortieTestHooks.summariesTo(dead.getUUID()).getFirst().corpse().orElseThrow();
            h.assertTrue(report.pos().pos().equals(lies) && !report.mayHaveMoved(), "the corpse found is reported at " + report.pos());
            Corpses.Left noted = back.getExistingData(Corpses.LEFT.get()).orElseThrow();
            h.assertTrue(noted.pos().pos().equals(lies) && count(noted.items(), Items.STONE) == 2, "where it was found was not noted: " + noted);

            // Logging in again once it is not there to be found: where it was last seen, and that it may have moved.
            corpse.discard();
            SortieSummary again = Debriefs.sendWaiting(back).orElseThrow();
            report = again.corpse().orElseThrow();
            h.assertTrue(report.pos().pos().equals(lies) && report.mayHaveMoved() && !report.gone(), "sent again, the corpse is " + report);
            h.assertTrue(count(again.carried(), Items.STONE) == 2, "what it held when last seen: " + again.carried());
            h.assertTrue(overTheWire(h, again).corpse().equals(again.corpse()), "over the wire the corpse came out as " + overTheWire(h, again).corpse());
            Debriefs.seen(back, sortie.id());
        } finally {
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(back);
        }
        h.succeed();
    }

    /** The summary {@code player} is sent for a death noted with a corpse (that is not there) at {@code at}. */
    private static SortieSummary noted(ServerPlayer player, GlobalPos at, long diedAt) {
        player.setData(Sorties.FALLEN, new Debriefs.Fallen(UUID.randomUUID(), 100, 0));
        player.setData(Corpses.LEFT, new Corpses.Left(UUID.randomUUID(), at, diedAt, List.of(new ItemStack(Items.STONE, 2))));
        return Debriefs.sendWaiting(player).orElseThrow();
    }

    /**
     * A death's summary is kept until the client says it showed that sortie's: it goes again each time the player logs
     * in (here as the login does), not while they lie dead, and no more once shown. A death puts away one never shown.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aDeathsSummaryWaitsUntilShown(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SortieTestHooks.showsSummaries(dead);
        ServerPlayer back = dead, again = dead, last = dead;
        try {
            Sortie sortie = outWithAKill(h, dead);
            dead.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
            h.assertTrue(die(dead) != null, "no corpse");
            h.assertTrue(Debriefs.sendWaiting(dead).isEmpty(), "a summary went to a dead player");
            back = respawn(dead);
            h.assertTrue(SortieTestHooks.summariesTo(dead.getUUID()).size() == 1, "the respawn sent " + SortieTestHooks.summariesTo(dead.getUUID()));
            h.assertTrue(back.hasData(Sorties.FALLEN) && back.hasData(Corpses.LEFT), "the notes went before the client said it showed the summary");
            Debriefs.seen(back, UUID.randomUUID());
            h.assertTrue(back.hasData(Sorties.FALLEN) && back.hasData(Corpses.LEFT), "word of another sortie's summary took the notes");
            Optional<SortieSummary> resent = Debriefs.sendWaiting(back);
            h.assertTrue(resent.map(r -> r.sortie().equals(sortie.id()) && r.outcome() == Outcome.DIED).orElse(false)
                    && SortieTestHooks.summariesTo(dead.getUUID()).size() == 2, "logging in again sent " + resent);
            Debriefs.seen(back, sortie.id());
            h.assertFalse(back.hasData(Sorties.FALLEN) || back.hasData(Corpses.LEFT), "the notes stayed after the client showed the summary");
            h.assertTrue(Debriefs.sendWaiting(back).isEmpty() && SortieTestHooks.summariesTo(dead.getUUID()).size() == 2, "a summary shown went again");

            // Out again and dead again: that summary is never shown, and dying off any sortie after puts it away.
            outWithAKill(h, back);
            back.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
            h.assertTrue(die(back) != null, "no corpse the second time");
            again = respawn(back);
            h.assertTrue(again.hasData(Sorties.FALLEN) && SortieTestHooks.summariesTo(dead.getUUID()).size() == 3, "the second death's summary");
            again.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
            h.assertTrue(die(again) != null, "no corpse the third time");
            h.assertFalse(again.hasData(Sorties.FALLEN), "a death off any sortie kept an older summary");
            last = respawn(again);
            h.assertTrue(SortieTestHooks.summariesTo(dead.getUUID()).size() == 3, "a death off any sortie sent " + SortieTestHooks.summariesTo(dead.getUUID()));
            h.assertFalse(last.hasData(Sorties.FALLEN) || last.hasData(Corpses.LEFT), "notes stayed after a respawn off any sortie");
        } finally {
            for (ServerPlayer p : List.of(dead, back, again, last)) RaidTestPlayers.leave(p);
        }
        h.succeed();
    }
}
