package dev.apoc.trade.gametest;

import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionPoint;
import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.commission.FieldWork;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.senryou.SenryouBlocks;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Commissions bound to a building: found where the world has one, only under the ark, and done in its rooms. The building
 * is 千两屋's truck as a structure of the world, {@code apoc_trade:gametest/truck}: not built, only noted in a chunk as one
 * generated there would be. The ark is one for all, so each test is a batch of its own.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class CommissionPlaceTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation DIGGERS = ApocTrade.id("gametest/diggers"), TRUCK = ApocTrade.id("gametest/truck");

    private static ResourceLocation id(String name) {
        return ApocTrade.id("gametest/" + name);
    }

    private static Place place() {
        return Place.LOADER.get(TRUCK).orElseThrow();
    }

    /** A truck as the world would generate one in the chunk of {@code at}, by the roll of {@code seed}: which way it is turned. */
    private static StructureStart truck(ServerLevel level, BlockPos at, long seed) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(TRUCK);
        var chunks = level.getChunkSource();
        StructureStart start = structure.generate(level.registryAccess(), chunks.getGenerator(), chunks.getGenerator().getBiomeSource(), chunks.randomState(),
                level.getStructureManager(), seed, new ChunkPos(at), 0, level, biome -> true);
        if (!start.isValid()) throw new IllegalStateException("no truck came of it");
        return start;
    }

    /** One that is not turned: all of it in the test's own chunk, where entities tick. */
    private static StructureStart straight(ServerLevel level, BlockPos at) {
        for (long seed = 0; ; seed++) {
            StructureStart start = truck(level, at, seed);
            if (start.getPieces().getFirst().getRotation() == Rotation.NONE) return start;
        }
    }

    /** Notes {@code start} in its chunk, or with null that nothing starts there any more, and has the chunk looked at as on loading. */
    private static void note(ServerLevel level, BlockPos at, StructureStart start) {
        LevelChunk chunk = level.getChunkAt(at);
        chunk.setAllStarts(start == null ? Map.of() : Map.of(start.getStructure(), start));
        Places.loaded(level, chunk);
        Places.forget();
    }

    private static void moor(GameTestHelper h, BlockPos at, int reach) {
        TestArk.moor(at == null ? null : GlobalPos.of(h.getLevel().dimension(), at), reach);
    }

    private static boolean offers(ServerPlayer player, String name) {
        return Commissions.offered(player, DIGGERS).contains(id(name));
    }

    private static boolean act(ServerPlayer player, String name) {
        return Commissions.act(player, DIGGERS, id(name)).success();
    }

    private static int progress(ServerPlayer player, String name) {
        return Commissions.progress(player, id(name), Commission.LOADER.get(id(name)).orElseThrow(), 0);
    }

    private static void moveTo(ServerPlayer player, BlockPos at) {
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    /** What {@code player} is told of where they are sent: the key of the line. */
    private static String where(ServerPlayer player, String name) {
        return CommissionView.build(player, DIGGERS).stream().filter(v -> v.id().equals(id(name))).findFirst().flatMap(CommissionView::where)
                .map(c -> ((TranslatableContents) c.getContents()).getKey()).orElse("nothing");
    }

    /** Whichever way the building is turned, a spot is where the template has it: here on the shop's cat. */
    @GameTest(template = EMPTY, batch = "commission_turns")
    public static void spotsTurnWithTheBuilding(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        StructureTemplate template = level.getStructureManager().get(ApocTrade.id("senryou_ya")).orElseThrow();
        Set<Rotation> seen = EnumSet.noneOf(Rotation.class);
        for (long seed = 0; seed < 200 && seen.size() < 4; seed++) {
            StructureStart start = truck(level, at, seed);
            PoolElementStructurePiece piece = (PoolElementStructurePiece) start.getPieces().getFirst();
            if (!seen.add(piece.getRotation())) continue;
            BlockPos cat = template.filterBlocks(piece.getPosition(), new StructurePlaceSettings().setRotation(piece.getRotation()), SenryouBlocks.MANEKI_NEKO.get()).getFirst().pos();
            Site site = Places.site(level.dimension(), TRUCK, start);
            Place.Spot counter = place().spots().get("counter");
            BlockPos point = site.at(place(), counter.middle());
            h.assertTrue(point.equals(cat), piece.getRotation() + ": the counter is at " + point + ", the cat on it at " + cat);
            h.assertTrue(site.box(place(), counter).isInside(cat) && site.box().isInside(cat), piece.getRotation() + ": the cat is not in the spot");
            BoundingBox floor = site.box(place(), place().spots().get("floor"));
            h.assertTrue(floor.minX() == site.box().minX() && floor.maxX() == site.box().maxX() && floor.minZ() == site.box().minZ() && floor.maxZ() == site.box().maxZ(),
                    piece.getRotation() + ": the floor is " + floor + " of " + site.box());
        }
        h.assertTrue(seen.size() == 4, "only turned " + seen);
        h.succeed();
    }

    /** Offered only while there is one under the ark; one taken on is for the one that was there, wherever the ark goes. */
    @GameTest(template = EMPTY, batch = "commission_under_ark")
    public static void onlyWhatIsUnderTheArk(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO), far = at.offset(4000, 0, 0);
        ServerPlayer player = TestPlayers.join(h);
        try {
            moor(h, at, 64);
            h.assertFalse(offers(player, "truck_visit"), "offered with no truck anywhere");
            StructureStart start = truck(level, at, 1);
            note(level, at, start);
            h.assertTrue(offers(player, "truck_visit"), "not offered with a truck under the ark: " + Places.all(level.getServer(), place()));
            moor(h, null, 0);
            h.assertFalse(offers(player, "truck_visit"), "offered without an ark");
            moor(h, far, 64);
            h.assertFalse(offers(player, "truck_visit") || Commissions.take(player, id("truck_visit"), Commission.LOADER.get(id("truck_visit")).orElseThrow()).success(),
                    "offered though the ark is elsewhere");
            moor(h, at, 64);
            h.assertTrue(where(player, "truck_visit").equals("apoc_trade.place.from_you") || where(player, "truck_visit").equals("apoc_trade.place.inside"), "told " + where(player, "truck_visit"));
            h.assertTrue(act(player, "truck_visit"), "could not take it on");
            Site site = Commissions.site(player, id("truck_visit")).orElseThrow();
            h.assertTrue(site.equals(Places.site(level.dimension(), TRUCK, start)), "sent to " + site);
            moor(h, far, 64);
            h.assertTrue(offers(player, "truck_visit") && where(player, "truck_visit").equals("apoc_trade.place.away"), "with the ark gone: " + where(player, "truck_visit"));
            note(level, at, null);
            moor(h, at, 64);
            h.assertFalse(offers(player, "truck_kill"), "offered though the truck is gone");
            h.assertTrue(Commissions.site(player, id("truck_visit")).orElseThrow().equals(site), "sent elsewhere since");
        } finally {
            note(level, at, null);
            moor(h, null, 0);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A pool that goes with the map draws anew when the ark moors elsewhere, and what was taken on stays. */
    @GameTest(template = EMPTY, batch = "commission_map_pool")
    public static void aNewMapIsANewDraw(GameTestHelper h) {
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ResourceLocation scouts = id("scouts"), one = id("for_the_map");
        ServerPlayer player = TestPlayers.join(h);
        try {
            moor(h, at, 64);
            player.getInventory().add(new ItemStack(Items.STICK, 2));
            Commissions.act(player, scouts, one);
            h.assertTrue(Commissions.act(player, scouts, one).success() && !Commissions.offered(player, scouts).contains(one), "still offered, done as it is");
            moor(h, at.offset(1000, 0, 0), 64);
            h.assertTrue(Commissions.offered(player, scouts).contains(one), "not drawn anew");
            Commissions.act(player, scouts, one);
            moor(h, at, 64);
            h.assertTrue(Commissions.accepted(player, one), "what was taken on went with the draw");
        } finally {
            moor(h, null, 0);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Going there, and killing there: in the room, or anywhere in the building, and nowhere else. */
    @GameTest(template = EMPTY, batch = "commission_there")
    public static void thereIsWhereItIsDone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = TestPlayers.join(h);
        try {
            moor(h, at, 64);
            note(level, at, truck(level, at, 1));
            act(player, "truck_visit");
            act(player, "truck_kill");
            Site site = Commissions.site(player, id("truck_kill")).orElseThrow();
            BlockPos in = site.at(place(), place().spots().get("floor").middle()), up = in.above(3), out = in.offset(0, 0, 20);
            moveTo(player, out);
            FieldWork.look(player);
            moveTo(player, up);
            FieldWork.look(player);
            h.assertTrue(progress(player, "truck_visit") == 0, "been there without going there");
            moveTo(player, in);
            FieldWork.look(player);
            h.assertTrue(progress(player, "truck_visit") == 1 && act(player, "truck_visit"), "went there for nothing");
            for (BlockPos where : List.of(out, in, up)) {
                Pig pig = h.spawn(EntityType.PIG, 1, 1, 1);
                pig.moveTo(where.getX() + 0.5, where.getY(), where.getZ() + 0.5);
                pig.hurt(level.damageSources().playerAttack(player), 1000);
                pig.discard();
            }
            h.assertTrue(progress(player, "truck_kill") == 2, "one died outside, two in it: " + progress(player, "truck_kill"));
        } finally {
            note(level, at, null);
            moor(h, null, 0);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Work at a spot: only for whose commission it is, with what it uses, and only by staying; then it is done and the things are gone. */
    @GameTest(template = EMPTY, batch = "commission_work", timeoutTicks = 200)
    public static void workTakesStayingThere(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = TestPlayers.join(h), other = TestPlayers.join(h);
        moor(h, at, 64);
        note(level, at, straight(level, at));
        act(player, "truck_work");
        Site site = Commissions.site(player, id("truck_work")).orElseThrow();
        BlockPos counter = site.at(place(), place().spots().get("counter").middle());
        moveTo(player, counter);
        moveTo(other, counter);
        FieldWork.look(player);
        FieldWork.look(other);
        List<CommissionPoint> points = FieldWork.points(player);
        h.assertTrue(points.size() == 1 && points.getFirst().blockPosition().equals(counter), "at " + counter + " there are " + points);
        CommissionPoint point = points.getFirst();
        h.assertTrue(point.broadcastToPlayer(player) && !point.broadcastToPlayer(other), "it is there for the wrong ones");
        point.interact(other, InteractionHand.MAIN_HAND);
        point.interact(player, InteractionHand.MAIN_HAND);
        // Neither player is ticked by the server: nothing is behind them.
        h.onEachTick(() -> {
            if (player.hasDisconnected()) return;
            FieldWork.tick(player);
            FieldWork.tick(other);
            FieldWork.look(player);
        });
        h.runAfterDelay(30, () -> {
            h.assertTrue(progress(player, "truck_work") == 0, "marked without the torches");
            player.getInventory().add(new ItemStack(Items.TORCH, 5));
            point.interact(player, InteractionHand.MAIN_HAND);
        });
        h.runAfterDelay(40, () -> moveTo(player, counter.offset(6, 0, 0)));
        h.runAfterDelay(70, () -> {
            h.assertTrue(progress(player, "truck_work") == 0 && player.getInventory().countItem(Items.TORCH) == 5, "marked from six blocks off");
            moveTo(player, counter);
            point.interact(player, InteractionHand.MAIN_HAND);
        });
        h.runAfterDelay(80, () -> h.assertTrue(progress(player, "truck_work") == 0, "done in half the time"));
        h.runAfterDelay(100, () -> {
            try {
                h.assertTrue(progress(player, "truck_work") == 1, "not marked after its second");
                h.assertTrue(player.getInventory().countItem(Items.TORCH) == 3, "two torches of five were to go: " + player.getInventory().countItem(Items.TORCH));
                h.assertTrue(FieldWork.points(player).isEmpty(), "it is still there for one who is done");
                h.assertTrue(act(player, "truck_work"), "could not hand it in");
            } finally {
                note(level, at, null);
                moor(h, null, 0);
                TestPlayers.leave(player);
                TestPlayers.leave(other);
            }
        });
        h.runAfterDelay(140, () -> {
            h.assertTrue(point.isRemoved(), "it stays though nobody wants it");
            h.succeed();
        });
    }

    /** What lies at a spot is taken once, lies there again for one who lost it, and goes to the merchant. */
    @GameTest(template = EMPTY, batch = "commission_fetch")
    public static void whatLiesThereIsBroughtBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = TestPlayers.join(h);
        try {
            moor(h, at, 64);
            note(level, at, truck(level, at, 1));
            act(player, "truck_fetch");
            Site site = Commissions.site(player, id("truck_fetch")).orElseThrow();
            moveTo(player, site.at(place(), place().spots().get("floor").middle()));
            FieldWork.look(player);
            CommissionPoint point = FieldWork.points(player).getFirst();
            h.assertFalse(act(player, "truck_fetch"), "handed in with nothing in hand");
            point.interact(player, InteractionHand.MAIN_HAND);
            ItemStack ledger = player.getInventory().getItem(0).copy();
            h.assertTrue(ledger.getHoverName().getString().equals("Test ledger") && ledger.getCount() == 1, "took " + ledger);
            FieldWork.look(player);
            h.assertTrue(FieldWork.points(player).isEmpty(), "there is another for one who has it");
            player.getInventory().clearContent();
            FieldWork.look(player);
            h.assertTrue(FieldWork.points(player).size() == 1, "none for one who lost it");
            player.getInventory().add(ledger);
            h.assertTrue(act(player, "truck_fetch") && Commissions.done(player, id("truck_fetch")) && player.getInventory().isEmpty(), "it was not taken");
        } finally {
            note(level, at, null);
            moor(h, null, 0);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What was fetched is good for the errand it was fetched on: not for the next, and not for somebody else's. */
    @GameTest(template = EMPTY, batch = "commission_spare")
    public static void aSpareIsOfNoUse(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = TestPlayers.join(h), mate = TestPlayers.join(h);
        try {
            moor(h, at, 64);
            note(level, at, truck(level, at, 1));
            act(player, "truck_fetch");
            act(mate, "truck_fetch");
            moveTo(player, Commissions.site(player, id("truck_fetch")).orElseThrow().at(place(), place().spots().get("floor").middle()));
            FieldWork.look(player);
            FieldWork.points(player).getFirst().interact(player, InteractionHand.MAIN_HAND);
            ItemStack spare = player.getInventory().getItem(0).copy();
            mate.getInventory().add(spare.copy());
            h.assertFalse(act(mate, "truck_fetch"), "a mate handed in what another had fetched");
            Commissions.giveUp(player, id("truck_fetch"));
            act(player, "truck_fetch");
            h.assertFalse(act(player, "truck_fetch"), "handed in what was fetched the time before");
            FieldWork.look(player);
            h.assertTrue(FieldWork.points(player).size() == 1, "nothing lies there for one with an old one in the pocket");
        } finally {
            note(level, at, null);
            moor(h, null, 0);
            TestPlayers.leave(player);
            TestPlayers.leave(mate);
        }
        h.succeed();
    }

    /** What a thing is to be fetched under is asked as it is taken, not again at the merchant's. The time is put back within the tick. */
    @GameTest(template = EMPTY, batch = "commission_fetch_night")
    public static void fetchedByNightHandedInByDay(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = TestPlayers.join(h);
        long before = level.getDayTime();
        try {
            moor(h, at, 64);
            note(level, at, truck(level, at, 1));
            act(player, "truck_fetch_at_night");
            moveTo(player, Commissions.site(player, id("truck_fetch_at_night")).orElseThrow().at(place(), place().spots().get("floor").middle()));
            level.setDayTime(6000);
            FieldWork.look(player);
            FieldWork.points(player).getFirst().interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getInventory().isEmpty(), "taken at noon");
            level.setDayTime(18000);
            FieldWork.points(player).getFirst().interact(player, InteractionHand.MAIN_HAND);
            level.setDayTime(6000);
            h.assertTrue(act(player, "truck_fetch_at_night"), "taken at midnight, not to be handed in at noon");
        } finally {
            level.setDayTime(before);
            note(level, at, null);
            moor(h, null, 0);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A building that begins in a chunk that has not loaded is found by a chunk it reaches into. */
    @GameTest(template = EMPTY, batch = "commission_edge", timeoutTicks = 100)
    public static void whatReachesInIsNotedToo(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO), beside = at.offset(16, 0, 0);
        StructureStart start = truck(level, at, 1);
        LevelChunk its = level.getChunkAt(at), other = level.getChunkAt(beside);
        moor(h, at, 64);
        // Its own chunk is not looked at as if it had loaded: only the one beside it.
        its.setAllStarts(Map.of(start.getStructure(), start));
        other.addReferenceForStructure(start.getStructure(), its.getPos().toLong());
        Places.loaded(level, other);
        h.runAfterDelay(20, () -> {
            try {
                Places.forget();
                h.assertTrue(Places.all(level.getServer(), place()).equals(List.of(Places.site(level.dimension(), TRUCK, start))), "found " + Places.all(level.getServer(), place()));
            } finally {
                other.setAllReferences(Map.of());
                note(level, at, null);
                moor(h, null, 0);
            }
            h.succeed();
        });
    }

    /** A town's buildings, whichever way they face, and those that change place, which may be gone by the time one gets there. */
    @GameTest(template = EMPTY, batch = "commission_towns", timeoutTicks = 100)
    public static void townsAndWhatMovesToo(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(at);
        ServerPlayer player = TestPlayers.join(h);
        if (TownQuery.get() instanceof TestGround) TestGround.LOTS.put(chunk, new TownQuery.Building(ResourceLocation.parse("gametest:house_east"), chunk, 2, 1));
        BoundingBox box = BoundingBox.fromCorners(at.above(5), at.offset(3, 8, 3));
        ResourceLocation shop = ResourceLocation.parse("gametest:shop");
        TestGround.MOVING = List.of(new MovingStructures.Standing(shop, box, "one"));
        moor(h, at, 64);
        h.assertFalse(offers(player, "house_visit"), "a house nobody has noted");
        // As if a chunk loaded now, the eastern one of the two the house is on: its north-western one may be out of what is made.
        Places.of(level).lookAgain(new ChunkPos(chunk.x + 1, chunk.z));
        h.assertTrue(offers(player, "shop_visit") && act(player, "shop_visit"), "the shop is not offered");
        h.runAfterDelay(20, () -> {
            try {
                Places.forget();
                h.assertTrue(offers(player, "house_visit") && act(player, "house_visit"), "the house is not offered");
                moveTo(player, at.above(40));
                FieldWork.look(player);
                h.assertTrue(progress(player, "house_visit") == 1, "on its roof is not in it");
                h.assertTrue(progress(player, "shop_visit") == 0, "over the shop is not in it");
                TestGround.MOVING = List.of(new MovingStructures.Standing(shop, box.moved(20, 0, 0), "two"));
                Places.forget();
                h.assertTrue(where(player, "shop_visit").equals("apoc_trade.place.gone"), "the shop has moved: " + where(player, "shop_visit"));
                moveTo(player, at.above(5));
                FieldWork.look(player);
                h.assertTrue(progress(player, "shop_visit") == 1, "where it stood is where they were sent");
            } finally {
                TestGround.MOVING = List.of();
                TestGround.LOTS.clear();
                Places.of(level).lookAgain(chunk);
                moor(h, null, 0);
                TestPlayers.leave(player);
            }
            h.succeed();
        });
    }
}
