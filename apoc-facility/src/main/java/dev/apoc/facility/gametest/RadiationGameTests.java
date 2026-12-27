package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.radiation.Flare;
import dev.apoc.facility.radiation.RadiationSourceBlock;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.lib.service.RadiationQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Radiation sources (M2.5), each test in a batch of its own: one's source reaches into the next one's place. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class RadiationGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos AT = new BlockPos(2, 2, 2), BESIDE = new BlockPos(5, 2, 2);

    private RadiationGameTests() {}

    private static RadiationSourceBlockEntity put(GameTestHelper h, BlockPos at, double radius, double strength) {
        h.setBlock(at, FacilityBlocks.RADIATION_SOURCE.get());
        RadiationSourceBlockEntity source = h.getBlockEntity(at);
        CompoundTag data = new CompoundTag();
        data.putDouble("radius", radius);
        data.putDouble("strength", strength);
        source.loadCustomOnly(data, h.getLevel().registryAccess());
        return source;
    }

    /** The dose {@code blocks} east of the middle of the source at {@link #AT}. */
    private static double dose(GameTestHelper h, double blocks) {
        return RadiationQuery.get().at(h.getLevel(), Vec3.atCenterOf(h.absolutePos(AT)).add(blocks, 0, 0));
    }

    private static void dose(GameTestHelper h, double blocks, double expected) {
        double dose = dose(h, blocks);
        h.assertTrue(Math.abs(dose - expected) < 1e-6, blocks + " blocks off, the dose is " + dose + ", not " + expected);
    }

    /**
     * A source gives its strength at its middle, evenly less outwards to a tenth of it at the edge, and nothing beyond; up
     * and down as to the sides, and through walls. Several add up. Taken away, it is gone.
     */
    @GameTest(template = EMPTY, batch = "radiation_dose")
    public static void theNearerTheWorse(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        put(h, AT, 10, 20);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(4, y, 2), Blocks.STONE);
        // It is listed as its block entity loads, next tick.
        h.runAfterDelay(2, () -> {
            dose(h, 0, 20);
            dose(h, 5, 11);
            dose(h, 10, 2);
            dose(h, 10.01, 0);
            Vec3 middle = Vec3.atCenterOf(h.absolutePos(AT));
            double above = RadiationQuery.get().at(level, middle.add(0, 5, 0));
            h.assertTrue(Math.abs(above - 11) < 1e-6, "five blocks above, the dose is " + above + ", not 11");
            double elsewhere = RadiationQuery.get().at(level.getServer().getLevel(Level.NETHER), middle);
            h.assertTrue(elsewhere == 0, "in another dimension, the dose is " + elsewhere);
            put(h, BESIDE, 3, 10);
        });
        h.runAfterDelay(4, () -> {
            try {
                dose(h, 3, 20 * 0.73 + 10);
                dose(h, 0, 20 + 1);
                dose(h, -1, 20 * 0.91);
                h.setBlock(AT, Blocks.AIR);
                dose(h, 0, 1);
            } finally {
                h.setBlock(AT, Blocks.AIR);
                h.setBlock(BESIDE, Blocks.AIR);
            }
            dose(h, 0, 0);
            h.succeed();
        });
    }

    /** Without data it reaches 12 blocks, 10 strong; what data it has it keeps; numbers that make no sense it does not take. */
    @GameTest(template = EMPTY, batch = "radiation_data")
    public static void itsDataIsOptional(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RadiationSourceBlockEntity source = put(h, AT, 5, 40);
        CompoundTag saved = source.saveCustomOnly(level.registryAccess());
        source.loadCustomOnly(new CompoundTag(), level.registryAccess());
        h.runAfterDelay(2, () -> {
            try {
                dose(h, 0, 10);
                dose(h, 12, 1);
                dose(h, 12.01, 0);
                source.loadCustomOnly(saved, level.registryAccess());
                dose(h, 0, 40);
                dose(h, 5, 4);
                dose(h, 5.01, 0);
                CompoundTag bad = new CompoundTag();
                bad.putInt("radius", 0);
                bad.putDouble("strength", Double.NaN);
                source.loadCustomOnly(bad, level.registryAccess());
                dose(h, 0, 10);
                dose(h, 1.01, 0);
            } finally {
                h.setBlock(AT, Blocks.AIR);
            }
            h.succeed();
        });
    }

    /**
     * One that flares is as strong as the moment has it, everywhere it reaches; the most it ever is does not change with the
     * moment. What it says of that it keeps, and one that never brightens is none.
     */
    @GameTest(template = EMPTY, batch = "radiation_flare")
    public static void itFlares(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RadiationSourceBlockEntity source = put(h, AT, 10, 8);
        h.runAfterDelay(2, () -> {
            try {
                source.loadCustomOnly(flaring(1_000_000, 0, 1, 0), level.registryAccess());
                dose(h, 5, 8 * 0.55);
                most(h, 5, 24 * 0.55);
                source.loadCustomOnly(flaring(0, 0, 20, 0), level.registryAccess());
                dose(h, 0, 24);
                dose(h, 10, 2.4);
                dose(h, 10.01, 0);
                most(h, 0, 24);
                for (int quiet : new int[] {0, 100}) {
                    source.loadCustomOnly(flaring(quiet, 0, 0, 0), level.registryAccess());
                    dose(h, 0, 8);
                    most(h, 0, 8);
                }
                source.loadCustomOnly(flaring(0, 1000, 0, 1000), level.registryAccess());
                dose(h, 0, 8 + 16 * new Flare(0, 1000, 0, 1000, 24).share(level.getGameTime()));
                source.loadCustomOnly(flaring(100, 10, 40, 20), level.registryAccess());
                CompoundTag saved = source.saveCustomOnly(level.registryAccess());
                source.loadCustomOnly(new CompoundTag(), level.registryAccess());
                source.loadCustomOnly(saved, level.registryAccess());
                h.assertTrue(saved.getCompound("flare").equals(flaring(100, 10, 40, 20).getCompound("flare")) && source.saveCustomOnly(level.registryAccess()).equals(saved),
                        "what it says of its flare it keeps as " + saved);
            } finally {
                h.setBlock(AT, Blocks.AIR);
            }
            h.succeed();
        });
    }

    private static CompoundTag flaring(int quiet, int rise, int bright, int fall) {
        CompoundTag data = new CompoundTag(), flare = new CompoundTag();
        data.putDouble("radius", 10);
        data.putDouble("strength", 8);
        flare.putInt("quiet", quiet);
        flare.putInt("rise", rise);
        flare.putInt("bright", bright);
        flare.putInt("fall", fall);
        flare.putDouble("strength", 24);
        data.put("flare", flare);
        return data;
    }

    private static void most(GameTestHelper h, double blocks, double expected) {
        double most = RadiationQuery.get().most(h.getLevel(), Vec3.atCenterOf(h.absolutePos(AT)).add(blocks, 0, 0));
        h.assertTrue(Math.abs(most - expected) < 1e-6, blocks + " blocks off, the most is " + most + ", not " + expected);
    }

    /**
     * What a client is told: of an ordinary source nothing, nor of one that flares but does not ask to be shown, nor of one that
     * asks and does not flare; of one that does both, when it flares and where its light and its pipes are. Neither how far it
     * reaches nor how strong it is is in there, and what a client makes of it goes with the dose.
     */
    @GameTest(template = EMPTY, batch = "radiation_told")
    public static void aClientIsToldOfOneThatShows(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RadiationSourceBlockEntity source = put(h, AT, 10, 8);
        h.runAfterDelay(2, () -> {
            try {
                CompoundTag glow = parse("{pit: [0.0d, 5.5d, 0.0d], wide: 3.5d, pipes: [[0, 4, 0], [-20, 4, 0], [-20, 4, -10]], hull: [[-60, -3, -9], [30, 20, 9]]}");
                told(h, source, null, "an ordinary source");
                source.loadCustomOnly(flaring(40, 10, 30, 20), level.registryAccess());
                told(h, source, null, "one that flares and does not ask to be shown");
                CompoundTag still = new CompoundTag();
                still.put("glow", glow);
                source.loadCustomOnly(still, level.registryAccess());
                told(h, source, null, "one that does not flare");
                h.assertTrue(source.shown() == null, "there is something to show of it");

                CompoundTag both = flaring(40, 10, 30, 20);
                both.put("glow", glow);
                source.loadCustomOnly(both, level.registryAccess());
                CompoundTag tag = source.getUpdateTag(level.registryAccess());
                told(h, source, tag, "one that shows");
                Set<String> names = new TreeSet<>();
                names(tag, names);
                h.assertValueEqual(names, new TreeSet<>(Set.of("flare", "quiet", "rise", "bright", "fall", "glow", "pit", "wide", "pipes", "hull")), "what a client is told");
                // Another one as strong as it likes: a client cannot tell them apart.
                both.putDouble("radius", 40);
                both.putDouble("strength", 500);
                both.getCompound("flare").putDouble("strength", 9000);
                source.loadCustomOnly(both, level.registryAccess());
                h.assertValueEqual(source.getUpdateTag(level.registryAccess()), tag, "what a client is told of a stronger one");
                CompoundTag saved = source.saveCustomOnly(level.registryAccess());
                h.assertTrue(NbtUtils.compareNbt(saved.getCompound("glow"), tag.getCompound("glow"), true), "it does not keep its glow: " + saved);

                // What it comes to on the client, at every moment of a round.
                both = flaring(40, 10, 30, 20);
                both.put("glow", glow);
                source.loadCustomOnly(both, level.registryAccess());
                RadiationSourceBlockEntity there = new RadiationSourceBlockEntity(source.getBlockPos(), source.getBlockState());
                there.loadWithComponents(tag, level.registryAccess());
                h.assertTrue(there.shown() != null, "a client makes nothing of it");
                h.assertValueEqual(there.shown().glow(), source.shown().glow(), "where a client has it");
                double now = there.shown().flare().share(level.getGameTime());
                dose(h, 0, 8 + (24 - 8) * now);
            } finally {
                h.setBlock(AT, Blocks.AIR);
            }
            h.succeed();
        });
    }

    /** The light a client has of it rises and falls with the dose, tick by tick through a whole round, and the pipes knock before it, and only then. */
    @GameTest(template = EMPTY, batch = "radiation_shows", timeoutTicks = 600)
    public static void whatShowsKeepsTimeWithTheDose(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RadiationSourceBlockEntity source = put(h, AT, 10, 8);
        CompoundTag data = flaring(180, 10, 30, 20);
        data.put("glow", parse("{pipes: [[0, 0, 0], [-20, 0, 0]]}"));
        source.loadCustomOnly(data, level.registryAccess());
        RadiationSourceBlockEntity there = new RadiationSourceBlockEntity(source.getBlockPos(), source.getBlockState());
        there.loadWithComponents(source.getUpdateTag(level.registryAccess()), level.registryAccess());
        // Ticks that it is quiet, on its way up or down, and at its brightest; and the knocks, in the tick each came.
        int[] ticks = new int[3];
        List<Integer> knocks = new ArrayList<>();
        boolean[] begun = {false}, over = {false};
        h.onEachTick(() -> {
            int t = Math.floorMod(level.getGameTime(), 240);
            if (h.getTick() < 3 || over[0] || !begun[0] && t != 0) return;
            begun[0] = true;
            try {
                double share = there.shown().flare().share(level.getGameTime());
                dose(h, 0, 8 + 16 * share);
                if (there.shown().flare().knock(level.getGameTime()) != null) knocks.add(t);
                ticks[share == 0 ? 0 : share == 1 ? 2 : 1]++;
                if (t < 239) return;
                over[0] = true;
                h.assertValueEqual(List.of(ticks[0], ticks[1], ticks[2]), List.of(181, 28, 31), "ticks that it is quiet, on its way, and bright");
                h.assertTrue(knocks.size() == 17 && knocks.getFirst() == 20 && knocks.getLast() == 177, "the pipes knock at " + knocks + ", and it rises at 180");
            } catch (RuntimeException e) {
                over[0] = true;
                h.setBlock(AT, Blocks.AIR);
                throw e;
            }
            h.setBlock(AT, Blocks.AIR);
            h.succeed();
        });
    }

    /** The places its data names turn with the building it stands in. */
    @GameTest(template = EMPTY, batch = "radiation_turned")
    public static void whatItShowsTurnsWithTheBuilding(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RadiationSourceBlockEntity source = put(h, AT, 10, 8);
        CompoundTag data = flaring(40, 10, 30, 20);
        data.put("glow", parse("{pit: [1, 5, 0], pipes: [[2, 4, 0], [2, 4, -30]], hull: [[-1, 0, -40], [4, 9, 3]]}"));
        source.loadCustomOnly(data, level.registryAccess());
        StructureTemplate built = new StructureTemplate();
        built.fillFromWorld(level, h.absolutePos(AT), new BlockPos(1, 1, 1), false, null);
        h.setBlock(AT, Blocks.AIR);
        Vec3 middle = Vec3.atCenterOf(h.absolutePos(BESIDE));
        List<String> wrong = new ArrayList<>();
        try {
            for (Rotation turn : Rotation.values()) {
                h.setBlock(BESIDE, Blocks.AIR);
                built.placeInWorld(level, h.absolutePos(BESIDE), h.absolutePos(BESIDE), new StructurePlaceSettings().setRotation(turn), level.random, 2);
                RadiationSourceBlockEntity placed = h.getBlockEntity(BESIDE);
                h.assertValueEqual(placed.getBlockState().getValue(RadiationSourceBlock.FACING), turn.rotate(Direction.NORTH), "the way it faces");
                // The pipes run north as built: so they run the way it faces now.
                Vec3 ran = placed.shown().glow().along(1).subtract(placed.shown().glow().along(0)), way = Vec3.atLowerCornerOf(turn.rotate(Direction.NORTH).getNormal()).scale(30);
                Vec3 pit = placed.shown().glow().pit().subtract(middle), east = Vec3.atLowerCornerOf(turn.rotate(Direction.EAST).getNormal()).add(0, 5, 0);
                if (ran.distanceTo(way) > 1e-6 || pit.distanceTo(east) > 1e-6) wrong.add(turn + ": the pipes run " + ran + ", the pit is at " + pit);
            }
        } finally {
            h.setBlock(BESIDE, Blocks.AIR);
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static CompoundTag parse(String data) {
        try {
            return TagParser.parseTag(data);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(data, e);
        }
    }

    private static void names(Tag tag, Set<String> out) {
        if (!(tag instanceof CompoundTag all)) return;
        for (String name : all.getAllKeys()) {
            out.add(name);
            names(all.get(name), out);
        }
    }

    /** What goes out with its chunk, and by itself when it changes; {@code expected} null for nothing. */
    private static void told(GameTestHelper h, RadiationSourceBlockEntity source, CompoundTag expected, String what) {
        BlockPos at = source.getBlockPos();
        List<CompoundTag> sent = new ArrayList<>();
        boolean[] met = {false};
        new ClientboundLevelChunkPacketData(h.getLevel().getChunkAt(at)).getBlockEntitiesTagsConsumer(at.getX() >> 4, at.getZ() >> 4).accept((pos, type, tag) -> {
            if (!pos.equals(at)) return;
            met[0] = true;
            if (tag != null) sent.add(tag);
        });
        h.assertTrue(met[0], "the chunk's packet does not have the block at all");
        h.assertValueEqual(sent, expected == null ? List.of() : List.of(expected), "sent with the chunk of " + what);
        h.assertTrue((source.getUpdatePacket() == null) == (expected == null), what + " sends " + source.getUpdatePacket());
    }

    /** It can be neither seen, touched nor broken, and nothing goes in its place; who holds one can touch it. */
    @GameTest(template = EMPTY, batch = "radiation_block")
    public static void itIsNotThere(GameTestHelper h) {
        put(h, AT, 1, 0);
        BlockPos at = h.absolutePos(AT);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        try {
            BlockState state = h.getBlockState(AT);
            h.assertTrue(state.getShape(h.getLevel(), at, CollisionContext.of(player)).isEmpty() && state.getCollisionShape(h.getLevel(), at).isEmpty(), "it can be touched");
            h.assertTrue(state.getDestroySpeed(h.getLevel(), at) < 0 && !state.canBeReplaced(), "it can be mined, or built over");
            h.assertTrue(state.is(BlockTags.WITHER_IMMUNE) && state.is(BlockTags.DRAGON_IMMUNE), "the wither or the dragon can take it");
            h.getLevel().explode(null, at.getX() + 1.5, at.getY() + 0.5, at.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
            h.assertTrue(h.getBlockState(AT).equals(state), "an explosion left " + h.getBlockState(AT));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FacilityBlocks.RADIATION_SOURCE.get()));
            h.assertFalse(state.getShape(h.getLevel(), at, CollisionContext.of(player)).isEmpty(), "who holds one cannot touch it");
        } finally {
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }
}
