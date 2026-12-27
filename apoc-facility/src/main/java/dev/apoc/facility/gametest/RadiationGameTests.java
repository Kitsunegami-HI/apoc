package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.radiation.Flare;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.lib.service.RadiationQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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
