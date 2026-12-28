package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.SunkenGameTests.asleep;
import static dev.apoc.mobs.gametest.SunkenGameTests.awake;
import static dev.apoc.mobs.gametest.SunkenGameTests.swimmer;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.kind.Tangled;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What its water has made of an infected of it: three strains, one to every water there is; and the frozen one under the ice. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class WaterStrainGameTests {
    private static final ResourceLocation FROZEN = ApocMobs.id("frozen"), BARNACLED = ApocMobs.id("barnacled"), WEEDED = ApocMobs.id("weeded");
    /** On the ice, whose block is the water's top one. */
    private static final double ON_ICE = 16;

    private WaterStrainGameTests() {}

    /** Every biome of the overworld, for there is water in all of them, has one look for those of the water, and one only; the land's have no part in it. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void everyWaterHasOneLook(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Map<ResourceKey<Biome>, ResourceLocation> some = Map.ofEntries(Map.entry(Biomes.FROZEN_OCEAN, FROZEN), Map.entry(Biomes.DEEP_FROZEN_OCEAN, FROZEN), Map.entry(Biomes.FROZEN_RIVER, FROZEN),
                Map.entry(Biomes.SNOWY_PLAINS, FROZEN), Map.entry(Biomes.OCEAN, BARNACLED), Map.entry(Biomes.DEEP_OCEAN, BARNACLED), Map.entry(Biomes.COLD_OCEAN, BARNACLED), Map.entry(Biomes.DEEP_COLD_OCEAN, BARNACLED),
                Map.entry(Biomes.WARM_OCEAN, WEEDED), Map.entry(Biomes.LUKEWARM_OCEAN, WEEDED), Map.entry(Biomes.DEEP_LUKEWARM_OCEAN, WEEDED), Map.entry(Biomes.RIVER, WEEDED), Map.entry(Biomes.SWAMP, WEEDED),
                Map.entry(Biomes.MANGROVE_SWAMP, WEEDED), Map.entry(Biomes.PLAINS, WEEDED), Map.entry(Biomes.DRIPSTONE_CAVES, WEEDED));
        int n = 0;
        for (Holder.Reference<Biome> biome : biomes.holders().toList()) {
            boolean ours = biome.key().location().getNamespace().equals("minecraft") && biome.is(BiomeTags.IS_OVERWORLD) || biome.tags().anyMatch(t -> t.location().getNamespace().equals("apoc_land"));
            if (!ours) continue;
            n++;
            for (var type : List.of(InfectedTypes.SUNKEN, InfectedTypes.FINNED)) {
                List<ResourceLocation> looks = Strain.ALL.entries().entrySet().stream().filter(e -> e.getValue().entities().contains(type.getId()) && biome.is(e.getValue().biomes())).map(Map.Entry::getKey).toList();
                h.assertTrue(looks.size() == 1, "in " + biome.key().location() + " a " + type.getId() + " has the looks " + looks);
                ResourceLocation is = Strain.draw(type.get(), biome, h.getLevel().random);
                h.assertTrue(looks.getFirst().equals(is) && some.getOrDefault(biome.key(), is).equals(is), "in " + biome.key().location() + " a " + type.getId() + " is " + is);
            }
            ResourceLocation walks = Strain.draw(InfectedTypes.SHAMBLER.get(), biome, h.getLevel().random);
            h.assertFalse(BARNACLED.equals(walks) || WEEDED.equals(walks), "a shambler in " + biome.key().location() + " is " + walks);
        }
        h.assertTrue(n > 50, "of all biomes these were asked: " + n);
        h.succeed();
    }

    /** Barnacles are hard: a blow that takes off a common one's leg, or a frozen one's, leaves theirs; and it is a tenth slower, on land and in the water. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void barnaclesAreHard(GameTestHelper h) {
        for (ResourceLocation strain : new ResourceLocation[] {null, BARNACLED}) {
            Infected t = AnatomyGameTests.target(h, Archetype.SUNKEN);
            t.takeAfter(strain);
            // Emptied by rounds worth nothing, then one of 6, three quarters of the leg's 8: past the common 0.6, short of 0.96.
            StrainGameTests.shoot(h, t, 9, 0);
            StrainGameTests.shoot(h, t, 9, 0);
            StrainGameTests.shoot(h, t, 6, 1);
            Limb.State is = state(t).limb(Limb.RIGHT_LEG);
            h.assertTrue(is == (strain == null ? Limb.State.SEVERED : Limb.State.CRIPPLED), "a last round of 6 left the leg of " + strain + " " + is);
            t.discard();
        }
        WaterInfected plain = of(h, null), hard = of(h, BARNACLED);
        double share = hard.getAttributeValue(Attributes.MOVEMENT_SPEED) / plain.getAttributeValue(Attributes.MOVEMENT_SPEED);
        h.assertTrue(Math.abs(share - 0.9) < 1e-3 && Math.abs(hard.pace() - 0.9) < 1e-3 && plain.pace() == 1, "of a common one's pace it has " + share + " on land, " + hard.pace() + " in the water");
        h.succeed();
    }

    /** Whoever a weeded one takes hold of has weed round them for two seconds, at once; whoever it claws, too; and swims half as fast. A common one leaves none. */
    @GameTest(template = SunkenGameTests.SEA, batch = "weeded", timeoutTicks = 200)
    public static void weedTangles(GameTestHelper h) {
        ServerPlayer p = swimmer(h, new Vec3(5.5, 13, 5.5)), other = swimmer(h, new Vec3(15.5, 13, 15.5));
        WaterInfected weeded = awake(h, new Vec3(5.5, 12, 6.6)), plain = awake(h, new Vec3(15.5, 12, 16.6));
        weeded.takeAfter(WEEDED);
        plain.draw(0, true);
        plain.takeAfter(null);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(weeded.holds() == p && plain.holds() == other, "they do not hold them")).thenExecute(() -> {
            var weed = p.getEffect(Tangled.EFFECT);
            h.assertTrue(weed != null && weed.getDuration() > 35 && weed.getDuration() <= 40 && p.getHealth() == p.getMaxHealth(), "taken hold of he has " + weed);
            h.assertTrue(other.getEffect(Tangled.EFFECT) == null, "a common one tangles too");
            h.assertTrue(Math.abs(p.getAttributeValue(NeoForgeMod.SWIM_SPEED) / other.getAttributeValue(NeoForgeMod.SWIM_SPEED) - 0.5) < 1e-3, "he swims " + p.getAttributeValue(NeoForgeMod.SWIM_SPEED));
            h.assertTrue(p.getAttributeValue(Attributes.MOVEMENT_SPEED) < other.getAttributeValue(Attributes.MOVEMENT_SPEED), "on land he is as quick");
            p.removeAllEffects();
            // Some of what it does is a bite.
            for (int i = 0; i < 100 && !p.hasEffect(Tangled.EFFECT); i++) {
                p.invulnerableTime = 0;
                p.setHealth(p.getMaxHealth());
                weeded.doHurtTarget(p);
            }
            h.assertTrue(p.hasEffect(Tangled.EFFECT), "clawed he has no weed round him");
            TestPlayers.leave(p);
            TestPlayers.leave(other);
        }).thenSucceed();
    }

    /** Whoever a frozen one holds it chills, and slows at once: its claws are the frozen infected's. */
    @GameTest(template = SunkenGameTests.SEA, batch = "frozen-grip", timeoutTicks = 400)
    public static void frostChills(GameTestHelper h) {
        ServerPlayer p = swimmer(h, new Vec3(10.5, 13, 10.5));
        WaterInfected frozen = awake(h, new Vec3(10.5, 12, 11.6));
        frozen.takeAfter(FROZEN);
        TagKey<net.minecraft.world.damagesource.DamageType> chilling = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.parse("apoc_medical:chilling"));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(frozen.holds() == p, "it does not hold him"))
                .thenExecute(() -> h.assertTrue(p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "taken hold of he is not slowed"))
                .thenWaitUntil(() -> {
                    p.setHealth(p.getMaxHealth());
                    h.assertTrue(p.getLastDamageSource() != null && p.getLastDamageSource().is(chilling), "held he is not chilled: " + p.getLastDamageSource());
                })
                .thenExecute(() -> TestPlayers.leave(p)).thenSucceed();
    }

    // --- under the ice

    /** Steps on the ice wake a frozen one on the bed, and it comes up under them, and goes along; it does not hear who creeps or stands. A barnacled one hears none of it. */
    @GameTest(template = SunkenGameTests.SEA, batch = "ice-steps", timeoutTicks = 400)
    public static void itHearsSteps(GameTestHelper h) {
        ice(h, Blocks.PACKED_ICE.defaultBlockState());
        WaterInfected frozen = asleep(h, new Vec3(10.5, 2, 6.5)), other = asleep(h, new Vec3(10.5, 2, 15.5));
        frozen.takeAfter(FROZEN);
        other.takeAfter(BARNACLED);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(10.5, ON_ICE, 10.5));
        h.onEachTick(() -> {
            if (p.isRemoved()) return;
            long t = h.getTick();
            // He stands, creeps to and fro, then walks.
            p.setShiftKeyDown(t > 50 && t <= 100);
            walks(h, p, t <= 50 ? new Vec3(10.5, ON_ICE, 10.5) : new Vec3(10.5 + 5 * Math.sin(t / 25.0), ON_ICE, 10.5));
            if (t <= 100) h.assertTrue(frozen.isDormant(), "it hears one who " + (t <= 50 ? "stands" : "creeps"));
            h.assertTrue(other.isDormant(), "a barnacled one hears steps");
        });
        h.runAfterDelay(260, () -> {
            Vec3 at = h.relativeVec(frozen.position());
            h.assertTrue(at.y > 12.9 && at.y < 13.1 && Math.abs(at.z - 10.5) < 1.5, "it is not under his steps, but at " + at);
            h.assertTrue(h.getBlockState(BlockPos.containing(at.x, 15, at.z)).is(Blocks.PACKED_ICE), "it broke thick ice");
        });
        h.runAfterDelay(270, () -> {
            TestPlayers.leave(p);
            h.succeed();
        });
    }

    /** Where the ice is thin it breaks it before him, from below, and claws him; not under one who creeps. */
    @GameTest(template = SunkenGameTests.SEA, batch = "ice-thin", timeoutTicks = 500)
    public static void itBreaksThinIce(GameTestHelper h) {
        ice(h, Blocks.CUT_COPPER_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP).setValue(SlabBlock.WATERLOGGED, true));
        WaterInfected frozen = awake(h, new Vec3(10.5, 12, 10.5));
        frozen.takeAfter(FROZEN);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(10.5, ON_ICE, 10.5));
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, p, 0, "spawnInvulnerableTime");
        long[] hole = {0};
        h.onEachTick(() -> {
            if (p.isRemoved() || hole[0] > 0) return;
            long t = h.getTick();
            boolean creeps = t <= 120;
            p.setShiftKeyDown(creeps);
            // To and fro, about as fast as one walks; creeping, close over it.
            double x = creeps ? 10.5 + 1.5 * Math.sin(t / 25.0) : 10.5 + 5 * Math.sin((t - 120) / 25.0);
            walks(h, p, new Vec3(x, ON_ICE, 10.5));
            boolean open = BlockPos.betweenClosedStream(1, 15, 1, 19, 15, 19).anyMatch(at -> h.getBlockState(at).is(Blocks.WATER));
            if (!open) return;
            h.assertFalse(creeps, "it breaks the ice under one who creeps");
            hole[0] = t;
            h.assertTrue(p.getHealth() < p.getMaxHealth(), "he is not struck, over a hole it made; he is at " + h.relativeVec(p.position()) + ", it at " + h.relativeVec(frozen.position()));
            BlockPos under = BlockPos.containing(h.relativeVec(p.position())).below();
            h.assertTrue(h.getBlockState(under).is(Blocks.WATER), "under his feet is " + h.getBlockState(under));
            h.assertTrue(BlockPos.betweenClosedStream(1, 15, 1, 19, 15, 19).filter(at -> h.getBlockState(at).is(Blocks.WATER)).count() <= 9, "the hole is too big");
        });
        h.succeedWhen(() -> {
            h.assertTrue(hole[0] > 0, "the ice is whole; it is at " + h.relativeVec(frozen.position()));
            TestPlayers.leave(p);
        });
    }

    // ---

    /** The water's top layer, frozen over. A slab in the water stands in for apoc-facility's thin ice (#apoc_mobs:gametest/thin_ice). */
    private static void ice(GameTestHelper h, BlockState of) {
        for (int x = 1; x < 20; x++) for (int z = 1; z < 20; z++) h.setBlock(new BlockPos(x, 15, z), of);
    }

    /** Moves {@code p} there, as his client would tell the server he went. */
    private static void walks(GameTestHelper h, ServerPlayer p, Vec3 to) {
        Vec3 at = h.absoluteVec(to);
        p.setKnownMovement(at.subtract(p.position()));
        p.moveTo(at);
        p.setOnGround(true);
    }

    private static WaterInfected of(GameTestHelper h, @Nullable ResourceLocation strain) {
        WaterInfected t = (WaterInfected) h.spawn(InfectedTypes.SUNKEN.get(), new Vec3(0.5, 1, 0.5));
        t.setNoAi(true);
        t.draw(0, true);
        t.takeAfter(strain);
        return t;
    }
}
