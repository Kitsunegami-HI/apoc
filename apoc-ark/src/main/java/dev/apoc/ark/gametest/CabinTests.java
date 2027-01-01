package dev.apoc.ark.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.CabinLiftBlock;
import dev.apoc.ark.block.CabinSkylightBlock;
import dev.apoc.ark.block.CabinWallBlock;
import dev.apoc.ark.block.CabinWallBlock.Finish;
import dev.apoc.ark.block.FacingBlock;
import dev.apoc.ark.cabin.CabinBill;
import dev.apoc.ark.cabin.BathDeck;
import dev.apoc.ark.block.BathFitting;
import dev.apoc.ark.block.Furniture;
import dev.apoc.ark.block.HomeBlock;
import dev.apoc.ark.block.Drawer;
import dev.apoc.ark.cabin.CabinDesign;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.cabin.CabinGuard;
import dev.apoc.ark.cabin.CabinLifts;
import dev.apoc.ark.cabin.CabinLayout;
import dev.apoc.ark.cabin.CabinPayloads;
import dev.apoc.ark.cabin.CabinPayloads.Act;
import dev.apoc.ark.cabin.CabinPlot;
import dev.apoc.ark.cabin.CabinRoom;
import dev.apoc.ark.cabin.CabinState;
import dev.apoc.ark.cabin.CabinTier;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.cabin.WorkshopPlans;
import dev.apoc.ark.cabin.Production;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.apoc.ark.cabin.WorkshopDrive;
import dev.apoc.ark.cabin.WorkshopMenu;
import net.minecraft.nbt.CompoundTag;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.Wallet;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The personal cabins (decision 73), in batch {@value #CABINS}. The GameTest server makes only vanilla's dimensions, so
 * {@code apoc_ark:cabins} is checked as data, and the batch stands the flat test overworld in for it, with the nether as
 * the ark and the placeholder hull on it (its cabin lift in the arrivals hall). The overworld has a sky, as the cabins
 * do, and room to spare: plots are a kilometre apart, and the GameTest server keeps its world from run to run while the
 * plots given go on being numbered, so each run the grid is put somewhere new, some twenty million blocks out, with the
 * next plot to be given at its start (the end, the other dimension to spare, has only some hundreds of blocks of empty
 * sky between its dragon and its outer islands). Players join in the overworld too, at its spawn, which is on no plot.
 * The overworld always has players and the GameTest server's forced chunks, so it never stops; batch {@value #ALONE}
 * puts one cabin in the end, where nobody is, to see it keep running. The GameTest server turns random ticks off ({@code randomTickSpeed}
 * 0); the batch puts them back to vanilla's 3, which crops catch up by. Each test has players of its own, so cabins of
 * its own; the batch's tests run side by side.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class CabinTests {
    private static final String ROOM = "gametest/room";
    static final String CABINS = "apoc_ark.cabins";
    static final String ALONE = "apoc_ark.cabins_alone";
    static final String CRASH = "apoc_ark.cabins_crash";
    /** The stand-in's grid: eight plots a row. */
    private static final int ROW = 8;
    private static final AtomicInteger NAMES = new AtomicInteger();


    private CabinTests() {}

    @BeforeBatch(batch = CABINS)
    public static void overworldIsTheCabins(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER, Level.OVERWORLD), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, ArkDimensionTests.ANCHOR, ArkDimensionTests.ANCHOR,
                ArkDimensionTests.LANDING_RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        RandomSource random = RandomSource.create();
        int x = (random.nextBoolean() ? 1 : -1) * Math.floorDiv(20_000_000 + random.nextInt(4_000_000), 16) * 16;
        int z = (random.nextBoolean() ? 1 : -1) * Math.floorDiv(20_000_000 + random.nextInt(4_000_000), 16) * 16;
        // The next plot to be given in the grid's first row: the rows this run adds stay a few kilometres from x, z.
        int next = CabinState.get(server).nextPlot();
        ArkConfig.overrideCabins(ArkConfig.Cabins.DEFAULT.in(Level.OVERWORLD, x, z - Math.floorDiv(next, ROW) * CabinPlot.PITCH, ROW));
        server.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, server);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    /**
     * The end stands in for the cabins, nobody in it: the next plot's room in the middle of its empty sky, at 0 512, away
     * from the island and its dragon, short of the outer islands.
     */
    @BeforeBatch(batch = ALONE)
    public static void endIsTheCabins(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER, Level.END), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, ArkDimensionTests.ANCHOR, ArkDimensionTests.ANCHOR,
                ArkDimensionTests.LANDING_RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        int next = CabinState.get(server).nextPlot();
        ArkConfig.overrideCabins(ArkConfig.Cabins.DEFAULT.in(Level.END, -CabinPlot.PITCH / 2, 512 - CabinPlot.PITCH / 2 - next * CabinPlot.PITCH, 1));
    }

    /** As batch {@value #CABINS}, alone: its one test notes every cabin as standing still, as a server starting does. */
    @BeforeBatch(batch = CRASH)
    public static void overworldIsTheCabinsAgain(ServerLevel level) {
        overworldIsTheCabins(level);
    }

    @AfterBatch(batch = CRASH)
    public static void afterCrash(ServerLevel level) {
        afterCabins(level);
    }

    @AfterBatch(batch = ALONE)
    public static void afterAlone(ServerLevel level) {
        ArkConfig.overrideCabins(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    @AfterBatch(batch = CABINS)
    public static void afterCabins(ServerLevel level) {
        level.getServer().getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
        Cabins.setTestWallet(null);
        ArkConfig.overrideCabins(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    // ---- Helpers.

    private static ServerLevel cabins(GameTestHelper h) {
        ServerLevel level = Cabins.level(h.getLevel().getServer());
        if (level == null) throw new IllegalStateException("no cabins' dimension");
        return level;
    }

    private static ServerLevel ark(GameTestHelper h) {
        ServerLevel ark = ArkDimension.level(h.getLevel().getServer());
        if (ark == null) throw new IllegalStateException("no ark dimension");
        return ark;
    }

    private static String name(String what) {
        return what + "-" + NAMES.incrementAndGet();
    }

    /** The cabin lift in the arrivals hall. */
    private static BlockPos hullLift(GameTestHelper h) {
        BlockPos arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow().pos();
        for (BlockPos p : BlockPos.betweenClosed(arrivals.offset(-4, 0, -4), arrivals.offset(4, 3, 4))) {
            if (ark(h).getBlockState(p).is(ArkBlocks.CABIN_LIFT.get())) return p.immutable();
        }
        throw new IllegalStateException("there is no cabin lift in the arrivals hall");
    }

    /** A new survival player aboard, standing at the arrivals hall's cabin lift. */
    private static ServerPlayer aboard(GameTestHelper h, String name) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), name, p -> {});
        ArkTravel.bringAboard(player, ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("gametest"));
        standAt(player, hullLift(h));
        return player;
    }

    /** Puts {@code player} in the lift at {@code lift}, in its level, facing the panel. */
    private static void standAt(ServerPlayer player, BlockPos lift) {
        Direction facing = player.level().getBlockState(lift).getValue(FacingBlock.FACING);
        player.teleportTo(player.serverLevel(), lift.getX() + 0.5, lift.getY() + 1.0 / 16, lift.getZ() + 0.5, Set.of(), facing.getOpposite().toYRot(), 0);
    }

    private static Optional<Component> press(ServerPlayer player, BlockPos lift, Act act) {
        return CabinLifts.act(player, CabinPayloads.CabinAction.of(lift, act));
    }

    private static Optional<Component> visit(ServerPlayer player, BlockPos lift, ServerPlayer owner) {
        return CabinLifts.act(player, new CabinPayloads.CabinAction(lift, Act.VISIT, owner.getUUID(), "", 0));
    }

    /** The grow button, as it showed {@code tier}. */
    private static Optional<Component> grow(ServerPlayer player, BlockPos lift, CabinTier tier) {
        return CabinLifts.act(player, CabinPayloads.CabinAction.upgrade(lift, tier.number()));
    }

    private static CabinState.Cabin cabin(GameTestHelper h, ServerPlayer owner) {
        return CabinState.get(h.getLevel().getServer()).of(owner.getUUID()).orElseThrow(() -> new IllegalStateException(owner.getGameProfile().getName() + " has no cabin"));
    }

    /** {@code player}, aboard, takes the lift up to their own cabin (a new T1 the first time). */
    private static CabinState.Cabin home(GameTestHelper h, ServerPlayer player) {
        Optional<Component> refused = press(player, hullLift(h), Act.HOME);
        h.assertTrue(refused.isEmpty(), "the lift did not take " + player.getGameProfile().getName() + " up: " + refused.map(Component::getString).orElse(""));
        return cabin(h, player);
    }

    private static void use(ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, player.serverLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false));
    }

    /**
     * {@code player}, standing at {@code feet}, pours a water bucket at the {@code face} of {@code target}, aiming at it as
     * a client would: buckets work by the player's own aim.
     */
    private static void pour(ServerPlayer player, Vec3 feet, BlockPos target, Direction face) {
        player.teleportTo(player.serverLevel(), feet.x, feet.y, feet.z, Set.of(), 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target).relative(face, 0.5));
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        player.gameMode.useItem(player, player.serverLevel(), bucket, InteractionHand.MAIN_HAND);
    }

    /** Whether every block of {@code plot}'s boundary at {@code tier} is there: walls and floor, the skylight, the lift. */
    private static void assertBoundary(GameTestHelper h, ServerLevel level, CabinPlot plot, CabinTier tier) {
        BoundingBox inside = plot.inside(tier), shell = plot.outside(tier);
        for (BlockPos p : BlockPos.betweenClosed(shell.minX(), shell.minY(), shell.minZ(), shell.maxX(), shell.maxY(), shell.maxZ())) {
            if (inside.isInside(p)) continue;
            BlockState s = level.getBlockState(p);
            boolean ceiling = p.getY() == shell.maxY() && p.getX() > shell.minX() && p.getX() < shell.maxX() && p.getZ() > shell.minZ() && p.getZ() < shell.maxZ();
            if (p.getZ() == shell.maxZ() && Math.abs(p.getX() - plot.centre().getX()) <= 1
                    && p.getY() >= inside.minY() && p.getY() < inside.minY() + 3) {
                boolean open = p.getY() == inside.minY()
                        ? s.is(ArkBlocks.SUITE_DETAIL.get()) && s.getValue(dev.apoc.ark.block.SuiteDetail.KIND) == dev.apoc.ark.block.SuiteDetail.SILL
                        : s.isAir();
                h.assertTrue(open, "blocked suite entrance at " + p + ": " + s);
            } else if (ceiling) {
                h.assertTrue(s.is(ArkBlocks.CABIN_SKYLIGHT.get()), "the ceiling at " + p + " is " + s);
                boolean endX = p.getX() == inside.minX() || p.getX() == inside.maxX();
                boolean endZ = p.getZ() == inside.minZ() || p.getZ() == inside.maxZ();
                var frame = s.getValue(CabinSkylightBlock.FRAME);
                h.assertTrue((frame == CabinSkylightBlock.Frame.GLASS) == !(endX || endZ), "bad skylight rim at " + p);
                h.assertTrue(s.getLightEmission(level, p) == (endX && endZ ? 12 : 0), "bad corner light at " + p);
                h.assertTrue(s.propagatesSkylightDown(level, p) && s.isCollisionShapeFullBlock(level, p), "bad glass at " + p);
                for (Direction face : Direction.Plane.HORIZONTAL) {
                    boolean wall = !inside.isInside(p.below().relative(face));
                    h.assertTrue(frame.getSerializedName().contains(face.getName()) == wall, "wrong window trim at " + p);
                }
            } else {
                h.assertTrue(s.is(ArkBlocks.CABIN_WALL.get()), "the wall or floor at " + p + " is " + s);
                Finish finish = s.getValue(CabinWallBlock.FINISH);
                boolean exposed = false;
                for (Direction face : Direction.Plane.HORIZONTAL) {
                    if (!inside.isInside(p.relative(face))) continue;
                    exposed = true;
                    h.assertTrue(s.getValue(CabinWallBlock.FACING) == face, "finish faces away from room at " + p);
                    int row = p.getY() - inside.minY();
                    if (row == 0) h.assertTrue(finish == Finish.OAK, "missing wainscot");
                    else if (row == 1) h.assertTrue(finish == Finish.RAIL, "missing cap");
                    else if (row == tier.height() - 1) h.assertTrue(finish == Finish.CORNICE, "missing cornice");
                    else h.assertTrue(finish == Finish.LINEN || finish == Finish.SPROUT, "missing linen");
                }
                if (!exposed && inside.isInside(p.above())) {
                    h.assertTrue(finish == Finish.FLOOR, "missing wood floor at " + p);
                    h.assertTrue(s.getSoundType(level, p, null) == SoundType.WOOD, "metal footsteps");
                } else if (!exposed) {
                    h.assertTrue(finish == Finish.PLATE, "paper outside the wall at " + p);
                }
            }
        }
    }

    /** A purse with {@code money} in it, for everyone. */
    private static final class Purse implements Wallet {
        long money;

        Purse(long money) {
            this.money = money;
        }

        @Override
        public long balance(UUID player) {
            return money;
        }

        @Override
        public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
            if (amount > money) return false;
            money -= amount;
            return true;
        }

        @Override
        public boolean deposit(UUID player, long amount, ResourceLocation reason) {
            money += amount;
            return true;
        }
    }

    // ---- apoc_ark:cabins itself, as data.

    @GameTest(template = ROOM)
    public static void cabinDimensionIsWarmOpenSkyAndArk(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        DimensionType type = registries.registryOrThrow(Registries.DIMENSION_TYPE).get(ApocArk.id("cabins"));
        h.assertTrue(type != null, "no dimension type apoc_ark:cabins");
        h.assertTrue(type.hasSkyLight() && !type.hasCeiling(), "the cabins have no sky light");
        h.assertTrue(type.bedWorks() && !type.respawnAnchorWorks(), "beds explode in the cabins, or anchors work");
        h.assertTrue(type.monsterSettings().monsterSpawnBlockLightLimit() == 0, "monsters spawn in the cabins");
        LevelStem stem = h.getLevel().getServer().getResourceManager().getResource(ApocArk.id("dimension/cabins.json")).map(r -> {
            try (Reader reader = r.openAsReader()) {
                return LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), JsonParser.parseReader(reader)).getOrThrow();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).orElse(null);
        h.assertTrue(stem != null && stem.type().is(ApocArk.id("cabins")), "no level stem data/apoc_ark/dimension/cabins.json of type apoc_ark:cabins");
        h.assertTrue(stem.generator().getBiomeSource().possibleBiomes().stream().allMatch(b -> b.is(ApocArk.id("sky"))),
                "the cabins have biomes other than the warm apoc_ark:sky");
        h.assertTrue(ArkConfig.defaultCabins().dimension().equals(ArkDimension.CABINS) && ArkConfig.defaultRules().isArk(ArkDimension.CABINS),
                "the default cabins are not apoc_ark:cabins, one of the ark's dimensions");
        h.succeed();
    }

    // ---- Plots.

    /** A plot once given is the player's: saved and loaded, everyone has the same one, and the next goes elsewhere. */
    @GameTest(template = ROOM, batch = CABINS)
    public static void plotsStayPutAcrossSaveAndLoad(GameTestHelper h) {
        CabinState state = CabinState.get(h.getLevel().getServer());
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        CabinState.Cabin ca = state.give(a, "plot-a"), cb = state.give(b, "plot-b");
        h.assertTrue(ca.plot().index() != cb.plot().index(), "two players were given one plot");
        h.assertTrue(state.give(a, "plot-a") == ca, "a player was given a second cabin");
        state.setTier(cb, CabinTier.T2);
        state.addGuest(ca, b, "plot-b");
        state.seen(ca, 1234);
        CabinState back = state.reloaded(h.getLevel().registryAccess());
        CabinState.Cabin ra = back.of(a).orElseThrow(), rb = back.of(b).orElseThrow();
        h.assertTrue(ra.plot().equals(ca.plot()) && rb.plot().equals(cb.plot()), "saved and loaded, the plots moved");
        h.assertTrue(rb.tier() == CabinTier.T2 && ra.tier() == CabinTier.T1, "saved and loaded, the tiers changed");
        h.assertTrue(ra.guests().containsKey(b) && ra.lastSeen() == 1234, "saved and loaded, the guest list or the time last seen went");
        h.assertTrue(back.on(ca.plot()).orElse(null) == ra, "saved and loaded, the plot does not lead to its cabin");
        List<Integer> taken = new ArrayList<>();
        state.all().forEach(c -> taken.add(c.plot().index()));
        CabinState.Cabin next = back.give(UUID.randomUUID(), "plot-c");
        h.assertFalse(taken.contains(next.plot().index()), "a plot was given twice after loading: " + next.plot().index());
        // And a real player: out and back in, the same plot.
        ServerPlayer player = aboard(h, name("plot"));
        CabinPlot plot = home(h, player).plot();
        TestPlayers.leave(player);
        ServerPlayer again = TestPlayers.rejoin(player);
        h.assertTrue(cabin(h, again).plot().equals(plot), "out and back in, the player's plot moved");
        TestPlayers.leave(again);
        h.succeed();
    }

    // ---- The first lift: a T1.

    /**
     * The first time a player takes the lift up they get a T1 room, 7 by 7 and 5 high, walled, floored and roofed by
     * the boundary, the lift in its wall; they stand at its door, the lift they came by noted. Its chunks tick while the
     * owner is online and stop once they leave. A bed there sets no respawn point.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void theFirstLiftUpGivesAT1Room(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("first"));
        BlockPos lift = hullLift(h);
        h.assertTrue(CabinState.get(h.getLevel().getServer()).of(player.getUUID()).isEmpty(), "a cabin before taking the lift");
        CabinState.Cabin cabin = home(h, player);
        ServerLevel level = cabins(h);
        CabinPlot plot = cabin.plot();
        h.assertTrue(cabin.tier() == CabinTier.T1 && player.level() == level, "the first lift did not bring the player to a T1");
        BoundingBox inside = plot.inside(CabinTier.T1);
        h.assertTrue(inside.getXSpan() == 7 && inside.getZSpan() == 7 && inside.getYSpan() == 5, "a T1 is " + inside);
        BlockPos centre = plot.centre();
        h.assertTrue(HomeBlock.kind(level.getBlockState(centre.offset(-3, 0, -3))) == Furniture.BERTH
                && level.getBlockEntity(centre.offset(-2, 0, -3)) instanceof Drawer, "missing starter bed and drawers");
        h.assertTrue(HomeBlock.kind(level.getBlockState(centre.offset(2, 1, -3))) == Furniture.WRITING_DESK
                && HomeBlock.seat(level.getBlockState(centre.offset(1, 0, -2))), "missing desk and seat");
        h.assertTrue(level.getBlockState(plot.door(CabinTier.T1)).isAir(), "blocked doorway");
        assertBoundary(h, level, plot, CabinTier.T1);
        h.assertTrue(player.blockPosition().equals(plot.door(CabinTier.T1)), "the player came up at " + player.blockPosition() + ", not the door");
        h.assertTrue(player.getData(Cabins.CAME_FROM).equals(GlobalPos.of(Level.NETHER, lift)), "the lift they came by was not noted");
        player.setRespawnPosition(level.dimension(), plot.door(CabinTier.T1), 0, false, false);
        h.assertTrue(player.getRespawnPosition() == null, "a bed in a cabin set a respawn point");
        for (ChunkPos chunk : plot.chunks()) h.assertTrue(Cabins.forcedTicking(level, chunk), "the room's chunk " + chunk + " does not tick while its owner is online");
        TestPlayers.leave(player);
        for (ChunkPos chunk : plot.chunks()) h.assertFalse(Cabins.forcedTicking(level, chunk), "the room's chunk " + chunk + " still ticks after its owner left");
        h.succeed();
    }

    /** A pre-wallpaper room is refinished on login, without rebuilding the room or disturbing the owner's blocks. */
    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 160)
    public static void oldWallPanelsGetLinenOnLogin(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("linen"));
        CabinState.Cabin cabin = home(h, owner);
        ServerLevel level = cabins(h);
        CabinPlot plot = cabin.plot();
        BlockPos c = plot.centre();
        BlockState plate = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos p = c.relative(side, 4).relative(side.getClockWise());
            for (int y = 0; y < 5; y++) level.setBlockAndUpdate(p.above(y), plate);
        }
        BlockPos roof = c.above(CabinTier.T1.height());
        for (BlockPos p : BlockPos.betweenClosed(roof.offset(-3, 0, -3), roof.offset(3, 0, 3))) {
            level.setBlockAndUpdate(p, ArkBlocks.CABIN_SKYLIGHT.get().defaultBlockState());
        }
        BlockPos furniture = c.north(3).east();
        level.setBlockAndUpdate(furniture.below(), plate);
        level.setBlockAndUpdate(furniture, Blocks.BOOKSHELF.defaultBlockState());
        TestPlayers.leave(owner);
        ServerPlayer back = TestPlayers.rejoin(owner);
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(level.getBlockState(c.north(4).east()).getValue(CabinWallBlock.FINISH) == Finish.OAK, "wall still bare");
        }).thenExecute(() -> {
            assertBoundary(h, level, plot, CabinTier.T1);
            h.assertTrue(level.getBlockState(furniture).is(Blocks.BOOKSHELF), "lost furniture");
            TestPlayers.leave(back);
        }).thenSucceed();
    }

    // ---- Growing.

    /**
     * Growing a cabin puts its walls out round the middle of its floor; the floor stays at its height; what is inside
     * stays where it was. It costs money; without enough, nothing happens. With no money in the world it is free. Past T5
     * it does not grow yet.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void growingPutsTheWallsOutAndCosts(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("grow"));
        CabinState.Cabin cabin = home(h, player);
        ServerLevel level = cabins(h);
        CabinPlot plot = cabin.plot();
        BlockPos c = plot.centre();
        BlockPos corner = c.offset(-3, 0, -3);
        level.setBlockAndUpdate(corner, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) level.getBlockEntity(corner)).setItem(0, new ItemStack(Items.DIAMOND, 5));
        BlockPos oldWall = c.offset(4, 1, 0);
        h.assertTrue(level.getBlockState(oldWall).is(ArkBlocks.CABIN_WALL.get()), "no wall 4 east of the middle of a T1");
        Purse purse = new Purse(2000);
        try {
            Cabins.setTestWallet(purse);
            standAt(player, plot.lift(CabinTier.T1));
            Optional<Component> refused = grow(player, plot.lift(CabinTier.T1), CabinTier.T2);
            h.assertTrue(refused.isEmpty() && cabin.tier() == CabinTier.T2, "the cabin did not grow: " + refused.map(Component::getString).orElse(""));
            h.assertTrue(purse.money == 2000 - ArkConfig.cabins().price(2), "growing to T2 left " + purse.money + " of 2000");
            // The same button pressed again, its press arriving once the first was done: nothing more is bought.
            h.assertTrue(grow(player, plot.lift(CabinTier.T2), CabinTier.T2).isEmpty() && cabin.tier() == CabinTier.T2 && purse.money == 500,
                    "a second press of the T2 button grew the cabin again, or charged again");
            h.assertTrue(level.getBlockState(oldWall).isAir() && level.getBlockState(plot.lift(CabinTier.T1)).is(ArkBlocks.CABIN_LIFT.get()), "wall remained or fixed foyer lift moved");
            assertBoundary(h, level, plot, CabinTier.T2);
            h.assertTrue(plot.inside(CabinTier.T2).minY() == CabinPlot.FLOOR_Y && plot.inside(CabinTier.T2).getYSpan() == 6, "a T2's floor moved, or it is not 6 high");
            h.assertTrue(level.getBlockState(corner).is(Blocks.CHEST) && ((ChestBlockEntity) level.getBlockEntity(corner)).getItem(0).getCount() == 5,
                    "the chest in the corner moved or lost its diamonds");
            refused = grow(player, plot.lift(CabinTier.T2), CabinTier.T3);
            h.assertTrue(refused.isPresent() && cabin.tier() == CabinTier.T2 && purse.money == 500, "the cabin grew without the money for it");
            assertBoundary(h, level, plot, CabinTier.T2);
        } finally {
            Cabins.setTestWallet(null);
        }
        h.assertTrue(grow(player, plot.lift(CabinTier.T2), CabinTier.T3).isEmpty() && cabin.tier() == CabinTier.T3, "without money in the world, growing was not free");
        assertBoundary(h, level, plot, CabinTier.T3);
        h.assertTrue(plot.inside(CabinTier.T3).getXSpan() == 13 && plot.inside(CabinTier.T3).getYSpan() == 7, "a T3 is " + plot.inside(CabinTier.T3));
        for (CabinTier to : List.of(CabinTier.T4, CabinTier.T5)) {
            h.assertTrue(grow(player, plot.lift(cabin.tier()), to).isEmpty() && cabin.tier() == to, "could not expand to " + to);
            assertBoundary(h, level, plot, to);
            h.assertTrue(((ChestBlockEntity) level.getBlockEntity(corner)).getItem(0).getCount() == 5, "lost chest contents");
        }
        h.assertTrue(Cabins.upgrade(player, CabinTier.T5).isPresent() && cabin.tier() == CabinTier.T5, "the cabin grew past T5");
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void materialBillReservesStacksAndMixesEpicItems(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("bill"));
        var bag = player.getInventory();
        bag.clearContent();
        bag.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        bag.setItem(10, new ItemStack(Items.IRON_INGOT, 3));
        bag.setItem(12, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
        ItemStack epic = new ItemStack(Items.NETHER_STAR);
        epic.set(net.minecraft.core.component.DataComponents.RARITY, net.minecraft.world.item.Rarity.EPIC);
        bag.setItem(15, epic);
        var needs = List.of(new CabinBill.Need("minecraft:iron_ingot", 4), new CabinBill.Need("purple", 4));
        var shortBill = new CabinBill(bag, needs);
        h.assertFalse(shortBill.enough(), "three purple items paid for four");
        h.assertTrue(bag.getItem(0).getCount() == 2 && bag.getItem(10).getCount() == 3, "quote took items");
        bag.setItem(15, epic.copyWithCount(2));
        var bill = new CabinBill(bag, needs);
        h.assertTrue(bill.enough() && bill.held().equals(List.of(5, 4)), "wrong material totals " + bill.held());
        String apple = CabinBill.choice(12, bag.getItem(12)), star = CabinBill.choice(15, epic);
        h.assertFalse(bill.select("") || bill.select(String.join(",", star, star, star, star)), "unconfirmed or overdrawn purples");
        h.assertFalse(bill.select(String.join(",", apple, apple, star, CabinBill.choice(15, bag.getItem(12)))), "item changed after selection");
        h.assertTrue(bill.select(String.join(",", apple, star, apple, star)), "mixed purple selection refused");
        bill.consume();
        h.assertTrue(bag.getItem(0).isEmpty() && bag.getItem(10).getCount() == 1 && bag.getItem(12).isEmpty()
                && bag.getItem(15).isEmpty(), "wrong material debit");
        h.assertTrue(CabinBill.materials(CabinTier.T2).isEmpty(), "T2 needs supplies");
        for (CabinTier tier : List.of(CabinTier.T3, CabinTier.T4, CabinTier.T5)) {
            h.assertTrue(CabinBill.materials(tier).size() == 4, "missing bill for " + tier);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 400)
    public static void liftTakesActiveHiresAndLeavesOffDutyBehind(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("party"));
        List<Entity> team = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Entity member = EntityType.COW.create(ark(h));
            member.moveTo(player.getX() + 10 + i, player.getY(), player.getZ());
            h.assertTrue(ark(h).addFreshEntity(member), "could not spawn stand-in");
            StandInDuty.hire(member, player.getUUID());
            team.add(member);
        }
        StandInDuty.offDuty(team.get(2), true);
        h.startSequence().thenWaitUntil(() -> {
            for (Entity member : team) h.assertTrue(ark(h).getEntity(member.getUUID()) != null, "waiting for party aboard");
        }).thenExecute(() -> home(h, player)).thenWaitUntil(() -> {
            for (int i = 0; i < 2; i++) {
                Entity arrived = cabins(h).getEntity(team.get(i).getUUID());
                h.assertTrue(arrived != null, "missing active hire " + i + ", still aboard " + !team.get(i).isRemoved());
                h.assertTrue(arrived.distanceToSqr(player) < 16 && !CabinRoom.counts(arrived), "bad companion arrival");
            }
        }).thenExecute(() -> {
            h.assertTrue(ark(h).getEntity(team.get(2).getUUID()) != null, "off-duty hire travelled");
            h.assertTrue(Cabins.back(player).isEmpty(), "could not return");
        }).thenWaitUntil(() -> {
            for (Entity member : team) h.assertTrue(ark(h).getEntity(member.getUUID()) != null, "left a companion upstairs");
        }).thenExecute(() -> {
            for (Entity member : team) {
                StandInDuty.offDuty(member, false);
                StandInDuty.hire(member, null);
                ark(h).getEntity(member.getUUID()).discard();
            }
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void decorKeepsContentsAndSurvivesGrowth(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("design"));
        var cabin = home(h, owner);
        var level = cabins(h);
        var plot = cabin.plot();
        BlockPos centre = plot.centre(), lift = plot.lift(cabin.tier());
        BlockPos chest = centre.north(3);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var box = (ChestBlockEntity) level.getBlockEntity(chest);
        box.setItem(0, new ItemStack(Items.DIAMOND, 7));
        standAt(owner, lift);
        var apply = new CabinPayloads.CabinAction(lift, Act.DECORATE, owner.getUUID(), "sage", 0);
        h.assertTrue(CabinLifts.act(owner, apply).isPresent() && !cabin.unlocked(CabinDesign.SAGE), "unlocked without pattern");
        owner.getInventory().setItem(8, new ItemStack(ArkItems.PATTERNS.get(CabinDesign.SAGE).get(), 2));
        h.assertTrue(CabinLifts.act(owner, apply).isEmpty() && cabin.selected(CabinDesign.SAGE), "failed to learn");
        CabinLifts.act(owner, apply);
        h.assertTrue(owner.getInventory().getItem(8).getCount() == 1, "spent pattern twice");
        owner.getInventory().setItem(8, new ItemStack(ArkItems.PATTERNS.get(CabinDesign.MAPLE).get()));
        CabinDesign.apply(owner, "maple");
        CabinDesign.apply(owner, "windows");
        h.assertTrue(level.getBlockState(centre.above(5)).getValue(CabinWallBlock.FINISH) == Finish.PENDANT, "no chandelier");
        h.assertTrue(level.getBlockState(centre.above(5).east()).getValue(CabinWallBlock.FINISH) == Finish.MAPLE, "wrong ceiling");
        BlockPos window = centre.north(4).east(2).above(3);
        h.assertTrue(level.getBlockState(window).is(ArkBlocks.CABIN_SKYLIGHT.get()), "no high window");
        CabinDesign.apply(owner, "sealed");
        for (BlockPos p : List.of(centre.above(5), centre.above(5).east())) {
            var tile = level.getBlockState(p);
            h.assertTrue(tile.propagatesSkylightDown(level, p) && tile.getLightBlock(level, p) == 0, "ceiling shaded crops");
        }
        h.assertTrue(level.getBlockState(window).is(ArkBlocks.CABIN_WALL.get()), "a sealed wall has a window");
        CabinDesign.apply(owner, "sky");
        h.assertTrue(level.getBlockState(centre.above(5)).is(ArkBlocks.CABIN_SKYLIGHT.get()), "no skylight");
        h.assertTrue(level.getBlockEntity(chest) == box && box.getItem(0).getCount() == 7, "replaced player's chest");
        h.assertTrue(level.getBlockState(lift).is(ArkBlocks.CABIN_LIFT.get()), "removed lift");
        CabinDesign.apply(owner, "windows");
        Cabins.grow(owner, CabinTier.T5);
        var saved = CabinState.get(owner.server).reloaded(level.registryAccess()).of(owner.getUUID()).orElseThrow();
        h.assertTrue(saved.selected(CabinDesign.WINDOWS) && saved.selected(CabinDesign.MAPLE)
                && saved.selected(CabinDesign.SAGE) && saved.unlocked(CabinDesign.SAGE), "lost style");
        h.assertTrue(level.getBlockState(centre.above(10).east()).getValue(CabinWallBlock.FINISH) == Finish.MAPLE, "lost ceiling at T5");
        h.assertTrue(level.getBlockEntity(chest) == box && box.getItem(0).getCount() == 7, "lost chest on expansion");
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void ordersProtectFurnitureAndChargeOnlyOnce(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("orders"));
        var cabin = home(h, owner);
        ServerLevel level = cabins(h);
        BlockPos lift = cabin.plot().lift(cabin.tier()), c = cabin.plot().centre();
        standAt(owner, lift);
        CabinLayout standard = CabinLayout.GARDEN, deluxe = CabinLayout.PALACE;
        Purse purse = new Purse(0);
        try {
            Cabins.setTestWallet(purse);
            var first = standard.preview(owner, cabin);
            h.assertTrue(first.known() && first.available() > 0 && first.total() > first.available(), "starter furniture not accounted for");
            var old = CabinPayloads.CabinAction.order(lift, Act.FURNISH, standard, first);
            h.assertTrue(CabinLifts.act(owner, old).isPresent() && level.getBlockState(c.east(3)).isAir(), "furnished without money");
            purse.money = 10000;
            BlockPos p = c.east(3);
            level.setBlockAndUpdate(p, Blocks.CHEST.defaultBlockState());
            var chest = (ChestBlockEntity) level.getBlockEntity(p);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 4));
            h.assertTrue(CabinLifts.act(owner, old).isPresent() && purse.money == 10000, "charged a changed quote");
            var updated = standard.preview(owner, cabin);
            h.assertTrue(updated.available() == first.available() - 1 && updated.price() < first.price(), "no group discount");
            var order = CabinPayloads.CabinAction.order(lift, Act.FURNISH, standard, updated);
            h.assertTrue(CabinLifts.act(owner, order).isEmpty() && purse.money == 10000 - updated.price(), "wrong invoice");
            h.assertTrue(CabinLifts.act(owner, order).isPresent() && purse.money == 10000 - updated.price(), "double charged");
            h.assertTrue(level.getBlockState(p.south()).isAir(), "placed half of a blocked bench");
            h.assertTrue(level.getBlockEntity(p) == chest && chest.getItem(0).getCount() == 4, "damaged storage");
            Cabins.grow(owner, CabinTier.T3);
            lift = cabin.plot().lift(cabin.tier());
            standAt(owner, lift);
            owner.getInventory().setItem(7, new ItemStack(ArkItems.CABIN_PERMIT.get(), 2));
            var quote = deluxe.preview(owner, cabin);
            h.assertTrue(quote.available() > 0 && !quote.known(), "palace not locked");
            h.assertTrue(CabinLifts.act(owner, CabinPayloads.CabinAction.order(lift, Act.FURNISH, deluxe, quote)).isPresent(), "bought locked template");
            var permit = CabinPayloads.CabinAction.order(lift, Act.PERMIT, deluxe, quote);
            h.assertTrue(CabinLifts.act(owner, permit).isEmpty() && !cabin.knows(deluxe), "permit did not bypass lock just once");
            h.assertTrue(CabinLifts.act(owner, permit).isPresent() && owner.getInventory().getItem(7).getCount() == 1
                    && purse.money == 10000 - updated.price(), "permit spent twice or charged money");
            owner.getInventory().setItem(8, new ItemStack(ArkItems.BLUEPRINTS.get(deluxe).get()));
            var learn = CabinPayloads.CabinAction.order(lift, Act.LEARN, deluxe, deluxe.preview(owner, cabin));
            h.assertTrue(CabinLifts.act(owner, learn).isEmpty() && owner.getInventory().getItem(8).isEmpty(), "blueprint not spent");
            h.assertTrue(CabinState.get(owner.server).reloaded(level.registryAccess()).of(owner.getUUID()).orElseThrow().knows(deluxe),
                    "blueprint forgotten");
            // Without apoc-trade there is no money, and furnishing is free, as growing the cabin is.
            Cabins.setTestWallet(null);
            Cabins.grow(owner, CabinTier.T4);
            lift = cabin.plot().lift(cabin.tier());
            standAt(owner, lift);
            var free = standard.preview(owner, cabin);
            h.assertTrue(free.available() > 0, "nothing left to furnish at T4");
            h.assertTrue(CabinLifts.act(owner, CabinPayloads.CabinAction.order(lift, Act.FURNISH, standard, free)).isEmpty()
                    && standard.preview(owner, cabin).available() == 0, "without a wallet, furnishing is not free");
        } finally {
            Cabins.setTestWallet(null);
            TestPlayers.leave(owner);
        }
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void layoutsFitAllFiveSizes(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("plans"));
        var cabin = home(h, player);
        for (CabinTier tier : CabinTier.values()) {
            Cabins.grow(player, tier);
            standAt(player, cabin.plot().lift(tier));
            for (CabinLayout layout : CabinLayout.values()) {
                var preview = layout.preview(player, cabin);
                h.assertTrue(preview.available() > 0 && preview.price() > 0, "no layout " + layout + " at " + tier);
            }
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void everyLayoutFitsAnEmptyRoom(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("bare"));
        var cabin = home(h, player);
        var level = cabins(h);
        var box = cabin.plot().inside(cabin.tier());
        standAt(player, cabin.plot().lift(cabin.tier()));
        for (var p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!level.isEmptyBlock(p)) level.removeBlock(p, false);
        for (var tier : CabinTier.values()) {
            Cabins.grow(player, tier);
            for (var layout : CabinLayout.values()) {
                var q = layout.preview(player, cabin);
                h.assertTrue(q.available() == q.total(), "template overlaps itself or shell " + layout + "/" + tier
                        + " " + q.available() + "/" + q.total());
            }
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void furnitureFitsAndPacksFromAnyCell(GameTestHelper h) {
        var player = aboard(h, name("packroom"));
        var room = home(h, player);
        Cabins.grow(player, CabinTier.T5);
        var level = cabins(h);
        var where = room.plot().centre().offset(6, 0, -6);
        player.teleportTo(level, where.getX()+.5, where.getY(), where.getZ()+4.2, 180, 15);
        for (var type : Furniture.values()) {
            var item = type.block().asItem().getDefaultInstance();
            use(player, item, where.below(), Direction.UP);
            var anchor = level.getBlockState(where);
            h.assertTrue(item.isEmpty() && anchor.is(type.block()), "placement failed " + type);
            var face = anchor.getValue(HomeBlock.FACING);
            for (int i = 0; i < type.size(); i++) {
                var cell = where.offset(type.offset(face, i));
                var s = level.getBlockState(cell);
                h.assertTrue(HomeBlock.kind(s) == type && HomeBlock.root(cell, s).equals(where), "bad cell " + type + "/" + i);
                var drops = Block.getDrops(s, level, cell, level.getBlockEntity(cell));
                h.assertTrue(drops.size() == 1 && drops.getFirst().is(type.block().asItem()) && drops.getFirst().getCount() == 1,
                        "wrong loot " + type);
            }
            if (type == Furniture.SETTEE) {
                use(player, new ItemStack(Items.SHEARS), where.offset(type.offset(face, 0)), Direction.UP);
                h.assertTrue(level.getBlockState(where).getValue(HomeBlock.ACTIVE) && !player.isPassenger(), "sofa cover");
            }
            level.removeBlock(where.offset(type.offset(face, type.size()-1)), false);
            for (int i = 0; i < type.size(); i++)
                h.assertTrue(level.isEmptyBlock(where.offset(type.offset(face, i))), "orphan " + type);
        }
        var blocked = where.above(2);
        level.setBlockAndUpdate(blocked, Blocks.CHEST.defaultBlockState());
        var bed = Furniture.BERTH.block().asItem().getDefaultInstance();
        use(player, bed, where.below(), Direction.UP);
        h.assertTrue(!bed.isEmpty() && level.isEmptyBlock(where) && level.getBlockEntity(blocked) instanceof ChestBlockEntity,
                "partial or destructive placement");
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 100)
    public static void drawerTurnsWithoutLosingOrDuplicatingGoods(GameTestHelper h) {
        var owner = aboard(h, name("drawers"));
        var room = home(h, owner);
        Cabins.grow(owner, CabinTier.T3);
        var level = cabins(h);
        var centre = room.plot().centre();
        var anchor = centre.offset(4, 0, -2);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(Cabins.roomLoaded(level, room.plot()), "loading room"))
                .thenExecute(() -> {
                    owner.teleportTo(level, anchor.getX()+.5, anchor.getY(), anchor.getZ()+3.7, 180, 10);
                    var f = Furniture.WINDOW_SEAT;
                    use(owner, f.block().asItem().getDefaultInstance(), anchor.below(), Direction.UP);
                    h.assertTrue(level.getBlockEntity(anchor) instanceof Drawer, "window seat did not place");
                    var drawer = (Drawer)level.getBlockEntity(anchor);
                    drawer.setItem(4, new ItemStack(Items.DIAMOND, 7));
                    owner.setShiftKeyDown(true);
                    var obstacle = anchor.north();
                    level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
                    use(owner, ItemStack.EMPTY, anchor.east(), Direction.UP);
                    h.assertTrue(level.getBlockState(anchor).getValue(HomeBlock.FACING) == Direction.SOUTH, "turned into obstruction");
                    level.removeBlock(obstacle, false);
                    use(owner, ItemStack.EMPTY, anchor.east(), Direction.UP);
                    owner.setShiftKeyDown(false);
                    h.assertTrue(level.getBlockState(anchor).getValue(HomeBlock.FACING) == Direction.WEST
                            && level.getBlockEntity(anchor) == drawer && drawer.getItem(4).getCount() == 7, "drawer inventory lost");
                    use(owner, ItemStack.EMPTY, anchor.south(), Direction.UP);
                    h.assertTrue(owner.isPassenger(), "cannot sit on rotated bench");
                    owner.stopRiding();
                    owner.teleportTo(anchor.getX()+.5, anchor.getY(), anchor.getZ()+3.55);
                    owner.getInventory().clearContent();
                    for (int i = 0; i < 36; i++) owner.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                    h.assertTrue(owner.gameMode.destroyBlock(anchor.south()) && level.isEmptyBlock(anchor), "cannot dismantle");
                    var goods = level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(2.1));
                    int diamonds = 0, seats = 0;
                    for (var drop : goods) {
                        if (drop.getItem().is(Items.DIAMOND)) diamonds += drop.getItem().getCount();
                        if (drop.getItem().is(f.block().asItem())) seats += drop.getItem().getCount();
                    }
                    h.assertTrue(diamonds == 7 && seats == 1, "lost or duplicate drops " + diamonds + "/" + seats);
                    TestPlayers.leave(owner);
                }).thenSucceed();
    }

    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 100)
    public static void cabinFurnitureControlsRespectTheOwner(GameTestHelper h) {
        var owner = aboard(h, name("reader"));
        var visitor = aboard(h, name("friend"));
        var room = home(h, owner);
        Cabins.addGuest(owner, visitor.getGameProfile().getName());
        h.assertTrue(visit(visitor, hullLift(h), owner).isEmpty(), "not admitted");
        var level = cabins(h);
        var c = room.plot().centre();
        var desk = c.offset(2, 0, -3);
        var chair = c.offset(1, 0, -2);
        var bed = c.offset(-2, 0, -3);
        var cabinet = c.offset(-3, 0, 0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(Cabins.roomLoaded(level, room.plot()), "loading room"))
                .thenExecute(() -> {
                    owner.teleportTo(c.getX()+.5, c.getY(), c.getZ()-.5);
                    visitor.teleportTo(c.getX()+2.5, c.getY(), c.getZ()-.5);
                    use(visitor, ItemStack.EMPTY, cabinet, Direction.UP);
                    h.assertFalse(visitor.containerMenu instanceof ChestMenu, "visitor opened a secondary drawer block");
                    use(owner, ItemStack.EMPTY, cabinet, Direction.UP);
                    h.assertTrue(owner.containerMenu instanceof ChestMenu, "cannot open cabinet");
                    owner.closeContainer();
                    use(visitor, ItemStack.EMPTY, desk.above(), Direction.SOUTH);
                    h.assertTrue(level.getBlockState(desk).getValue(HomeBlock.ACTIVE), "visitor operated lamp");
                    visitor.setShiftKeyDown(true);
                    use(visitor, ItemStack.EMPTY, chair, Direction.UP);
                    visitor.setShiftKeyDown(false);
                    h.assertTrue(level.getBlockState(chair).getValue(HomeBlock.FACING) == Direction.NORTH, "visitor rotated stool");
                    use(visitor, ItemStack.EMPTY, chair, Direction.UP);
                    h.assertTrue(visitor.isPassenger(), "visitor cannot sit");
                    visitor.stopRiding();
                    use(owner, ItemStack.EMPTY, desk.above(), Direction.SOUTH);
                    h.assertFalse(level.getBlockState(desk).getValue(HomeBlock.ACTIVE), "lamp did not switch");
                    use(owner, ItemStack.EMPTY, desk, Direction.SOUTH);
                    h.assertTrue(owner.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu, "desk did not open crafting");
                    owner.closeContainer();
                    var drawer = level.getBlockEntity(bed);
                    use(owner, ItemStack.EMPTY, bed.south().above(2), Direction.SOUTH);
                    h.assertTrue(level.getBlockState(bed).getValue(HomeBlock.ACTIVE) && drawer instanceof Drawer
                            && level.getBlockEntity(bed) == drawer, "curtain changed inventory");
                    TestPlayers.leave(visitor);
                    TestPlayers.leave(owner);
                }).thenSucceed();
    }

    // ---- The boundary.

    /** Pistons do not push the boundary, explosions break nothing in a cabin, and nobody breaks it, in survival or creative. */
    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 100)
    public static void theBoundaryOutlastsPistonsExplosionsAndPicks(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("hold"));
        CabinPlot plot = home(h, player).plot();
        ServerLevel level = cabins(h);
        BlockPos c = plot.centre();
        BlockPos sticky = c.offset(3, 1, 0), up = c.offset(-2, 4, -2), stone = c.offset(-2, 0, 2);
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(sticky, Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(sticky.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(up, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP));
        level.setBlockAndUpdate(up.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        h.runAfterDelay(10, () -> {
            h.assertFalse(level.getBlockState(sticky).getValue(PistonBaseBlock.EXTENDED), "a piston pushed into the wall");
            h.assertFalse(level.getBlockState(up).getValue(PistonBaseBlock.EXTENDED), "a piston pushed into the skylight");
            assertBoundary(h, level, plot, CabinTier.T1);
            player.setGameMode(GameType.CREATIVE);
            level.explode(null, c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5, 6, Level.ExplosionInteraction.TNT);
            assertBoundary(h, level, plot, CabinTier.T1);
            h.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "an explosion broke a block in the cabin");
            BlockPos wall = c.offset(4, 0, 0), roof = c.offset(0, 5, 0);
            h.assertFalse(player.gameMode.destroyBlock(wall) || player.gameMode.destroyBlock(roof) || player.gameMode.destroyBlock(plot.lift(CabinTier.T1)),
                    "the owner broke the boundary in creative");
            player.setGameMode(GameType.SURVIVAL);
            h.assertFalse(player.gameMode.destroyBlock(wall) || player.gameMode.destroyBlock(c.below()), "the owner broke the boundary in survival");
            assertBoundary(h, level, plot, CabinTier.T1);
            TestPlayers.leave(player);
            h.succeed();
        });
    }

    /**
     * Water poured against a wall from inside stays inside; poured on the roof, outside any room, it is not poured at
     * all. A tree bonemealed under the skylight leaves the skylight be.
     */
    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 100)
    public static void fluidsAndGrowthStopAtTheBoundary(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("flow"));
        CabinPlot plot = home(h, player).plot();
        ServerLevel level = cabins(h);
        BlockPos c = plot.centre();
        BlockPos wall = c.offset(4, 0, 0);
        pour(player, new Vec3(c.getX() + 2.5, c.getY(), c.getZ() + 0.5), wall, Direction.WEST);
        h.assertTrue(level.getFluidState(wall.west()).isSource(), "a bucket poured against the wall from inside poured nothing");
        BlockPos roof = c.offset(0, 5, -2);
        pour(player, new Vec3(roof.getX() + 0.5, roof.getY() + 1, roof.getZ() + 1.5), roof, Direction.UP);
        h.assertTrue(level.getBlockState(roof.above()).isAir(), "a bucket poured water on the roof, outside the room");
        h.assertTrue(player.getMainHandItem().is(Items.WATER_BUCKET), "the bucket on the roof was emptied");
        BlockPos sapling = c.offset(-2, 1, -2);
        level.setBlockAndUpdate(sapling.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(sapling, Blocks.OAK_SAPLING.defaultBlockState());
        for (int i = 0; i < 40; i++) BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL), level, sapling);
        h.runAfterDelay(40, () -> {
            assertBoundary(h, level, plot, CabinTier.T1);
            BoundingBox shell = plot.outside(CabinTier.T1);
            for (BlockPos p : BlockPos.betweenClosed(shell.minX() - 2, shell.minY() - 2, shell.minZ() - 2, shell.maxX() + 2, shell.maxY() + 3, shell.maxZ() + 2)) {
                if (shell.isInside(p) || Cabins.shellAt(level, p).isPresent()) continue;
                h.assertTrue(level.getBlockState(p).isAir(), "outside the room, at " + p + ", there is " + level.getBlockState(p));
            }
            TestPlayers.leave(player);
            h.succeed();
        });
    }

    // ---- Visitors.

    /**
     * A guest, a squad mate and the owner go in; a stranger does not. The owner sends the guest back down, to the lift
     * the guest came up by. When the owner leaves the game, the squad mate goes back down too, and nobody goes in.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void guestsAndSquadMatesVisitStrangersDoNot(GameTestHelper h) {
        BlockPos lift = hullLift(h);
        ServerPlayer owner = aboard(h, name("host")), guest = aboard(h, name("guest")), mate = aboard(h, name("mate")),
                stranger = aboard(h, name("stranger"));
        CabinState.Cabin cabin = home(h, owner);
        ServerScoreboard scoreboard = h.getLevel().getServer().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam(name("squad"));
        try {
            scoreboard.addPlayerToTeam(owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mate.getScoreboardName(), team);
            h.assertTrue(Cabins.addGuest(owner, guest.getGameProfile().getName()).isEmpty(), "the guest could not be put on the list");
            h.assertTrue(Cabins.addGuest(owner, guest.getGameProfile().getName()).isPresent(), "the guest was put on the list twice");
            h.assertTrue(Cabins.visitable(guest).contains(cabin) && Cabins.visitable(mate).contains(cabin), "the guest or the squad mate may not visit");
            h.assertFalse(Cabins.visitable(stranger).contains(cabin), "a stranger may visit");
            h.assertTrue(visit(stranger, lift, owner).isPresent() && stranger.level() == ark(h), "a stranger went in");
            h.assertTrue(visit(guest, lift, owner).isEmpty() && CabinGuard.standingIn(guest).orElse(null) == cabin, "the guest did not go in");
            h.assertTrue(visit(mate, lift, owner).isEmpty() && CabinGuard.standingIn(mate).orElse(null) == cabin, "the squad mate did not go in");
            h.assertTrue(Cabins.visitors(h.getLevel().getServer(), cabin).containsAll(List.of(guest, mate)), "the owner does not see who is in");
            // On the roof, a visitor is still on the plot: in the list, and sent down.
            BlockPos roof = cabin.plot().outside(CabinTier.T1).getCenter().atY(cabin.plot().outside(CabinTier.T1).maxY() + 1);
            guest.teleportTo(guest.serverLevel(), roof.getX() + 0.5, roof.getY(), roof.getZ() + 0.5, Set.of(), 0, 0);
            h.assertTrue(Cabins.visitors(h.getLevel().getServer(), cabin).contains(guest), "a guest on the roof is not among those in the cabin");
            h.assertTrue(Cabins.kick(owner, guest.getUUID()).isEmpty(), "the owner could not send the guest out (from the roof)");
            h.assertTrue(guest.level() == ark(h) && guest.blockPosition().equals(lift.north(3)), "the guest went back down to " + guest.blockPosition() + ", not the lift they came by");
            TestPlayers.leave(owner);
            h.assertTrue(mate.level() == ark(h) && mate.blockPosition().equals(lift.north(3)), "the squad mate stayed in the cabin of an owner gone offline");
            standAt(guest, lift);
            h.assertTrue(visit(guest, lift, owner).isPresent() && guest.level() == ark(h), "the guest went into the cabin of an owner gone offline");
        } finally {
            scoreboard.removePlayerTeam(team);
        }
        for (ServerPlayer p : List.of(guest, mate, stranger)) TestPlayers.leave(p);
        h.succeed();
    }

    /** A visitor opens no chest, places and breaks nothing and pours no water; the owner does all of that. */
    @GameTest(template = ROOM, batch = CABINS)
    public static void visitorsLookButDoNotTouch(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("keeper")), visitor = aboard(h, name("caller"));
        CabinState.Cabin cabin = home(h, owner);
        Cabins.addGuest(owner, visitor.getGameProfile().getName());
        h.assertTrue(visit(visitor, hullLift(h), owner).isEmpty(), "the guest did not go in");
        ServerLevel level = cabins(h);
        BlockPos c = cabin.plot().centre();
        BlockPos chest = c.offset(0, 0, -3), stone = c.offset(2, 0, -2), spot = c.offset(-1, 0, -1);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());

        use(visitor, ItemStack.EMPTY, chest, Direction.UP);
        h.assertFalse(visitor.containerMenu instanceof ChestMenu, "a visitor opened the owner's chest");
        use(visitor, new ItemStack(Items.COBBLESTONE, 4), spot.below(), Direction.UP);
        h.assertTrue(level.getBlockState(spot).isAir() && visitor.getMainHandItem().getCount() == 4, "a visitor placed a block");
        h.assertFalse(visitor.gameMode.destroyBlock(stone), "a visitor broke a block");
        h.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "the visitor's block is gone");
        pour(visitor, new Vec3(spot.getX() + 0.5, spot.getY(), spot.getZ() + 1.5), spot.below(), Direction.UP);
        h.assertTrue(level.getFluidState(spot).isEmpty() && visitor.getMainHandItem().is(Items.WATER_BUCKET), "a visitor poured water");

        use(owner, ItemStack.EMPTY, chest, Direction.UP);
        h.assertTrue(owner.containerMenu instanceof ChestMenu, "the owner could not open their chest");
        owner.closeContainer();
        use(owner, new ItemStack(Items.COBBLESTONE, 4), spot.below(), Direction.UP);
        h.assertTrue(level.getBlockState(spot).is(Blocks.COBBLESTONE), "the owner could not place a block");
        h.assertTrue(owner.gameMode.destroyBlock(stone) && level.getBlockState(stone).isAir(), "the owner could not break a block");
        TestPlayers.leave(visitor);
        TestPlayers.leave(owner);
        h.succeed();
    }

    // ---- The entity cap.

    /**
     * A T1 holds 8 entities. The ninth spawn egg is not used (nor used up); at the cap two cows breed no calf and an
     * armour stand is not put down. Dropped items and XP do not count, nor the owner. Nothing comes in outside a room.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void aFullCabinTakesNoMore(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("herder"));
        CabinState.Cabin cabin = home(h, owner);
        ServerLevel level = cabins(h);
        CabinPlot plot = cabin.plot();
        BlockPos c = plot.centre();
        // A new room's entities are read in a few ticks later: until then what is put in it is not yet seen, nor counted.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(Cabins.roomLoaded(level, plot), "the new room is not loaded yet")).thenExecute(() -> {
            ItemStack eggs = new ItemStack(Items.COW_SPAWN_EGG, 9);
            owner.setItemInHand(InteractionHand.MAIN_HAND, eggs);
            for (int i = 0; i < 9; i++) {
                BlockPos floor = c.offset(i % 3 - 1, -1, i / 3 - 1);
                owner.gameMode.useItemOn(owner, level, owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor).relative(Direction.UP, 0.5), Direction.UP, floor, false));
            }
            List<Entity> counted = CabinRoom.counted(level, plot, CabinTier.T1);
            h.assertTrue(counted.size() == 8, "a T1 holds " + counted.size() + " entities, not 8");
            h.assertTrue(owner.getMainHandItem().getCount() == 1, "the egg that found no room was used up: " + owner.getMainHandItem().getCount() + " left of 1");
            h.assertTrue(level.addFreshEntity(new ItemEntity(level, c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5, new ItemStack(Items.WHEAT)))
                    && level.addFreshEntity(new ExperienceOrb(level, c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5, 3)), "a full cabin took no dropped item or XP");
            h.assertTrue(CabinRoom.counted(level, plot, CabinTier.T1).size() == 8, "a dropped item or XP counted");
            List<Cow> cows = level.getEntities(EntityType.COW, AABB.of(plot.inside(CabinTier.T1)), e -> true);
            cows.get(0).spawnChildFromBreeding(level, cows.get(1));
            h.assertTrue(level.getEntities(EntityType.COW, AABB.of(plot.inside(CabinTier.T1)), e -> true).size() == 8, "two cows in a full cabin bred a calf");
            h.assertFalse(level.addFreshEntity(new ArmorStand(level, c.getX() + 0.5, c.getY(), c.getZ() + 0.5)), "a full cabin took an armour stand");
            BlockPos sky = plot.outside(CabinTier.T1).getCenter().above(8);
            h.assertFalse(level.addFreshEntity(new ItemEntity(level, sky.getX(), sky.getY(), sky.getZ(), new ItemStack(Items.WHEAT))),
                    "something came into the empty sky outside the rooms");
            TestPlayers.leave(owner);
        }).thenSucceed();
    }

    /** Livestock on the owner's lead comes up the lift to a cabin with room for it, and stays aboard when it is full. */
    @GameTest(template = ROOM, batch = CABINS)
    public static void livestockComesUpOnlyIntoRoom(GameTestHelper h) {
        BlockPos lift = hullLift(h);
        ServerPlayer owner = aboard(h, name("drover"));
        CabinState.Cabin cabin = home(h, owner);
        ServerLevel level = cabins(h), ark = ark(h);
        CabinPlot plot = cabin.plot();
        BlockPos c = plot.centre();
        List<ArmorStand> stands = new ArrayList<>();
        Cow cow = EntityType.COW.create(ark);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(Cabins.roomLoaded(level, plot), "the new room is not loaded yet"))
                .thenExecute(() -> {
                    for (int i = 0; i < CabinTier.T1.cap(); i++) {
                        ArmorStand stand = new ArmorStand(level, c.getX() - 2.5 + i % 4, c.getY(), c.getZ() - 1.5 + i / 4);
                        h.assertTrue(level.addFreshEntity(stand), "an armour stand was refused before the cap");
                        stands.add(stand);
                    }
                    standAt(owner, plot.lift(CabinTier.T1));
                    h.assertTrue(press(owner, plot.lift(CabinTier.T1), Act.BACK).isEmpty() && owner.level() == ark, "the owner did not go back down");
                    standAt(owner, lift);
                    cow.moveTo(owner.getX() + 1, owner.getY(), owner.getZ());
                    cow.setNoAi(true);
                    ark.addFreshEntity(cow);
                    cow.setLeashedTo(owner, true);
                    h.assertTrue(press(owner, lift, Act.HOME).isEmpty() && owner.level() == level, "the owner did not go up");
                    h.assertTrue(cow.level() == ark && !cow.isRemoved(), "the cow came up into a full cabin");
                    stands.getFirst().discard();
                    standAt(owner, plot.lift(CabinTier.T1));
                    h.assertTrue(press(owner, plot.lift(CabinTier.T1), Act.BACK).isEmpty(), "the owner did not go back down");
                    standAt(owner, lift);
                    cow.moveTo(owner.getX() + 1, owner.getY(), owner.getZ());
                    cow.setLeashedTo(owner, true);
                    h.assertTrue(press(owner, lift, Act.HOME).isEmpty(), "the owner did not go up");
                    h.assertTrue(cow.isRemoved(), "the cow did not come up into a cabin with room for it");
                })
                .thenWaitUntil(() -> h.assertTrue(CabinRoom.counted(level, plot, cabin.tier()).stream().filter(Cow.class::isInstance).count() == 1,
                        "the cow that came up is not in the cabin"))
                .thenExecute(() -> TestPlayers.leave(owner))
                .thenSucceed();
    }

    /** Shulker boxes are placed in no cabin, not even the owner's; a chest is. */
    @GameTest(template = ROOM, batch = CABINS)
    public static void someBlocksStayOutOfCabins(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("packer"));
        CabinState.Cabin cabin = home(h, owner);
        ServerLevel level = cabins(h);
        BlockPos spot = cabin.plot().centre().north(2);
        h.assertTrue(level.isEmptyBlock(spot), "blocked test site between berth and desk");
        use(owner, new ItemStack(Items.SHULKER_BOX), spot.below(), Direction.UP);
        h.assertTrue(level.getBlockState(spot).isAir() && owner.getMainHandItem().is(Items.SHULKER_BOX), "a shulker box went into a cabin");
        use(owner, new ItemStack(Items.CHEST), spot.below(), Direction.UP);
        h.assertTrue(level.getBlockState(spot).is(Blocks.CHEST), "a chest did not go into a cabin");
        TestPlayers.leave(owner);
        h.succeed();
    }

    /** A guest list holds 64 names; the 65th is refused, and the screen's lists still go over the wire. */
    @GameTest(template = ROOM, batch = CABINS)
    public static void aGuestListHoldsSixtyFour(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("popular")), late = aboard(h, name("late"));
        CabinState.Cabin cabin = home(h, owner);
        CabinState state = CabinState.get(h.getLevel().getServer());
        for (int i = 0; i < CabinState.MAX_GUESTS; i++) h.assertTrue(state.addGuest(cabin, UUID.randomUUID(), "guest" + i), "guest " + i + " refused");
        h.assertTrue(Cabins.addGuest(owner, late.getGameProfile().getName()).isPresent() && !cabin.guests().containsKey(late.getUUID()),
                "a 65th guest went on the list");
        io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
        CabinPayloads.CabinView.STREAM_CODEC.encode(wire, CabinLifts.view(owner, cabin.plot().lift(cabin.tier()), false));
        h.assertTrue(CabinPayloads.CabinView.STREAM_CODEC.decode(wire).guests().size() == CabinState.MAX_GUESTS, "the full guest list did not go over the wire");
        TestPlayers.leave(late);
        TestPlayers.leave(owner);
        h.succeed();
    }

    /**
     * A visitor's bow and snowballs are not used, and nothing a visitor does damages the owner's things: neither a blow nor
     * an arrow of theirs (standing in for other mods' weapons, which hurt what they hit straight away) hurts the cow or
     * knocks the item out of a frame. The owner's do.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void visitorsShootAndHurtNothing(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("rancher")), visitor = aboard(h, name("archer"));
        CabinState.Cabin cabin = home(h, owner);
        Cabins.addGuest(owner, visitor.getGameProfile().getName());
        h.assertTrue(visit(visitor, hullLift(h), owner).isEmpty(), "the guest did not go in");
        ServerLevel level = cabins(h);
        CabinPlot plot = cabin.plot();
        BlockPos c = plot.centre();
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(c.getX() + 2.5, c.getY(), c.getZ() - 1.5);
        cow.setNoAi(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(Cabins.roomLoaded(level, plot), "the new room is not loaded yet")).thenExecute(() -> {
            h.assertTrue(level.addFreshEntity(cow), "no cow in the cabin");
            ItemFrame frame = new ItemFrame(level, c.offset(0, 1, -CabinTier.T1.half()), Direction.SOUTH);
            frame.setItem(new ItemStack(Items.COMPASS));
            h.assertTrue(level.addFreshEntity(frame), "no item frame in the cabin");
            ItemStack snowballs = new ItemStack(Items.SNOWBALL, 4);
            visitor.setItemInHand(InteractionHand.MAIN_HAND, snowballs);
            visitor.gameMode.useItem(visitor, level, snowballs, InteractionHand.MAIN_HAND);
            h.assertTrue(snowballs.getCount() == 4, "a visitor threw a snowball");
            ItemStack bow = new ItemStack(Items.BOW);
            visitor.setItemInHand(InteractionHand.MAIN_HAND, bow);
            visitor.getInventory().add(new ItemStack(Items.ARROW, 8));
            visitor.gameMode.useItem(visitor, level, bow, InteractionHand.MAIN_HAND);
            h.assertFalse(visitor.isUsingItem(), "a visitor drew a bow");
            float health = cow.getHealth();
            h.assertFalse(cow.hurt(level.damageSources().playerAttack(visitor), 4), "a visitor's blow hurt the owner's cow");
            net.minecraft.world.entity.projectile.Arrow arrow = new net.minecraft.world.entity.projectile.Arrow(level, visitor, new ItemStack(Items.ARROW), null);
            h.assertFalse(cow.hurt(level.damageSources().arrow(arrow, visitor), 4), "a visitor's arrow hurt the owner's cow");
            h.assertTrue(cow.getHealth() == health, "the cow lost health to a visitor");
            h.assertFalse(frame.hurt(level.damageSources().playerAttack(visitor), 1) || frame.hurt(level.damageSources().arrow(arrow, visitor), 1),
                    "a visitor's blow or shot hit the owner's item frame");
            h.assertTrue(frame.isAlive() && frame.getItem().is(Items.COMPASS), "a visitor knocked the compass out of the owner's frame");
            ItemStack ownSnowballs = new ItemStack(Items.SNOWBALL, 4);
            owner.setItemInHand(InteractionHand.MAIN_HAND, ownSnowballs);
            owner.gameMode.useItem(owner, level, ownSnowballs, InteractionHand.MAIN_HAND);
            h.assertTrue(ownSnowballs.getCount() == 3, "the owner could not throw a snowball in their own cabin");
            h.assertTrue(cow.hurt(level.damageSources().playerAttack(owner), 4) && cow.getHealth() < health, "the owner could not hurt their own cow");
            h.assertTrue(frame.hurt(level.damageSources().playerAttack(owner), 1) && frame.getItem().isEmpty(), "the owner could not knock the compass out of their frame");
            TestPlayers.leave(visitor);
            TestPlayers.leave(owner);
        }).thenSucceed();
    }

    // ---- Lifts.

    @GameTest(template = ROOM, batch = CABINS)
    public static void oldLiftsKeepTheirAddresses(GameTestHelper h) {
        ServerLevel ark = ark(h);
        BlockPos pos = ArkConfig.ship().hullCenter().offset(-20, 1, 20);
        BlockState lower = ArkBlocks.CABIN_LIFT.get().defaultBlockState();
        ark.setBlockAndUpdate(pos, lower);
        ark.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        CabinLiftBlock.restoreDeckLift(ark, pos);
        h.assertTrue(ark.getBlockState(pos.above()).is(Blocks.STONE), "retrofit replaced a block above a lift");
        ark.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        CabinLiftBlock.restoreDeckLift(ark, pos);
        h.assertTrue(ark.getBlockState(pos.above()) == lower.cycle(CabinLiftBlock.HALF), "missing deck canopy");
        ark.removeBlock(pos.above(), false);
        h.assertTrue(ark.getBlockState(pos).isAir(), "orphaned lift base");
        ServerPlayer owner = aboard(h, name("legacy"));
        CabinPlot plot = home(h, owner).plot();
        ServerLevel room = cabins(h);
        BlockPos base = plot.lift(CabinTier.T1);
        room.setBlockAndUpdate(base, ArkBlocks.CABIN_WALL.get().defaultBlockState());
        h.assertTrue(room.getBlockState(base.above()).isAir(), "orphaned upper half");
        room.setBlockAndUpdate(base.above(), lower);
        CabinLiftBlock.restoreRoomLift(room, base);
        assertBoundary(h, room, plot, CabinTier.T1);
        standAt(owner, base);
        h.assertTrue(press(owner, base, Act.BACK).isEmpty() && owner.level() == ark, "old room lost its way back");
        TestPlayers.leave(owner);
        h.succeed();
    }

    private static void panel(ServerPlayer player, BlockPos base, double height) {
        BlockPos top = base.above();
        Vec3 key = Vec3.atBottomCenterOf(top).add(0, height / 16, 5.0 / 16);
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(key, Direction.NORTH, top, false));
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void walkInsideAndUseTheHouseKey(GameTestHelper h) {
        ServerPlayer player = aboard(h, name("walk"));
        ServerLevel ark = ark(h);
        BlockPos lift = hullLift(h);
        h.assertTrue(ark.getBlockState(lift).getValue(CabinLiftBlock.WIDE), "the default lift is still compact");
        player.teleportTo(lift.getX() + 0.5, lift.getY(), lift.getZ() - 2.5);
        panel(player, lift, 8);
        h.assertTrue(player.level() == ark && press(player, lift, Act.HOME).isPresent(), "rode from outside");
        player.setOnGround(true);
        player.move(MoverType.PLAYER, new Vec3(0, 0, 1));
        h.assertTrue(CabinLiftBlock.inside(player, lift) && ark.noCollision(player), "cannot walk through doorway");
        panel(player, lift, 3);
        h.assertTrue(player.level() == ark, "menu key started a trip");
        panel(player, lift, 8);
        h.assertTrue(player.level() == cabins(h), "house key did not take player home");
        BlockPos back = cabin(h, player).plot().lift(CabinTier.T1);
        standAt(player, back);
        panel(player, back, 8);
        h.assertTrue(player.level() == ark && player.blockPosition().equals(lift.north(3)), "return key failed");
        TestPlayers.leave(player);
        h.succeed();
    }

    /**
     * Down from a cabin is to the lift one came up by: the arrivals hall's, or another; if that lift is gone, the arrivals
     * hall.
     */
    @GameTest(template = ROOM, batch = CABINS)
    public static void backDownIsToTheLiftOneCameBy(GameTestHelper h) {
        ServerLevel ark = ark(h);
        BlockPos hall = hullLift(h);
        ServerPlayer player = aboard(h, name("rider"));
        CabinPlot plot = home(h, player).plot();
        BlockPos up = plot.lift(CabinTier.T1);
        standAt(player, up);
        h.assertTrue(press(player, up, Act.BACK).isEmpty() && player.level() == ark && player.blockPosition().equals(hall.north(3))
                && Mth.degreesDifferenceAbs(player.getYRot(), 180) < 1, "down from the cabin is not at the arrivals hall's lift, facing away from it");
        // Out on the hull's deck, clear of its rooms and berths.
        BlockPos other = ArkConfig.ship().hullCenter().offset(20, 1, 20);
        try {
            BlockState lower = ArkBlocks.CABIN_LIFT.get().defaultBlockState().setValue(FacingBlock.FACING, Direction.WEST);
            ark.setBlockAndUpdate(other, lower);
            ark.setBlockAndUpdate(other.above(), lower.cycle(CabinLiftBlock.HALF));
            standAt(player, other);
            h.assertTrue(press(player, other, Act.HOME).isEmpty() && player.getData(Cabins.CAME_FROM).pos().equals(other), "up by the other lift, it was not noted");
            standAt(player, up);
            h.assertTrue(press(player, up, Act.BACK).isEmpty() && player.blockPosition().equals(other.west()), "down was not at the other lift, but " + player.blockPosition());
            standAt(player, other);
            h.assertTrue(press(player, other, Act.HOME).isEmpty(), "the other lift did not take the player up");
            ark.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState());
            standAt(player, up);
            h.assertTrue(press(player, up, Act.BACK).isEmpty(), "with the lift gone, there was no way down");
            BlockPos arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow().pos();
            h.assertTrue(player.level() == ark && player.blockPosition().equals(arrivals), "with the lift gone, down was at " + player.blockPosition() + ", not the arrivals hall");
            h.assertTrue(press(player, hall, Act.BACK).isPresent(), "the hull's lift took a player back down from nowhere");
        } finally {
            ark.setBlockAndUpdate(other, Blocks.AIR.defaultBlockState());
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void fixedFoyerAndSixPodsSurviveEveryTier(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("suite"));
        var cabin = home(h, owner);
        var plot = cabin.plot();
        var c = plot.centre();
        var level = cabins(h);
        var lift = plot.lift(cabin.tier());
        var workshop = c.offset(10, 0, 20);
        h.assertTrue(level.getBlockState(lift).getValue(CabinLiftBlock.WIDE), "foyer has no wide lift");
        h.assertTrue(plot.chunks().size() == 6, "suite crossed the chunk budget");
        int equipment = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(6, 0, 15), c.offset(14, 4, 25))) {
            if (level.getBlockState(p).is(ArkBlocks.SUITE_DETAIL.get())) continue;
            if (level.getBlockState(p).isAir()) {
                h.assertTrue(CabinGuard.mayEdit(owner, level, p), "workshop not usable at " + p);
            } else {
                h.assertTrue(!CabinGuard.mayEdit(owner, level, p), "station unprotected at " + p);
                equipment++;
            }
        }
        h.assertTrue(equipment == 77 && level.isEmptyBlock(workshop), "missing station or obstructed aisle");
        level.setBlockAndUpdate(workshop, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity)level.getBlockEntity(workshop)).setItem(0, new ItemStack(Items.GOLD_INGOT, 7));
        for (var tier : CabinTier.values()) {
            h.assertTrue(Cabins.grow(owner, tier) && plot.lift(tier).equals(lift), "lift moved at " + tier);
            for (int z = tier.half() + 1; z <= 22; z++) {
                var path = c.south(z);
                h.assertTrue(Cabins.roomAt(level, path).isPresent()
                        && (level.getBlockState(path).isAir() || z == tier.half() + 1 && level.getBlockState(path).is(ArkBlocks.SUITE_DETAIL.get()))
                        && level.getBlockState(path.above()).isAir() && !level.getBlockState(path.below()).isAir(), "blocked route at " + path);
            }
            int halves = 0;
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-14, 0, 15), c.offset(-6, 0, 25))) {
                if (level.getBlockState(p).is(ArkBlocks.RECOVERY_POD.get())) {
                    halves++;
                    h.assertTrue(Cabins.roomAt(level,p).isPresent() && !CabinGuard.mayEdit(owner,level,p), "unprotected pod");
                }
            }
            h.assertTrue(halves == 12, "expected six recovery beds, got " + halves + " halves");
            h.assertTrue(((ChestBlockEntity)level.getBlockEntity(workshop)).getItem(0).getCount() == 7, "lost workshop contents");
        }
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void oldLiftBecomesAnEntranceWithoutMovingStorage(GameTestHelper h) {
        var owner = aboard(h, name("old_suite"));
        var cabin = home(h, owner);
        var plot = cabin.plot();
        var level = cabins(h);
        var c = plot.centre();
        var lift = plot.lift(CabinTier.T1);
        var wall = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        // Restore the previous two-block control and a furnished interior, with no wing south of it.
        for (var p : BlockPos.betweenClosed(c.offset(-15,-1,5), c.offset(15,5,26)))
            if (!level.getBlockState(p).isAir()) level.removeBlock(p, false);
        var legacy = c.south(4);
        for (int side = -1; side <= 1; side++) for (int y = 0; y < 3; y++)
            level.setBlockAndUpdate(legacy.offset(side,y,0), wall);
        var lower = ArkBlocks.CABIN_LIFT.get().defaultBlockState();
        level.setBlockAndUpdate(legacy, lower);
        level.setBlockAndUpdate(legacy.above(), lower.cycle(CabinLiftBlock.HALF));
        var chest = c.east();
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var box = (ChestBlockEntity)level.getBlockEntity(chest);
        box.setItem(1, new ItemStack(Items.DIAMOND, 5));
        h.assertTrue(Cabins.home(owner, owner.getData(Cabins.CAME_FROM)).isEmpty(), "migration failed");
        h.assertTrue(level.getBlockState(lift).getValue(CabinLiftBlock.WIDE)
                && owner.blockPosition().equals(plot.door(CabinTier.T1)), "did not arrive in the foyer");
        h.assertTrue(level.getBlockState(legacy.above()).isAir() && level.getBlockState(legacy).is(ArkBlocks.SUITE_DETAIL.get()),
                "old controls still block the way");
        h.assertTrue(level.getBlockEntity(chest) == box && box.getItem(1).getCount() == 5, "storage replaced");
        var bench = c.offset(-2,0,25);
        owner.teleportTo(bench.getX() + .5, bench.getY(), bench.getZ() - .5);
        h.assertTrue(dev.apoc.ark.battery.WatchSeat.sit(owner, bench), "foyer bench could not be used");
        owner.stopRiding();
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void productionSurvivesSavePauseAndFullInventory(GameTestHelper h) {
        var owner = aboard(h, name("production"));
        var room = home(h, owner);
        var supply = room.supplies.job(0);
        var inv = owner.getInventory();
        inv.setItem(0, new ItemStack(Items.COAL, 6));
        for (int n = 0; n < 5; n++) h.assertTrue(supply.feed(inv), "coal refused");
        h.assertTrue(!supply.feed(inv) && inv.getItem(0).getCount() == 1, "fuel overflow");
        for (int n = 0; n < 59; n++) supply.advance(owner);
        h.assertTrue(supply.stock() == 0 && supply.progress() == 177, "early delivery");
        supply.pause();
        h.assertTrue(!supply.advance(owner) && supply.charges() == 5, "charged while stopped");
        var registries = owner.registryAccess();
        var saved = CabinState.get(owner.server).save(new CompoundTag(), registries);
        var copy = CabinState.load(saved, registries).of(owner.getUUID()).orElseThrow().supplies.job(0);
        h.assertTrue(copy.paused() && copy.progress() == 177 && copy.charges() == 5, "production lost on reload");
        copy.pause();
        h.assertTrue(copy.advance(owner) && copy.stock() == 1 && !copy.select(ResourceLocation.parse("minecraft:torch"), owner), "mixed products");
        for (int n = 0; n < 400; n++) copy.advance(owner);
        h.assertTrue(copy.stock() == 5 && copy.charges() == 0 && !copy.advance(owner), "unbounded output");
        for (int i = 0; i < inv.items.size(); i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
        h.assertTrue(!copy.collect(inv) && copy.stock() == 5, "full inventory lost goods");
        inv.setItem(1, new ItemStack(Items.BREAD, 62));
        h.assertTrue(copy.collect(inv) && copy.stock() == 3 && inv.getItem(1).getCount() == 64, "partial delivery");
        inv.setItem(2, ItemStack.EMPTY);
        h.assertTrue(copy.collect(inv) && inv.getItem(2).getCount() == 3 && !copy.collect(inv), "repeat delivery");
        h.assertTrue(copy.advance(owner) && copy.select(ResourceLocation.parse("minecraft:torch"), owner) && copy.progress() == 0
                && copy.id().equals(ResourceLocation.parse("minecraft:torch")), "recipe switch kept old work");
        var ammo = room.ammunition.job(0);
        for (int n = 0; n < 90; n++) ammo.advance(owner);
        h.assertTrue(ammo.stock() == ammo.product().batch() && !WorkshopPlans.sample(true, ammo.id()).isEmpty(), "no free batch");
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void workshopRetrofitAndControls(GameTestHelper h) {
        var owner = aboard(h, name("factory"));
        var level = cabins(h);
        var room = home(h, owner);
        var at = room.plot().centre().offset(12, 0, 24);
        for (BlockPos p : BlockPos.betweenClosed(at.west(), at.east().above().south())) level.removeBlock(p, false);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        Cabins.home(owner, owner.getData(Cabins.CAME_FROM));
        h.assertTrue(level.getBlockEntity(at) instanceof ChestBlockEntity && level.isEmptyBlock(at.east()), "partial retrofit");
        level.removeBlock(at, false);
        Cabins.home(owner, owner.getData(Cabins.CAME_FROM));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() - 1);
        var hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false);
        level.getBlockState(at).useWithoutItem(level, owner, hit);
        h.assertTrue(owner.containerMenu instanceof WorkshopMenu, "line not usable");
        WorkshopMenu menu = (WorkshopMenu)owner.containerMenu;
        h.assertTrue(menu.clickMenuButton(owner, WorkshopMenu.LIMIT) && room.supplies.job(0).target() == 1, "target unchanged");
        var other = aboard(h, name("foreign"));
        h.assertTrue(!menu.clickMenuButton(other, WorkshopMenu.PAUSE) && !room.supplies.job(0).paused(), "visitor controlled line");
        h.assertTrue(!menu.clickMenuButton(owner, 125), "unknown command");
        level.removeBlock(at.east(), false);
        h.assertTrue(!menu.stillValid(owner) && !menu.clickMenuButton(owner, WorkshopMenu.SELECT), "incomplete line");
        TestPlayers.leave(other);
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 110)
    public static void workshopRunsAwayFromHomeButNotOffline(GameTestHelper h) {
        var owner = aboard(h, name("factorytimer"));
        var room = home(h, owner);
        var level = cabins(h);
        var sign = room.plot().centre().offset(13, 2, 25);
        var line = room.supplies.job(0);
        line.cycleTarget();
        for (int i = 1; i < line.product().seconds(1); i++) line.advance(owner);
        h.assertTrue(Cabins.back(owner).isEmpty() && owner.level() != level, "still at home");
        h.runAfterDelay(26, () -> {
            h.assertTrue(line.stock() == 1 && line.progress() == 0, "no delivery while away");
            h.assertTrue(level.getBlockState(sign).getValue(dev.apoc.ark.cabin.WorkshopUnit.CELL) == 58, "no full lamp");
            h.assertTrue(room.ammunition.job(0).progress() > 0, "second lane did not run");
            int elapsed = room.ammunition.job(0).progress();
            TestPlayers.leave(owner);
            h.runAfterDelay(26, () -> {
                h.assertTrue(room.ammunition.job(0).progress() == elapsed, "offline production");
                h.succeed();
            });
        });
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void workshopUpgradeAndIndependentJobs(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("shoptiers"));
        var room = home(h, owner);
        var level = cabins(h);
        var machine = room.supplies;
        BlockPos base = room.plot().centre().offset(12, 0, 24);
        owner.teleportTo(base.getX() + .5, base.getY(), base.getZ() - 1);
        level.getBlockState(base).useWithoutItem(level, owner,
                new BlockHitResult(Vec3.atCenterOf(base), Direction.NORTH, base, false));
        var panel = (WorkshopMenu)owner.containerMenu;
        var drive = (WorkshopDrive.Motor)level.getBlockEntity(base);
        var inv = owner.getInventory();
        inv.clearContent();
        inv.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        h.assertTrue(!panel.clickMenuButton(owner, WorkshopMenu.UPGRADE) && inv.getItem(0).getCount() == 6,
                "partial payment lost material");
        h.assertTrue(!panel.clickMenuButton(owner, WorkshopMenu.STRIDE + WorkshopMenu.PAUSE), "locked job accessible");
        var beef = ResourceLocation.parse("minecraft:cooked_beef");
        h.assertTrue(!panel.clickMenuButton(owner, WorkshopMenu.SELECT + panel.sheet.index(beef)), "early product");
        for (int n = 0; n < 90; n++) machine.job(0).advance(owner);
        for (int tier = 2; tier <= 5; tier++) {
            inv.clearContent();
            for (var e : panel.sheet.bill().entrySet()) {
                ItemStack material = new ItemStack(BuiltInRegistries.ITEM.get(e.getKey()), e.getValue());
                inv.add(material);
            }
            h.assertTrue(panel.clickMenuButton(owner, WorkshopMenu.UPGRADE) && inv.isEmpty(), "bill at tier " + tier);
            h.assertTrue(!panel.stillValid(owner), "old menu can replay payment");
            panel = (WorkshopMenu)owner.containerMenu;
            h.assertTrue(machine.tier() == tier && machine.slots() == (tier + 1) / 2, "wrong number of jobs");
            h.assertTrue(machine.job(0).progress() == machine.job(0).product().seconds(tier) / 2, "work not rescaled");
        }
        h.assertTrue(!panel.clickMenuButton(owner, WorkshopMenu.UPGRADE) && room.ammunition.tier() == 1, "upgrade leak");
        int two = WorkshopMenu.STRIDE, three = two * 2;
        h.assertTrue(panel.clickMenuButton(owner, two + WorkshopMenu.SELECT + panel.sheet.index(beef)), "no beef");
        h.assertTrue(panel.clickMenuButton(owner, three + WorkshopMenu.SELECT
                + panel.sheet.index(ResourceLocation.parse("minecraft:pumpkin_pie"))), "no pie");
        h.assertTrue(drive.rate() > 0, "motor idle");
        panel.clickMenuButton(owner, two + WorkshopMenu.PAUSE);
        for (int sec = 0; sec < 120; sec++) for (int i = 0; i < 3; i++) machine.job(i).advance(owner);
        h.assertTrue(machine.job(0).stock() == 1 && machine.job(1).progress() == 0
                && machine.job(2).stock() == 1 && drive.rate() > 0, "jobs not independent");
        panel.clickMenuButton(owner, WorkshopMenu.PAUSE);
        panel.clickMenuButton(owner, three + WorkshopMenu.PAUSE);
        h.assertTrue(drive.rate() == 0 && drive.cycle(0) == drive.cycle(.99f), "paused motor drift");
        var copy = new Production(false);
        copy.load(machine.save());
        h.assertTrue(copy.tier() == 5 && copy.job(1).id().equals(beef) && copy.job(2).paused()
                && copy.job(2).stock() == 1 && copy.job(0).progress() == 75, "jobs lost after save");
        panel.clickMenuButton(owner, two + WorkshopMenu.PAUSE);
        h.assertTrue(drive.rate() > 0 && panel.clickMenuButton(owner, three + WorkshopMenu.TAKE)
                && machine.job(0).stock() == 1 && inv.contains(new ItemStack(Items.PUMPKIN_PIE)), "wrong tray");
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void workshopLegacySaveAndConfigGuards(GameTestHelper h) {
        var legacy = new CompoundTag();
        legacy.putString("product", "minecraft:torch");
        legacy.putInt("stock", 12);
        legacy.putInt("target", 4);
        legacy.putInt("progress", 81);
        legacy.putInt("charges", 2);
        legacy.putBoolean("paused", true);
        var line = new Production(false);
        line.load(legacy);
        var first = line.job(0);
        h.assertTrue(line.slots() == 1 && first.stock() == 12 && first.progress() == 81 && first.limit() == 16
                && first.charges() == 2 && first.paused() && line.job(1).id() == null, "migration lost old tray");
        var plans = WorkshopPlans.get(true);
        var win = plans.find(ResourceLocation.parse("tacz:308"));
        h.assertTrue(win.level() == 5 && win.blueprint().isPresent() && !win.learned(null), "lost blueprint gate");
        var json = WorkshopPlans.Plan.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, plans).getOrThrow().getAsJsonObject();
        var products = json.getAsJsonArray("products");
        products.add(products.get(0).deepCopy());
        h.assertTrue(WorkshopPlans.Plan.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).isError(), "duplicate accepted");
        products.remove(products.size() - 1);
        products.get(0).getAsJsonObject().getAsJsonArray("seconds").set(0, new com.google.gson.JsonPrimitive(0));
        h.assertTrue(WorkshopPlans.Plan.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).isError(), "zero time");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS)
    public static void bathDeckRoutesAndPatterns(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("bath"));
        var room = home(h, owner);
        var plot = room.plot();
        var level = cabins(h);
        var lift = plot.lift(room.tier());
        var downstairs = BathDeck.lift(plot);
        var c = BathDeck.centre(plot);
        var bag = owner.getInventory();
        var first = owner.getData(Cabins.CAME_FROM);
        h.assertTrue(room.bath() == CabinDesign.PARLOUR && level.isEmptyBlock(c), "unexpected initial deck");
        standAt(owner, lift);
        h.assertTrue(CabinDesign.apply(owner, "onsen").isPresent(), "free template");
        bag.setItem(7, new ItemStack(ArkItems.PATTERNS.get(CabinDesign.ONSEN).get(), 2));
        level.setBlockAndUpdate(c, Blocks.CHEST.defaultBlockState());
        h.assertTrue(CabinDesign.apply(owner, "onsen").isPresent() && bag.getItem(7).getCount() == 2
                && level.getBlockEntity(c) instanceof ChestBlockEntity && level.isEmptyBlock(downstairs), "destructive retrofit");
        level.removeBlock(c, false);
        h.assertTrue(press(owner, lift, Act.BATH).isEmpty() && owner.blockPosition().equals(downstairs.north(3)), "bath arrival");
        h.assertTrue(Cabins.roomAt(level, c).orElseThrow() == room && !CabinGuard.mayEdit(owner, level, c)
                && !CabinGuard.mayEdit(owner, level, c.below()), "unprotected bath");
        for (var p : BlockPos.betweenClosed(c.offset(-8,-1,-7), c.offset(8,6,10)))
            h.assertTrue(plot.chunks().contains(new ChunkPos(p)), "extra ticket outside plot " + p);
        var valve = c.offset(7, 1, -2);
        var spray = valve.west().above();
        owner.teleportTo(valve.getX() - .75, c.getY(), valve.getZ() + 1.5);
        for (int expected : new int[]{BathFitting.RUNNING, BathFitting.SHOWER}) {
            level.getBlockState(valve).useWithoutItem(level, owner,
                    new BlockHitResult(Vec3.atCenterOf(valve), Direction.WEST, valve, false));
            h.assertTrue(level.getBlockState(spray).getValue(BathFitting.CELL) == expected, "shower switch");
        }
        h.assertTrue(press(owner, lift, Act.BATH).isPresent(), "remote travel");
        h.assertTrue(CabinDesign.apply(owner, "onsen").isPresent() && bag.getItem(7).getCount() == 2, "occupied deck changed");
        standAt(owner, downstairs);
        for (var design : new CabinDesign[]{CabinDesign.SENTO, CabinDesign.THERMAE, CabinDesign.ONSEN,
                CabinDesign.PARLOUR, CabinDesign.ONSEN}) {
            if (design.pattern && design != CabinDesign.ONSEN)
                bag.setItem(6, new ItemStack(ArkItems.PATTERNS.get(design).get()));
            var action = new CabinPayloads.CabinAction(downstairs, Act.DECORATE, owner.getUUID(), design.id(), 0);
            h.assertTrue(CabinLifts.act(owner, action).isEmpty() && room.bath() == design, "switch " + design);
            h.assertTrue(level.noCollision(owner) && level.getBlockState(c.north(3)).is(Blocks.WATER), "blocked lift or missing pool");
        }
        h.assertTrue(bag.getItem(7).getCount() == 1 && room.selected(CabinDesign.IVORY), "pattern charged twice or changed ceiling");
        for (var p : BlockPos.betweenClosed(c.offset(-6,0,-5), c.offset(6,0,2))) {
            if (!level.getBlockState(p).is(Blocks.WATER)) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                var next = level.getBlockState(p.relative(direction));
                h.assertTrue(next.is(Blocks.WATER) || next.is(ArkBlocks.BATH.get())
                        && next.getValue(BathFitting.CELL) >= BathFitting.STONE_BANK + 12, "water above low step");
            }
        }
        var state = CabinState.get(owner.server);
        var saved = CabinState.load(state.save(new CompoundTag(), owner.registryAccess()), owner.registryAccess())
                .of(owner.getUUID()).orElseThrow();
        h.assertTrue(saved.bath() == CabinDesign.ONSEN && saved.unlocked(CabinDesign.THERMAE)
                && saved.unlocked(CabinDesign.SENTO), "lost bath after save");
        h.assertTrue(press(owner, downstairs, Act.BATH).isEmpty() && owner.blockPosition().equals(plot.door(room.tier()))
                && first.equals(owner.getData(Cabins.CAME_FROM)), "lift lost origin");
        h.assertTrue(Cabins.grow(owner, CabinTier.T5) && level.getBlockState(c.north(3)).is(Blocks.WATER), "growth damaged baths");
        standAt(owner, lift);
        h.assertTrue(press(owner, lift, Act.BACK).isEmpty() && owner.level() == ark(h), "could not leave");
        TestPlayers.leave(owner);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 100)
    public static void soakingAndGuestSafety(GameTestHelper h) {
        ServerPlayer owner = aboard(h, name("soak"));
        var room = home(h, owner);
        var plot = room.plot();
        var level = cabins(h);
        var lift = plot.lift(room.tier());
        var c = BathDeck.centre(plot);
        var guest = aboard(h, name("bguest"));
        CabinState.get(owner.server).addGuest(room, guest.getUUID(), guest.getGameProfile().getName());
        h.assertTrue(visit(guest, hullLift(h), owner).isEmpty(), "visit failed");
        standAt(guest, lift);
        h.assertTrue(press(guest, lift, Act.BATH).isEmpty(), "approved guest cannot enter");
        var seat = c.north(3);
        guest.teleportTo(seat.getX() + .5, seat.getY(), seat.getZ() + .5);
        level.getBlockState(seat.below()).useWithoutItem(level, guest,
                new BlockHitResult(Vec3.atCenterOf(seat.below()), Direction.UP, seat.below(), false));
        h.assertTrue(guest.isPassenger() && level.getBlockState(seat).is(Blocks.WATER), "cannot soak");
        h.assertTrue(!CabinGuard.mayTouch(owner, level, seat), "bucket can drain pool");
        standAt(owner, lift);
        owner.getInventory().setItem(6, new ItemStack(ArkItems.PATTERNS.get(CabinDesign.SENTO).get()));
        h.assertTrue(CabinDesign.apply(owner, "sento").isPresent() && !room.unlocked(CabinDesign.SENTO), "guest buried");
        h.runAfterDelay(28, () -> {
            h.assertTrue(guest.isPassenger(), "water dismounted guest");
            for (var p : BlockPos.betweenClosed(c.offset(-7,0,-6), c.offset(7,0,9))) {
                if (level.getBlockState(p).is(Blocks.WATER)) {
                    var floor = level.getBlockState(p.below());
                    h.assertTrue(floor.is(ArkBlocks.BATH.get()) && floor.getValue(BathFitting.CELL) <= BathFitting.HOT
                            && level.getFluidState(p).isSource(), "uncontained pool at " + p);
                }
            }
            guest.stopRiding();
            standAt(guest, BathDeck.lift(plot));
            h.assertTrue(CabinDesign.apply(guest, "sento").isPresent(), "guest redesigned host deck");
            h.assertTrue(press(guest, BathDeck.lift(plot), Act.BATH).isEmpty(), "guest stranded");
            h.assertTrue(CabinDesign.apply(owner, "sento").isEmpty(), "cannot redecorate after guest leaves");
            h.assertTrue(level.isEmptyBlock(c.south(2)), "water escaped pool");
            TestPlayers.leave(guest);
            TestPlayers.leave(owner);
            h.succeed();
        });
    }

    // ---- Catching up.

    /**
     * 24 wheat on wet farmland round water, lit, and the rest that must not catch up: a sapling, an adult. Put down
     * without their neighbours' shapes being updated: wheat next to a block just put down checks its light, and the light
     * of a room just built comes a few ticks later (it would pop off).
     */
    private static void farm(ServerLevel level, BlockPos c) {
        int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int dx = -2; dx <= 2; dx += 2) level.setBlock(c.offset(dx, 3, 0), Blocks.LIGHT.defaultBlockState(), quietly);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos p = c.offset(dx, 0, dz);
                if (dx == 0 && dz == 0) {
                    level.setBlock(p, Blocks.WATER.defaultBlockState(), quietly);
                    continue;
                }
                level.setBlock(p, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), quietly);
                level.setBlock(p.above(), Blocks.WHEAT.defaultBlockState(), quietly);
            }
        }
        level.setBlock(c.offset(-3, 0, 3), Blocks.DIRT.defaultBlockState(), quietly);
        level.setBlock(c.offset(-3, 1, 3), Blocks.OAK_SAPLING.defaultBlockState(), quietly);
    }

    private static int grown(ServerLevel level, BlockPos c) {
        int stages = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, 1, -2), c.offset(2, 1, 2))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof CropBlock crop) stages += crop.getAge(s);
        }
        return stages;
    }

    /**
     * The owner away for a long while: on coming back, the cabin's wheat grows (by its own rules, as many random ticks as
     * it missed), its calf grows up, both at most a day's worth; the sapling does not grow, the adult does not change.
     */
    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 200)
    public static void cropsAndYoungCatchUpOnTheTimeAway(GameTestHelper h) {
        ServerPlayer owner = TestPlayers.join(h.getLevel(), name("farmer"), p -> {});
        h.assertTrue(Cabins.grow(owner, CabinTier.T2), "no cabin for the farmer");
        CabinState.Cabin cabin = cabin(h, owner);
        ServerLevel level = cabins(h);
        BlockPos c = cabin.plot().centre();
        farm(level, c);
        Cow calf = EntityType.COW.create(level), adult = EntityType.COW.create(level);
        // Kept still: walking about, they would trample the wheat.
        calf.moveTo(c.getX() + 3.5, c.getY(), c.getZ() - 3.5);
        calf.setAge(-100_000);
        calf.setNoAi(true);
        adult.moveTo(c.getX() - 3.5, c.getY(), c.getZ() - 3.5);
        adult.setAge(20_000);
        adult.setNoAi(true);
        level.addFreshEntity(calf);
        level.addFreshEntity(adult);
        UUID calfId = calf.getUUID(), adultId = adult.getUUID();
        long day = ArkConfig.cabins().catchUpTicks();
        h.startSequence()
                .thenExecuteAfter(5, () -> TestPlayers.leave(owner))
                .thenExecute(() -> CabinState.get(h.getLevel().getServer()).seen(cabin, level.getGameTime() - 1_000_000))
                .thenExecuteAfter(2, () -> TestPlayers.rejoin(owner))
                .thenWaitUntil(() -> {
                    Entity back = level.getEntity(calfId);
                    h.assertTrue(back instanceof Cow cow && cow.getAge() > -100_000 + day / 2, "the calf did not catch up");
                })
                .thenExecute(() -> {
                    Cow back = (Cow) level.getEntity(calfId), grownUp = (Cow) level.getEntity(adultId);
                    h.assertTrue(back.getAge() <= -100_000 + day + 200, "the calf caught up on more than a day: " + back.getAge());
                    h.assertTrue(grownUp.getAge() > 20_000 - 200, "the adult caught up: " + grownUp.getAge());
                    int stages = grown(level, c);
                    h.assertTrue(stages >= 24, "the wheat grew only " + stages + " stages in all on catching up");
                    h.assertTrue(stages <= 24 * 7 - 24, "the wheat grew " + stages + " stages: more than a day's worth");
                    h.assertTrue(level.getBlockState(c.offset(-3, 1, 3)).is(Blocks.OAK_SAPLING), "the sapling caught up");
                    h.assertTrue(cabin.lastSeen() == CabinState.NEVER, "caught up, the time away is still owed (a crash would catch up again)");
                    ServerPlayer again = h.getLevel().getServer().getPlayerList().getPlayer(owner.getUUID());
                    if (again != null) TestPlayers.leave(again);
                })
                .thenSucceed();
    }

    /** Back in at once, or the first time ever, nothing catches up: the room ticks only as it does with its owner online. */
    @GameTest(template = ROOM, batch = CABINS, timeoutTicks = 120)
    public static void nothingCatchesUpWithoutTimeAway(GameTestHelper h) {
        ServerPlayer owner = TestPlayers.join(h.getLevel(), name("idler"), p -> {});
        h.assertTrue(Cabins.grow(owner, CabinTier.T2), "no cabin for the idler");
        CabinState.Cabin cabin = cabin(h, owner);
        ServerLevel level = cabins(h);
        BlockPos c = cabin.plot().centre();
        farm(level, c);
        h.startSequence()
                .thenExecuteAfter(5, () -> TestPlayers.leave(owner))
                .thenExecuteAfter(2, () -> TestPlayers.rejoin(owner))
                .thenIdle(60)
                .thenExecute(() -> {
                    int stages = grown(level, c);
                    h.assertTrue(stages <= 3, "the wheat grew " + stages + " stages with its owner away for two ticks");
                    ServerPlayer again = h.getLevel().getServer().getPlayerList().getPlayer(owner.getUUID());
                    if (again != null) TestPlayers.leave(again);
                })
                .thenSucceed();
    }

    // ---- Nobody about.

    /**
     * Batch {@value #ALONE}: with nobody in the cabins' dimension for well over the 300 ticks after which vanilla stops a
     * level's entities and block entities, a cabin whose owner is online (elsewhere) still runs: its furnace smelts, its
     * cow ticks.
     */
    @GameTest(template = ROOM, batch = ALONE, timeoutTicks = 800)
    public static void aCabinRunsWithNobodyInItsDimension(GameTestHelper h) {
        ServerLevel level = cabins(h);
        ServerPlayer owner = TestPlayers.join(h.getLevel(), name("away"), p -> {});
        h.assertTrue(Cabins.grow(owner, CabinTier.T1), "no cabin for the owner");
        CabinPlot plot = cabin(h, owner).plot();
        BlockPos c = plot.centre(), furnace = c.offset(-2, 0, -2);
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(c.getX() + 1.5, c.getY(), c.getZ() + 1.5);
        cow.setNoAi(true);
        UUID cowId = cow.getUUID();
        int[] before = new int[1];
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(Cabins.roomLoaded(level, plot), "the room is not loaded yet")))
                .thenExecute(() -> {
                    h.assertTrue(level.players().isEmpty(), "somebody is in the stand-in cabins' dimension");
                    // The room stands at 0 512 in the end in every run (endIsTheCabins). In a world kept from run to run the
                    // cows of the runs before are in it still, and once there are a T1's eight, no more come in; and their
                    // furnace too, with the iron they smelted, which would do for this run's.
                    CabinRoom.counted(level, plot, CabinTier.T1).forEach(Entity::discard);
                    level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
                    FurnaceBlockEntity box = (FurnaceBlockEntity) level.getBlockEntity(furnace);
                    box.clearContent();
                    box.setItem(0, new ItemStack(Items.RAW_IRON, 8));
                    box.setItem(1, new ItemStack(Items.COAL, 8));
                    h.assertTrue(level.addFreshEntity(cow), "no cow in the cabin");
                    before[0] = cow.tickCount;
                })
                .thenIdle(340)
                .thenExecute(() -> {
                    h.assertTrue(level.players().isEmpty(), "somebody came into the stand-in cabins' dimension");
                    Entity now = level.getEntity(cowId);
                    h.assertTrue(now != null && now.tickCount > before[0] + 300, "the cow stopped ticking with nobody about: "
                            + (now == null ? "gone" : now.tickCount - before[0] + " ticks in 340"));
                    ItemStack out = ((FurnaceBlockEntity) level.getBlockEntity(furnace)).getItem(2);
                    h.assertTrue(out.is(Items.IRON_INGOT), "the furnace stopped with nobody about: " + out);
                    TestPlayers.leave(owner);
                })
                .thenSucceed();
    }

    /**
     * Batch {@value #CRASH}: the server went down while the owner was online (their cabin owes no time: no logout noted
     * any). As the server starts, the cabin stands still from then; when the owner comes back after a while, the calf
     * catches up on that while.
     */
    // The room is generated far out on first use, and loaded again when the owner comes back: on other threads, which take
    // their time when the machine is busy (400 ticks was too few once, and 1000 too). The waits for them rest each tick.
    @GameTest(template = ROOM, batch = CRASH, timeoutTicks = 1000)
    public static void afterACrashTheTimeFromStartUpIsCaughtUp(GameTestHelper h) {
        ServerPlayer owner = TestPlayers.join(h.getLevel(), name("crashed"), p -> {});
        h.assertTrue(Cabins.grow(owner, CabinTier.T2), "no cabin for the owner");
        CabinState state = CabinState.get(h.getLevel().getServer());
        CabinState.Cabin cabin = cabin(h, owner);
        ServerLevel level = cabins(h);
        BlockPos c = cabin.plot().centre();
        Cow calf = EntityType.COW.create(level);
        calf.moveTo(c.getX() + 3.5, c.getY(), c.getZ() - 3.5);
        calf.setAge(-100_000);
        calf.setNoAi(true);
        UUID calfId = calf.getUUID();
        long[] started = new long[1];
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(Cabins.roomLoaded(level, cabin.plot()), "the room is not loaded yet")))
                .thenExecute(() -> h.assertTrue(level.addFreshEntity(calf), "no calf in the cabin"))
                .thenExecuteAfter(5, () -> {
                    TestPlayers.leave(owner);
                    // A crash: no logout, so nothing owed was noted. Then the server starts again.
                    state.seen(cabin, CabinState.NEVER);
                    Cabins.standingStill(h.getLevel().getServer());
                    started[0] = level.getGameTime();
                    h.assertTrue(cabin.lastSeen() == started[0], "starting up, the cabin was not noted as standing still");
                })
                .thenIdle(200)
                .thenExecute(() -> TestPlayers.rejoin(owner))
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(level.getEntity(calfId) instanceof Cow back && back.getAge() >= -100_000 + 190,
                        "the calf did not catch up on the time since start-up: " + (level.getEntity(calfId) instanceof Cow back ? "aged " + (back.getAge() + 100_000)
                        : "not loaded") + ", room loaded " + Cabins.roomLoaded(level, cabin.plot()))))
                .thenExecute(() -> {
                    ServerPlayer again = h.getLevel().getServer().getPlayerList().getPlayer(owner.getUUID());
                    if (again != null) TestPlayers.leave(again);
                })
                .thenSucceed();
    }
}
