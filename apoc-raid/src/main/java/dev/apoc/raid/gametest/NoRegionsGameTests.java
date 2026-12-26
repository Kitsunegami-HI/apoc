package dev.apoc.raid.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.SpawnPools;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.surge.Pursuits;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Where people go on sorties but the map has no regions: apoc-instance's dimensions, which the config has among the risk
 * dimensions. The nether stands in for them here.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class NoRegionsGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "apoc_raid_no_regions";

    private NoRegionsGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void on(ServerLevel level) {
        SupplyGameTests.on(level);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString(), Level.NETHER.location().toString()));
    }

    @AfterBatch(batch = BATCH)
    public static void off(ServerLevel level) {
        SupplyGameTests.off(level);
    }

    @GameTest(template = EMPTY)
    public static void instancesAreRiskZones(GameTestHelper h) {
        h.assertTrue(RaidConfig.RISK_DIMENSIONS.getDefault().containsAll(List.of("minecraft:overworld", "apoc_instance:open_air", "apoc_instance:indoors")),
                "by default sorties go on in " + RaidConfig.RISK_DIMENSIONS.getDefault());
        h.succeed();
    }

    /** A sortie goes on there, and nothing comes there by itself: no director's monsters, no pursuit, no disaster, no supplies, called or not. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nothingComesThereByItself(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1, 0, 1);
        try {
            h.assertTrue(Supplies.outside(player.server).contains(player), "out on the surface, no supplies are for him");
            player.teleportTo(nether, 8.5, 200, 8.5, 0, 0);
            h.assertTrue(player.level() == nether && Sorties.current(player).active(), "his sortie is over there");
            h.assertTrue(RegionQuery.get().risk(nether, player.blockPosition()) && !Regions.tracks(nether), "it is no risk zone, or has regions");
            h.assertFalse(Supplies.outside(player.server).contains(player), "supplies come for him");
            h.assertFalse(Supplies.fireFlare(player), "a flare calls a plane");
            h.assertFalse(Pursuits.call(player), "a pursuit comes after him");
            h.assertTrue(Director.visitVeto(true, RaidConfig.director(), nether, player.blockPosition()) != Director.Veto.NONE
                    && Director.evaluate(nether, List.of(player), RaidConfig.director(), SpawnPools.all(), nether.getRandom()).isEmpty(), "the director brings something");
            for (ResourceLocation kind : Disasters.kinds().keySet()) {
                h.assertTrue(Disasters.start(player.server, kind, nether, RegionPos.of(player.blockPosition())).isEmpty(), kind + " comes there");
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Its time is that of the building that says its tier: another one there, or none, is another epoch. All else is neutral. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theBuildingThereTellsTheTime(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BoundingBox box = new BoundingBox(100, 60, 100, 110, 70, 110);
        BlockPos in = box.getCenter(), beside = in.offset(20, 0, 0);
        try {
            h.assertTrue(Regions.info(nether, in).equals(RegionQuery.Info.NEUTRAL), "with no building there it is " + Regions.info(nether, in));
            StandInBuildings.standOfTier(box, 4);
            h.assertTrue(Regions.info(nether, in).equals(RegionQuery.Info.NEUTRAL.withEpoch(in.asLong())), "in the building it is " + Regions.info(nether, in));
            h.assertTrue(Regions.info(nether, beside).equals(RegionQuery.Info.NEUTRAL), "beside it, it is " + Regions.info(nether, beside));
            h.assertTrue(Regions.forLoot(nether, in).tier() == 4, "what is found in it is of tier " + Regions.forLoot(nether, in).tier());
        } finally {
            StandInBuildings.clear(nether, box);
        }
        h.assertTrue(Regions.info(nether, in).epoch() == 0, "with the building gone, its time is not over");
        h.succeed();
    }
}
