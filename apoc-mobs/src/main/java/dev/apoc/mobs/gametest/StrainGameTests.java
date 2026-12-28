package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.FallenPart;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Strain;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the lands make of the common infected ({@link Strain}): where each is found, what its claws do, what it stands. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class StrainGameTests {
    private static final ResourceLocation FROZEN = ApocMobs.id("frozen"), CHARRED = ApocMobs.id("charred"), ROTTEN = ApocMobs.id("rotten"), DRIED = ApocMobs.id("dried");
    private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/bullet"));

    private StrainGameTests() {}

    /** The biome it spawns in says what it is: snow and the ice of the sea freeze the common ones, plains leave them be, and a special one stays as it is anywhere. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void theLandMakesThem(GameTestHelper h) {
        Holder<Biome> snow = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SNOWY_PLAINS);
        Holder<Biome> plains = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        h.assertTrue(Strain.ALL.entries().keySet().containsAll(java.util.List.of(FROZEN, CHARRED, ROTTEN, DRIED)), "the strains loaded are " + Strain.ALL.entries().keySet());
        h.assertTrue(FROZEN.equals(Strain.draw(InfectedTypes.SHAMBLER.get(), snow, h.getLevel().random)), "in the snow a shambler is " + Strain.draw(InfectedTypes.SHAMBLER.get(), snow, h.getLevel().random));
        h.assertTrue(FROZEN.equals(Strain.draw(InfectedTypes.RUNNER.get(), snow, h.getLevel().random)), "in the snow a runner is not frozen");
        for (ResourceKey<Biome> sea : java.util.List.of(Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN))
            h.assertTrue(FROZEN.equals(Strain.draw(InfectedTypes.SHAMBLER.get(), h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(sea), h.getLevel().random)), "on " + sea.location() + " a shambler is not frozen");
        h.assertTrue(Strain.draw(InfectedTypes.SHAMBLER.get(), plains, h.getLevel().random) == null, "on plains a shambler is of a strain");
        h.assertTrue(Strain.draw(InfectedTypes.SPITTER.get(), snow, h.getLevel().random) == null, "in the snow a spitter is of a strain");
        h.succeed();
    }

    /** Each one's claws: frost that chills and slows, embers that burn, rot that poisons, and what leaves one weak; their bites are any infected's. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void theirClaws(GameTestHelper h) {
        Infected frozen = of(h, FROZEN), charred = of(h, CHARRED), rotten = of(h, ROTTEN), dried = of(h, DRIED);
        Villager v = clawed(h, frozen);
        DamageSource source = v.getLastDamageSource();
        h.assertTrue(source.typeHolder().is(ApocMobs.id("frost_claw")) && source.is(net.minecraft.tags.TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.parse("apoc_medical:chilling"))), "a frozen one claws with " + source);
        h.assertTrue(v.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "a frozen one's claws do not slow");
        h.assertTrue(clawed(h, charred).getLastDamageSource().is(DamageTypeTags.IS_FIRE), "a charred one's claws do not burn");
        h.assertTrue(clawed(h, rotten).hasEffect(MobEffects.POISON), "a rotten one's claws do not poison");
        h.assertTrue(clawed(h, dried).hasEffect(MobEffects.WEAKNESS), "a dried one's claws do not weaken");
        // Three in ten set alight: of sixty, some and not all.
        int lit = 0;
        for (int i = 0; i < 60; i++) if (clawed(h, charred).isOnFire()) lit++;
        h.assertTrue(lit > 4 && lit < 40, "of 60 it clawed " + lit + " burn");
        h.succeed();
    }

    /** What they are made of: a dried one has less health and more speed, a frozen one is slower, a charred one does not burn. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void whatTheyAreMadeOf(GameTestHelper h) {
        Infected plain = of(h, null), frozen = of(h, FROZEN), charred = of(h, CHARRED), dried = of(h, DRIED);
        h.assertTrue(Math.abs(dried.getMaxHealth() - plain.getMaxHealth() * 0.8F) < 1e-3 && dried.getHealth() <= dried.getMaxHealth(), "a dried one has " + dried.getHealth() + "/" + dried.getMaxHealth());
        double speed = plain.getAttributeValue(Attributes.MOVEMENT_SPEED);
        h.assertTrue(Math.abs(dried.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed - 1.1) < 1e-3 && Math.abs(frozen.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed - 0.9) < 1e-3, "their speeds are off");
        h.assertTrue(charred.fireImmune() && !plain.fireImmune() && !frozen.fireImmune(), "a charred one burns, or another does not");
        h.succeed();
    }

    /** Frozen through it bursts at 0.7 of the weight, rotten through it comes apart at 0.65 of it. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void brittleAndRotten(GameTestHelper h) {
        // 15 is 1.9 times a leg's 8: short of the common 2.5, past the frozen 1.75.
        Infected plain = target(h, Archetype.SHAMBLER);
        shoot(h, plain, 15, 1);
        h.assertTrue(state(plain).limb(Limb.RIGHT_LEG) == Limb.State.INTACT, "15 left a common one's leg " + state(plain).limb(Limb.RIGHT_LEG));
        plain.discard();
        Infected frozen = target(h, Archetype.SHAMBLER);
        frozen.takeAfter(FROZEN);
        shoot(h, frozen, 15, 1);
        h.assertTrue(state(frozen).limb(Limb.RIGHT_LEG) == Limb.State.BURST, "15 left a frozen one's leg " + state(frozen).limb(Limb.RIGHT_LEG));
        frozen.discard();
        // Emptied by rounds worth nothing, then one of 4: half of the leg's 8, short of the common 0.6, past the rotten 0.39.
        for (ResourceLocation strain : new ResourceLocation[] {null, ROTTEN}) {
            Infected t = target(h, Archetype.SHAMBLER);
            t.takeAfter(strain);
            shoot(h, t, 9, 0);
            shoot(h, t, 9, 0);
            shoot(h, t, 4, 1);
            Limb.State is = state(t).limb(Limb.RIGHT_LEG);
            h.assertTrue(is == (strain == null ? Limb.State.CRIPPLED : Limb.State.SEVERED), "a last round of 4 left the leg of " + strain + " " + is);
            if (strain != null) h.runAfterDelay(1, () -> {
                h.assertTrue(h.getLevel().getEntitiesOfClass(FallenPart.class, t.getBoundingBox().inflate(3)).stream().anyMatch(p -> ROTTEN.equals(p.strainId())), "what fell off a rotten one is not rotten");
                h.succeed();
            });
            else t.discard();
        }
    }

    /** It is saved: a copy is of the same strain, with the health that goes with it. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aStrainIsSaved(GameTestHelper h) {
        Infected dried = of(h, DRIED);
        Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
        copy.load(dried.saveWithoutId(new CompoundTag()));
        h.assertTrue(DRIED.equals(copy.strainId()) && copy.getMaxHealth() == dried.getMaxHealth(), "loaded, it is " + copy.strainId() + " with " + copy.getMaxHealth());
        // One told what it is, as a spawn pool's or a command's data may, stays that on plains too.
        Infected told = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        CompoundTag tag = new CompoundTag();
        tag.putString("Strain", FROZEN.toString());
        told.readAdditionalSaveData(tag);
        told.draw(0, true);
        h.assertTrue(FROZEN.equals(told.strainId()), "told it was frozen, it is " + told.strainId());
        h.succeed();
    }

    /** A shambler drawn at threat 0, of {@code strain}. */
    private static Infected of(GameTestHelper h, @javax.annotation.Nullable ResourceLocation strain) {
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        t.setNoAi(true);
        t.draw(0, true);
        t.takeAfter(strain);
        return t;
    }

    /** A villager it has just clawed (its bites passed over). */
    private static Villager clawed(GameTestHelper h, Infected by) {
        for (int i = 0; i < 200; i++) {
            Villager v = h.spawn(EntityType.VILLAGER, new Vec3(0.5, 1, 0.5));
            by.doHurtTarget(v);
            if (v.getLastDamageSource() != null && !v.getLastDamageSource().is(InfectedDamage.BITE)) return v;
            v.discard();
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("it only ever bites");
    }

    private static void shoot(GameTestHelper h, Infected t, float damage, float worth) {
        Snowball round = new Snowball(EntityType.SNOWBALL, h.getLevel());
        round.setPos(onBody(t, 0.12, 0.4, 0).add(0, 0, -15));
        round.setDeltaMovement(0, 0, 25);
        TestSevering.worth(round, worth);
        t.invulnerableTime = 0;
        t.setHealth(t.getMaxHealth());
        t.hurt(new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BULLET), round, null), damage);
        t.invulnerableTime = 0;
    }
}
