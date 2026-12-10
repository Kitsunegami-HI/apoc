package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.map.Silhouette;
import dev.apoc.map.Silhouettes;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What is seen of the ark from the ground and from it: where it hangs, and the hull's silhouette. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class ArkSightTests {
    private static final String ROOM = "gametest/room";
    /** Ticks here run back to back, so a wait on another thread is made of ticks that each take some real time. */
    private static final int WAIT_TICKS = 2000;

    private ArkSightTests() {}

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theArkHangsOverItsAnchor(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkConfig.Ship ship = ArkConfig.ship();
        BoundingBox hull = ArkHull.box(server).orElseThrow();
        h.assertTrue(hull.isInside(ship.hullCenter()) && hull.minY() == ship.hullCenter().getY(), "the hull is not where it was placed: " + hull);
        ArkPlace place = ArkPlace.current(server).orElseThrow();
        h.assertTrue(place.dimension() == Level.NETHER && place.surface() == Level.OVERWORLD, "not from the ark to its surface: " + place);
        BlockPos over = new BlockPos(ArkDimensionTests.ANCHOR, ship.hoverHeight(), ArkDimensionTests.ANCHOR);
        h.assertTrue(place.over().equals(over), "not hoverHeight over the anchor: " + place);
        Vec3 corner = Vec3.atLowerCornerOf(over.offset(hull.minX() - ship.hullCenter().getX(), 0, hull.minZ() - ship.hullCenter().getZ()));
        h.assertTrue(place.cornerOverSurface().equals(corner), "the silhouette is not centred over the anchor: " + place.cornerOverSurface());
        h.assertTrue(Vec3.atLowerCornerOf(over).add(place.surfaceToAboard()).equals(Vec3.atLowerCornerOf(ship.hullCenter())),
                "the ground is not straight below the hull");
        h.succeed();
    }

    /** The hull as it stands, not as its template was: a block built onto it shows, in the middle of nothing but hull. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP, timeoutTicks = WAIT_TICKS)
    public static void theHullsSilhouetteIsTheHullAsItStands(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel ark = ArkDimension.level(server);
        BoundingBox hull = ArkHull.box(server).orElseThrow();
        BlockPos center = ArkConfig.ship().hullCenter();
        BlockPos mast = new BlockPos(center.getX(), hull.maxY(), center.getZ());
        BlockState before = ark.getBlockState(mast);
        ark.setBlock(mast, Blocks.STONE.defaultBlockState(), 3);
        CompletableFuture<Silhouette> sampling = ArkHull.sampleSilhouette(server).orElseThrow();
        h.startSequence()
                .thenWaitUntil(() -> {
                    LockSupport.parkNanos(5_000_000);
                    h.assertTrue(sampling.isDone(), "the silhouette has not been taken");
                })
                .thenExecute(() -> {
                    ark.setBlock(mast, before, 3);
                    Silhouette taken = sampling.join();
                    h.assertTrue(Silhouettes.get(ArkHull.SILHOUETTE).equals(Optional.of(taken)), "the silhouette taken is not the one kept");
                    h.assertTrue(taken.minX() == hull.minX() && taken.minY() == hull.minY() && taken.minZ() == hull.minZ(), "taken of another place");
                    int cx = (mast.getX() - hull.minX()) / Silhouette.CELL, cz = (mast.getZ() - hull.minZ()) / Silhouette.CELL;
                    h.assertFalse(taken.empty(cx, cz), "no hull in the middle of the silhouette");
                    h.assertTrue(taken.top(cx, cz) == mast.getY() && taken.bottom(cx, cz) == hull.minY(),
                            "the mast does not show: from " + taken.bottom(cx, cz) + " to " + taken.top(cx, cz));
                    h.assertTrue(taken.empty(0, 0), "the round deck fills the corner of its box");
                })
                .thenSucceed();
    }

    /** The hull's place is kept with the world: changing the config moves nothing until the hull is placed again. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theHullIsWhereItWasPlaced(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ArkConfig.Ship ship = ArkConfig.ship();
        BoundingBox box = ArkHull.box(server).orElseThrow();
        ArkPlace place = ArkPlace.current(server).orElseThrow();
        try {
            ArkConfig.overrideShip(new ArkConfig.Ship(ship.dimension(), ship.surface(), ship.anchor(), ship.landingRadius(), ship.hullTemplate(),
                    ship.hullCenter().offset(100, 10, 100), ship.hoverHeight(), ship.campTemplate()));
            h.assertTrue(ArkHull.box(server).equals(Optional.of(box)), "the hull moved with the config: " + ArkHull.box(server));
            h.assertTrue(ArkPlace.current(server).equals(Optional.of(place)), "the ark is seen elsewhere: " + ArkPlace.current(server));
        } finally {
            ArkConfig.overrideShip(ship);
        }
        ArkState reloaded = ArkState.load(ArkState.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        h.assertTrue(reloaded.box().equals(Optional.of(box)), "saved and read back, the hull is at " + reloaded.box());
        h.succeed();
    }

    /** With the hull and the ground in one dimension there is nothing far away to show. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void nothingToSeeFromItsOwnDimension(GameTestHelper h) {
        ArkConfig.Ship ship = ArkConfig.ship();
        try {
            ArkConfig.overrideShip(ship.over(ship.dimension(), 0, 0, ship.landingRadius()));
            h.assertTrue(ArkPlace.current(h.getLevel().getServer()).isEmpty(), "an ark over itself is shown");
        } finally {
            ArkConfig.overrideShip(ship);
        }
        h.succeed();
    }
}
