package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.travel.Companions;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.TravelPermit;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Companions coming along ({@link Companions}), with vanilla tamed wolves and a cow on a lead. In batch
 * {@value TravelGateTests#ARK} the nether stands in for the ark, so going there is coming aboard. Each test's player
 * travels with a permit (as a pod, an extraction or the beacon gives) unless it says otherwise; each test finds its own
 * animals by owner or lead, since several arrive at the same spot.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class CompanionTests {
    private static final String ROOM = "gametest/room";
    /** Where travellers arrive, on a stone platform in open air (above the nether's roof). */
    private static final Vec3 ARRIVE = new Vec3(8.5, 200, 8.5);
    private static final Vec3 PLAYER = new Vec3(3.5, 1, 3.5);

    private CompanionTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(PLAYER);
        player.teleportTo(at.x, at.y, at.z);
        return player;
    }

    private static Wolf tamedWolf(GameTestHelper h, ServerPlayer owner, Vec3 at) {
        Wolf wolf = h.spawn(EntityType.WOLF, at);
        wolf.tame(owner);
        wolf.setOrderedToSit(false);
        return wolf;
    }

    /** Sends {@code player} to {@code to}, with a permit if {@code permit}. */
    private static void travel(GameTestHelper h, ServerPlayer player, ResourceKey<Level> to, boolean permit) {
        ServerLevel there = h.getLevel().getServer().getLevel(to);
        BlockPos floor = BlockPos.containing(ARRIVE).below();
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-2, 0, -2), floor.offset(2, 0, 2))) {
            there.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
            there.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
            there.setBlock(p.above(2), Blocks.AIR.defaultBlockState(), 3);
        }
        if (permit) TravelPermit.grant(player, to, 100, ApocArk.id("gametest"));
        player.teleportTo(there, ARRIVE.x, ARRIVE.y, ARRIVE.z, Set.of(), 0, 0);
        h.assertTrue(player.level() == there, "the player did not get to " + to.location());
    }

    private static <T extends Entity> List<T> near(ServerPlayer player, Class<T> type, java.util.function.Predicate<T> which) {
        return player.level().getEntitiesOfClass(type, new AABB(player.blockPosition()).inflate(4), which);
    }

    private static List<Wolf> wolvesOf(ServerPlayer player) {
        return near(player, Wolf.class, w -> player.getUUID().equals(w.getOwnerUUID()));
    }

    /** Once the arrival is loaded ({@link #settled}): {@code player} still has no wolf with them. */
    private static void noWolfArrives(GameTestHelper h, ServerPlayer player, String what) {
        h.startSequence()
                .thenIdle(SETTLE)
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(settled(player), "where the player arrived is not loaded for entities yet")))
                .thenExecute(() -> h.assertTrue(wolvesOf(player).isEmpty(), what))
                .thenSucceed();
    }

    /**
     * An entity copied to another dimension is visible there only once its chunk is loaded for entities, a few ticks
     * after the player arrives, on other threads; checks of what came along wait this long at least, and then till the
     * chunks round the player are loaded for entities ({@link #settled}): the GameTest server does not wait between
     * ticks, and on a busy machine 20 ticks were too few once.
     */
    private static final int SETTLE = 20;
    /** How long a test may wait for the arrival: with a rest of 5 ms a tick ({@link Waits#eachTick}), two seconds at least. */
    private static final int ARRIVING = 400;

    /** Whether the chunks {@link #near} looks into round {@code player} are loaded, their entities too. */
    private static boolean settled(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        AABB box = new AABB(player.blockPosition()).inflate(4);
        for (int x = Mth.floor(box.minX) >> 4; x <= Mth.floor(box.maxX) >> 4; x++) {
            for (int z = Mth.floor(box.minZ) >> 4; z <= Mth.floor(box.maxZ) >> 4; z++) {
                if (!level.hasChunk(x, z) || !level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void followingCompanionComesAlong(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        SpawnOrigin.mark(wolf, SpawnOrigin.of(SpawnOrigin.Kind.PLAYER, ApocArk.id("gametest"), player.getUUID()));
        travel(h, player, Level.NETHER, true);
        h.assertTrue(wolf.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION, "the wolf did not leave with its owner");
        // No extraction: apoc-medical is told nothing of it.
        h.assertTrue(StandInMedical.EXTRACTED.stream().noneMatch(e -> e.who().getUUID().equals(wolf.getUUID())), "told of a trip that is no extraction");
        h.succeedWhen(Waits.eachTick(() -> {
            List<Wolf> there = wolvesOf(player);
            h.assertTrue(there.size() == 1, "the owner has " + there.size() + " wolves with them, not 1");
            Wolf copy = there.get(0);
            h.assertTrue(copy.isTame() && !copy.isOrderedToSit(), "the wolf arrived untamed or sitting");
            h.assertTrue(SpawnOrigin.get(copy).kind() == SpawnOrigin.Kind.PLAYER, "the wolf lost its attachment on the way");
            h.assertFalse(TravelPermit.holds(copy, Level.NETHER), "the wolf's permit outlived the trip");
            copy.discard();
        }));
    }

    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void sittingCompanionStays(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        wolf.setOrderedToSit(true);
        travel(h, player, Level.NETHER, true);
        h.assertFalse(wolf.isRemoved(), "a wolf told to sit went along");
        h.assertFalse(TestPlayers.has(player, ArkMilestones.COMPANION), "a milestone for bringing nobody");
        noWolfArrives(h, player, "a wolf told to sit arrived with its owner");
    }

    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void farCompanionStays(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(3.5, 1, 3.5 + 9));
        travel(h, player, Level.NETHER, true);
        h.assertFalse(wolf.isRemoved(), "a wolf 9 blocks away went along");
        noWolfArrives(h, player, "a wolf 9 blocks away arrived with its owner");
    }

    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void onlyTheNearestCompanionComes(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf near = tamedWolf(h, player, new Vec3(4.5, 1, 3.5));
        Wolf far = tamedWolf(h, player, new Vec3(1.5, 1, 1.5));
        travel(h, player, Level.NETHER, true);
        h.assertTrue(near.isRemoved() && !far.isRemoved(), "not just the nearest wolf went along");
        h.startSequence()
                .thenIdle(SETTLE)
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(settled(player), "where the player arrived is not loaded for entities yet")))
                .thenExecute(() -> {
                    List<Wolf> there = wolvesOf(player);
                    h.assertTrue(there.size() == 1, "the owner has " + there.size() + " wolves with them, not 1");
                    there.forEach(Entity::discard);
                })
                .thenSucceed();
    }

    /**
     * Extracting (lib {@code SortieEvent.Extract} for him that tick), the companion who comes along has extracted too:
     * apoc-medical is told of her once she has arrived (lib 1.31.0 {@code MedicalApi#extracted}: no lethal wound, no
     * bleeding, one down brought round), down or not. On a trip that is no extraction it is told nothing.
     */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void aCompanionExtractingWithHimHasExtractedToo(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        StandInMedical.down(wolf, true);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.SortieEvent.Extract(player, java.util.UUID.randomUUID(), ApocArk.id("gametest")));
        travel(h, player, Level.NETHER, true);
        h.assertTrue(wolf.isRemoved(), "the wolf did not leave with its owner");
        // Down, it lands in the infirmary if the ark has one placed, else beside him: found by whom apoc-medical was told of.
        List<StandInMedical.Extracted> told = StandInMedical.EXTRACTED.stream().filter(e -> e.who().getUUID().equals(wolf.getUUID())).toList();
        h.assertTrue(told.size() == 1 && told.getFirst().wasDown() && told.getFirst().who().level() != h.getLevel(), "told of " + told);
        StandInMedical.EXTRACTED.removeAll(told);
        told.getFirst().who().discard();
        h.succeed();
    }

    /**
     * One carried on a shoulder (riding a player), his own or another's, is not his follower: going through, he does not
     * pull her off the other's shoulder.
     */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void oneCarriedIsNoFollower(GameTestHelper h) {
        ServerPlayer player = player(h), other = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(4.5, 1, 3.5));
        h.assertTrue(wolf.startRiding(other, true), "the wolf could not ride the other player");
        h.assertTrue(Companions.follower(player).isEmpty(), "one another carries is his follower");
        travel(h, player, Level.NETHER, true);
        h.assertTrue(!wolf.isRemoved() && wolf.getVehicle() == other, "he pulled the one another carried off her shoulder");
        wolf.stopRiding();
        wolf.discard();
        h.succeed();
    }

    /** Somebody else's companion, or a stray, does not come. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void othersCompanionsStay(GameTestHelper h) {
        ServerPlayer player = player(h);
        ServerPlayer other = h.makeMockServerPlayerInLevel();
        Wolf theirs = tamedWolf(h, other, new Vec3(4.5, 1, 3.5));
        Wolf stray = h.spawn(EntityType.WOLF, new Vec3(2.5, 1, 3.5));
        travel(h, player, Level.NETHER, true);
        h.assertFalse(theirs.isRemoved() || stray.isRemoved(), "another player's wolf or a wild one went along");
        h.succeed();
    }

    /** Without a permit (an operator's /tp, a portal) nobody comes along. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void noPermitNoCompanion(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        travel(h, player, Level.END, false);
        h.assertFalse(wolf.isRemoved(), "a wolf went along on a trip without a permit");
        noWolfArrives(h, player, "a wolf arrived on a trip without a permit");
    }

    /** Coming aboard, an animal on the lead comes too, and is still on it. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void leashedAnimalComesAboard(GameTestHelper h) {
        ServerPlayer player = player(h);
        Cow cow = h.spawn(EntityType.COW, new Vec3(5.5, 1, 5.5));
        cow.setLeashedTo(player, true);
        travel(h, player, Level.NETHER, true);
        h.assertTrue(cow.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION, "the cow on the lead stayed behind");
        h.succeedWhen(Waits.eachTick(() -> {
            List<Cow> there = near(player, Cow.class, c -> c.getLeashHolder() == player);
            h.assertTrue(there.size() == 1, "no cow on the player's lead aboard");
            h.assertTrue(TestPlayers.has(player, ArkMilestones.COMPANION), "no milestone for bringing it");
            there.get(0).discard();
        }));
    }

    /** A companion and a lead at once: both come aboard. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void companionAndLeashedAnimalBothComeAboard(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(4.5, 1, 3.5));
        Cow cow = h.spawn(EntityType.COW, new Vec3(5.5, 1, 5.5));
        cow.setLeashedTo(player, true);
        travel(h, player, Level.NETHER, true);
        h.assertTrue(wolf.isRemoved() && cow.isRemoved(), "the wolf and the cow did not both come aboard");
        h.succeedWhen(Waits.eachTick(() -> {
            List<Wolf> wolves = wolvesOf(player);
            List<Cow> cows = near(player, Cow.class, c -> c.getLeashHolder() == player);
            h.assertTrue(wolves.size() == 1 && cows.size() == 1, "the wolf and the cow are not both with the player aboard");
            wolves.forEach(Entity::discard);
            cows.forEach(Entity::discard);
        }));
    }

    /** Leaving the ark (a pod going down), or going anywhere but aboard, the lead is not followed. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void leashedAnimalStaysOffTheArk(GameTestHelper h) {
        ServerPlayer player = player(h);
        Cow cow = h.spawn(EntityType.COW, new Vec3(5.5, 1, 5.5));
        cow.setLeashedTo(player, true);
        travel(h, player, Level.END, true);
        h.assertFalse(cow.isRemoved(), "a cow on the lead went along somewhere other than aboard");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void followerIsTheNearestOwnedCompanion(GameTestHelper h) {
        ServerPlayer player = player(h);
        h.assertTrue(Companions.follower(player).isEmpty(), "a player with no companions has a follower");
        Wolf far = tamedWolf(h, player, new Vec3(1.5, 1, 1.5));
        Wolf wolf = tamedWolf(h, player, new Vec3(4.5, 1, 3.5));
        h.assertTrue(Companions.follower(player).orElse(null) == wolf, "the nearer of two tamed wolves is not the follower");
        BlockPos home = wolf.blockPosition();
        wolf.restrictTo(home, 4);
        h.assertTrue(Companions.follower(player).orElse(null) == far, "a wolf kept to a home area counts as following");
        far.restrictTo(far.blockPosition(), 4);
        h.assertTrue(Companions.follower(player).isEmpty(), "a wolf kept to a home area counts as following");
        // On the lead it follows, though vanilla keeps a leashed mob to an area round its holder.
        wolf.setLeashedTo(player, true);
        h.assertTrue(Companions.follower(player).orElse(null) == wolf, "a wolf on its owner's lead does not count as following");
        h.succeed();
    }

    /**
     * A companion off duty (lib 1.25.0: her owner's choice on the integrated screen) is not following him, even close by
     * and on his lead; back on duty, she is again.
     */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void anOffDutyCompanionIsNoFollower(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(4.5, 1, 3.5));
        try {
            StandInDuty.offDuty(wolf, true);
            h.assertTrue(Companions.follower(player).isEmpty(), "a wolf off duty counts as following");
            wolf.setLeashedTo(player, true);
            h.assertTrue(Companions.follower(player).isEmpty(), "a wolf off duty on its owner's lead counts as following");
            StandInDuty.offDuty(wolf, false);
            h.assertTrue(Companions.follower(player).orElse(null) == wolf, "back on duty, the wolf does not count as following");
        } finally {
            StandInDuty.offDuty(wolf, false);
        }
        h.succeed();
    }

    /** One off duty stays where she is when her owner goes aboard. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void anOffDutyCompanionStays(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        StandInDuty.offDuty(wolf, true);
        travel(h, player, Level.NETHER, true);
        h.assertFalse(wolf.isRemoved(), "a wolf off duty went along");
        StandInDuty.offDuty(wolf, false);
        noWolfArrives(h, player, "a wolf off duty arrived with its owner");
    }

    /** The companion comes as it was: its name and its armour. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void companionKeepsItsNameAndArmour(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        wolf.setCustomName(Component.literal("Rex"));
        wolf.setBodyArmorItem(new ItemStack(Items.WOLF_ARMOR));
        travel(h, player, Level.NETHER, true);
        h.succeedWhen(Waits.eachTick(() -> {
            List<Wolf> there = wolvesOf(player);
            h.assertTrue(there.size() == 1, "the owner has " + there.size() + " wolves with them, not 1");
            Wolf copy = there.get(0);
            h.assertTrue(copy.getCustomName() != null && copy.getCustomName().getString().equals("Rex"), "the wolf lost its name on the way");
            h.assertTrue(copy.getBodyArmorItem().is(Items.WOLF_ARMOR), "the wolf lost its armour on the way");
            copy.discard();
        }));
    }

    /** A companion sitting in a boat comes along on its own; the boat stays. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void companionInABoatComesWithoutIt(GameTestHelper h) {
        ServerPlayer player = player(h);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(5.5, 1, 3.5));
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        h.assertTrue(wolf.startRiding(boat, true), "the wolf did not get into the boat");
        travel(h, player, Level.NETHER, true);
        h.assertTrue(wolf.isRemoved() && !boat.isRemoved(), "the wolf did not leave the boat behind");
        h.succeedWhen(Waits.eachTick(() -> {
            List<Wolf> there = wolvesOf(player);
            h.assertTrue(there.size() == 1 && !there.get(0).isPassenger(), "the wolf did not arrive on its own");
            there.get(0).discard();
        }));
    }

    /** A companion on its owner's lead comes along, still on the lead. */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void companionOnTheLeadComesAlong(GameTestHelper h) {
        ServerPlayer player = player(h);
        Wolf wolf = tamedWolf(h, player, new Vec3(5.5, 1, 3.5));
        wolf.setLeashedTo(player, true);
        wolf.restrictTo(player.blockPosition(), 5);
        travel(h, player, Level.NETHER, true);
        h.assertTrue(wolf.isRemoved(), "a wolf on its owner's lead stayed behind");
        h.succeedWhen(Waits.eachTick(() -> {
            List<Wolf> there = wolvesOf(player);
            h.assertTrue(there.size() == 1 && there.get(0).getLeashHolder() == player, "the wolf did not arrive on the lead");
            there.get(0).discard();
        }));
    }

    /**
     * Only livestock comes aboard on a lead: not a boat (it could carry a chest of goods past the extraction rules), not
     * another player's tamed wolf, not a donkey with a chest, not an animal outside {@code #apoc_ark:cabin_livestock}.
     */
    @GameTest(template = ROOM, batch = TravelGateTests.ARK, timeoutTicks = ARRIVING)
    public static void onlyLivestockComesAboardOnALead(GameTestHelper h) {
        ServerPlayer player = player(h);
        ServerPlayer other = h.makeMockServerPlayerInLevel();
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(1.5, 1, 1.5));
        Wolf theirs = tamedWolf(h, other, new Vec3(5.5, 1, 1.5));
        Donkey donkey = h.spawn(EntityType.DONKEY, new Vec3(1.5, 1, 5.5));
        donkey.setChest(true);
        Fox fox = h.spawn(EntityType.FOX, new Vec3(5.5, 1, 5.5));
        List<Entity> led = List.of(boat, theirs, donkey, fox);
        for (Entity e : led) ((Leashable) e).setLeashedTo(player, true);
        h.assertTrue(Companions.leashed(player).isEmpty(), "something other than livestock counts as led aboard: " + Companions.leashed(player).orElse(null));
        travel(h, player, Level.NETHER, true);
        for (Entity e : led) h.assertFalse(e.isRemoved(), e.getType().getDescriptionId() + " on the lead came aboard");
        h.succeed();
    }
}
