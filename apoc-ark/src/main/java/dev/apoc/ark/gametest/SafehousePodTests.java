package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Landing at a safehouse (#185), in batch {@value #SAFEHOUSES}: like {@value ArkDimensionTests#SHIP}, the nether is the
 * ark with the placeholder hull and the flat overworld the surface, the landing area x and z 0 to 512. There is no
 * apoc-facility here, so the batch brings its own safehouses ({@link #ON}); each test has its own.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class SafehousePodTests {
    private static final String ROOM = "gametest/room";
    static final String SAFEHOUSES = "apoc_ark.pod_safehouse";
    private static final int TIMEOUT = 600;
    /** The flat overworld's ground: where one's feet are, standing on it. */
    private static final int FEET = -60;
    /** The safehouses that are on. */
    private static final List<SafehouseQuery.Safehouse> ON = new CopyOnWriteArrayList<>();

    private SafehousePodTests() {}

    @BeforeBatch(batch = SAFEHOUSES)
    public static void bringSafehouses(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, 256, 256, 256));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        if (!ArkHull.place(level.getServer())) throw new IllegalStateException("could not place the hull in the stand-in ark");
        ON.clear();
        Safehouses.setTestQuery(new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel in) {
                return in.dimension() == Level.OVERWORLD ? ON : List.of();
            }

            @Override
            public boolean hit(ServerLevel in, BlockPos generator, float damage, @Nullable Entity by) {
                return false;
            }
        });
    }

    @AfterBatch(batch = SAFEHOUSES)
    public static void takeSafehousesAway(ServerLevel level) {
        Safehouses.setTestQuery(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    private static SafehouseQuery.Safehouse on(BlockPos generator) {
        SafehouseQuery.Safehouse safehouse = new SafehouseQuery.Safehouse(generator, 32);
        ON.add(safehouse);
        return safehouse;
    }

    /** A player in the pod bay with empty pockets: the drop is free. */
    private static ServerPlayer atThePodBay(GameTestHelper h) {
        ServerPlayer player = StandardPodTests.atThePodBay(h);
        player.getInventory().clearContent();
        return player;
    }

    /**
     * A safehouse indoors: the pod lands in the room with the generator, not on its roof, nor in the gap in the wall
     * nearer the generator than anywhere in the room one can stand.
     *
     * <p>The room is 9 by 9 with a roof. Round the generator (G) lie slabs (s) nobody is set down on; east of it, walled
     * in all round, is the gap (o), two blocks off; the open floor (.) starts three off.
     * <pre>
     * . . . . . . .
     * . s s s s s .
     * . s s s # # #
     * . s s G # o #
     * . s s s # # #
     * . s s s s s .
     * . . . . . . .
     * </pre>
     */
    @GameTest(template = ROOM, batch = SAFEHOUSES, timeoutTicks = TIMEOUT)
    public static void aPodLandsInTheSafehouse(GameTestHelper h) {
        ServerLevel surface = surface(h);
        BlockPos generator = new BlockPos(400, FEET, 400), gap = generator.east(2);
        BlockState stone = Blocks.STONE.defaultBlockState(), slab = Blocks.STONE_SLAB.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        surface.getChunk(SectionPos.blockToSectionCoord(generator.getX()), SectionPos.blockToSectionCoord(generator.getZ()));
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos floor = generator.offset(dx, 0, dz);
                boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4 || dx >= 1 && dx <= 3 && Math.abs(dz) <= 1 && !floor.equals(gap);
                boolean slabs = Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && !floor.equals(gap);
                for (int y = 0; y < 3; y++) surface.setBlock(floor.above(y), wall ? stone : slabs && y == 0 ? slab : air, 2);
                surface.setBlock(floor.above(3), stone, 2);
            }
        }
        surface.setBlock(generator, Blocks.IRON_BLOCK.defaultBlockState(), 2);
        h.assertTrue(LandingSites.firm(surface, gap.below()), "nobody could stand in the gap anyway: the test shows nothing");

        ServerPlayer player = atThePodBay(h);
        SafehouseQuery.Safehouse safehouse = on(generator);
        AtomicReference<LandingEvent> landed = new AtomicReference<>();
        Consumer<LandingEvent> listener = e -> {
            if (e.player() == player) landed.set(e);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        h.assertTrue(PodLaunches.launchToSafehouse(player, generator), "the pod for the safehouse did not launch");
        h.succeedWhen(() -> {
            h.assertTrue(landed.get() != null, "the pod has not landed");
            NeoForge.EVENT_BUS.unregister(listener);
            ON.remove(safehouse);
            BlockPos at = landed.get().landing();
            h.assertTrue(player.level() == surface && player.blockPosition().equals(at) && landed.get().pod().equals(PodLaunches.SAFEHOUSE),
                    "the landing event does not say where and how the player landed");
            int dx = Math.abs(at.getX() - generator.getX()), dz = Math.abs(at.getZ() - generator.getZ());
            h.assertTrue(at.getY() == FEET && Math.max(dx, dz) == 3, "the pod landed at " + at + ", not on the open floor round " + generator);
        });
    }

    /** One that is not on is refused; one that falls as the pod seals calls the launch off, the player still aboard. */
    @GameTest(template = ROOM, batch = SAFEHOUSES, timeoutTicks = TIMEOUT)
    public static void aSafehouseThatHasFallenIsRefused(GameTestHelper h) {
        BlockPos generator = new BlockPos(350, FEET, 150);
        ServerPlayer player = atThePodBay(h);
        BlockPos bay = player.blockPosition();
        h.assertFalse(PodLaunches.launchToSafehouse(player, generator), "a pod launched for a safehouse that is not on");
        h.assertFalse(PodLaunches.launching(player), "a refused launch is on its way");
        SafehouseQuery.Safehouse safehouse = on(generator);
        h.assertTrue(PodLaunches.launchToSafehouse(player, generator), "the pod for the safehouse did not launch");
        h.succeedWhen(() -> {
            if (ON.contains(safehouse)) {
                h.assertTrue(PodLaunches.site(player).isPresent(), "no site yet");
                ON.remove(safehouse);
            }
            h.assertFalse(PodLaunches.launching(player), "the launch is still under way");
            h.assertTrue(player.blockPosition().equals(bay), "the pod landed at a safehouse that had fallen");
        });
    }

    /** Only the safehouses in the landing area (x and z 0 to 512, round 256 256) are to land at, the nearest first. */
    @GameTest(template = ROOM, batch = SAFEHOUSES)
    public static void onlySafehousesUnderTheArkAreOffered(GameTestHelper h) {
        BlockPos far = new BlockPos(500, FEET, 20), near = new BlockPos(270, FEET, 260), outside = new BlockPos(513, FEET, 100);
        List<SafehouseQuery.Safehouse> mine = List.of(on(far), on(outside), on(near));
        try {
            List<BlockPos> offered = Safehouses.underTheArk(h.getLevel().getServer());
            h.assertTrue(offered.contains(far) && offered.indexOf(near) < offered.indexOf(far), "offered, in order: " + offered);
            h.assertFalse(offered.contains(outside), "a safehouse outside the landing area is offered");
            h.assertFalse(PodLaunches.launchToSafehouse(atThePodBay(h), outside), "a pod launched for a safehouse outside the landing area");
        } finally {
            ON.removeAll(mine);
        }
        h.succeed();
    }
}
